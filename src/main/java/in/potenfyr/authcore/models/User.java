package in.potenfyr.authcore.models;

import in.potenfyr.authcore.network.RedisManager;

import com.google.gson.JsonObject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.security.VerifiedLogin;
import in.potenfyr.authcore.util.Database;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.network.McApiManager;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.util.TaskScheduler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/**
 * The in-memory model of one player account.
 *
 * <p>Every online player has one User instance that tracks their state (premium or standard,
 * in lobby or not, session timestamps, lock state, risk data) and mirrors the account to the
 * database. Users are loaded lazily from the database on first touch and cached, so a server
 * with 100k+ accounts only keeps the online and recently used ones in memory.
 */
public class User {

  /** Collection of users (thread-safe; accessed from netty and server threads). */
  public static Map<UUID, User> users = new ConcurrentHashMap<>();

  /** Lowercase-username index (O(1) lookups instead of scanning {@link #users}). */
  private static final Map<String, User> byLowerName = new ConcurrentHashMap<>();

  /** Precomputed lowercase username (set at construction; avoids per-lookup toLowerCase). */
  public transient String lowerName = null;

  /** UUID value of the minecraft player. */
  public UUID uuid;

  /** Username of the minecraft player. */
  public String username;

  /** Password of the user authenticated in authCore. */
  public volatile String password;

  /** 2FA Secret for each user generated while registering. */
  public String authSecret;

  /** IPv4 Address of the minecraft player joined in the server. */
  public String ipAddress;
  private String registrationAddress;

  /** Server Game Packet Listener of the minecraft player joined in the server. */
  public volatile ServerGamePacketListenerImpl connection;

  /** Password encryption used to encrypt password in the db. */
  public String passwordEncryption;

  /** Backup recovery codes (comma separated) for account recovery. */
  public String recoveryCodes;

  /** Email address used for login alerts and password recovery. */
  public String email;

  /** Display nickname chosen by the player (/account nickname). */
  public String nickname;

  /** Network-based device fingerprint (hash of IP + country) for anti account-sharing. */
  public String deviceFingerprint;

  /** Timestamp until which the account is "trusted" (skips captcha). */
  public volatile long trustedUntilMs = 0;

  /** Linked Discord account id (Discord account linking). */
  public String discordId;

  /** Timestamp until which the account is locked after too many failed logins. */
  public volatile long lockUntilMs = 0;

  /** Last country the account was used from (login intelligence). */
  public String lastLoginCountry;

  /** Last IP the account was used from (login intelligence). */
  public String lastLoginIp;

  /** Transient login risk score (0-100) computed at join. */
  public int riskScore = 0;

  /** Transient flag: player completed the captcha challenge for this session. */
  public boolean captchaVerified = false;

  /** Timestamp of user creation for authCore. */
  public long userCreatedMs;

  /** Timestamp of last authentication of user. */
  public volatile long lastAuthenticatedMs = 0;

  /** Timestamp of last damage received to user. */
  public volatile long lastCombatDetectMs = 0;

  /** Combat Detection of the user. */
  public volatile boolean isInCombatPenalty = false;

  /** Timestamp of last registered by the user. */
  public long registeredAtMs;

  /** Timestamp of last kicked by the server. */
  public volatile long lastKickedMs = 0;

  /** Count of kicked user by the server. */
  public volatile int kickAttempts = 0;

  /**
   * Brute-force punishment: no join is accepted before this time (progressive cooldown armed by
   * the /login brute-force kick). Separate from {@link #lastKickedMs} so the progressive value is
   * what the join gate actually enforces - before, the computed cooldown was only printed in the
   * kick message and the join gate never saw it.
   */
  public transient volatile long kickCooldownUntilMs = 0;

  /**
   * Failed password / second-factor attempts since the last SUCCESSFUL login, across sessions and
   * reconnects. Drives the persistent account lock; reset on success and when a lock is applied
   * (the lock IS the punishment - the owner must get a fresh budget once it expires).
   */
  public transient volatile int failedLoginStreak = 0;

  /** Lobby restriction violations this limbo session (resets on login/register/lock). */
  public volatile int violationCount = 0;

  /** Timestamp of the last movement-warning message (throttles the chat spam). */
  public volatile long lastMovementWarningMs = 0;

  /** Increments and returns the lobby violation counter. */
  public int incrementViolations() {
    return ++violationCount;
  }

  /** Json data from GeoIP search via api. */
  public volatile JsonObject geoIpData;

  /** Lobby Instance for the user model; Queue mode. */
  public Lobby lobby = new Lobby(this);

  /**
   * Supplier edition for minecraft server. Null-safe: the world supplier can resolve to null
   * while the player is mid-join (loader-dependent), so fall back to the reflective player
   * server lookup before giving up.
   */
  public Supplier<MinecraftServer> server =
      () -> {
        ServerLevel level = this.world != null ? this.world.get() : null;
        if (level != null) {
          MinecraftServer ms = level.getServer();
          if (ms != null) return ms;
        }
        ServerPlayer p = this.player != null ? this.player.get() : null;
        return p != null ? in.potenfyr.authcore.compat.Compat.getServer(p) : null;
      };

  /** Supplier edition for if user is active in the server! */
  public volatile boolean isActive = false;

  /** Supplier edition for the player data in the server! */
  public Supplier<ServerPlayer> player =
      () -> {
        var current = connection;
        return current == null ? null : current.player;
      };

  public Supplier<ServerLevel> world =
      () -> {
        ServerPlayer current = player.get();
        return current == null ? null : in.potenfyr.authcore.compat.Compat.playerLevel(current);
      };

  /** Supplier edition for if the user is registered successfully in authCore! */
  public Supplier<Boolean> isRegistered = () -> !StringUtils.isBlank(this.password);

  /** Supplier edition for if the user is online-mode! */
  public boolean isPremium;

  /**
   * The online-mode flag was switched off IN MEMORY for the current session only, because that
   * join was not verified as premium (see ServerEvents). The stored account is still online-mode:
   * the flag is written as online-mode while this is set, and it is restored when the session ends
   * - unless a password login proved ownership, which makes the downgrade permanent. Without the
   * restore, one unverified join under a premium player's name cost the real owner their
   * auto-login until the account left the cache.
   */
  public volatile boolean premiumDowngradePending;

  /** Supplier edition for if the user is in lobby/queue! */
  public Supplier<Boolean> isInLobby = () -> Lobby.users.get(this.username) != null;

  /** Supplier edition for if the user is a bedrock/java! */
  public Supplier<Boolean> isBedrock = () -> McApiManager.isBedrockPlayer(uuid);

  // Reconnecting must not extend the original password deadline.
  private transient long passwordProofMs;
  private transient long passwordWindowMs;
  private transient UUID passwordProofId;
  public transient UUID verifiedAccountId;
  private transient boolean fingerprintEligible;
  private transient long fingerprintDeadline;
  private transient String passwordProofIp;

  public Supplier<Boolean> isActiveSession = () -> {
    long age = System.currentTimeMillis() - passwordProofMs;
    return passwordProofMs > 0 && age >= 0 && age < passwordWindowMs
        && passwordProofId != null && passwordProofId.equals(this.verifiedAccountId)
        && age < AuthCoreServer.config.session.reconnectWindowMs(this.verifiedThisJoin);
  };

  public enum SessionState { SIGNED_OUT, LIMBO, AUTHENTICATED }
  private transient volatile SessionState state = SessionState.SIGNED_OUT;
  public transient volatile boolean verifiedThisJoin;

  public transient volatile boolean passwordRecovery;

  public boolean canRecoverOffline(String name, UUID joined, boolean onlineServer) {
    var policy = AuthCoreServer.config.session;
    return policy.premiumPasswordRecovery && policy.mojangAuth.equals(java.util.List.of("none"))
        && policy.validLoginPolicy() && !policy.proxySupport.enabled && policy.acceptsOffline(onlineServer)
        && isPremium && !premiumDowngradePending && isRegistered.get() && username.equals(name)
        && (uuid.equals(joined) || in.potenfyr.authcore.security.PremiumIdentity.isRealUuid(uuid))
        && in.potenfyr.authcore.compat.Compat.isOfflineUuid(name, joined)
        && (authSecret == null || authSecret.isBlank() || policy.authentication.allowTOTPSupport);
  }

  public Supplier<Boolean> isAuthenticated =
      () -> isActive && connection != null && state == SessionState.AUTHENTICATED && !isInLobby.get();

  void transition(SessionState next) {
    if (state == next) return;
    AuthCoreServer.LOGGER.login("{} | account state | {} -> {}", username, state, next);
    state = next;
    ServerPlayer current = player.get();
    if (current == null) return;
    McApiManager.PermissionUtil.refreshContexts(current);
    in.potenfyr.authcore.api.AuthCoreApi.notifySession(current, next);
  }

  private transient ServerPlayer invitedPlayer;
  private transient long invitationExpires;

  public boolean invite(ServerPlayer target) {
    if (!isActive || player.get() != target || !isInLobby.get() || isRegistered.get()
        || (isPremium && !verifiedThisJoin)) return false;
    invitedPlayer = target;
    invitationExpires = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(5);
    return true;
  }

  public boolean enrollmentAllowed(ServerPlayer target) {
    return !passwordRecovery && inLimbo(target) && !isRegistered.get()
        && (!AuthCoreServer.config.session.authentication.invitationOnly
            || (target == invitedPlayer && System.nanoTime() - invitationExpires < 0));
  }

  public boolean inLimbo(ServerPlayer target) {
    return target != null && isActive && state == SessionState.LIMBO
        && player.get() == target && isInLobby.get() && users.get(uuid) == this;
  }

  public boolean canChangeMode(ServerPlayer target, boolean online) {
    return !passwordRecovery && isAuthenticated.get() && player.get() == target
        && (online ? verifiedThisJoin : isRegistered.get());
  }

  public void endSession() {
    invitedPlayer = null;
    verifiedThisJoin = false;
    verifiedAccountId = null;
    fingerprintEligible = false;
    fingerprintDeadline = 0;
    TaskScheduler.getInstance().stopTask(sessionTimeoutId);
    mfaVerified = false;
    passwordProvenOn = null;
    transition(SessionState.SIGNED_OUT);
  }

  /**
   * Supplier edition for if the user joined via proxy! Checks GeoIP organization against known
   * proxy/VPN keywords.
   */
  public Supplier<Boolean> isProxy =
      () -> {
        JsonObject geo = geoIpData;
        if (geo == null || !geo.has("org") || !geo.get("org").isJsonPrimitive()) return false;

        String[] keywords = {
          "vpn",
          "proxy",
          "hosting",
          "datacenter",
          " tor ", // the whole word: "Motor City Telecom" is an ordinary provider
          "cloud",
          "m247",
          "digitalocean",
          "hetzner",
          "ovh",
          "amazon",
          "google cloud",
          "linode"
        };

        String value = " " + geo.get("org").getAsString().toLowerCase(Locale.ROOT) + " ";

        for (String keyword : keywords) if (value.contains(keyword)) return true;

        return false;
      };

  /** Supplier edition for the user joined from country! */
  public Supplier<String> country =
      () -> {
        JsonObject geo = geoIpData;
        return geo != null && geo.has("CountryName") && geo.get("CountryName").isJsonPrimitive()
            ? geo.get("CountryName").getAsString() : null;
      };

  /** Login attempts count on authentication! */
  public volatile int loginAttempts = 0;

  /** True while an asynchronous password verification for this account is running. */
  public final transient java.util.concurrent.atomic.AtomicBoolean passwordCheckInFlight =
      new java.util.concurrent.atomic.AtomicBoolean(false);

  /** Session Timeout timer task instance! */
  private int sessionTimeoutId;

  /**
   * User Instance creation with starter values.
   *
   * @param uuid the player's UUID
   * @param username the player's username
   * @param userCreatedMs timestamp of user creation
   * @param premium whether the user is premium
   */
  public User(UUID uuid, String username, long userCreatedMs, boolean premium) {
    this(uuid, username, userCreatedMs, premium, true);
  }

  private User(UUID uuid, String username, long userCreatedMs, boolean premium, boolean cache) {
    this.uuid = uuid;
    this.username = username;
    this.lowerName = username != null ? username.toLowerCase(Locale.ROOT) : null;
    this.userCreatedMs = userCreatedMs;
    this.isPremium = premium;

    if (!cache) return;
    User.users.put(this.uuid, this);
    if (this.lowerName != null) byLowerName.put(this.lowerName, this);
  }

  /**
   * Load user configuration and initialization of user model. Users are loaded LAZILY from the
   * database on demand (join/login/whois) and cached in a bounded in-memory cache - a server
   * with 100k+ registered accounts only keeps the online + recently touched users in memory.
   */
  public static void load() {
    if (!Database.connect()) return;
    Database.load();
    // No bulk fetch - users are loaded on demand to keep memory flat for large databases.
    AuthCoreServer.LOGGER.info(
        true, "User cache initialized (lazy loading - users are fetched from the DB on demand).");
  }

  /** Maximum in-memory users before the cache prunes idle entries (configurable). */
  private static int CACHE_MAX_USERS = 20_000;

  /** Last access timestamp per cached user (for LRU-style eviction). */
  private static final Map<UUID, Long> lastAccess = new ConcurrentHashMap<>();

  /** Serializes cache-miss DB fetches so only one canonical User instance exists per account. */
  private static final Object CACHE_LOCK = new Object();

  /** Applies the configured cache size (called after config load). */
  public static void applyCacheLimit() {
    if (AuthCoreServer.config != null && AuthCoreServer.config.cacheMaxUsers > 0)
      CACHE_MAX_USERS = AuthCoreServer.config.cacheMaxUsers;
  }

  /** Throttled last-access touch: the map put (allocation) happens at most once/minute. */
  private static void touch(UUID uuid) {
    long now = System.currentTimeMillis();
    Long last = lastAccess.get(uuid);
    if (last == null || now - last > 60_000L) {
      lastAccess.put(uuid, now);
      if (users.size() > CACHE_MAX_USERS) pruneCache();
    }
  }

  /** Last full prune (ms) - the O(n) prune runs at most once per {@link #PRUNE_MIN_INTERVAL_MS}. */
  private static final java.util.concurrent.atomic.AtomicLong lastPruneMs =
      new java.util.concurrent.atomic.AtomicLong();

  private static final long PRUNE_MIN_INTERVAL_MS = 30_000L;

  /** Evicts offline users that have not been touched for 30 minutes (bounds memory). */
  private static void pruneCache() {
    // Rate-limited and single-flight: while the cache sits above the limit with nothing evictable
    // (many online/recent users), EVERY touch used to trigger a full scan of the whole cache plus
    // an identity-set rebuild of the name index - O(n) per lookup on a busy server.
    long nowMs = System.currentTimeMillis();
    long lastRun = lastPruneMs.get();
    if (nowMs - lastRun < PRUNE_MIN_INTERVAL_MS || !lastPruneMs.compareAndSet(lastRun, nowMs))
      return;
    long cutoff = nowMs - 30 * 60 * 1000L;
    users.entrySet().removeIf(
        e -> {
          User u = e.getValue();
          if (u == null) return true;
          if (u.isActive || u.isInLobby.get()) return false; // never evict online users
          Long last = lastAccess.get(e.getKey());
          return last == null || last < cutoff;
        });
    lastAccess.entrySet().removeIf(e -> !users.containsKey(e.getKey()));
    // The lowercase-name index must be pruned with the cache too: stale entries would pin every
    // evicted User in memory (unbounded growth on large databases) and keep a removed account
    // reachable by name.
    java.util.Set<User> live =
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    live.addAll(users.values());
    byLowerName.entrySet().removeIf(e -> e.getValue() == null || !live.contains(e.getValue()));
  }

  /**
   * O(1) hot-path lookup by UUID only - no strings, no scans, no DB. The per-packet mixin
   * guards (movement, clicks, chat, ticks) use this; the throttled touch keeps the
   * last-access map from allocating on every packet.
   */
  public static @Nullable User getUser(UUID uuid) {
    if (uuid == null) return null;
    return User.users.get(uuid);
  }

  /** O(1) hot-path lookup from the player object (no name string allocation). */
  public static @Nullable User getUser(net.minecraft.server.level.ServerPlayer player) {
    if (player == null) return null;
    User user = getUser(player.getUUID());
    if (user != null) return user;
    // Defensive fallback for a UUID-drift join that was not aliased (see connect()): resolve by
    // the player's own name from the IN-MEMORY index only - never a database call on a packet
    // thread. An online player's account is always cached, so the limbo guards still fire.
    return findCachedByLowerName(player.getName().getString());
  }

  /** In-memory, case-insensitive username lookup (never touches the database). */
  private static @Nullable User findCachedByLowerName(String username) {
    if (username == null) return null;
    String lower = username.toLowerCase(Locale.ROOT);
    User indexed = byLowerName.get(lower);
    if (indexed != null && users.get(indexed.uuid) == indexed && lower.equals(indexed.lowerName)) return indexed;
    for (User candidate : users.values())
      if (candidate != null && lower.equals(candidate.lowerName)) return candidate;
    return null;
  }

  /** O(1) hot-path lookup from a base player entity (mixin guards on Player). */
  public static @Nullable User getUser(net.minecraft.world.entity.player.Player player) {
    if (player == null) return null;
    User user = getUser(player.getUUID());
    if (user != null) return user;
    // See the ServerPlayer overload: UUID-drift fallback, in-memory only.
    return findCachedByLowerName(player.getName().getString());
  }

  /**
   * Retrieves a {@link User} by username or UUID, depending on the authentication config.
   *
   * <p>With {@code lookUpByUsername} enabled, the search is case-insensitive (offline-mode
   * names are). Otherwise the user is looked up by {@code uuid} in the {@code User.users}
   * map, falling back to a case-insensitive username search on a miss.
   *
   * <p>Cache misses load lazily from the database, so the in-memory cache stays small even
   * for databases with 100k+ registered users.
   *
   * @param username the username string to match against {@link User#username}
   * @param uuid the unique identifier used as a key in {@code User.users}
   * @return the matching {@link User} if found; otherwise {@code null}
   */
  public static @Nullable User getUser(String username, UUID uuid) {
    if (migrationBlockedGuard()) return null;
    if (AuthCoreServer.config.session.authentication.lookUpByUsername)
      return getUserByUsername(username);
    if (uuid != null) {
      User tempUser = User.users.get(uuid);
      if (tempUser != null) {
        touch(uuid);
        return tempUser;
      }
    }
    return getUserByUsername(username);
  }

  /**
   * Searches through all registered users and returns the one whose username matches the provided
   * {@code username} (case-insensitive). Cache misses are resolved lazily from the database.
   *
   * @param username the username string to match against {@link User#username}
   * @return the matching {@link User} if found; otherwise {@code null}
   */
  public static @Nullable User getUserByUsername(String username) {
    if (username == null) return null;

    String lower = username.toLowerCase(Locale.ROOT);

    // O(1) index hit (the index is maintained on insert/rename/delete and lazily validated).
    User indexed = byLowerName.get(lower);
    if (indexed != null) {
      if (users.get(indexed.uuid) == indexed && lower.equals(indexed.lowerName)) {
        touch(indexed.uuid);
        return indexed;
      }
      byLowerName.remove(lower, indexed);
    }

    // Index miss -> scan (rare) then lazily load from the database.
    for (User user : User.users.values())
      if (user != null && lower.equals(user.lowerName)) {
        byLowerName.put(lower, user);
        touch(user.uuid);
        return user;
      }

    // Cache miss -> fetch from the database (lazy loading keeps memory flat for 100k+ users).
    // The lock guarantees a single canonical User instance per account under concurrent access.
    synchronized (CACHE_LOCK) {
      // double-check under the lock (another thread may have loaded it meanwhile)
      for (User user : User.users.values())
        if (user != null && lower.equals(user.lowerName)) {
          byLowerName.put(lower, user);
          touch(user.uuid);
          return user;
        }
      User loaded = db.fetchByUsername(lower);
      if (loaded != null) byLowerName.put(lower, loaded);
      return loaded;
    }
  }

  /**
   * Whether a login under this name from this address would evict an authenticated player. Vanilla
   * disconnects a player with the same UUID during login, before the join checks can protect them,
   * and an offline UUID proves nothing. The same address may reconnect after a client crash.
   */
  public static boolean sessionHeldElsewhere(String name, String ip) {
    if (AuthCoreServer.config == null || ip == null
        || !AuthCoreServer.config.session.authentication.blockDuplicateSession) return false;
    User user = findCachedByLowerName(name);
    ServerPlayer live = user == null ? null : user.player.get();
    return live != null && user.isActive && user.isAuthenticated.get()
        && in.potenfyr.authcore.compat.Compat.isOfflineUuid(name, live.getUUID())
        && !in.potenfyr.authcore.network.ProxySupport.sameAddress(ip, live.getIpAddress());
  }

  /** A failed or ambiguous lookup must never become a new registration or a save migration. */
  public static @Nullable User forJoin(String name, UUID id) throws SQLException {
    if (migrationBlockedGuard() || !Database.connect()) throw new SQLException("Storage unavailable");
    synchronized (CACHE_LOCK) {
      User byId = users.get(id);
      User cached = findCachedByLowerName(name);
      if (byId != null && byId != cached) throw new SQLException("Identity conflict");
      if (cached != null && cached.isActive && cached.uuid.equals(id)) return cached;
      // The row must already hold this server's own queued changes before it is compared or read.
      if (cached != null) flushWrites(5_000L);
      // While the database refuses writes, the cached account is newer than its row.
      boolean unsaved = cached != null && PENDING_ROWS.containsKey(cached.uuid);
      try (var query = Database.connection.prepareStatement(
          "SELECT username, uuid FROM USERS WHERE LOWER(username) = LOWER(?) OR uuid = ? LIMIT 2")) {
        query.setString(1, name);
        query.setString(2, id.toString());
        try (var rows = query.executeQuery()) {
          if (!rows.next()) {
            if (cached == null || cached.isActive || unsaved || !cached.isRegistered.get()) return cached;
            // Deleted by another server that shares this database.
            cached.forget();
            return null;
          }
          if (!name.equalsIgnoreCase(rows.getString("username"))
              || (cached != null && !cached.uuid.toString().equalsIgnoreCase(rows.getString("uuid")))
              || rows.next()) throw new SQLException("Identity conflict");
        }
      }
      if (cached != null) {
        // Another server that shares this database may have changed the password or 2FA.
        if (!cached.isActive && !unsaved) db.reload(cached);
        return cached;
      }
      User result = db.fetchByUsername(name.toLowerCase(Locale.ROOT));
      if (result == null) throw new SQLException("Account unreadable");
      return result;
    }
  }

  /** Called on the server thread immediately before committing a new password. */
  public boolean allowRegistrationAddress(String ip) {
    var farm = AuthCoreServer.config.session.authIntelligence.registrationFarm;
    if (farm.maxPersistentAccountsPerIp <= 0
        || in.potenfyr.authcore.security.AuthIntelligence.exemptAddress(ip, verifiedThisJoin)) return true;
    byte[] address = in.potenfyr.authcore.network.ProxySupport.addressBytes(ip);
    if (address == null) return false;
    String key = java.util.HexFormat.of().formatHex(address);
    try {
      // Include the last successful registration even if its write is still in flight.
      DB_WRITER.submit(() -> {}).get(5, java.util.concurrent.TimeUnit.SECONDS);
      if (!Database.connect()) return false;
      try (var query = Database.connection.prepareStatement(
          "SELECT COUNT(*) FROM USERS WHERE registrationAddress = ? AND uuid <> ?")) {
        query.setString(1, key);
        query.setString(2, uuid.toString());
        try (var rows = query.executeQuery()) {
          if (!rows.next()) return false;
          if (rows.getLong(1) >= farm.maxPersistentAccountsPerIp
              && in.potenfyr.authcore.security.AuthIntelligence.blockExcess("REGISTRATION_LIMIT")) return false;
        }
      }
      registrationAddress = key;
      return true;
    } catch (Exception failure) {
      if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
      return false;
    }
  }

  /** Move the existing row before any write under the new UUID. Never overwrite a destination. */
  private boolean bindJoinedId(UUID joined) {
    if (passwordRecovery) return false;
    if (uuid.equals(joined)) return true;
    try {
      DB_WRITER.submit(() -> {}).get(5, java.util.concurrent.TimeUnit.SECONDS);
      if (!Database.connect()) throw new SQLException();
      synchronized (Database.monitor()) {
        in.potenfyr.authcore.util.IdentityRepair.move(Database.connection, username, uuid, joined);
      }
    } catch (Exception failure) {
      if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserPremiumDifferentUUID);
      return false;
    }
    in.potenfyr.authcore.network.RedisManager.removeSession(uuid);
    VerifiedLogin.replace(uuid, null);
    in.potenfyr.authcore.network.RedisManager.removeSso(uuid);
    PENDING_ROWS.remove(uuid);
    lastAccess.remove(uuid);
    users.remove(uuid, this);
    uuid = joined;
    users.put(joined, this);
    return true;
  }

  /**
   * Drops the join-time uuid alias created by {@link #connect} for a drifted joining uuid. Called
   * on leave: the account must stay reachable only through its canonical (stored) uuid, otherwise
   * a deleted/evicted account could remain resolvable under a stale joining uuid.
   */
  public void releaseJoinUuid(UUID joinedUuid) {
    if (joinedUuid == null || joinedUuid.equals(this.uuid)) return;
    User.users.remove(joinedUuid, this);
  }

  /**
   * Register user's connection details within minecraft server.
   *
   * @param connection the server play network handler
   */
  public void connect(ServerGamePacketListenerImpl connection) {
    if (connection == null || connection.player == null) return;

    endSession();
    this.connection = connection;
    this.geoIpData = null;

    this.isActive = true;
    McApiManager.PermissionUtil.refreshContexts(connection.player);

    // UUID drift: on offline-mode servers a case-changed name (or an online<->offline switch)
    // gives the SAME account a DIFFERENT joining UUID. The account is indexed by its stored
    // uuid, but every per-packet limbo guard resolves the user by the JOINING player's uuid
    // (User.getUser(player)) - without an alias they would all see "user == null" and skip,
    // letting an unauthenticated player roam free. Alias the joining uuid for this session; it
    // is dropped on leave, or replaced by bindJoinedId() when the login succeeds.
    UUID joinedUuid = connection.player.getUUID();
    if (joinedUuid != null && !joinedUuid.equals(this.uuid)) {
      User previous = User.users.putIfAbsent(joinedUuid, this);
      if (previous == null)
        AuthCoreServer.LOGGER.debug(
            false,
            "{} | joining uuid {} differs from the stored account uuid {} - aliased for this session",
            this.username,
            joinedUuid,
            this.uuid);
    }

    // GeoIP lookup runs asynchronously off the main thread (and is skipped entirely for
    // private/localhost addresses - no external calls for LAN servers). The country shown
    // in the join log above may still be null here - it resolves when this lookup finishes.
    // Always use the CURRENT connection IP (not the stored ipAddress) so roaming players
    // and ISP IP-rotation get accurate GeoIP data.
    String currentIp =
        connection.player != null ? connection.player.getIpAddress() : this.ipAddress;
    if (!StringUtils.isBlank(currentIp) && !McApiManager.isPrivateAddress(currentIp)) {
      String ipForLookup = currentIp;
      AuthCoreServer.IO_EXECUTOR.execute(
          () -> {
            JsonObject json = McApiManager.geoIp(ipForLookup);
            if (json != null
                && json.has("status")
                && "success".equalsIgnoreCase(json.get("status").getAsString())) {
              TaskScheduler.getInstance().setTimeout(() -> {
                if (!isActive || this.connection != connection) return;
                geoIpData = json;
                checkLateCountry();
              }, 0L);
              AuthCoreServer.LOGGER.debug(
                  false,
                  "{} | GeoIP resolved for {}: country={}, org={}",
                  this.username,
                  ipForLookup,
                  json.get("CountryName"),
                  json.get("org"));
            }
          });
    }
  }

  /** The join checks run before an uncached GeoIP answer arrives, so the country block runs again. */
  private void checkLateCountry() {
    String found = country.get();
    if (found == null || !isRegistered.get()) return;
    var intelligence = AuthCoreServer.config.session.intelligence;
    if (intelligence.enabled && intelligence.blockOnNewCountry
        && StringUtils.isNotBlank(lastLoginCountry) && !lastLoginCountry.equalsIgnoreCase(found)) {
      in.potenfyr.authcore.security.SecurityLog.log("BLOCKED_NEW_COUNTRY", username + " blocked from " + found);
      if (AuthCoreServer.config.session.shadowBan.enabled)
        connection.disconnect(in.potenfyr.authcore.compat.Compat.text(
            AuthCoreServer.config.session.shadowBan.disconnectReason));
      else kick(AuthCoreServer.messages.promptUserNewCountryLoginNotAllowed);
    } else if (isAuthenticated.get()) {
      lastLoginCountry = found;
      deviceFingerprint = Security.DeviceFingerprint.compute(player.get().getIpAddress(), found);
    }
  }

  /**
   * Register new user for authentication with password!
   *
   * @param player the server player entity
   * @param password the password to load
   */
  public void register(ServerPlayer player, String password) {
    String algorithm =
        in.potenfyr.authcore.security.Encrypter.newCredentialAlgorithm(
            AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
    registerHashed(player, algorithm, Encrypter.hash(algorithm, password));
  }

  /**
   * Registers the account with an ALREADY computed hash. {@code /register} computes the
   * memory-hard hash on the IO pool (it stalled the server thread for every registration) and
   * applies the result here, on the server thread.
   *
   * @param player the server player entity (nullable for API registrations)
   * @param algorithm the algorithm the hash was produced with
   * @param hash the password hash ({@code null} = hashing failed)
   */
  public void registerHashed(ServerPlayer player, String algorithm, String hash) {
    if (isRegistered.get() || users.get(uuid) != this) return;
    if (StringUtils.isBlank(hash) || StringUtils.isBlank(algorithm)) {
      AuthCoreServer.LOGGER.error(
          false,
          "Failed to hash the password for '{}' with algorithm '{}'!",
          this.username,
          algorithm);
      // Security fallback: never leave the player authenticated-but-unregistered in free roam.
      // Lock them into the lobby so they can retry /register - the premium auto-login paths
      // call register() and return without locking otherwise.
      if (this.isActive && !this.isInLobby.get()) this.lobby.lock();
      return;
    }

    if (player != null && (this.player.get() != player || !bindJoinedId(player.getUUID()))) return;
    String previousIp = ipAddress;
    String previousCodes = recoveryCodes;
    long previousRegistration = registeredAtMs;
    if (player != null) ipAddress = player.getIpAddress();
    registeredAtMs = System.currentTimeMillis();
    recoveryCodes = Security.RecoveryCodes.generate(8);
    if (!db.commitCredential(null, new Row(this, algorithm, hash))) {
      ipAddress = previousIp;
      recoveryCodes = previousCodes;
      registeredAtMs = previousRegistration;
      if (player == null && !isActive) {
        users.remove(uuid, this);
        byLowerName.remove(lowerName, this);
      }
      return;
    }
    passwordEncryption = algorithm;
    password = hash;
    invitedPlayer = null;
    // Registration can log in synchronously. Bind proof only after the credential commit.
    if (player != null && player.connection == connection) passwordProvenOn = connection;

    // Auto-whitelist support: add the registered account to the vanilla whitelist
    if (AuthCoreServer.config.session.autoWhitelist.enabled
        && this.server.get() != null) {
      boolean added =
          in.potenfyr.authcore.compat.Compat.addToWhitelist(
              this.server.get(), new com.mojang.authlib.GameProfile(this.uuid, this.username));
      AuthCoreServer.LOGGER.info(
          true,
          "Auto-whitelist: {} was {} to the whitelist.",
          this.username,
          added ? "added" : "NOT added (API unavailable)");
    }

    if (AuthCoreServer.config.session.authentication.allowLoginAfterRegistration
        || (this.isPremium && AuthCoreServer.config.session.premiumAutoLogin()))
      this.loginAfterPassword(player);
    else if (this.isInLobby.get()) {
      this.lobby.unlock();
      AuthCoreServer.LOGGER.toKick(
          false, this.connection, AuthCoreServer.messages.promptUserReJoinAfterRegister);
    }
  }

  public void loginAfterPassword(ServerPlayer player) {
    finishLogin(player, true);
  }

  private String verifiedBinding(ServerPlayer target) {
    return VerifiedLogin.proof(uuid, username, verifiedAccountId, target.getIpAddress(), password);
  }

  private VerifiedLogin.ClientDetails clientDetails() {
    Object socket = in.potenfyr.authcore.compat.Compat.networkConnection(connection);
    return socket instanceof VerifiedLogin.ClientDetails details ? details : null;
  }

  private String offlineBinding(ServerPlayer target) {
    var policy = AuthCoreServer.config.session;
    if (!fingerprintEligible || verifiedAccountId != null || verifiedThisJoin || isPremium
        || premiumDowngradePending || !policy.passwordLess(false) || policy.proxySupport.enabled
        || server.get() == null || in.potenfyr.authcore.compat.Compat.isOperator(server.get(), target)
        || !in.potenfyr.authcore.compat.Compat.isOfflineUuid(username, uuid)) return null;
    var details = clientDetails();
    if (details == null || details.authCore$brand() == null || details.authCore$settings() == null) {
      AuthCoreServer.LOGGER.login("{} | fingerprint data unavailable | capture={}, brand={}, settings={}",
          username, details != null, details != null && details.authCore$brand() != null,
          details != null && details.authCore$settings() != null);
      return null;
    }
    return VerifiedLogin.offlineProof(uuid, username, target.getIpAddress(),
        password, details.authCore$brand(), details.authCore$settings());
  }

  public boolean tryResume(ServerPlayer target, boolean bedrock) {
    var policy = AuthCoreServer.config.session;
    fingerprintEligible = !bedrock && verifiedAccountId == null && !verifiedThisJoin
        && !isPremium && !premiumDowngradePending && policy.passwordLess(false)
        && !policy.proxySupport.enabled && AuthCoreServer.isServerDetected()
        && server.get() != null && !in.potenfyr.authcore.compat.Compat.isOperator(server.get(), target)
        && in.potenfyr.authcore.compat.Compat.isOfflineUuid(username, uuid);
    if (fingerprintEligible && isRegistered.get()) {
      var details = clientDetails();
      if (details != null && (details.authCore$brand() == null || details.authCore$settings() == null)) {
        fingerprintDeadline = System.currentTimeMillis() + 5000L;
        AuthCoreServer.LOGGER.login("{} | waiting up to 5s for client brand and settings in lobby", username);
        return false;
      }
    }
    boolean accepted = resume(target);
    if (!accepted && verifiedAccountId == null && policy.passwordLess(false))
      AuthCoreServer.LOGGER.login("{} | offline fingerprint | {}", username,
          !isRegistered.get() ? "registration required" : !fingerprintEligible ? "ineligible, password required"
              : "no eligible match, password required");
    return accepted;
  }

  public void checkPendingFingerprint(long now) {
    if (fingerprintDeadline == 0) return;
    var target = player.get();
    if (!inLimbo(target) || passwordCheckInFlight.get() || now >= fingerprintDeadline) {
      fingerprintDeadline = 0;
      if (inLimbo(target)) AuthCoreServer.LOGGER.login("{} | fingerprint wait ended, continue password login", username);
      return;
    }
    var details = clientDetails();
    if (details == null || details.authCore$brand() == null || details.authCore$settings() == null) return;
    fingerprintDeadline = 0;
    if (!resume(target)) AuthCoreServer.LOGGER.login("{} | offline fingerprint unavailable, changed or ineligible. Password required", username);
  }

  private boolean resume(ServerPlayer target) {
    long now = System.currentTimeMillis();
    var policy = AuthCoreServer.config.session;
    if (!policy.validLoginPolicy()
        || (verifiedThisJoin ? !policy.allowsOnlinePlayers() : !policy.acceptsOffline(AuthCoreServer.isServerOnline()))
        || !isActive || target != player.get() || target.connection != connection
        || !isRegistered.get() || passwordCheckInFlight.get() || StringUtils.isNotBlank(authSecret)
        || (policy.authentication.emailOtpSupport && StringUtils.isNotBlank(email))
        || "password".equals(policy.playerPolicy(verifiedThisJoin))
        || !uuid.equals(target.getUUID()) || !username.equals(target.getName().getString())
        || premiumDowngradePending || (!verifiedThisJoin && isPremium)
        || lockUntilMs > now || kickCooldownUntilMs > now) return false;
    boolean offline = verifiedAccountId == null;
    if (offline) {
      var profile = in.potenfyr.authcore.security.ClientGuard.profile(target);
      if (!fingerprintEligible || failedLoginStreak > 0 || loginAttempts > 0 || riskScore >= 40
          || profile == null || profile.risk >= policy.clientGuard.riskAlertThreshold) return false;
    }
    String proof = offline ? offlineBinding(target) : verifiedBinding(target);
    if (proof == null) return false;
    boolean linked = policy.passwordLess(verifiedThisJoin) && VerifiedLogin.matches(uuid, proof);
    boolean recent = !offline && isActiveSession.get() && target.getIpAddress().equals(passwordProofIp);
    if (!linked && !recent && (offline || !policy.sso.enabled
        || !in.potenfyr.authcore.network.RedisManager.verifySso(uuid, proof))) return false;
    finishLogin(target, false);
    if (!isAuthenticated.get()) return false;
    AuthCoreServer.LOGGER.login("{} | reconnect accepted | {}", username,
        offline ? "offline fingerprint matched (unverified)" : linked ? "linked identity" : recent ? "recent verified login" : "verified network login");
    AuthCoreServer.LOGGER.toUser(true, connection, AuthCoreServer.messages.promptUserSessionResumed);
    return true;
  }

  public void login(ServerPlayer player) {
    finishLogin(player, false);
  }

  private void finishLogin(ServerPlayer player, boolean passwordLogin) {
    if (player == null || !isActive || player != this.player.get() || users.get(uuid) != this
        || player.connection != connection) return;
    if (passwordRecovery) {
      if (!passwordLogin || !passwordProvenOn(connection) || !inLimbo(player)
          || verifiedThisJoin || verifiedAccountId != null || users.get(player.getUUID()) != this
          || !canRecoverOffline(player.getName().getString(), player.getUUID(), AuthCoreServer.isServerOnline())) {
        connection.disconnect(in.potenfyr.authcore.compat.Compat.text(
            AuthCoreServer.messages.loginDenials.recoveryUnavailable));
        return;
      }
    } else if (!bindJoinedId(player.getUUID())) return;
    if (this.isInLobby.get()) this.lobby.unlock();
    if (this.isInLobby.get() || !isActive || player != this.player.get()) return;

    fingerprintDeadline = 0;
    final int failedBefore = Math.max(loginAttempts, failedLoginStreak);
    this.loginAttempts = 0;
    this.failedLoginStreak = 0;
    this.failed2faAttempts = 0;
    this.kickCooldownUntilMs = 0;
    this.lockUntilMs = 0;
    this.lastAuthenticatedMs = System.currentTimeMillis();
    if (passwordLogin && !passwordRecovery) {
      passwordProofMs = lastAuthenticatedMs;
      passwordProofId = verifiedAccountId;
      passwordProofIp = player.getIpAddress();
      passwordWindowMs = AuthCoreServer.config.session.reconnectWindowMs(verifiedThisJoin);
    }
    this.lastKickedMs = 0;
    this.kickAttempts = 0;
    this.violationCount = 0;

    // Mark the account as trusted (reduces the human-verification score on rejoins -
    // it does NOT bypass verification; every login is still scored independently).
    if (!passwordRecovery && AuthCoreServer.config.session.trusted.enabled
        && AuthCoreServer.config.session.trusted.bypassCaptchaHours > 0) {
      this.trustedUntilMs =
          System.currentTimeMillis()
              + AuthCoreServer.config.session.trusted.bypassCaptchaHours * 3600_000L;
      AuthCoreServer.LOGGER.debug(
          false,
          "{} | account marked trusted until {} (trusted signal)",
          this.username,
          this.trustedUntilMs);
    }

    // Server announcement for authenticated players
    if (AuthCoreServer.config.lobby.announcement.enabled
        && AuthCoreServer.config.lobby.announcement.text != null
        && !AuthCoreServer.config.lobby.announcement.text.isBlank()
        && this.connection != null) {
      String announcement =
          AuthCoreServer.config.lobby.announcement.text.replace("%player%", this.username);
      AuthCoreServer.LOGGER.toUser(
          true,
          this.connection,
          new in.potenfyr.authcore.models.Messages.ColTemplate() {
            {
              message.text = announcement;
              message.color = "YELLOW";
            }
          });
    }

    // Refresh the stored IP on EVERY successful login: the same-IP session check compares
    // against THIS value, so leaving it at the REGISTRATION address would permanently lock
    // out any player whose ISP rotates their IP after their first day.
    if (player.getIpAddress() != null && !player.getIpAddress().equals(this.ipAddress)) {
      this.ipAddress = player.getIpAddress();
      this.update("Last-login IP refreshed");
    }

    // Only a completed login makes an address, country or device a known one.
    if (!passwordRecovery) {
      this.lastLoginIp = player.getIpAddress();
      String loginCountry = this.country.get();
      if (loginCountry != null) this.lastLoginCountry = loginCountry;
      this.deviceFingerprint = Security.DeviceFingerprint.compute(player.getIpAddress(), loginCountry);
    }

    this.isInCombatPenalty = false;
    this.lastCombatDetectMs = 0;

    if (passwordLogin && !passwordRecovery) {
      var policy = AuthCoreServer.config.session;
      String proof = verifiedBinding(player);
      boolean remember = policy.passwordLess(verifiedThisJoin);
      String binding = verifiedAccountId == null && passwordProvenOn(player.connection)
          ? offlineBinding(player) : proof;
      boolean stored = VerifiedLogin.replace(uuid, remember ? binding : null);
      if (remember) AuthCoreServer.LOGGER.login("{} | account link | {}", username,
          stored && binding != null ? "saved" : "unavailable, password required on next login");
      if (policy.sso.enabled && proof != null && !"password".equals(policy.playerPolicy(verifiedThisJoin)))
        in.potenfyr.authcore.network.RedisManager.publishSso(uuid, proof, policy.sso.sessionTtlMin);
    }

    this.update("Logged in");

    // Network-wide session publication + cross-server event (no-op when Redis is disabled)
    in.potenfyr.authcore.network.RedisManager.publishEvent(
        "login", this.username, "logged in (server " + in.potenfyr.authcore.network.RedisManager.SERVER_ID + ")");
    if (!passwordRecovery) in.potenfyr.authcore.network.RedisManager.publishSession(this.uuid, this.username);

    TaskScheduler.getInstance().stopTask(this.sessionTimeoutId);
    long window = AuthCoreServer.config.session.reconnectWindowMs(verifiedThisJoin);
    if (window > 0 && AuthCoreServer.config.session.kickAfterSessionTimeout) {
      this.sessionTimeoutId =
          TaskScheduler.getInstance()
              .setTimeout(
                  () -> {
                    if (AuthCoreServer.config.session.kickAfterSessionTimeout
                        && this.isAuthenticated.get()
                        && this.isActive
                        && this.connection != null)
                      this.logout(AuthCoreServer.messages.promptUserSessionExpired);
                  },
                  passwordProofMs > 0 ? Math.max(1L, Math.min(window, passwordWindowMs) - (lastAuthenticatedMs - passwordProofMs)) : window);
    }

    // Tell other mods / the proxy that this player is now authenticated. Centralized here so
    transition(SessionState.AUTHENTICATED);
    // EVERY login path broadcasts (command login/register, premium auto-login, session resume,
    // deferred premium verification, SSO) - previously the non-command paths stayed silent.
    in.potenfyr.authcore.network.AuthInterop.broadcast(player, true);

    // Single human verification: observe the player's behavior after login; only
    // challenge when it is clearly bot-like (ghost pattern / high risk). Genuine players
    // are never bothered. Centralized here so every login path is covered.
    in.potenfyr.authcore.security.ActionCaptcha.onLogin(player, failedBefore);

    // Optional third-party integrations (DiscordSRV link import etc.) - best-effort no-ops
    // when the mods are not installed.
    if (!passwordRecovery) in.potenfyr.authcore.integration.ModIntegrations.onAuthSuccess(player, this);

    // Record the login in the login history (centralized so every path is accounted for).
    try {
      logLogin(this, player.getIpAddress(), this.country.get(), "success", this.riskScore);
    } catch (Exception ignored) {
      // login history is best-effort
    }

    // Paths that never enter the limbo (premium auto-login, session resume, SSO) got their tree
    // at placement time, before AuthCore knew the player: re-send it for the authenticated state.
    in.potenfyr.authcore.compat.Compat.refreshCommandTree(player);
  }

  /**
   * Logout the user session from the AuthCoreServer and Minecraft server!
   *
   * @param payload the kick message template
   */
  public void logout(in.potenfyr.authcore.models.Messages.KickTemplate payload) {
    revokeSession();
    if (this.isActive) AuthCoreServer.LOGGER.toKick(false, this.connection, payload);
  }

  private void clearResume() {
    VerifiedLogin.replace(uuid, null);
    this.lastAuthenticatedMs = 0;
    this.passwordProofMs = 0;
    this.passwordProofIp = null;
    this.passwordProofId = null;
    in.potenfyr.authcore.network.RedisManager.removeSession(this.uuid);
    in.potenfyr.authcore.network.RedisManager.removeSso(this.uuid);
  }

  private void revokeSession() {
    endSession();
    clearResume();
    this.loginAttempts = 0;

    in.potenfyr.authcore.network.RedisManager.publishEvent("logout", this.username, "logged out");

    // Notify other mods / the proxy that this player is no longer authenticated
    // (idempotent - the leave handler also broadcasts on disconnect).
    in.potenfyr.authcore.network.AuthInterop.broadcast(this.player.get(), false);

    AuthCoreServer.LOGGER.debug(true, "{}'s session has been terminated!", this.username);

  }

  /** True when the current session satisfied a second factor (MFA step-up). */
  public transient volatile boolean mfaVerified = false;

  /**
   * The connection on which the player PROVED the password (/login with the password, /register,
   * password recovery). A resumed session (verified reconnect, SSO) or a
   * premium auto-login never sets it. Credential-destroying actions (/account set-password,
   * /account unregister) require it: otherwise anyone who merely RESUMED a session - e.g. a
   * second person behind the same IP within the session window - could replace the password or
   * delete the account and register their own (account takeover without knowing the password).
   */
  public transient volatile Object passwordProvenOn = null;

  /** Whether the password was proven on this exact connection. */
  public boolean passwordProvenOn(Object connection) {
    Object proven = this.passwordProvenOn;
    return proven != null && proven == connection;
  }

  /**
   * Wrong-second-factor attempts since the last success (per session, transient). A small
   * cap destroys the session - without it the ~1M six-digit code space is brute-forceable
   * because in-memory intelligence counters do not survive restarts.
   */
  public transient volatile int failed2faAttempts = 0;

  /**
   * Kick user from the server! (alt for logout)
   *
   * @param payload the kick message template
   * @param args additional arguments for the message
   */
  public void kick(in.potenfyr.authcore.models.Messages.KickTemplate payload, Object... args) {
    endSession();
    this.lastKickedMs = System.currentTimeMillis();
    ++this.kickAttempts;

    AuthCoreServer.LOGGER.debug(true, "{} has been kicked/logout from the Server", this.username);

    if (this.isActive) AuthCoreServer.LOGGER.toKick(false, this.connection, payload, args);
  }

  /**
   * Update user data in the database!
   *
   * @param reason description of the update reason
   */
  public void update(String reason) {
    if (users.get(uuid) != this) return;
    if (AuthCoreServer.server != null && !DB_WRITER_DISABLED) {
      enqueueWrite(this);
    } else {
      // No running server (host tests, early boot, tooling): synchronous, read-your-write.
      db.insert(this);
    }
    AuthCoreServer.LOGGER.debug(
        true, "{} has been updated in the database for '{}'", this.username, reason);
  }

  // ------------------------------------------------------------------
  // Write-behind for user rows.
  //
  // Every update() used to run JDBC on the calling thread - the SERVER thread on join, leave,
  // login, IP refresh and every security event - and, because the shared connection is
  // serialised, it also waited for whatever the IO pool was doing on it. On MySQL/PostgreSQL that
  // is a network round-trip (plus a transaction) per call inside the tick.
  //
  // Rows are now CAPTURED on the calling thread (an immutable copy - no torn reads of a User that
  // keeps changing) and written by ONE ordered daemon writer, coalesced per account (a burst of
  // updates for one user becomes a single upsert of the latest state). Deletes and backups
  // flush first, and a JVM shutdown hook drains the queue.
  // ------------------------------------------------------------------

  /** Emergency switch (system property authcore.syncWrites=true) - restores synchronous writes. */
  private static final boolean DB_WRITER_DISABLED = Boolean.getBoolean("authcore.syncWrites");

  /** Latest captured row per account still waiting for the writer. */
  private static final Map<UUID, Row> PENDING_ROWS = new ConcurrentHashMap<>();

  private static final java.util.concurrent.ExecutorService DB_WRITER =
      java.util.concurrent.Executors.newSingleThreadExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "AuthCore-DB-Writer");
            thread.setDaemon(true);
            thread.setContextClassLoader(User.class.getClassLoader());
            return thread;
          });

  static {
    try {
      Runtime.getRuntime()
          .addShutdownHook(new Thread(() -> flushWrites(10_000L), "AuthCore-DB-Flush"));
    } catch (RuntimeException ignored) {
      // shutdown already in progress / restricted runtime - writes stay best-effort
    }
  }

  private static void enqueueWrite(User user) {
    Row row = Row.capture(user);
    if (row == null) return;
    if (PENDING_ROWS.put(row.uuid, row) != null) return; // a scheduled task picks up the latest
    try {
      DB_WRITER.execute(() -> db.drain(row.uuid));
    } catch (java.util.concurrent.RejectedExecutionException shuttingDown) {
      db.drain(row.uuid);
    }
  }

  /**
   * Blocks until every queued user write is in the database (bounded). Safe from any thread; a
   * call from the writer thread itself returns immediately.
   */
  public static void flushWrites(long timeoutMs) {
    if (Thread.currentThread().getName().equals("AuthCore-DB-Writer")) return;
    // A row may have left the map while its transaction is still running.
    try {
      DB_WRITER.submit(() -> {}).get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    } catch (Exception timedOutOrShutdown) {
      if (timedOutOrShutdown instanceof InterruptedException) Thread.currentThread().interrupt();
    }
    // Rows the writer could not store (timeout, shutdown or an earlier database error).
    for (UUID id : new java.util.ArrayList<>(PENDING_ROWS.keySet())) {
      db.drain(id);
    }
  }

  /** Immutable copy of every persisted column of a user (captured on the calling thread). */
  static final class Row {
    final UUID uuid;
    final String username;
    final String password;
    final String authSecret;
    final boolean premium;
    final String ipAddress;
    final String registrationAddress;
    final String passwordEncryption;
    final long userCreatedMs;
    final long registeredAtMs;
    final String recoveryCodes;
    final long lockUntilMs;
    final String email;
    final String nickname;
    final String deviceFingerprint;
    final long trustedUntilMs;
    final String discordId;

    private Row(User u, String algorithm, String hash) {
      this.uuid = u.uuid;
      this.username = u.username;
      this.password = hash;
      this.authSecret = u.authSecret;
      this.premium = u.isPremium || u.premiumDowngradePending;
      this.ipAddress = u.ipAddress;
      this.registrationAddress = u.registrationAddress;
      this.passwordEncryption = algorithm;
      this.userCreatedMs = u.userCreatedMs;
      this.registeredAtMs = u.registeredAtMs;
      this.recoveryCodes = u.recoveryCodes;
      this.lockUntilMs = u.lockUntilMs;
      this.email = u.email;
      this.nickname = u.nickname;
      this.deviceFingerprint = u.deviceFingerprint;
      this.trustedUntilMs = u.trustedUntilMs;
      this.discordId = u.discordId;
    }

    static Row capture(User u) {
      return u == null || u.uuid == null ? null : new Row(u, u.passwordEncryption, u.password);
    }
  }

  /**
   * Records the CURRENT password hash in the account's password history. Must be called right
   * BEFORE a password change so the previous password can never be reused
   * ({@code password-rules.history-size}; 0 disables history).
   */
  public void recordPasswordHistory() {
    int keep = AuthCoreServer.config != null ? AuthCoreServer.config.passwordRules.historySize : 0;
    if (keep <= 0 || this.password == null) return;
    db.insertPasswordHistory(this.uuid, this.password, this.passwordEncryption, keep);
  }

  /** Apply a completed hash on the server thread only while the original account is current. */
  public boolean replacePassword(String expected, String algorithm, String hash, boolean adminReset) {
    if (StringUtils.isBlank(hash) || StringUtils.isBlank(algorithm)
        || users.get(uuid) != this || !java.util.Objects.equals(password, expected)) return false;
    if (!db.commitCredential(this, new Row(this, algorithm, hash))) return false;
    passwordEncryption = algorithm;
    password = hash;
    if (adminReset) {
      logout(AuthCoreServer.messages.promptUserSessionExpired);
    } else {
      clearResume();
    }
    return true;
  }

  /** Whether the candidate password matches one of the last N stored passwords (history). */
  public boolean isPasswordInHistory(String candidate) {
    int keep = AuthCoreServer.config != null ? AuthCoreServer.config.passwordRules.historySize : 0;
    if (keep <= 0 || candidate == null) return false;
    for (String[] row : db.fetchPasswordHistory(this.uuid, keep))
      if (Encrypter.verify(candidate, row[0], row[1])) return true;
    return false;
  }

  /**
   * Delete user from cache and database! Callers are responsible for kicking/disconnecting the
   * player first if needed.
   *
   * @param reason description of the delete reason
   * @param delFromServer also remove the player entity from the running server
   * @return false when the database kept the account
   */
  public boolean delete(String reason, boolean delFromServer) {
    revokeSession();
    if (this.isInLobby.get()) this.lobby.unlock();
    boolean removed = discard();

    if (delFromServer && this.server.get() != null && this.player.get() != null)
      this.server.get().getPlayerList().remove(this.player.get());
    if (removed)
      AuthCoreServer.LOGGER.debug(
          true, "{} has been deleted from the database & caches for '{}'", this.username, reason);
    return removed;
  }

  /** Removes the stored row and the cached copy without ending a session or telling other servers. */
  public boolean discard() {
    // A queued write must never land AFTER the delete and resurrect the account.
    PENDING_ROWS.remove(this.uuid);
    flushWrites(5_000L);
    PENDING_ROWS.remove(this.uuid); // a failed write in the flush queues itself again
    forget();
    boolean removed = db.remove(this);
    // Account deletion must also purge the stored password hashes - leaving them behind would
    // keep credential material for an account the admin (or the player) asked to delete.
    db.deletePasswordHistory(this.uuid);
    return removed;
  }

  private void forget() {
    // Remove every cache key pointing at this user - the canonical uuid plus any join-time uuid
    // alias created by connect() for a drifted (offline-mode) joining uuid. Leaving an alias
    // behind would keep a deleted account resolvable by the per-packet guards.
    User.users.entrySet().removeIf(e -> e.getValue() == this);
    if (this.lowerName != null) byLowerName.remove(this.lowerName, this);
    lastAccess.remove(this.uuid);
  }

  /**
   * Self-test hook for the built-in {@code /authcore simulate} command: exercises the
   * PASSWORD_HISTORY table on the LIVE database (insert, trim, newest-first read, cleanup) so a
   * broken schema/migration is detected on the real server instead of only in unit tests.
   */
  public static boolean selfTestPasswordHistory(String algorithm) {
    UUID id = UUID.nameUUIDFromBytes("authcore-selftest-history".getBytes());
    try {
      for (int i = 0; i < 5; i++)
        db.insertPasswordHistory(id, Encrypter.hash(algorithm, "selftest-" + i), algorithm, 3);
      java.util.List<String[]> rows = db.fetchPasswordHistory(id, 10);
      boolean ok =
          rows.size() == 3
              && !rows.isEmpty()
              && Encrypter.verify("selftest-4", rows.get(0)[0], rows.get(0)[1]);
      db.deletePasswordHistory(id);
      return ok && db.fetchPasswordHistory(id, 10).isEmpty();
    } catch (Throwable err) {
      try {
        db.deletePasswordHistory(id);
      } catch (Throwable ignored) {
        // cleanup is best-effort
      }
      return false;
    }
  }

  /** Database Manager for users. */
  private static class db {

    /** Copies the stored row into an account that is already cached. */
    public static synchronized void reload(User user) throws SQLException {
      try (PreparedStatement statement =
          Database.connection.prepareStatement("SELECT * FROM USERS WHERE uuid = ?")) {
        statement.setString(1, user.uuid.toString());
        try (ResultSet rs = statement.executeQuery()) {
          if (rs.next()) readColumns(user, rs);
        }
      }
    }

    /** Lookup by the stored UUID (lazy loading path). */
    public static synchronized User fetchByUuid(UUID uuid) {
      try {
        if (!Database.connect()) return null;
        try (PreparedStatement statement =
            Database.connection.prepareStatement("SELECT * FROM USERS WHERE uuid = ?")) {
          statement.setString(1, uuid.toString());
          try (ResultSet rs = statement.executeQuery()) {
            return rs.next() ? parse(rs) : null;
          }
        }
      } catch (SQLException err) {
        return AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
      }
    }

    /** Case-insensitive username lookup (lazy loading path). */
    public static synchronized User fetchByUsername(String lowerUsername) {
      try {
        if (!Database.connect()) return null;

        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "SELECT * FROM USERS WHERE LOWER(username) = LOWER(?) LIMIT 1")) {
          statement.setString(1, lowerUsername);
          try (ResultSet rs = statement.executeQuery()) {
            User user = rs.next() ? parse(rs) : null;
            if (user != null) User.touch(user.uuid);
            return user;
          }
        }
      } catch (SQLException err) {
        return AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
      }
    }

    /**
     * The most recent password hashes for an account (newest first), bounded by {@code limit}.
     * Used by the password-history check ({@code password-rules.history-size}).
     */
    public static synchronized java.util.List<String[]> fetchPasswordHistory(UUID uuid, int limit) {
      java.util.List<String[]> rows = new java.util.ArrayList<>();
      if (uuid == null || limit <= 0) return rows;
      try {
        if (!Database.connect()) return rows;
        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "SELECT passwordHash, algorithm FROM PASSWORD_HISTORY WHERE uuid = ? ORDER BY ts DESC, id DESC LIMIT ?")) {
          statement.setString(1, uuid.toString());
          statement.setInt(2, limit);
          try (ResultSet rs = statement.executeQuery()) {
            while (rs.next())
              rows.add(new String[] {rs.getString("passwordHash"), rs.getString("algorithm")});
          }
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.debug(null, "Failed to read the password history:", err);
      }
      return rows;
    }

    /** Removes every stored password hash for an account (account deletion / self-test cleanup). */
  public static synchronized void deletePasswordHistory(UUID uuid) {
    if (uuid == null) return;
    try {
      if (!Database.connect()) return;
      try (PreparedStatement statement =
          Database.connection.prepareStatement("DELETE FROM PASSWORD_HISTORY WHERE uuid = ?")) {
        statement.setString(1, uuid.toString());
        statement.execute();
      }
    } catch (SQLException err) {
      AuthCoreServer.LOGGER.debug(null, "Failed to clear the password history:", err);
    }
  }

  /** Records a password hash in the history and trims it to the newest {@code keep} rows. */
    public static synchronized boolean insertPasswordHistory(
        UUID uuid, String hash, String algorithm, int keep) {
      if (uuid == null || hash == null || keep <= 0) return true;
      try {
        if (!Database.connect()) return false;
        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "INSERT INTO PASSWORD_HISTORY (uuid, passwordHash, algorithm, ts) VALUES (?,?,?,?)")) {
          statement.setString(1, uuid.toString());
          statement.setString(2, hash);
          statement.setString(3, algorithm);
          statement.setLong(4, System.currentTimeMillis());
          statement.execute();
        }
        // Trim to the newest `keep` rows. The ids are read first because MySQL rejects LIMIT
        // inside an IN subquery.
        java.util.List<Long> keepIds = new java.util.ArrayList<>();
        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "SELECT id FROM PASSWORD_HISTORY WHERE uuid = ? ORDER BY ts DESC, id DESC LIMIT ?")) {
          statement.setString(1, uuid.toString());
          statement.setInt(2, keep);
          try (ResultSet rs = statement.executeQuery()) {
            while (rs.next()) keepIds.add(rs.getLong(1));
          }
        }
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < keepIds.size(); i++) placeholders.append(i == 0 ? "?" : ",?");
        String sql =
            keepIds.isEmpty()
                ? "DELETE FROM PASSWORD_HISTORY WHERE uuid = ?"
                : "DELETE FROM PASSWORD_HISTORY WHERE uuid = ? AND id NOT IN ("
                    + placeholders
                    + ")";
        try (PreparedStatement statement = Database.connection.prepareStatement(sql)) {
          statement.setString(1, uuid.toString());
          for (int i = 0; i < keepIds.size(); i++) statement.setLong(i + 2, keepIds.get(i));
          statement.execute();
        }
        return true;
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.debug(null, "Failed to record the password history:", err);
        return false;
      }
    }

    /**
     * Insert user data with the help of username in database! Uses the dialect-aware upsert SQL
     * (works on SQLite, MySQL and PostgreSQL).
     *
     * @param user the user to insert
     */
    public static boolean insert(User user) {
      return insertRow(Row.capture(user));
    }

    static synchronized void drain(UUID id) {
      Row latest = PENDING_ROWS.remove(id);
      // Keep a row the database refused, unless a newer one is already queued.
      if (latest != null && !insertRow(latest) && PENDING_ROWS.putIfAbsent(id, latest) == null)
        java.util.concurrent.CompletableFuture.delayedExecutor(
            30, java.util.concurrent.TimeUnit.SECONDS, DB_WRITER).execute(() -> drain(id));
    }

    // Serialize with drain so an older queued snapshot can never overwrite a committed password.
    static synchronized boolean commitCredential(User original, Row replacement) {
      synchronized (Database.monitor()) {
        if (Database.migrationBlocked || !insertLocked(replacement, original)) return false;
        PENDING_ROWS.remove(replacement.uuid);
        return true;
      }
    }

    /** Writes one captured row (the write-behind entry point). */
    static synchronized boolean insertRow(Row user) {
      if (user == null) return false;
      // Hold the JDBC monitor for the whole transaction: auto-commit is toggled on the shared
      // connection, so another thread's statements must never interleave with (or join) it.
      synchronized (Database.monitor()) {
        return insertLocked(user, null);
      }
    }

    private static boolean insertLocked(Row user, User original) {
      java.sql.Connection conn = null;
      boolean previousAutoCommit = true;
      boolean transactional = false;
      try {
        if (!Database.connect()) return false;
        conn = Database.connection;

        // ONE transaction for both statements: the SQLite upsert is INSERT OR REPLACE
        // (delete + insert), which momentarily blanks the extended columns (recovery codes,
        // account lock, email, discord id...). A crash or failure between the two writes
        // used to leave an account without its lock / recovery codes / 2FA-related data.
        previousAutoCommit = conn.getAutoCommit();
        if (!previousAutoCommit) return false;
        conn.setAutoCommit(false);
        transactional = true;
        if (original != null && !insertPasswordHistory(original.uuid, original.password,
            original.passwordEncryption, AuthCoreServer.config.passwordRules.historySize))
          throw new SQLException("Password history update failed");

        try (PreparedStatement statement = conn.prepareStatement(Database.usersUpsertSql())) {
          statement.setString(1, user.uuid.toString());
          statement.setString(2, user.username);
          statement.setString(3, user.password);
          statement.setString(4, user.authSecret);
          statement.setString(5, user.premium ? "online-mode" : "offline-mode");
          statement.setString(6, user.ipAddress);
          statement.setString(7, user.passwordEncryption);
          statement.setLong(8, user.userCreatedMs);
          statement.setLong(9, user.registeredAtMs);
          statement.execute();
        }

        // Persist the extended columns (recovery codes / account lock / email) on the same row
        try (PreparedStatement extra =
            conn.prepareStatement(
                "UPDATE USERS SET recoveryCodes = ?, lockUntilMs = ?, email = ?, nickname = ?, deviceFingerprint = ?, trustedUntilMs = ?, discordId = ?, registrationAddress = ? WHERE uuid = ?")) {
          extra.setString(1, user.recoveryCodes);
          extra.setLong(2, user.lockUntilMs);
          extra.setString(3, user.email);
          extra.setString(4, user.nickname);
          extra.setString(5, user.deviceFingerprint);
          extra.setLong(6, user.trustedUntilMs);
          extra.setString(7, user.discordId);
          extra.setString(8, user.registrationAddress);
          extra.setString(9, user.uuid.toString());

          extra.execute();
        }

        conn.commit();

        AuthCoreServer.LOGGER.debug(true, "{} has been added into the database!", user.username);
        return true;
      } catch (SQLException err) {
        if (transactional) {
          try {
            conn.rollback();
          } catch (SQLException rollbackErr) {
            AuthCoreServer.LOGGER.debug(false, "Rollback failed:", rollbackErr);
          }
        }
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
        return false;
      } finally {
        if (transactional) {
          try {
            conn.setAutoCommit(previousAutoCommit);
          } catch (SQLException ignored) {
            // connection is being replaced by the next Database.connect()
          }
        }
      }
    }

    /**
     * Records a login attempt in the LOGIN_HISTORY table (dialect-aware, no-op on failure).
     *
     * @param user the user that attempted to log in
     * @param ip the IP the attempt came from
     * @param country the GeoIP country (may be null)
     * @param result "success" / "failed" / "blocked"
     * @param riskScore computed risk score (0-100)
     */
    public static synchronized void logLogin(User user, String ip, String country, String result, int riskScore, boolean premium) {
      try {
        if (!Database.connect()) return;

        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "INSERT INTO LOGIN_HISTORY(uuid, username, ip, country, mode, result, riskScore, ts)"
                    + " VALUES(?,?,?,?,?,?,?,?)")) {
          statement.setString(1, user.uuid.toString());
          statement.setString(2, user.username);
          statement.setString(3, ip);
          statement.setString(4, country);
          statement.setString(5, premium ? "online-mode" : "offline-mode");
          statement.setString(6, result);
          statement.setInt(7, riskScore);
          statement.setLong(8, System.currentTimeMillis());

          statement.execute();
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.debug(null, "Failed to record login history:", err);
      }
    }

    /**
     * Remove user data with the help of username from database!
     *
     * @param user the user to remove
     */
    public static synchronized boolean remove(User user) {
      try {
        if (!Database.connect()) return false;

        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "DELETE FROM USERS WHERE uuid = ? AND LOWER(username) = LOWER(?)")) {
          statement.setString(1, user.uuid.toString());
          statement.setString(2, user.username);

          statement.execute();
        }

        AuthCoreServer.LOGGER.debug(true, "{} has been removed from the database!", user.username);
        return true;
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
        return false;
      }
    }

    /** Counts users matching a WHERE clause (database-backed). */
    public static synchronized long countWhere(String where) {
      try {
        if (!Database.connect()) return 0;
        try (Statement statement = Database.connection.createStatement();
            ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM USERS WHERE " + where)) {
          return rs.next() ? rs.getLong(1) : 0;
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
        return 0;
      }
    }

    /**
     * Counts users matching a parameterized WHERE clause (database-backed).
     *
     * <p>Every {@code ?} placeholder in {@code where} is bound positionally from
     * {@code params} through {@link java.sql.PreparedStatement}, so user-controlled values
     * (nicknames, emails...) can never alter the query - quote-doubling alone is NOT safe
     * on MySQL, where a trailing backslash escapes the closing quote.
     */
    public static synchronized long countWhereParams(String where, String... params) {
      try {
        if (!Database.connect()) return 0;
        try (java.sql.PreparedStatement statement =
            Database.connection.prepareStatement("SELECT COUNT(*) FROM USERS WHERE " + where)) {
          for (int i = 0; i < params.length; i++)
            statement.setString(i + 1, params[i]);
          try (ResultSet rs = statement.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
          }
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
        return 0;
      }
    }

    /**
     * One page of the full user table in username order (keyset pagination - constant memory
     * however large the table is). Used by the JSON export, which must cover EVERY account.
     *
     * @param afterUsername exclusive lower bound, {@code null} for the first page
     * @param limit page size (capped at 1000)
     */
    public static ArrayList<User> fetchPlayersAfter(String afterUsername, int limit) {
      ArrayList<User> players = new ArrayList<>();
      if (!Database.connect()) return players;
      int capped = Math.min(Math.max(limit, 1), 1000);
      String sql =
          "SELECT * FROM USERS WHERE username IS NOT NULL"
              + (afterUsername == null ? "" : " AND username > ?")
              + " ORDER BY username LIMIT "
              + capped;
      try (PreparedStatement statement = Database.connection.prepareStatement(sql)) {
        if (afterUsername != null) statement.setString(1, afterUsername);
        try (ResultSet rs = statement.executeQuery()) {
          while (rs.next()) {
            User user = parse(rs);
            if (user != null) players.add(user);
          }
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
      }
      return players;
    }

    /**
     * Fetches a bounded, searchable player list for the web panel (memory friendly for 100k+
     * user databases).
     *
     * @param limit maximum rows (capped at 1000)
     * @param search optional username prefix filter (may be null)
     */
    public static ArrayList<User> fetchPlayers(int limit, String search) {
      ArrayList<User> players = new ArrayList<>();
      if (!Database.connect()) return players;

      int capped = Math.min(Math.max(limit, 1), 1000);
      try {
        String sql = "SELECT * FROM USERS";
        if (search != null && !search.isBlank()) sql += " WHERE LOWER(username) LIKE LOWER(?)";
        sql += " ORDER BY username LIMIT " + capped;

        try (PreparedStatement statement = Database.connection.prepareStatement(sql)) {
        if (search != null && !search.isBlank()) statement.setString(1, search.toLowerCase(Locale.ROOT) + "%");

        try (ResultSet rs = statement.executeQuery()) {
          while (rs.next()) {
            User user = parse(rs);
            if (user != null) players.add(user);
          }
        }
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.error(null, "User's database is facing an error:", err);
      }
      return players;
    }

    /**
     * Parse raw database user data to user model class instance. Rows with missing/invalid data
     * are skipped instead of crashing the whole load.
     *
     * @param rs the result set
     * @return the parsed user, or {@code null} if the row is invalid
     * @throws SQLException if the result set cannot be read
     */
    private static User parse(ResultSet rs) throws SQLException {
      String uuidStr = rs.getString("uuid");
      String name = rs.getString("username");
      if (uuidStr == null || name == null) return null;

      UUID uuid;
      try {
        uuid = UUID.fromString(uuidStr);
      } catch (IllegalArgumentException err) {
        AuthCoreServer.LOGGER.warn(false, "Skipping user '{}' with invalid UUID '{}'", name, uuidStr);
        return null;
      }

      // Listing or exporting accounts must not replace a live connection in the cache.
      User current = users.get(uuid);
      if (current != null) return current.uuid.equals(uuid) ? current : null;
      User user = new User(uuid, name, rs.getLong("userCreatedMs"), false, false);
      readColumns(user, rs);

      // Publish only after every column has been read. A failed read must leave no partial account.
      User existing = users.putIfAbsent(uuid, user);
      if (existing != null) return existing.uuid.equals(uuid) ? existing : null;
      byLowerName.putIfAbsent(user.lowerName, user);
      return user;
    }

    private static void readColumns(User user, ResultSet rs) throws SQLException {
      user.isPremium = "online-mode".equalsIgnoreCase(rs.getString("mode"));
      user.ipAddress = rs.getString("ipAddress");
      user.registrationAddress = rs.getString("registrationAddress");
      user.password = rs.getString("password");
      user.authSecret = rs.getString("authSecret");
      user.passwordEncryption = rs.getString("passwordEncryption");
      user.registeredAtMs = rs.getLong("registeredMs");
      user.recoveryCodes = rs.getString("recoveryCodes");
      user.lockUntilMs = rs.getLong("lockUntilMs");
      user.email = rs.getString("email");
      user.discordId = rs.getString("discordId");
      user.nickname = rs.getString("nickname");
      user.deviceFingerprint = rs.getString("deviceFingerprint");
      user.trustedUntilMs = rs.getLong("trustedUntilMs");
    }

    /**
     * Fetches the most recent login history for a user (most recent first).
     *
     * @param uuid the user's UUID
     * @param limit maximum number of entries
     * @return formatted lines, or an empty list
     */
    public static ArrayList<String> fetchLoginHistory(UUID uuid, int limit) {
      ArrayList<String> lines = new ArrayList<>();
      try {
        if (!Database.connect()) return lines;

        try (PreparedStatement statement =
            Database.connection.prepareStatement(
                "SELECT ip, country, result, riskScore, ts FROM LOGIN_HISTORY WHERE uuid = ?"
                    + " ORDER BY ts DESC LIMIT ?")) {
        statement.setString(1, uuid.toString());
        statement.setInt(2, Math.min(Math.max(limit, 1), 50));

        try (ResultSet rs = statement.executeQuery()) {
          while (rs.next())
            lines.add(
                java.time.Instant.ofEpochMilli(rs.getLong("ts"))
                        + " | "
                        + rs.getString("result")
                        + " | risk "
                        + rs.getInt("riskScore")
                        + " | "
                        + rs.getString("ip")
                        + " | "
                        + rs.getString("country"));
        }
        }
      } catch (SQLException err) {
        AuthCoreServer.LOGGER.debug(null, "Failed to fetch login history:", err);
      }
      return lines;
    }
  }

  /**
   * Checks whether the account is currently locked after too many failed logins.
   *
   * @return {@code true} if locked and the lock has not expired yet
   */
  public boolean isLocked() {
    return lockUntilMs > System.currentTimeMillis();
  }

  /**
   * Locks the account until now + duration. Persists to the database.
   *
   * @param durationMs how long to lock the account for
   */
  public void lock(long durationMs) {
    this.lockUntilMs = System.currentTimeMillis() + Math.max(durationMs, 1_000);
    in.potenfyr.authcore.network.RedisManager.publishEvent(
        "account-locked", this.username, "locked for " + durationMs + " ms");
    this.update("Account locked after repeated failed logins");
  }

  /** Unlocks the account and clears the failure counter. Persists to the database. */
  public void unlock() {
    if (this.lockUntilMs == 0 && this.kickCooldownUntilMs == 0 && this.lastKickedMs == 0) return;
    this.lockUntilMs = 0;
    this.lastKickedMs = 0;
    this.loginAttempts = 0;
    this.failedLoginStreak = 0;
    this.failed2faAttempts = 0;
    this.kickCooldownUntilMs = 0;
    this.update("Account unlocked");
  }

  /** True when the database schema could not be migrated - login/register are suspended. */
  private static volatile boolean blockedWarned = false;

  /** Short-circuit guard while the database migration is blocked. */
  private static boolean migrationBlockedGuard() {
    if (Database.migrationBlocked) {
      if (!blockedWarned) {
        blockedWarned = true;
        AuthCoreServer.LOGGER.error(
            false,
            "AuthCore suspended: database migration failed - fix the DB and restart the server.");
      }
      return true;
    }
    return false;
  }

  /** Fetches a bounded, searchable player list for admin/web panel use (public wrapper). */
  public static java.util.ArrayList<User> fetchPlayersPublic(int limit, String search) {
    return db.fetchPlayers(limit, search);
  }

  /** One page of every stored account, in username order (see {@code fetchPlayersAfter}). */
  public static java.util.ArrayList<User> fetchPlayersAfterPublic(String afterUsername, int limit) {
    return db.fetchPlayersAfter(afterUsername, limit);
  }

  /** Total registered account count (database-backed - safe for 100k+ users). */
  public static long countRegistered() {
    return db.countWhere("mode IS NOT NULL");
  }

  /** Account count for the given mode (database-backed). */
  public static long countByMode(String mode) {
    return db.countWhereParams("mode = ?", mode);
  }

  /**
   * Whether another account already uses the given display nickname (case-insensitive).
   * Checks the in-memory cache first (online users), then the database.
   *
   * @param nickname the nickname to check
   * @param excludeUuid the player's own UUID (their own nickname never conflicts)
   */
  public static boolean isNicknameTaken(String nickname, UUID excludeUuid) {
    if (nickname == null || nickname.isBlank()) return false;

    for (User u : User.users.values())
      if (u != null
          && u.nickname != null
          && u.nickname.equalsIgnoreCase(nickname)
          && !u.uuid.equals(excludeUuid))
        return true;

    // Parameterized (never string-built): nicknames are player-controlled and MySQL
    // treats a trailing backslash as an escape even inside single quotes, so
    // quote-doubling alone is exploitable there.
    return db.countWhereParams(
            "LOWER(nickname) = LOWER(?) AND uuid <> ?",
            nickname,
            excludeUuid != null ? excludeUuid.toString() : "")
        > 0;
  }

  /** Records a login attempt in the login history (public wrapper). */
  public static void logLogin(
      User user, String ip, String country, String result, int riskScore) {
    // Audit insert: off the server thread (ordered after the account's own writes).
    boolean premium = user != null && user.isPremium && !user.passwordRecovery;
    if (AuthCoreServer.server != null && !DB_WRITER_DISABLED && user != null) {
      try {
        DB_WRITER.execute(() -> db.logLogin(user, ip, country, result, riskScore, premium));
        return;
      } catch (java.util.concurrent.RejectedExecutionException shuttingDown) {
        // fall through - synchronous
      }
    }
    db.logLogin(user, ip, country, result, riskScore, premium);
  }

  /** Inserts an already-populated user (external imports). A failed insert leaves no account. */
  public static boolean importUser(User user) {
    if (user == null) return false;
    if (db.insert(user)) return true;
    user.forget();
    return false;
  }

  /** Looks an account up by its stored UUID, in the cache first and then in the database. */
  public static @Nullable User findByUuid(UUID uuid) {
    User cached = uuid == null ? null : users.get(uuid);
    return cached != null || uuid == null ? cached : db.fetchByUuid(uuid);
  }

  /** Fetches the recent login history for a user (public wrapper). */
  public static java.util.ArrayList<String> fetchLoginHistory(UUID uuid, int limit) {
    return db.fetchLoginHistory(uuid, limit);
  }
}
