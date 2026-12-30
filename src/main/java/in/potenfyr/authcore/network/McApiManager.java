package in.potenfyr.authcore.network;


import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.brigadier.context.CommandContext;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import in.potenfyr.authcore.AuthCoreServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * External API utilities for AuthCore: GeoIP lookups and permission checks.
 *
 * <p>Premium (online-mode) detection deliberately makes NO Mojang API calls - it is derived
 * exclusively from the server's own Mojang session authentication during login (see the
 * {@code ServerLoginNetworkHandlerMixin} premium-verification hook). All HTTP traffic uses
 * the JDK's built-in {@link HttpClient} (no third-party networking libraries), with
 * connection/read timeouts, HTTPS-only endpoints and in-memory TTL caches. Private/loopback
 * addresses are never sent to external services.
 */
public final class McApiManager {

  /** JDK HTTP client with sane timeouts (no external networking library required). */
  private static final HttpClient HTTP_CLIENT =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(5))
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  public enum NameStatus {
    AVAILABLE, RESERVED, UNAVAILABLE;

    public static NameStatus fromStatus(int code) {
      return switch (code) {
        case 404 -> AVAILABLE;
        case 200 -> RESERVED;
        default -> UNAVAILABLE;
      };
    }
  }

  /** Registration policy only. This can never authenticate a session. Run on the IO pool. */
  public static NameStatus checkJavaName(String name) {
    if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) return NameStatus.UNAVAILABLE;
    try {
      var request = HttpRequest.newBuilder(URI.create(
          "https://api.minecraftservices.com/minecraft/profile/lookup/name/" + name))
          .timeout(Duration.ofSeconds(5)).build();
      return NameStatus.fromStatus(HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (java.io.IOException | RuntimeException unavailable) {
      // Never interpret a failed request as a missing profile.
    }
    return NameStatus.UNAVAILABLE;
  }

  /** Gson instance for JSON parsing. */
  private static final Gson GSON = new Gson();

  /**
   * Ordered GeoIP providers (URL templates with {@code %s} for the IP). Each is tried in turn
   * until one returns a successful result - a flaky primary provider must not permanently null
   * the country/organization for an IP.
   */
  private static final String[] GEOIP_PROVIDERS = {
    "https://apip.cc/api-json/%s",
    "https://ipwho.is/%s"
  };

  /** ipwho.is responses use a different field shape and are normalized to the apip.cc shape. */
  private static final String IPWHOIS_TEMPLATE = "https://ipwho.is/%s";

  /** Cache TTLs (milliseconds). */
  private static final long GEOIP_TTL_MS = 24 * 60 * 60 * 1000L; // 24 hours (success)
  private static final long GEOIP_FAILURE_TTL_MS = 5 * 60 * 1000L; // 5 minutes (failure)

  /** Maximum cache size before expired entries are purged (bounds memory under bot floods). */
  private static final int CACHE_MAX_ENTRIES = 10_000;

  /** Cache for GeoIP lookups, keyed by IP address. */
  private static final ConcurrentHashMap<String, CacheEntry<JsonObject>> GEOIP_CACHE =
      new ConcurrentHashMap<>();

  private static final java.util.Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
  private static final java.util.concurrent.Semaphore LOOKUPS = new java.util.concurrent.Semaphore(4);

  private static JsonObject copy(JsonObject value) {
    return value == null ? null : value.deepCopy();
  }

  private McApiManager() {}

  /**
   * Fetches GeoIP data for the given IP address, with caching. Private/loopback addresses
   * (localhost, LAN ranges) are never sent to the external API and always return {@code null}.
   *
   * <p>This method performs a SYNCHRONOUS HTTP call (up to {@code GEOIP_REQUEST_TIMEOUT_MS}).
   * NEVER call it on the server thread - use {@link #geoIpCached} for join-path decisions or
   * run it on the IO executor (see {@code User.connect}).
   *
   * @param ipAddress the IPv4/IPv6 address to look up
   * @return the GeoIP data or {@code null} if unavailable or private
   */
  public static @Nullable JsonObject geoIp(String ipAddress) {
    if (ipAddress == null || ipAddress.isBlank() || isPrivateAddress(ipAddress)) return null;

    CacheEntry<JsonObject> cached = GEOIP_CACHE.get(ipAddress);
    if (cached != null && !cached.isExpired()) return copy(cached.value);
    if (!IN_FLIGHT.add(ipAddress)) return null;
    if (!LOOKUPS.tryAcquire()) {
      IN_FLIGHT.remove(ipAddress);
      return null;
    }
    try {

    JsonObject json = null;
    for (String template : GEOIP_PROVIDERS) {
      try {
        HttpRequest request =
            HttpRequest.newBuilder(URI.create(template.formatted(ipAddress)))
                .timeout(Duration.ofSeconds(5))
                .header("User-Agent", "AuthCore/1.0")
                .GET()
                .build();

        HttpResponse<String> response =
            HTTP_CLIENT.send(request, GeoIpResponse.boundedBody());
        if (response.statusCode() != 200) continue;

        JsonObject parsed = GeoIpResponse.parse(response.body(), template.equals(IPWHOIS_TEMPLATE));
        if (parsed != null) {
          json = parsed;
          break;
        }
      } catch (IOException | InterruptedException | RuntimeException err) {
        if (err instanceof InterruptedException) {
          Thread.currentThread().interrupt();
          return null;
        }
        // Single-line debug message - never a full stack trace at INFO. A GeoIP timeout is
        // expected on flaky networks and must not alarm admins or spam the console.
        AuthCoreServer.LOGGER.debug(
            null, "GeoIP lookup failed for {} ({}): {}", ipAddress, template, err.toString());
      }
    }

    // Cache successes for a day, failures (null) for only 5 minutes: a transient network
    // timeout must not permanently null the country/organization for that IP.
    GEOIP_CACHE.put(ipAddress, new CacheEntry<>(json, json != null ? GEOIP_TTL_MS : GEOIP_FAILURE_TTL_MS));
    purgeIfLarge(GEOIP_CACHE);
    return copy(json);
    } finally {
      LOOKUPS.release();
      IN_FLIGHT.remove(ipAddress);
    }
  }

  /**
   * Normalizes an ipwho.is response into the apip.cc shape used by AuthCore
   * ({@code status}/{@code CountryName}/{@code continentCode}/{@code org}), so all consumers
   * work identically regardless of which provider resolved the IP.
   *
   * @param json the raw ipwho.is response
   * @return the normalized response, or {@code null} if ipwho.is reported a failure
   */
  private static @Nullable JsonObject normalizeIpWhoIs(JsonObject json) {
    if (json == null || !json.has("success") || !json.get("success").getAsBoolean()) return null;

    JsonObject out = new JsonObject();
    out.addProperty("status", "success");
    if (json.has("country") && !json.get("country").isJsonNull())
      out.addProperty("CountryName", json.get("country").getAsString());
    if (json.has("continent_code") && !json.get("continent_code").isJsonNull())
      out.addProperty("continentCode", json.get("continent_code").getAsString());
    if (json.get("connection") instanceof JsonObject conn
        && conn.has("org")
        && !conn.get("org").isJsonNull()) out.addProperty("org", conn.get("org").getAsString());
    return out;
  }

  /**
   * Cache-only GeoIP lookup: returns the cached result if present, otherwise {@code null}.
   * NEVER performs an HTTP call, so it is safe on the server thread. The async lookup in
   * {@code User.connect} populates the cache shortly after join.
   *
   * @param ipAddress the IPv4/IPv6 address to look up
   * @return the cached GeoIP data, or {@code null} when not cached yet
   */
  public static @Nullable JsonObject geoIpCached(String ipAddress) {
    if (ipAddress == null || ipAddress.isBlank()) return null;
    CacheEntry<JsonObject> cached = GEOIP_CACHE.get(ipAddress);
    if (cached == null) return null;
    if (cached.isExpired()) {
      GEOIP_CACHE.remove(ipAddress);
      return null;
    }
    return copy(cached.value);
  }

  /**
   * Checks whether an address is a loopback or private (LAN) address. Local and private networks
   * are never exposed to external GeoIP lookups (privacy + performance).
   *
   * @param address the IP address string
   * @return {@code true} if the address is loopback/private
   */
  public static boolean isPrivateAddress(String address) {
    if (!ProxySupport.isValidIp(address)) return true;
    try {
      InetAddress inet = InetAddress.getByName(address);
      byte[] raw = inet.getAddress();
      boolean uniqueLocal = raw.length == 16 && (raw[0] & 0xfe) == 0xfc;
      boolean carrierNat = raw.length == 4 && (raw[0] & 255) == 100 && (raw[1] & 0xc0) == 64;
      return uniqueLocal || carrierNat || inet.isMulticastAddress() || inet.isLoopbackAddress()
          || inet.isSiteLocalAddress()
          || inet.isAnyLocalAddress()
          || inet.isLinkLocalAddress();
    } catch (Exception err) {
      return true;
    }
  }

  /**
   * Checks whether a player is a Bedrock player using the Floodgate API (via reflection so
   * Floodgate remains optional).
   *
   * @param uuid the player's UUID
   * @return {@code true} if the player is a Bedrock player
   */
  public static boolean isBedrockPlayer(UUID uuid) {
    return floodgatePlayer(uuid) != null;
  }

  private static Object floodgatePlayer(UUID uuid) {
    if (!in.potenfyr.authcore.compat.Compat.isModLoaded("floodgate")) return null;
    try {
      Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
      Object api = apiClass.getMethod("getInstance").invoke(null);
      return api == null ? null : apiClass.getMethod("getPlayer", UUID.class).invoke(api, uuid);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
      return null;
    }
  }

  public static boolean trustedFloodgate(UUID uuid, String name) {
    Object player = floodgatePlayer(uuid);
    if (player == null || !name.startsWith(".")) return false;
    try {
      Class<?> type = Class.forName("org.geysermc.floodgate.api.player.FloodgatePlayer");
      return Boolean.FALSE.equals(type.getMethod("isLinked").invoke(player))
          && name.equals(type.getMethod("getCorrectUsername").invoke(player))
          && uuid.equals(type.getMethod("getCorrectUniqueId").invoke(player))
          && uuid.equals(new UUID(0, Long.parseUnsignedLong((String) type.getMethod("getXuid").invoke(player))));
    } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
      return false;
    }
  }

  /** Simple TTL cache entry (immutable value + expiry timestamp). */
  private static final class CacheEntry<T> {
    final T value;
    final long expiresAtMs;

    CacheEntry(T value, long ttlMs) {
      this.value = value;
      this.expiresAtMs = System.currentTimeMillis() + ttlMs;
    }

    boolean isExpired() {
      return System.currentTimeMillis() > expiresAtMs;
    }
  }

  /**
   * Purges expired entries from a cache when it grows large. Prevents unbounded memory growth
   * under bot floods while staying cheap (only runs when the cache exceeds the threshold).
   */
  private static void purgeIfLarge(Map<?, ? extends CacheEntry<?>> cache) {
    if (cache.size() <= CACHE_MAX_ENTRIES) return;
    cache.values().removeIf(entry -> entry != null && entry.isExpired());
    if (cache.size() > CACHE_MAX_ENTRIES) cache.clear();
  }

  /** Combined permission checks: LuckPerms node OR vanilla OP level. */
  public static final class PermissionUtil {

    private static Boolean lpLoaded = null;

    private static final java.lang.reflect.Method PERMISSION_LEVEL_FROM_LEVEL =
        resolveMethod("net.minecraft.command.permission.PermissionLevel", "fromLevel", int.class);
    private static final java.lang.reflect.Constructor<?> PERMISSION_LEVEL_CTOR =
        resolveConstructor(
            "net.minecraft.command.permission.Permission$Level",
            "net.minecraft.command.permission.PermissionLevel");
    private static final java.lang.reflect.Method PERMISSION_PREDICATE_HAS =
        resolveMethod(
            "net.minecraft.command.permission.PermissionPredicate",
            "hasPermission",
            resolveClass("net.minecraft.command.permission.Permission"));

    private static Class<?> resolveClass(String className) {
      try {
        return Class.forName(className);
      } catch (ClassNotFoundException err) {
        return null;
      }
    }

    private static java.lang.reflect.Method resolveMethod(
        String className, String name, Class<?>... params) {
      try {
        return Class.forName(className).getMethod(name, params);
      } catch (ReflectiveOperationException err) {
        return null;
      }
    }

    private static java.lang.reflect.Constructor<?> resolveConstructor(
        String className, String... paramClasses) {
      try {
        Class<?>[] params = new Class<?>[paramClasses.length];
        for (int i = 0; i < paramClasses.length; i++) params[i] = resolveClass(paramClasses[i]);
        return Class.forName(className).getConstructor(params);
      } catch (ReflectiveOperationException err) {
        return null;
      }
    }

    private PermissionUtil() {}

    private static synchronized boolean isLuckPermsLoaded() {
      if (lpLoaded == null) lpLoaded = in.potenfyr.authcore.compat.Compat.isModLoaded("luckperms");
      return lpLoaded && LuckPermsBridge.available();
    }

    public static void refreshContexts(ServerPlayer player) {
      if (isLuckPermsLoaded()) LuckPermsBridge.refresh(player);
    }

    public static synchronized void stopContexts() {
      if (Boolean.TRUE.equals(lpLoaded)) LuckPermsBridge.stop();
      lpLoaded = null;
    }

    /**
     * Resolves the executing player from a command {@code requires}/{@code executes} context.
     *
     * <p>Multi-candidate reflection: the method name differs per mapping era
     * ({@code getPlayer} / {@code getPlayerOrException} on unobfuscated versions, the
     * intermediary ids on 1.16-1.21). A direct call compiled for one era cannot compile for
     * the others, so every candidate is tried.
     */
    public static ServerPlayer resolvePlayer(Object ctx) {
      try {
        Object source = ctx;
        if (ctx instanceof CommandContext<?> context) source = context.getSource();
        if (source == null) return null;

        // DIRECT call: CommandSourceStack#getEntity() exists on every supported era and the build
        // toolchain remaps it for the target runtime (intermediary on Fabric, SRG on old Forge).
        // The old reflection only knew mojmap method names, so on every PRODUCTION runtime it
        // returned null - and hasForSource() then fell through to its console fail-open, granting
        // any lobby player every /authcore admin subcommand (1.0.3 audit, critical).
        if (source instanceof net.minecraft.commands.CommandSourceStack stack) {
          net.minecraft.world.entity.Entity entity = stack.getEntity();
          if (entity instanceof ServerPlayer player) return player;
        }
        return null;
      } catch (RuntimeException | LinkageError err) {
        return null;
      }
    }

    /**
     * Era-exact permission-level check for a COMMAND SOURCE.
     *
     * <p>Direct, build-remapped calls are used where the era has them (1.16-1.20.4:
     * {@code hasPermission(int)}; 1.21.11/26.x: the {@code PermissionSet} API). The few runtimes a
     * single jar spans but does not target (Fabric 1.19/1.20 inside the G2 range) throw a
     * {@link LinkageError} on the newer call - reported as "unknown" so the caller can fall back
     * instead of silently denying or allowing.
     *
     * @return {@code Boolean.TRUE}/{@code FALSE} when the runtime can decide, {@code null} when not
     */
    private static Boolean sourceHasLevel(Object source, int level) {
      if (!(source instanceof net.minecraft.commands.CommandSourceStack stack)) return null;
      /*? if < 1.20.5 {*/
      /*// 1.16-1.20.4: direct call (remapped to SRG/intermediary for the released jar).
      return Boolean.valueOf(stack.hasPermission(level));
      *//*?} else {*/
      if (!permissionSetApiMissing) {
        try {
          return Boolean.valueOf(PermissionSetCheck.has(stack, level));
        } catch (RuntimeException | LinkageError missingApi) {
          permissionSetApiMissing = true;
        }
      }
      // Older runtime inside this jar's range (1.19-1.21.10 under the 1.21.11 build): the int
      // level API is located by SHAPE - CommandSourceStack's only public (int) -> boolean method
      // is hasPermission(int) there - so no mapping name is needed on intermediary/SRG/Mojang.
      return legacySourceHasLevel(stack, level);
      /*?}*/
    }

    /*? if >= 1.20.5 {*/
    private static volatile boolean permissionSetApiMissing;

    /**
     * The 1.21.11+ {@code PermissionSet} call, isolated in its own class ON PURPOSE. Passing a
     * {@code HasCommandLevel} where a {@code Permission} is expected makes the JVM verifier load
     * {@code Permission} when it links the class that CONTAINS the call - not when the call runs.
     * Inline in {@code PermissionUtil}, a runtime without that class (1.20.6 - 1.21.10) failed to
     * link all of {@code PermissionUtil}, outside any try block: the first command crashed the
     * server with {@code NoClassDefFoundError} (seen on Forge 1.21.1 / 1.21.5). Here the same
     * failure surfaces at the call to {@link #has}, inside the caller's try.
     */
    private static final class PermissionSetCheck {
      static boolean has(net.minecraft.commands.CommandSourceStack stack, int level) {
        return stack
            .permissions()
            .hasPermission(
                new net.minecraft.server.permissions.Permission.HasCommandLevel(
                    net.minecraft.server.permissions.PermissionLevel.byId(level)));
      }
    }
    /*?}*/

    private static volatile java.lang.reflect.Method legacySourceLevelCheck;
    private static volatile boolean legacySourceLevelResolved;

    private static Boolean legacySourceHasLevel(Object stack, int level) {
      if (!legacySourceLevelResolved) {
        java.lang.reflect.Method found = null;
        for (java.lang.reflect.Method m :
            net.minecraft.commands.CommandSourceStack.class.getMethods()) {
          if (m.getParameterCount() == 1
              && m.getParameterTypes()[0] == int.class
              && m.getReturnType() == boolean.class
              && !java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
            if (found != null) {
              found = null; // ambiguous shape - never guess a permission check
              break;
            }
            found = m;
          }
        }
        legacySourceLevelCheck = found;
        legacySourceLevelResolved = true;
      }
      java.lang.reflect.Method m = legacySourceLevelCheck;
      if (m == null) return null;
      try {
        return (Boolean) m.invoke(stack, level);
      } catch (ReflectiveOperationException | RuntimeException err) {
        return null;
      }
    }

    /**
     * Combined permission check: LuckPerms node OR vanilla OP level.
     *
     * <p>Non-player sources must meet the configured vanilla permission level. An unreadable
     * source must never inherit console privileges.
     */
    public static boolean hasForSource(Object ctx, String node, int level) {
      Object source = ctx;
      if (ctx instanceof CommandContext<?> context) source = context.getSource();

      if (!(source instanceof net.minecraft.commands.CommandSourceStack stack)) return false;
      try {
        var entity = stack.getEntity();
        if (!(entity instanceof ServerPlayer player))
          return Boolean.TRUE.equals(sourceHasLevel(stack, level));
        // LuckPerms node first, then the era-exact source-level OP check (preferred: direct,
        // remapped call), then the legacy player-level reflection as a last resort.
        if (!in.potenfyr.authcore.api.AuthCoreApi.isAuthenticated(player)) return false;
        Boolean decision = nodeDecision(player, node);
        if (decision != null) return decision;
        Boolean fromSource = sourceHasLevel(source, level);
        if (fromSource != null) return fromSource.booleanValue();
        return hasLevel(player, level);
      } catch (RuntimeException | LinkageError unavailable) {
        return false;
      }
    }

    /** Combined permission check for a player. */
    public static boolean has(ServerPlayer player, String node, int level) {
      if (player == null) return false;
      Boolean decision = nodeDecision(player, node);
      return decision != null ? decision : hasLevel(player, level);
    }

    /**
     * Vanilla OP permission level check.
     *
     * <p>Multi-candidate reflection: the API differs per mapping era ({@code
     * hasPermissionLevel(int)} on 1.16-1.18, the {@code net.minecraft.command.permission}
     * API on 1.20.5+, the {@code net.minecraft.server.permissions} set on 1.21.11+), and a
     * direct call compiled for one era cannot compile for the others. Level 0 means "all
     * players" - the default for every user command.
     */
    public static boolean hasLevel(ServerPlayer player, int level) {
      if (player == null) return false;
      // OP level 0 means "all players" (see the command permission config docs)
      if (level <= 0) return true;

      // Era-exact, build-remapped check through the player's own command source. The name-based
      // lookups below only resolve on Mojang-named runtimes (NeoForge / 26.x) - on Fabric
      // (intermediary) and Forge (SRG) every player-level check used to read "no permission".
      try {
        Boolean viaSource = sourceHasLevel(player.createCommandSourceStack(), level);
        if (viaSource != null) return viaSource.booleanValue();
      } catch (RuntimeException | LinkageError ignored) {
        // fall through to the name-based shapes
      }

      // 1.21.11+/26.x: net.minecraft.server.permissions.PermissionSet
      try {
        Class<?> levelClass = Class.forName("net.minecraft.server.permissions.PermissionLevel");
        Object byId = levelClass.getDeclaredField("BY_ID").get(null);
        if (byId instanceof java.util.function.IntFunction<?> fn) {
          Object permissionLevel = fn.apply(level);
          Class<?> hasCommandLevel =
              Class.forName("net.minecraft.server.permissions.Permission$HasCommandLevel");
          Object permission = hasCommandLevel.getConstructor(levelClass).newInstance(permissionLevel);
          Object permissions = player.getClass().getMethod("permissions").invoke(player);
          Class<?> permissionClass = Class.forName("net.minecraft.server.permissions.Permission");
          return (Boolean)
              permissions
                  .getClass()
                  .getMethod("hasPermission", new Class<?>[] {permissionClass})
                  .invoke(permissions, permission);
        }
      } catch (ReflectiveOperationException | RuntimeException ignored) {
        // fall through to the next API shape
      }

      // 1.20.5+ permission API (via cached reflection handles)
      if (PERMISSION_LEVEL_FROM_LEVEL != null
          && PERMISSION_LEVEL_CTOR != null
          && PERMISSION_PREDICATE_HAS != null) {
        try {
          Object permissions = player.getClass().getMethod("getPermissions").invoke(player);
          if (permissions != null) {
            Object permissionLevel = PERMISSION_LEVEL_FROM_LEVEL.invoke(null, level);
            Object permission = PERMISSION_LEVEL_CTOR.newInstance(permissionLevel);
            return (Boolean) PERMISSION_PREDICATE_HAS.invoke(permissions, permission);
          }
        } catch (ReflectiveOperationException err) {
          // fall through to the legacy check
        }
      }

      // Legacy (pre-1.20.5) permission level check
      try {
        return (Boolean)
            ServerPlayer.class.getMethod("hasPermissionLevel", int.class).invoke(player, level);
      } catch (ReflectiveOperationException err) {
        return false;
      }
    }

    /**
     * Adds a LuckPerms group to an account (authentication.auto-luck-perms-group). The setting was
     * read nowhere before. Asynchronous (LuckPerms saves on its own executor); a no-op when
     * LuckPerms is not installed or the group name is not a valid LuckPerms group name.
     */
    public static void addGroup(java.util.UUID uuid, String group) {
      if (uuid == null || group == null) return;
      String name = group.trim().toLowerCase(java.util.Locale.ROOT);
      if (!name.matches("[a-z0-9_\\-]{1,36}") || !isLuckPermsLoaded()) return;
      LuckPermsBridge.addGroup(uuid, name);
    }

    /** LuckPerms permission node check. */
    public static boolean hasNode(ServerPlayer player, String node) {
      return Boolean.TRUE.equals(nodeDecision(player, node));
    }

    private static Boolean nodeDecision(ServerPlayer player, String node) {
      if (player == null || node == null || node.isBlank()) return null;
      if (!isLuckPermsLoaded()) return Boolean.TRUE.equals(lpLoaded) ? Boolean.FALSE : null;
      return LuckPermsBridge.nodeDecision(player.getUUID(), node);
    }

    /**
     * The ONLY place in AuthCore that references LuckPerms API types. Kept in its own nested class
     * so the JVM never has to resolve a LuckPerms class while verifying {@link PermissionUtil}:
     * LuckPerms is a compile-only dependency, and verifying code that mentions its types on a
     * server without the mod crashes the server (see {@link #isLuckPermsLoaded()}). The bridge is
     * only classloaded from {@link #isLuckPermsLoaded()} AFTER the mod has been detected, so its
     * API classes are guaranteed to be visible.
     */
    private static final class LuckPermsBridge {

      private static volatile net.luckperms.api.LuckPerms API;
      private static final net.luckperms.api.context.ContextCalculator<ServerPlayer> CALCULATOR =
          (player, consumer) -> {
            consumer.accept("authcore:authenticated", Boolean.toString(in.potenfyr.authcore.api.AuthCoreApi.isAuthenticated(player)));
            consumer.accept("authcore:online_account", Boolean.toString(in.potenfyr.authcore.api.AuthCoreApi.isVerifiedOnline(player)));
          };

      static boolean available() {
        if (API != null) return true;
        try {
          var api = net.luckperms.api.LuckPermsProvider.get();
          api.getContextManager().registerCalculator(CALCULATOR);
          API = api;
          return true;
        } catch (RuntimeException | LinkageError unavailable) {
          return false;
        }
      }

      static void refresh(ServerPlayer player) {
        try {
          API.getContextManager().signalContextUpdate(player);
        } catch (RuntimeException | LinkageError err) {
          AuthCoreServer.LOGGER.warn(false, "LuckPerms context refresh failed");
        }
      }

      static void stop() {
        if (API == null) return;
        try {
          API.getContextManager().unregisterCalculator(CALCULATOR);
        } catch (RuntimeException | LinkageError unavailable) {
          AuthCoreServer.LOGGER.warn(false, "LuckPerms stopped before AuthCore");
        } finally {
          API = null;
        }
      }

      static Boolean nodeDecision(java.util.UUID uuid, String node) {
        try {
          net.luckperms.api.model.user.User user = API.getUserManager().getUser(uuid);
          if (user == null) return false;

          net.luckperms.api.query.QueryOptions query =
              API.getContextManager().getQueryOptions(user).orElse(null);
          if (query == null) return false;

          var result = user.getCachedData().getPermissionData(query).checkPermission(node);
          return result == net.luckperms.api.util.Tristate.UNDEFINED ? null : result.asBoolean();
        } catch (RuntimeException | LinkageError err) {
          return false;
        }
      }

      static void addGroup(java.util.UUID uuid, String group) {
        try {
          API.getUserManager()
              .modifyUser(
                  uuid,
                  u ->
                      u.data()
                          .add(
                              net.luckperms.api.node.types.InheritanceNode.builder(group).build()))
              .exceptionally(
                  err -> {
                    AuthCoreServer.LOGGER.warn(
                        false,
                        "Could not add LuckPerms group '{}' to {}: {}",
                        group,
                        uuid,
                        String.valueOf(err));
                    return null;
                  });
        } catch (RuntimeException | LinkageError err) {
          AuthCoreServer.LOGGER.warn(
              false,
              "Could not add LuckPerms group '{}' to {}: {}",
              group,
              uuid,
              String.valueOf(err));
        }
      }
    }

  }
}
