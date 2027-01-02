package in.potenfyr.authcore.network;


import java.util.UUID;
import in.potenfyr.authcore.AuthCoreServer;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

/**
 * Optional Redis integration for network-wide session & ban synchronization. When enabled, active
 * sessions are published with a short TTL so duplicate logins across a server network are
 * detected, and a shared ban list can be enforced.
 *
 * <p>All operations degrade gracefully to "no data" when Redis is disabled or unreachable - the
 * mod keeps working with its local database.
 */
public final class RedisManager {

  private static final String SESSION_PREFIX = "authcore:session:";

  /** Short on purpose: after a crash nobody removes the key. {@link #refreshSessions} renews it. */
  private static final int SESSION_TTL_SEC = 180;

  /** How long calls are skipped after a connection failure, so an outage cannot stall every join. */
  private static final long RETRY_MS = 10_000L;

  /** Unique id of this server instance (used to distinguish own sessions in a network). */
  public static final String SERVER_ID =
      UUID.randomUUID().toString().substring(0, 8);

  private static volatile JedisPool pool;
  private static volatile long retryAtMs;
  private static boolean connectFailureLogged;

  private RedisManager() {}

  /** Whether Redis integration is configured and connected. */
  public static boolean isEnabled() {
    return pool != null && AuthCoreServer.config != null && AuthCoreServer.config.database.redis.enabled;
  }

  /** Connects the shared Jedis pool (lazy; called on first use). */
  private static void ensureConnected() {
    if (pool != null || AuthCoreServer.config == null || !AuthCoreServer.config.database.redis.enabled
        || System.currentTimeMillis() < retryAtMs) return;
    connect();
  }

  private static synchronized void connect() {
    if (pool != null || System.currentTimeMillis() < retryAtMs) return;
    var cfg = AuthCoreServer.config.database.redis;
    JedisPool created = null;
    try {
      JedisPoolConfig poolConfig = new JedisPoolConfig();
      poolConfig.setMaxTotal(8);
      poolConfig.setMaxIdle(4);
      // Without a limit an exhausted pool blocks its callers (the server thread) forever.
      poolConfig.setMaxWait(java.time.Duration.ofSeconds(2));

      String password = cfg.password == null || cfg.password.isEmpty() ? null : cfg.password;
      created = new JedisPool(poolConfig, cfg.host, cfg.port, 2000, password, cfg.database);

      // Validate the connection
      try (Jedis jedis = created.getResource()) {
        jedis.ping();
      }
      pool = created;
      connectFailureLogged = false;
      AuthCoreServer.LOGGER.info(true, "Redis connected at {}:{}", cfg.host, cfg.port);
    } catch (Throwable err) {
      // Throwable (not Exception): on runtimes without slf4j (Fabric 1.16.5/1.17.1) Jedis'
      // logger linkage can throw NoClassDefFoundError - Redis is optional and must never take
      // the whole mod (or server startup) down with it.
      retryAtMs = System.currentTimeMillis() + RETRY_MS;
      if (created != null) created.close();
      if (connectFailureLogged) return;
      connectFailureLogged = true;
      AuthCoreServer.LOGGER.error(
          false,
          "["
              + in.potenfyr.authcore.util.ErrorCodes.code(
                  in.potenfyr.authcore.util.ErrorCodes.Module.REDIS, in.potenfyr.authcore.util.ErrorCodes.Kind.CONNECTION, 1)
              + "] Redis connection failed - session sync is off until it is reachable:",
          err);
    }
  }

  /** Runs one Redis command, or returns the fallback when Redis is off, unreachable or failing. */
  private static <T> T call(String what, T fallback, java.util.function.Function<Jedis, T> command) {
    ensureConnected();
    if (!isEnabled() || System.currentTimeMillis() < retryAtMs) return fallback;
    try (Jedis jedis = pool.getResource()) {
      return command.apply(jedis);
    } catch (RuntimeException err) {
      if (err instanceof redis.clients.jedis.exceptions.JedisConnectionException)
        retryAtMs = System.currentTimeMillis() + RETRY_MS;
      AuthCoreServer.LOGGER.debug(null, "Redis " + what + " failed:", err);
      return fallback;
    }
  }

  /** Publishes the player's active session (called on successful login). */
  public static void publishSession(UUID uuid, String username) {
    call("publishSession", null, jedis ->
        jedis.setex(SESSION_PREFIX + uuid, SESSION_TTL_SEC, SERVER_ID + ":" + username));
  }

  /**
   * Checks whether a remote server holds an active session for the player.
   *
   * @return {@code true} if another server in the network has the session
   */
  public static boolean hasRemoteSession(UUID uuid) {
    String value = call("hasRemoteSession", null, jedis -> jedis.get(SESSION_PREFIX + uuid));
    return value != null && !value.startsWith(SERVER_ID);
  }

  /** Removes the player's session key (called on logout). */
  public static void removeSession(UUID uuid) {
    call("removeSession", null, jedis -> jedis.del(SESSION_PREFIX + uuid));
  }

  // Another server may already own the key after a transfer, so check and act in one step.
  private static final String IF_OWNED =
      "if string.sub(redis.call('get', KEYS[1]) or '', 1, #ARGV[1]) == ARGV[1] then return ";

  /** Removes the session key when a player leaves, unless another server already took it over. */
  public static void releaseSession(UUID uuid) {
    call("releaseSession", null, jedis -> jedis.eval(
        IF_OWNED + "redis.call('del', KEYS[1]) end return 0", 1, SESSION_PREFIX + uuid, SERVER_ID));
  }

  /** Keeps the keys of players who are still online from expiring. */
  public static void refreshSessions(java.util.List<UUID> online) {
    if (online.isEmpty()) return;
    call("refreshSessions", null, jedis -> {
      for (UUID uuid : online)
        jedis.eval(IF_OWNED + "redis.call('expire', KEYS[1], ARGV[2]) end return 0", 1,
            SESSION_PREFIX + uuid, SERVER_ID, String.valueOf(SESSION_TTL_SEC));
      return null;
    });
  }

  // ------------------------------------------------------------------
  // Network-wide single sign-on (SSO)
  //
  private static final String SSO_PREFIX = "authcore:sso:verified:";

  /** Publishes the server-side SSO binding after a successful login. */
  public static void publishSso(UUID uuid, String token, int ttlMin) {
    if (uuid == null || token == null) return;
    call("publishSso", null, jedis -> jedis.setex(SSO_PREFIX + uuid, Math.max(1, ttlMin * 60), token));
  }

  /** Verifies a server-side SSO binding against the network value (constant-time). */
  public static boolean verifySso(UUID uuid, String token) {
    if (uuid == null || token == null) return false;
    String stored = call("verifySso", null, jedis -> jedis.get(SSO_PREFIX + uuid));
    return stored != null && java.security.MessageDigest.isEqual(
        stored.getBytes(java.nio.charset.StandardCharsets.UTF_8),
        token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  /** Removes the SSO ticket (logout / session transfer). */
  public static void removeSso(UUID uuid) {
    if (uuid != null) call("removeSso", null, jedis -> jedis.del(SSO_PREFIX + uuid));
  }

  /** Reads the distributed config overrides (HOCON snippet) if any. */
  public static String getConfigOverrides() {
    return call("getConfigOverrides", null, jedis -> jedis.get("authcore:config:overrides"));
  }

  // ------------------------------------------------------------------
  // Network-wide bans (/authcore network-ban): one shared ban list for every server of the
  // network, enforced at join and propagated to online players through the event bus.
  // ------------------------------------------------------------------

  private static final String BAN_PREFIX = "authcore:ban:";

  /** Whether the username is banned network-wide (false when Redis is disabled/unreachable). */
  public static boolean isBannedRemotely(String username) {
    return username != null && call("isBanned", false,
        jedis -> jedis.exists(BAN_PREFIX + username.toLowerCase(java.util.Locale.ROOT)));
  }

  /** Bans the username network-wide (ttlMs 0 = permanent). Returns false when Redis is unavailable. */
  public static boolean banRemotely(String username, long ttlMs, String reason) {
    if (username == null) return false;
    String key = BAN_PREFIX + username.toLowerCase(java.util.Locale.ROOT);
    String value = reason == null || reason.isBlank() ? "banned" : reason;
    return call("network ban", false, jedis -> {
      if (ttlMs > 0) jedis.setex(key, Math.max(1L, ttlMs / 1000L), value);
      else jedis.set(key, value);
      return true;
    });
  }

  /** Removes a network-wide ban. Returns false when Redis is unavailable. */
  public static boolean unbanRemotely(String username) {
    return username != null && call("network unban", false, jedis -> {
      jedis.del(BAN_PREFIX + username.toLowerCase(java.util.Locale.ROOT));
      return true;
    });
  }

  // ------------------------------------------------------------------
  // Cross-server security event bus (Redis pub/sub)
  // ------------------------------------------------------------------

  /** Pub/sub channel used for cross-server security events. */
  public static final String EVENT_CHANNEL = "authcore:events";

  private static volatile boolean subscriberStarted = false;

  /**
   * Publishes a security event to every server in the network. Receivers log it, forward it to
   * their webhook and execute local actions (e.g. remote kicks).
   *
   * @param type event type (login, logout, register, kick, brute-force, account-locked, ban...)
   * @param username affected player
   * @param detail human-readable detail
   */
  public static void publishEvent(String type, String username, String detail) {
    // Gson-built payload (never string-concatenated): usernames/details are escaped
    // correctly no matter what characters they contain.
    com.google.gson.JsonObject evt = new com.google.gson.JsonObject();
    evt.addProperty("type", type);
    evt.addProperty("username", username == null ? "" : username);
    evt.addProperty("detail", detail == null ? "" : detail);
    evt.addProperty("server", SERVER_ID);
    evt.addProperty("ts", System.currentTimeMillis());
    call("publishEvent", null, jedis -> jedis.publish(EVENT_CHANNEL, evt.toString()));
  }

  /** Starts the background pub/sub subscriber (daemon thread). It reconnects after an outage. */
  public static synchronized void startEventSubscriber() {
    if (subscriberStarted || AuthCoreServer.config == null
        || !AuthCoreServer.config.database.redis.enabled) return;
    subscriberStarted = true;

    Thread thread =
        new Thread(
            () -> {
              while (true) {
                ensureConnected();
                if (isEnabled()) {
                  try (Jedis jedis = pool.getResource()) {
                    jedis.subscribe(
                        new redis.clients.jedis.JedisPubSub() {
                          @Override
                          public void onMessage(String channel, String message) {
                            if (EVENT_CHANNEL.equals(channel)) handleEvent(message);
                          }
                        },
                        EVENT_CHANNEL);
                  } catch (Exception err) {
                    AuthCoreServer.LOGGER.debug(null, "Redis event subscriber stopped:", err);
                  }
                }
                try {
                  Thread.sleep(5_000L);
                } catch (InterruptedException stop) {
                  return;
                }
              }
            },
            "AuthCore-RedisEvents");
    thread.setDaemon(true);
    thread.setContextClassLoader(RedisManager.class.getClassLoader());
    thread.start();
  }

  /** Handles an incoming cross-server event. */
  private static void handleEvent(String json) {
    try {
      com.google.gson.JsonObject o =
          new com.google.gson.Gson().fromJson(json, com.google.gson.JsonObject.class);
      if (o == null || !o.has("type") || !o.has("server")) return;

      // Ignore our own events
      if (SERVER_ID.equals(o.get("server").getAsString())) return;

      String type = o.get("type").getAsString();
      String username = o.has("username") && !o.get("username").isJsonNull()
          ? o.get("username").getAsString() : "";
      String detail = o.has("detail") && !o.get("detail").isJsonNull()
          ? o.get("detail").getAsString() : "";

      in.potenfyr.authcore.security.SecurityLog.log(
          "EVENT_BUS_" + type.toUpperCase(java.util.Locale.ROOT), username + " | " + detail);
      in.potenfyr.authcore.network.Webhook.sendEmbed(
          "Cross-Server Event (" + type + ")",
          "**" + (username.isEmpty() ? "?" : username) + "** " + detail,
          0x55AAFF);

      // Local actions for remote events. The event bus runs on its own daemon thread, while a kick
      // mutates session/connection state owned by the server thread - schedule it there instead of
      // mutating off-thread (kickAttempts++ was also an unsynchronised write).
      if ("kick".equals(type) || "logout".equals(type)) {
        final String target = username;
        in.potenfyr.authcore.util.TaskScheduler.getInstance()
            .setTimeout(
                () -> {
                  try {
                    in.potenfyr.authcore.models.User user =
                        in.potenfyr.authcore.models.User.getUserByUsername(target);
                    if (user != null && user.isActive)
                      user.kick(AuthCoreServer.messages.promptUserKickedByAdmin);
                  } catch (RuntimeException ignored) {
                    // best-effort - the event must never break the bus thread
                  }
                },
                0L);
      }
      // A network ban issued on another server: drop the player here as well.
      if ("ban".equals(type)) {
        final String target = username;
        in.potenfyr.authcore.util.TaskScheduler.getInstance()
            .setTimeout(
                () -> {
                  try {
                    in.potenfyr.authcore.models.User user =
                        in.potenfyr.authcore.models.User.getUserByUsername(target);
                    if (user != null && user.isActive)
                      AuthCoreServer.LOGGER.toKick(
                          false, user.connection, AuthCoreServer.messages.promptUserNetworkBanned);
                  } catch (RuntimeException ignored) {
                    // best-effort - the event must never break the bus thread
                  }
                },
                0L);
      }
    } catch (Exception ignored) {
      // malformed event - ignore
    }
  }

  // ------------------------------------------------------------------
  // Discord account linking (link codes)
  // ------------------------------------------------------------------

  private static final String DISCORD_LINK_PREFIX = "authcore:discordlink:";
  private static final String DISCORD_PREFIX = "authcore:discord:";

  /** Stores a pending Discord link code for the given username (10 minute TTL). */
  public static void storeDiscordLinkCode(String code, String username) {
    if (code != null)
      call("storeDiscordLinkCode", null, jedis -> jedis.setex(DISCORD_LINK_PREFIX + code, 600, username));
  }

  /** Resolves a pending Discord link code to a username (consumed on use). */
  public static String consumeDiscordLinkCode(String code) {
    if (code == null) return null;
    return call("consumeDiscordLinkCode", null, jedis -> {
      String username = jedis.get(DISCORD_LINK_PREFIX + code);
      // Only the caller whose delete removed the key may use the code.
      return username != null && jedis.del(DISCORD_LINK_PREFIX + code) > 0 ? username : null;
    });
  }

  /** Publishes the Discord ↔ Minecraft mapping for bots to read. */
  public static void publishDiscordLink(String discordId, String username) {
    if (discordId != null)
      call("publishDiscordLink", null, jedis -> jedis.setex(DISCORD_PREFIX + discordId, 30L * 24 * 3600, username));
  }
}
