package in.potenfyr.authcore.events;

import in.potenfyr.authcore.models.Messages;
import in.potenfyr.authcore.network.EmailSender;
import in.potenfyr.authcore.network.McApiManager;
import in.potenfyr.authcore.network.RedisManager;
import in.potenfyr.authcore.network.Webhook;
import in.potenfyr.authcore.security.RateLimiter;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.security.SecurityLog;
import in.potenfyr.authcore.util.TaskScheduler;
import in.potenfyr.authcore.util.TpsManager;

import java.util.UUID;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.Lobby;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.util.TimeManager;
import in.potenfyr.authcore.util.*;
import in.potenfyr.authcore.security.*;
import in.potenfyr.authcore.compat.Compat;
import in.potenfyr.authcore.network.*;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * The main game hooks: player join, player leave and the per-tick guard.
 *
 * <p>onPlayerJoin is the gate every connection passes through. It classifies the player
 * (premium or standard), applies every security check in order (duplicates, rate limits, IP
 * rules, locks, proxy detection) and ends with one of three outcomes: session resumed,
 * premium auto-login, or locked into the lobby. onEndServerTick re-asserts the limbo
 * (blindness, position anchor) as a fallback for anything the packet-level guards miss.
 */
public class ServerEvents {

  /** True when the fabric-api join/leave/tick hooks are registered (set by FabricHooks).
   *  The mixin fallbacks in ServerEventsFallbackMixin skip when the fabric hook is active,
   *  so AuthCore keeps working even on servers WITHOUT fabric-api. */
  public static volatile boolean fabricJoinActive = false;
  public static volatile boolean fabricLeaveActive = false;
  public static volatile boolean fabricTickActive = false;

  /** True when a Forge/NeoForge native event-bus hook is registered (set by the loader
   *  entrypoints). The mixin fallbacks skip when EITHER the fabric hook or the native hook
   *  is active - otherwise a Forge-like server would fire the same join/leave/tick twice
   *  (native event + fallback mixin) and the duplicate-register check would kick players. */
  public static volatile boolean nativeJoinActive = false;
  public static volatile boolean nativeLeaveActive = false;
  public static volatile boolean nativeTickActive = false;

  /**
   * Connections already processed by the join handler. Dedupes loaders where multiple hooks
   * fire for the SAME join (e.g. NeoForge's PlayerLoggedInEvent + fabric-api's JOIN event via
   * Sinytra Connector, or a native event + the fallback mixin): without this the second call
   * sees the user already locked in the lobby and kicks them with "already registering".
   */
  private static final java.util.Set<ServerGamePacketListenerImpl> JOINED_CONNECTIONS =
      java.util.concurrent.ConcurrentHashMap.newKeySet();

  /** Connections already processed by the leave handler (same double-fire protection). */
  private static final java.util.Set<ServerGamePacketListenerImpl> LEFT_CONNECTIONS =
      java.util.concurrent.ConcurrentHashMap.newKeySet();

  /** Login packet sequence tracker: connection → sequence state. */
  private static final java.util.Map<Object, PacketSequence> PACKET_SEQUENCES =
      new java.util.concurrent.ConcurrentHashMap<>();

  /** Maximum time (ms) the client has to complete the expected packet sequence. */
  private static final long PACKET_SEQUENCE_TIMEOUT_MS = 15_000L; // 15s

  /** Expected login packet sequence (HELLO → SETTINGS → READY). */
  private enum SequenceState { EXPECTING_HELLO, EXPECTING_SETTINGS, EXPECTING_READY, COMPLETE }

  /** Per-connection packet sequence state. */
  private static final class PacketSequence {
    final Object connection;
    final long createdAtMs;
    volatile SequenceState state = SequenceState.EXPECTING_HELLO;
    volatile long lastPacketMs;
    volatile boolean anomalyLogged = false;

    PacketSequence(Object connection) {
      this.connection = connection;
      this.createdAtMs = System.currentTimeMillis();
      this.lastPacketMs = this.createdAtMs;
    }

    /** Records a packet and advances the state machine. Returns true when anomalous. */
    boolean record(String packetName) {
      lastPacketMs = System.currentTimeMillis();
      return switch (state) {
        case EXPECTING_HELLO -> {
          if ("HELLO".equalsIgnoreCase(packetName) || "LOGIN".equalsIgnoreCase(packetName)) {
            state = SequenceState.EXPECTING_SETTINGS;
            yield false;
          }
          yield !anomalyLogged; // unexpected first packet
        }
        case EXPECTING_SETTINGS -> {
          if ("SETTINGS".equalsIgnoreCase(packetName)
              || "CONFIGURATION".equalsIgnoreCase(packetName)) {
            state = SequenceState.EXPECTING_READY;
            yield false;
          }
          yield !anomalyLogged; // missing SETTINGS after HELLO
        }
        case EXPECTING_READY -> {
          if ("READY".equalsIgnoreCase(packetName) || "FINISH".equalsIgnoreCase(packetName)) {
            state = SequenceState.COMPLETE;
            yield false;
          }
          yield !anomalyLogged; // missing READY
        }
        case COMPLETE -> false; // post-login packets are fine
      };
    }

    boolean isExpired() {
      return System.currentTimeMillis() - createdAtMs > PACKET_SEQUENCE_TIMEOUT_MS;
    }
  }

  /** Tracks a login packet for sequence validation. Safe to call from mixins (null-guarded). */
  public static void trackPacket(Object connection, String packetName) {
    if (connection == null || packetName == null || packetName.isBlank()) return;
    Object key = Compat.getConnection(connection);
    if (key == null) key = connection;
    PacketSequence seq = PACKET_SEQUENCES.get(key);
    if (seq == null && key != connection) {
      seq = PACKET_SEQUENCES.get(connection);
    }
    if (seq == null) return;
    boolean anomalous = seq.record(packetName);
    if (anomalous) {
      String username = Compat.getConnectionUsername(connection);
      SecurityLog.log("PACKET_SEQUENCE_ANOMALY",
          username + " sent unexpected packet '" + packetName
              + "' during login (state=" + seq.state + ")");
    }
  }

  /** Creates a packet sequence tracker for a new connection. */
  public static void startPacketTracking(Object connection) {
    if (connection == null) return;
    Object key = Compat.getConnection(connection);
    if (key == null) key = connection;
    PacketSequence seq = new PacketSequence(key);
    PACKET_SEQUENCES.put(key, seq);
    if (key != connection) {
      PACKET_SEQUENCES.put(connection, seq);
    }
  }

  /** Marks the login sequence as complete (called when login finishes). */
  public static void completePacketTracking(Object connection) {
    if (connection == null) return;
    Object key = Compat.getConnection(connection);
    if (key == null) key = connection;
    PacketSequence seq = PACKET_SEQUENCES.get(key);
    if (seq == null && key != connection) {
      seq = PACKET_SEQUENCES.get(connection);
    }
    if (seq == null) return;
    seq.record("READY");
  }

  /** Cleans up packet sequence tracking for a connection. */
  public static void cleanupPacketTracking(Object connection) {
    if (connection == null) return;
    Object key = Compat.getConnection(connection);
    if (key != null) PACKET_SEQUENCES.remove(key);
    PACKET_SEQUENCES.remove(connection);
  }

  /** Player join handler (loader-neutral - the fabric PacketSender arg was unused). */
  public static void onPlayerJoin(ServerGamePacketListenerImpl connection) {
    if (connection == null || in.potenfyr.authcore.integration.ModIntegrations.carpetActor(connection.player)
        || !JOINED_CONNECTIONS.add(connection)) return;

    ServerPlayer player = connection.player;

    // Protocol-level username validation. A vanilla client can only produce [A-Za-z0-9_.-]{1,16},
    // but a hacked client controls the hello name: a name with control characters, a newline or
    // lookalike Unicode is a log-injection / staff-impersonation vector once it reaches the
    // database, chat and staff tooling. Reject it before any state is created for the session.
    String joinName = player == null ? null : player.getName().getString();
    if (joinName != null && !in.potenfyr.authcore.util.Sanitizer.isSafeUsername(joinName)) {
      AuthCoreServer.LOGGER.warn(
          false,
          "Rejected a join with an invalid username: {}",
          in.potenfyr.authcore.util.Sanitizer.logDetail(joinName));
      try {
        connection.disconnect(
            in.potenfyr.authcore.compat.Compat.text(
                AuthCoreServer.messages.promptUserInvalidUsername.logout.text));
      } catch (RuntimeException ignored) {
        // the connection is going away anyway
      }
      return;
    }

    // Map-image crash recovery: remove temporary maps left behind by a crash or a mid-display
    // disconnect (their ids are persisted to config/authcore/map-images.txt).
    in.potenfyr.authcore.util.MapImageService.onPlayerJoin(player);

    // Detect the real server.properties online-mode once (it is ALWAYS taken from the
    // Minecraft server - there is no config override, so offline servers are handled
    // correctly without any setup).
    net.minecraft.server.MinecraftServer joinServer = in.potenfyr.authcore.compat.Compat.getServer(player);
    if (joinServer != null)
      AuthCoreServer.detectServerOnlineMode(
          in.potenfyr.authcore.compat.Compat.serverUsesAuthentication(joinServer));
    boolean onlineServer = AuthCoreServer.isServerOnline();
    AuthCoreServer.LOGGER.login("{} | entered play | online-mode={}, checking client and maintenance policy",
        joinName, onlineServer);

    // ClientGuard: per-player profile + confusable-name impersonation scan.
    in.potenfyr.authcore.security.ClientGuard.onJoin(player);
    in.potenfyr.authcore.security.ClientGuard.checkConfusableName(player.getName().getString());

    // Concurrent-farm detection: flag IPs that bring many distinct usernames in a short window.
    in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm(
        in.potenfyr.authcore.security.ClientGuard.resolveRealIp(player),
        player.getName().getString(),
        player.getUUID());

    // Register interop channels (other mods / proxy plugin messaging)
    in.potenfyr.authcore.network.AuthInterop.register(player);

    // Maintenance mode: block all joins except operators / the bypass permission (the admins
    // who turned it on must still be able to get in - the old check locked them out too).
    if (AuthCoreServer.config.session.maintenance.enabled && !bypassesMaintenance(joinServer, player)) {
      AuthCoreServer.LOGGER.login("{} | denied by maintenance mode", joinName);
      connection.disconnect(
          in.potenfyr.authcore.compat.Compat.text(AuthCoreServer.config.session.maintenance.kickMessage));
      return;
    }

    UUID uuid = player.getUUID();
    String username = player.getName().getString();
    User user;
    long lookupStarted = System.nanoTime();
    try {
      user = User.forJoin(username, uuid);
      AuthCoreServer.LOGGER.login("{} | account lookup in {} ms | {}", username,
          (System.nanoTime() - lookupStarted) / 1_000_000, user == null ? "new player" : "existing account");
    } catch (java.sql.SQLException | RuntimeException problem) {
      AuthCoreServer.LOGGER.login("{} | account lookup failed ({}) | check database availability and conflicting identities",
          username, problem.getClass().getSimpleName());
      SecurityLog.log("IDENTITY_LOOKUP_FAILED", "Storage unavailable or conflicting identity");
      connection.disconnect(in.potenfyr.authcore.compat.Compat.text("Account lookup failed. Contact the server operator."));
      return;
    }
    // Someone who joined and never registered must not reserve the name for its real owner. The
    // spelling decides the offline UUID, so both differ and every check below would reject them.
    if (user != null && !user.isActive && !user.isRegistered.get() && !user.isPremium
        && !user.premiumDowngradePending && user.lockUntilMs == 0 && !username.equals(user.username) && !uuid.equals(user.uuid)
        && user.discard()) user = null;
    boolean brandNew = false;

    // Consume THIS connection's server-side verification marker exactly once (see
    // AuthCoreServer.consumeVerifiedProfile): the marker is set by the login handshake
    // mixin for this join alone and must never leak to a second connection with the
    // same name/uuid.
    final java.util.UUID verifiedProfile =
        AuthCoreServer.consumeVerifiedProfile(
            uuid, in.potenfyr.authcore.compat.Compat.networkConnection(connection));

    var session = AuthCoreServer.config.session;
    var auth = session.authentication;
    boolean ignoresPremium = session.ignoresPremium();
    boolean bedrock = in.potenfyr.authcore.network.McApiManager.isBedrockPlayer(uuid);
    boolean verifiedPremium = !ignoresPremium && !bedrock && !AuthCoreServer.config.session.proxySupport.enabled
        && AuthCoreServer.isServerDetected()
        && (onlineServer ? !in.potenfyr.authcore.compat.Compat.isOfflineUuid(username, uuid)
                         : verifiedProfile != null);
    AuthCoreServer.LOGGER.login("{} | identity | verified Java session={}, Bedrock={}, proxy support={}",
        username, verifiedPremium, bedrock, AuthCoreServer.config.session.proxySupport.enabled);
    if ((bedrock && !auth.allowBedrockPlayers)
        || (!bedrock && auth.floodgateAutoLogin && username.startsWith("."))
        || (user != null && !uuid.equals(user.uuid) && (bedrock || user.uuid.getMostSignificantBits() == 0))) {
      AuthCoreServer.LOGGER.login("{} | denied by Bedrock identity policy | check Floodgate and name prefix", username);
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserBedrockPlayersNotAllowed);
      return;
    }
    if (bedrock && !session.allowsOfflinePlayers()) {
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserOfflinePlayersNotAllowed);
      return;
    }
    String denial = bedrock ? null : AuthCoreServer.messages.loginDenials.denied(session, onlineServer, verifiedPremium);
    if (denial != null) {
      AuthCoreServer.LOGGER.login("{} | denied | online-mode={}, verified={}, online-players={}, offline-players={}",
          username, onlineServer, verifiedPremium, session.onlinePlayers, session.offlinePlayers);
      connection.disconnect(in.potenfyr.authcore.compat.Compat.text(denial));
      return;
    }

    // Check identity before duplicate eviction, session resume or any mutation of the account.
    if (user != null && !username.equals(user.username) && !uuid.equals(user.uuid)) {
      AuthCoreServer.LOGGER.login("{} | stored name and UUID both differ from the joining profile", username);
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserPremiumDifferentUUID);
      return;
    }
    // Optional temporary offline recovery uses the exact [none] list. Without the opt-in,
    // [none] ignores premium status and lets the account join as a regular offline user.
    boolean recovery = user != null && !verifiedPremium && !bedrock && !session.proxySupport.enabled
        && (user.isPremium || user.premiumDowngradePending) && session.premiumPasswordRecovery
        && session.mojangAuth.equals(java.util.List.of("none"));
    if (recovery && (verifiedProfile != null || !AuthCoreServer.isServerDetected()
        || !user.canRecoverOffline(username, uuid, onlineServer))) {
      AuthCoreServer.LOGGER.login("{} | offline recovery denied | premium-password-recovery={}, routes={} | check identity, existing password and MFA settings",
          username, session.premiumPasswordRecovery, session.routeNames());
      connection.disconnect(in.potenfyr.authcore.compat.Compat.text(
          AuthCoreServer.messages.loginDenials.recoveryUnavailable));
      return;
    }
    if (user != null && !recovery && !ignoresPremium
        && in.potenfyr.authcore.security.PremiumIdentity.rejectJoin(
            verifiedPremium, user.isPremium || user.premiumDowngradePending, user.isRegistered.get(),
            AuthCoreServer.isPremiumRealUuidEnabled(), user.uuid, uuid)) {
      SecurityLog.log("PREMIUM_SESSION_UNVERIFIED", "Rejected conflicting account identity");
      AuthCoreServer.LOGGER.debug(false,
          "[Login] {} | account identity check failed | verify the original account and review any UUID migration",
          username);
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserPremiumSessionUnverified);
      return;
    }

    var farm = AuthCoreServer.config.session.authIntelligence.registrationFarm;
    if (farm.maxConcurrentSessionsPerIp > 0 && joinServer != null
        && !in.potenfyr.authcore.security.AuthIntelligence.exemptAddress(player.getIpAddress(), verifiedPremium)) {
      int count = 0;
      for (ServerPlayer other : joinServer.getPlayerList().getPlayers()) {
        if (other == player || !in.potenfyr.authcore.network.ProxySupport.sameAddress(
            player.getIpAddress(), other.getIpAddress())) continue;
        User active = User.getUser(other);
        if (active == null || !active.isActive || active.player.get() != other
            || (farm.exemptVerified && active.verifiedThisJoin)) continue;
        count++;
      }
      if (count >= farm.maxConcurrentSessionsPerIp
          && in.potenfyr.authcore.security.AuthIntelligence.blockExcess("SESSION_LIMIT")) {
        AuthCoreServer.LOGGER.login("{} | denied by concurrent session limit for this address", username);
        connection.disconnect(in.potenfyr.authcore.compat.Compat.text("Too many connections from this address."));
        return;
      }
    }

    // Duplicate login handling
    if (user != null && user.isActive) {
      if (recovery || user.passwordRecovery) {
        AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserAnotherAccountSession);
        return;
      }

      if (user.isInLobby.get()
          && AuthCoreServer.config.session.authentication.blockDuplicateRegister) {
        AuthCoreServer.LOGGER.login("{} | another connection is waiting in the lobby", username);
        AuthCoreServer.LOGGER.toKick(
            false, connection, AuthCoreServer.messages.promptUserAnotherAccountIsRegistering);
        return;
      }

      if (user.isAuthenticated.get()
          && AuthCoreServer.config.session.authentication.blockDuplicateSession) {
        AuthCoreServer.LOGGER.login("{} | duplicate login blocked by an authenticated session", username);
        AuthCoreServer.LOGGER.toKick(
            false, connection, AuthCoreServer.messages.promptUserAnotherAccountSession);
        return;
      }

      // Concurrent-login policy: "kick-old" disconnects the previous connection instead.
      if ("kick-old".equals(AuthCoreServer.config.session.clientGuard.concurrentLoginPolicy)
          && user.player.get() != null
          && user.player.get() != player) {
        in.potenfyr.authcore.security.ClientGuard.profile(player).addSignal(
            in.potenfyr.authcore.security.ClientGuard.Signal.CONCURRENT_LOGIN);
        SecurityLog.log(
            "CONCURRENT_LOGIN",
            username + " logged in from a second connection - kicking the old one");
        in.potenfyr.authcore.network.Webhook.sendEmbed(
            "AuthCore - Concurrent Login",
            "**" + username + "** logged in from a second connection - old connection kicked.",
            0xF1C40F);

        // Release the OLD session's limbo state FIRST: the per-user Lobby instance is reused, so
        // a stale lobby entry would make the NEW session's lock() a no-op and the old snapshot
        // (position/inventory/game mode) would be restored onto the new session at login.
        if (user.isInLobby.get()) user.lobby.unlock();

        // Disconnect the old connection DIRECTLY instead of user.kick(): kick() arms the account
        // kick cooldown (cooldownAfterKickMs, 2 min by default) and the progressive-punishment
        // counter - the NEW join below would then be kicked by the cooldown check, so "kick-old"
        // would kick BOTH connections.
        AuthCoreServer.LOGGER.toKick(
            false, user.connection, AuthCoreServer.messages.promptUserAnotherAccountSession);
        user.endSession();
        user.isActive = false;
      }

    } else if (user == null) {
      user = new User(uuid, username, System.currentTimeMillis(), verifiedPremium);
      brandNew = true;
    }

    // Final snapshot for lambdas (user may be reassigned above).
    final User joinUser = user;

    // Per-IP join rate limit (bot flood protection)
    if (AuthCoreServer.config.session.rateLimit.enabled
        && !McApiManager.isPrivateAddress(player.getIpAddress())
        && !RateLimiter.tryAcquire(
            // IPv6 clients are aggregated per /64 (one client owns the whole prefix)
            "join:" + RateLimiter.ipKey(player.getIpAddress()),
            AuthCoreServer.config.session.rateLimit.maxJoinsPerWindow,
            AuthCoreServer.config.session.rateLimit.windowMs)) {

      String reason = AuthCoreServer.config.session.rateLimit.overLimitMessage;
      AuthCoreServer.LOGGER.login("{} | join rate limit reached | retry after the configured window", username);
      in.potenfyr.authcore.security.SecurityLog.log("JOIN_RATE_LIMITED", player.getIpAddress() + " | " + username);
      AuthCoreServer.LOGGER.toKick(
          false,
          connection,
          new in.potenfyr.authcore.models.Messages.KickTemplate() {
            {
              logout.text = reason;
            }
          });
      return;
    }

    // Remote (Redis) duplicate session check for server networks.
    // SSO permits a transfer attempt. Resume still requires an independently verified binding.
    if (user.isRegistered.get()
        && (!session.sso.enabled || recovery)
        && in.potenfyr.authcore.network.RedisManager.hasRemoteSession(recovery ? user.uuid : uuid)) {
      AuthCoreServer.LOGGER.login("{} | Redis reports an active remote session and SSO is disabled", username);
      AuthCoreServer.LOGGER.toKick(
          false, connection, AuthCoreServer.messages.promptUserAnotherAccountSession);
      return;
    }

    // Network-wide ban (/authcore network-ban, shared through Redis).
    if (AuthCoreServer.config.database.redis.enabled
        && in.potenfyr.authcore.network.RedisManager.isBannedRemotely(username)) {
      AuthCoreServer.LOGGER.login("{} | access denied by network ban", username);
      SecurityLog.log("NETWORK_BAN_BLOCKED", username + " | " + player.getIpAddress());
      if (AuthCoreServer.config.session.shadowBan.enabled) {
        connection.disconnect(
            in.potenfyr.authcore.compat.Compat.text(AuthCoreServer.config.session.shadowBan.disconnectReason));
        return;
      }
      AuthCoreServer.LOGGER.toKick(
          false, connection, AuthCoreServer.messages.promptUserNetworkBanned);
      return;
    }

    // Persistent account lock check
    if (AuthCoreServer.config.session.accountLock.enabled && user.isLocked()) {
      long remainingMs = user.lockUntilMs - System.currentTimeMillis();
      AuthCoreServer.LOGGER.login("{} | account locked | {} ms remaining", username, remainingMs);
      AuthCoreServer.LOGGER.toUser(
          false,
          connection,
          AuthCoreServer.messages.promptUserAccountLocked,
          in.potenfyr.authcore.util.TimeManager.toDuration(Math.max(remainingMs, 1000)));
      AuthCoreServer.LOGGER.toKick(
          false, connection, AuthCoreServer.messages.promptUserAuthenticationExpiredTimeout,
          in.potenfyr.authcore.util.TimeManager.toDuration(Math.max(remainingMs, 1000)));
      return;
    }

    // Establish connection
    user.connect(connection);
    user.passwordRecovery = recovery;
    if (recovery) AuthCoreServer.LOGGER.login(
        "{} | temporary offline access | existing password and configured MFA required, premium UUID retained", username);
    user.verifiedThisJoin = verifiedPremium;
    boolean trustedBedrock = bedrock && auth.floodgateAutoLogin
        && in.potenfyr.authcore.network.McApiManager.trustedFloodgate(uuid, username);
    user.verifiedAccountId = verifiedPremium ? (onlineServer ? uuid : verifiedProfile)
        : trustedBedrock ? uuid : null;

    // Limbo crash recovery FIRST: a leftover snapshot means the previous limbo session ended
    // without a clean unlock (server crash / kill). It must be restored and deleted before ANY
    // authentication branch can return early (session resume, premium auto-login, kicks) -
    // otherwise the crash-persisted limbo state (forced Adventure, emptied inventory, invulnerable)
    // sticks in playerdata, and a later join that DOES reach the recovery reloads stale items over
    // the live inventory (1.0.3 audit: soft-lock + item duplication).
    recoverLimboSnapshot(player, username, uuid);

    // Killed by the combat-log punishment on the last logout: say so (otherwise the player only
    // sees a cause-less death screen and blames the login - issue #11).
    notifyCombatLogDeath(user);

    // Per-IP allow/deny rules (ip-rules.conf)
    if (in.potenfyr.authcore.security.IpRules.isDenied(player.getIpAddress())) {
      AuthCoreServer.LOGGER.login("{} | address denied by ip-rules.conf", username);
      SecurityLog.log("IP_DENIED", player.getIpAddress() + " | " + username + " blocked by ip-rules.conf");
      if (AuthCoreServer.config.session.shadowBan.enabled) {
        connection.disconnect(
            in.potenfyr.authcore.compat.Compat.text(AuthCoreServer.config.session.shadowBan.disconnectReason));
        return;
      }
      AuthCoreServer.LOGGER.toKick(
          false,
          connection,
          AuthCoreServer.messages.promptUserProxyNotAllowed);
      return;
    }

    // Fast-rejoin alert (bot pattern: disconnect + reconnect within milliseconds)
    if (AuthCoreServer.config.session.rateLimit.alertOnFastRejoin
        && !in.potenfyr.authcore.security.RateLimiter.tryAcquire(
            "rejoin:" + in.potenfyr.authcore.security.RateLimiter.ipKey(player.getIpAddress()),
            1,
            AuthCoreServer.config.session.rateLimit.fastRejoinWindowMs)) {
      SecurityLog.log("FAST_REJOIN", player.getIpAddress() + " | " + username + " rejoined too fast");
      Webhook.sendEmbed(
          "Fast Rejoin Detected",
          "**" + username + "** reconnected from `" + player.getIpAddress() + "` within "
              + AuthCoreServer.config.session.rateLimit.fastRejoinWindowMs + " ms (bot pattern).",
          0xF1C40F);
    }

    // Proxy restriction. The GeoIP lookup itself runs ASYNCHRONOUSLY in User.connect (off
    // the server thread - a synchronous HTTP call here stalls the whole server for up to
    // the HTTP timeout, the "Can't keep up" killer). This path only consumes the CACHE:
    // if the async lookup has not completed yet, the proxy decision is deferred a few
    // seconds instead of blocking the server thread.
    if (!AuthCoreServer.config.session.authentication.allowProxyUsers) {
      com.google.gson.JsonObject geo = McApiManager.geoIpCached(player.getIpAddress());
      if (geo != null
          && geo.has("status")
          && "success".equalsIgnoreCase(geo.get("status").getAsString()))
        user.geoIpData = geo;

      if (user.isProxy.get()) {
        AuthCoreServer.LOGGER.toKick(
            false, connection, AuthCoreServer.messages.promptUserProxyNotAllowed);
        return;
      }

      // Data not cached yet (async lookup still running): re-check once after it had time
      // to complete instead of blocking the join on an HTTP call.
      if (McApiManager.geoIpCached(player.getIpAddress()) == null) {
        in.potenfyr.authcore.util.TaskScheduler.getInstance()
            .setTimeout(
                () -> {
                  if (joinUser == null || !joinUser.isActive || joinUser.connection != connection)
                    return;
                  com.google.gson.JsonObject geo2 = McApiManager.geoIpCached(player.getIpAddress());
                  if (geo2 != null
                      && geo2.has("status")
                      && "success".equalsIgnoreCase(geo2.get("status").getAsString()))
                    joinUser.geoIpData = geo2;
                  if (joinUser.isProxy.get())
                    AuthCoreServer.LOGGER.toKick(
                        false, connection, AuthCoreServer.messages.promptUserProxyNotAllowed);
                },
                7000L);
      }
    }

    if (trustedBedrock && !"password".equals(session.offlinePlayers) && !session.passwordLess(false)
        && !user.isRegistered.get()
        && !user.isPremium && !user.premiumDowngradePending
        && (user.authSecret == null || user.authSecret.isBlank())) {
      AuthCoreServer.LOGGER.login("{} | trusted Floodgate session, signing in", username);
      user.login(player);
      return;
    }

    if (verifiedPremium && user.premiumDowngradePending) {
      // a previous unverified session of this cached account never ended cleanly
      user.premiumDowngradePending = false;
      user.isPremium = true;
    }
    boolean autoLogin =
        session.premiumAutoLogin()
            && verifiedPremium
            && (brandNew || user.isPremium || !user.isRegistered.get());

    if (autoLogin) {
      // A brand-new account verified as premium on this join - persist the flag so future
      // joins keep auto-logging-in. An account that explicitly switched to offline-mode is
      // never upgraded here (isPremium=false and it is not brand-new).
      if (!user.isPremium) {
        user.isPremium = true;
        user.update("Online-mode verified via server authentication");
      }

      AuthCoreServer.LOGGER.login("{} | verified Java session, premium auto-login selected", username);

      // Premium auto-login players are NEVER given an auto-generated password - their stored
      // password stays null (they are not password-"registered"). They are logged in directly;
      // if they later switch to offline mode they are asked to register a password.
      AuthCoreServer.LOGGER.toUser(
          true, connection, AuthCoreServer.messages.promptUserPremiumAutoLogin);

      user.login(player);
      return;
    }

    if (verifiedPremium && "password".equals(session.playerPolicy(true)))
      AuthCoreServer.LOGGER.login("{} | verified Java session, password authentication required", username);

    // Only a successful password login may persist a downgrade.
    if (user.isPremium && !verifiedPremium && !recovery) {
      user.isPremium = false;
      user.premiumDowngradePending = true;
      AuthCoreServer.LOGGER.info(
          true,
          "{} was registered as an online-mode account but this session was not verified as "
              + "online-mode - using offline-mode authentication for this session "
              + "(register/login required).",
          user.username);
    }

    // Login intelligence: risk score + new IP/country detection (only for returning users)
    if (user.isRegistered.get()
        && AuthCoreServer.config.session.intelligence.enabled
        && !McApiManager.isPrivateAddress(player.getIpAddress())) {

      // Cache-only GeoIP read: the async lookup in User.connect populates this shortly
      // after join. A synchronous HTTP call here would stall the server thread (the
      // "Can't keep up" killer), so the country may be momentarily unavailable on the
      // very first join - the risk score simply falls back to null country.
      com.google.gson.JsonObject geo = user.geoIpData;
      String country = user.country.get();
      if (geo == null && country == null) {
        geo = McApiManager.geoIpCached(player.getIpAddress());
        if (geo != null
            && geo.has("status")
            && "success".equalsIgnoreCase(geo.get("status").getAsString()))
          user.geoIpData = geo;
        country = user.country.get();
      }

      user.riskScore = Security.RiskScore.compute(user, player.getIpAddress(), country);

      boolean newIp =
          user.lastLoginIp != null && !user.lastLoginIp.isEmpty() && !user.lastLoginIp.equals(player.getIpAddress());
      boolean newCountry =
          country != null
              && user.lastLoginCountry != null
              && !user.lastLoginCountry.isEmpty()
              && !user.lastLoginCountry.equalsIgnoreCase(country);

      if (newIp && AuthCoreServer.config.session.intelligence.alertOnNewIp) {
        SecurityLog.log(
            "NEW_IP",
            username + " logged in from a new IP: " + player.getIpAddress() + " (was " + user.lastLoginIp + ")");
        Webhook.sendEmbed(
            "New IP Login",
            "**" + username + "** logged in from a new IP `" + player.getIpAddress() + "` (was `" + user.lastLoginIp + "`)",
            0xF1C40F);
      }

      if (newCountry && AuthCoreServer.config.session.intelligence.alertOnNewCountry) {
        SecurityLog.log(
            "NEW_COUNTRY",
            username + " logged in from a new country: " + country + " (was " + user.lastLoginCountry + ")");
        Webhook.sendEmbed(
            "New Country Login (possible account sharing)",
            "**" + username + "** logged in from **" + country + "** (was " + user.lastLoginCountry + ")",
            0xE67E22);
      }

      if (newCountry && AuthCoreServer.config.session.intelligence.blockOnNewCountry) {
        SecurityLog.log("BLOCKED_NEW_COUNTRY", username + " blocked from " + country);
        if (AuthCoreServer.config.session.shadowBan.enabled) {
          // Shadow-ban: generic disconnect instead of a security message
          connection.disconnect(
              in.potenfyr.authcore.compat.Compat.text(AuthCoreServer.config.session.shadowBan.disconnectReason));
          Webhook.sendEmbed(
              "Shadow-Banned Login",
              "**" + username + "** was silently blocked from **" + country + "**.",
              0xE74C3C);
          return;
        }
        user.kick(AuthCoreServer.messages.promptUserNewCountryLoginNotAllowed);
        return;
      }

      // Network-based device fingerprint (anti account-sharing / anti account-trading)
      String fingerprint = in.potenfyr.authcore.security.Security.DeviceFingerprint.compute(player.getIpAddress(), country);
      if (user.deviceFingerprint != null
          && !user.deviceFingerprint.isEmpty()
          && !user.deviceFingerprint.equals(fingerprint)) {
        user.riskScore = Math.min(100, user.riskScore + 15);
        SecurityLog.log(
            "DEVICE_CHANGED",
            username + " logged in from a different network fingerprint (was "
                + user.deviceFingerprint + ", now " + fingerprint + ")");
        Webhook.sendEmbed(
            "Possible Account Sharing",
            "**" + username + "** logged in from a different network/device fingerprint.",
            0xE74C3C);
      }

      // Email login alert (SMTP) for new IP / new country logins
      if ((newIp || newCountry)
          && EmailSender.isEnabled()
          && AuthCoreServer.config.session.email.alertOnNewLogin
          && user.email != null) {
        EmailSender.sendAsync(
            user.email,
            "AuthCore - New login detected",
            "Hello " + username + ",\n\n"
                + "Your account was just used from:\n"
                + "  IP: " + player.getIpAddress() + "\n"
                + "  Country: " + (country != null ? country : "unknown") + "\n\n"
                + "If this was you, no action is needed. If not, contact the server staff "
                + "immediately - your account may have been compromised.");
        SecurityLog.log("EMAIL_ALERT", "login alert sent for " + username);
      }

      // finishLogin records the new origin. Doing it here would let a stranger who never logs in
      // make their own address the known one.
    }

    // Kick cooldown: the later of the plain kick cooldown and the progressive brute-force
    // cooldown. Rejected rejoins do NOT re-arm or escalate it (user.kick() would push the window
    // forward on every retry), and the remaining time is now positive (it printed "-1m 40s").
    long nowMs = System.currentTimeMillis();
    long cooldownUntil =
        Math.max(
            user.kickCooldownUntilMs,
            user.lastKickedMs > 0
                ? user.lastKickedMs + AuthCoreServer.config.session.cooldownAfterKickMs
                : 0L);
    if (cooldownUntil > nowMs) {
      AuthCoreServer.LOGGER.login("{} | rejoin cooldown | {} ms remaining", username, cooldownUntil - nowMs);
      AuthCoreServer.LOGGER.toKick(
          false,
          connection,
          AuthCoreServer.messages.promptUserCooldownAfterKickNotExpired,
          TimeManager.toDuration(Math.max(cooldownUntil - nowMs, 1000L)));
      return;
    }

    if (!recovery && user.tryResume(player, bedrock)) return;
    if (session.passwordLess(verifiedPremium) && user.verifiedAccountId != null)
      AuthCoreServer.LOGGER.login("{} | no eligible linked login. Password required", username);

    // Lobby full
    if (AuthCoreServer.config.lobby.maxLobbyUsers > 0
        && AuthCoreServer.config.lobby.maxLobbyUsers <= Lobby.users.size()) {

      AuthCoreServer.LOGGER.login("{} | lobby full | check max-lobby-users", username);
      // Not user.kick(): that would start the rejoin cooldown for a player who did nothing wrong.
      AuthCoreServer.LOGGER.toKick(false, connection, AuthCoreServer.messages.promptUserMaxLobbyUsersReached);
      return;
    }

    // Default: lock user in lobby (the crash recovery already ran right after User.connect)
    AuthCoreServer.LOGGER.login("{} | entering restricted lobby | {} required", username,
        user.isRegistered.get() ? "password login" : "registration");
    user.lobby.lock();
  }

  /**
   * Whether a joining player may enter while maintenance mode is on: a server operator (when
   * {@code bypass-operators} is set) or a holder of the LuckPerms bypass node. Runs before the
   * limbo strips OP (safe-operators), so the ops.json state is still the real one. Any failure
   * resolves to "no bypass" (fail-closed).
   */
  private static boolean bypassesMaintenance(
      net.minecraft.server.MinecraftServer server, ServerPlayer player) {
    try {
      var cfg = AuthCoreServer.config.session.maintenance;
      if (cfg.bypassOperators && server != null
          && in.potenfyr.authcore.compat.Compat.isOperator(server, player)) return true;
      return cfg.bypassPermission != null && !cfg.bypassPermission.isBlank()
          && in.potenfyr.authcore.network.McApiManager.PermissionUtil.hasNode(
              player, cfg.bypassPermission.trim());
    } catch (RuntimeException | LinkageError err) {
      return false;
    }
  }

  /**
   * Restores (and clears) a leftover limbo snapshot from an unclean shutdown.
   *
   * <p>Runs as the FIRST join step so no authentication shortcut can skip it.
   */
  private static void recoverLimboSnapshot(
      ServerPlayer player, String username, java.util.UUID uuid) {
    try {
      java.nio.file.Path snapshot = in.potenfyr.authcore.models.Lobby.snapshotFile(uuid);
      if (!java.nio.file.Files.exists(snapshot)) return;
      boolean restored = in.potenfyr.authcore.models.Lobby.restoreCrashSnapshot(player, snapshot);
      AuthCoreServer.LOGGER.warn(
          restored,
          "Crash recovery: restored pre-limbo state for {} from a leftover limbo snapshot.",
          username);
      if (restored)
        in.potenfyr.authcore.security.SecurityLog.log(
            "LIMBO_CRASH_RECOVERY",
            username + " pre-limbo state restored after an unclean shutdown");
      try {
        // Keep a snapshot that could not be restored: it is the only copy of the player's items.
        if (restored) java.nio.file.Files.deleteIfExists(snapshot);
        else java.nio.file.Files.move(snapshot,
            snapshot.resolveSibling(snapshot.getFileName() + ".bad"),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      } catch (java.io.IOException ignored) {
        // cleanup is best-effort
      }
    } catch (RuntimeException | LinkageError ignored) {
      // recovery is best-effort - a corrupt snapshot file must never block the join
    }
  }

  /**
   * Connections the SERVER disconnected (AuthCore kicks, kick-old duplicates, timeouts). Weak keys:
   * an entry can never outlive its connection even if the leave event never fires.
   */
  private static final java.util.Set<Object> SERVER_INITIATED_DISCONNECTS =
      java.util.Collections.synchronizedSet(
          java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));

  /** Players killed by the combat-log punishment, told why on their next join (bounded). */
  private static final java.util.Set<UUID> COMBAT_LOG_KILLED =
      java.util.concurrent.ConcurrentHashMap.newKeySet();

  /** Marks a connection as disconnected by the server (never a combat-log escape). */
  public static void markServerInitiatedDisconnect(Object connection) {
    if (connection != null) SERVER_INITIATED_DISCONNECTS.add(connection);
  }

  /**
   * Why a combat-tagged disconnect must NOT be punished, or null when it is a real combat log.
   *
   * <p>Killing a player is irreversible and costs them every item, so only a disconnect the player
   * chose is punished: never one the server caused (AuthCore kick, duplicate-login kick, shutdown /
   * restart), never a player who was still unauthenticated in the limbo, and never one already
   * dead (a second death on the death screen).
   */
  private static String combatLogExemption(
      ServerGamePacketListenerImpl connection, ServerPlayer player, boolean leftFromLimbo) {
    if (leftFromLimbo) return "still unauthenticated in the limbo";
    if (SERVER_INITIATED_DISCONNECTS.contains(connection)) return "disconnected by the server";
    try {
      MinecraftServer server = in.potenfyr.authcore.compat.Compat.getServer(player);
      if (server != null && !server.isRunning()) return "server shutting down";
    } catch (RuntimeException | LinkageError ignored) {
      // unknown server state - fall through
    }
    if (player == null || !(player.getHealth() > 0.0F)) return "already dead";
    return null;
  }

  /** Tells a returning player that the combat-log punishment killed them (once). */
  public static void notifyCombatLogDeath(User user) {
    if (user == null || user.uuid == null || !COMBAT_LOG_KILLED.remove(user.uuid)) return;
    try {
      AuthCoreServer.LOGGER.toUser(
          false, user.connection, AuthCoreServer.messages.promptUserKilledForCombatLog);
    } catch (RuntimeException ignored) {
      // the notice is best-effort
    }
  }

  /** Player leave handler */
  public static void onPlayerLeave(ServerGamePacketListenerImpl connection) {
    if (connection == null || in.potenfyr.authcore.integration.ModIntegrations.carpetActor(connection.player)
        || !LEFT_CONNECTIONS.add(connection)) return;
    // The dedupe marker and any packet-sequence state must never outlive the connection:
    // these sets are keyed by the connection object (a strong reference to the player/level),
    // so a missed removal leaks one entry per join for the whole server uptime.
    try {

    JOINED_CONNECTIONS.remove(connection);
    ServerPlayer player = connection.player;

    UUID uuid = player.getUUID();
    String username = player.getName().getString();
    User user = User.getUser(username, uuid);

    // Connection-identity guard FIRST. Under "kick-old" duplicate logins (and any window where two
    // connections briefly share one User), the kicked OLD connection's disconnect event can arrive
    // AFTER the new join already registered its fresh limbo: a stale teardown must not touch the
    // NEW session's state - including the per-player caches below, which are keyed by UUID and
    // would otherwise delete the new session's ClientGuard profile, map image, captcha state and
    // premium marker.
    // Retire the old socket even if another connection already owns this UUID.
    in.potenfyr.authcore.security.ClientGuard.onLeave(connection);
    boolean staleTeardown = user != null && user.connection != connection;

    if (!staleTeardown) {
      // Give back / remove any map image the player still holds BEFORE the player data is saved,
      // so a normal disconnect can never persist the temporary map.
      in.potenfyr.authcore.util.MapImageService.onPlayerLeave(player);

      // Drop any pending action captcha (the single human verification).
      in.potenfyr.authcore.security.ActionCaptcha.onLeave(player);

      // Optional integrations: drop per-player caches.
      in.potenfyr.authcore.integration.ModIntegrations.onLeave(player.getUUID());

      // Drop the per-join premium-verification marker (vanilla Mojang session authentication).
      // Only this connection's own marker: a reconnect may already have stored a new one.
      in.potenfyr.authcore.AuthCoreServer.consumePremiumVerified(
          player.getUUID(), in.potenfyr.authcore.compat.Compat.networkConnection(connection));
    }

    // Packet sequence tracking cleanup - keyed by CONNECTION, always safe to run.
    cleanupPacketTracking(connection);

    if (user != null) {

      // Drop the join-time uuid alias (see User.connect): the account must remain reachable only
      // through its canonical stored uuid once this session is gone. Skipped for a stale leave -
      // a stale connection sharing the drifted uuid would drop the NEW session's alias.
      if (!staleTeardown) {
        user.endSession();
        user.releaseJoinUuid(uuid);
        user.passwordRecovery = false;
      }

      // An unverified session under an online-mode account's name ended without a password
      // login: the account is still online-mode (see User.premiumDowngradePending).
      if (!staleTeardown && user.premiumDowngradePending) {
        user.premiumDowngradePending = false;
        user.isPremium = true;
      }

      // Captured BEFORE the unlock below: a player who was still unauthenticated never took part in
      // this session's gameplay and can never be a combat logger.
      final boolean leftFromLimbo = user.isInLobby.get();

      if (user.isInLobby.get()) {
        if (staleTeardown) {
          AuthCoreServer.LOGGER.debug(
              false,
              "{} | stale leave of an old connection ignored for limbo teardown "
                  + "(new session already owns the user)",
              username);
        } else {
          user.lobby.unlock();
        }
      }
      if (staleTeardown) return;

      user.isActive = false;
      in.potenfyr.authcore.network.RedisManager.releaseSession(user.uuid);
      // The password proof belongs to this connection only (and must not pin it in memory).
      user.passwordProvenOn = null;

      // Tell other mods / the proxy that this player is no longer authenticated
      in.potenfyr.authcore.network.AuthInterop.broadcast(player, false);

      final long lastCombat = user.lastCombatDetectMs;
      user.isInCombatPenalty =
          user.lastCombatDetectMs > 0
              && AuthCoreServer.config.session.combatTimeout > 0
              && ((System.currentTimeMillis() - user.lastCombatDetectMs)
                  < AuthCoreServer.config.session.combatTimeout);
      // The combat window belongs to THIS session only - it must never carry over into the next one
      // (a quick rejoin + leave used to punish the player a second time for the same fight).
      user.lastCombatDetectMs = 0;

      // Combat-log punishment: kill players who CHOSE to disconnect while still in combat.
      if (user.isInCombatPenalty && AuthCoreServer.config.session.combatLog.enabled) {
        String exemption = combatLogExemption(connection, player, leftFromLimbo);
        if (exemption != null) {
          AuthCoreServer.LOGGER.info(
              true,
              "{} left during combat but was not punished ({}).",
              user.username,
              exemption);
        } else {
          SecurityLog.log("COMBAT_LOGOUT", user.username + " disconnected during combat");
          if (AuthCoreServer.config.session.combatLog.killOnDisconnect) {
            boolean killed = false;
            try {
              killed = in.potenfyr.authcore.compat.Compat.kill(player);
            } catch (RuntimeException | LinkageError err) {
              AuthCoreServer.LOGGER.debug(false, "Failed to kill combat-logger:", err);
            }
            if (killed) {
              // INFO on purpose (issue #11): the death happens while the player is disconnecting,
              // so on the next join they only see a death screen without a cause. This line and
              // the join notice are the only trace of WHY.
              AuthCoreServer.LOGGER.info(
                  true,
                  "{} was killed for combat-logging (disconnected {} ms after combat).",
                  user.username,
                  String.valueOf(System.currentTimeMillis() - lastCombat));
              COMBAT_LOG_KILLED.add(uuid);
              if (COMBAT_LOG_KILLED.size() > 10_000) COMBAT_LOG_KILLED.clear();
              Webhook.send(":skull: **" + user.username + "** was killed for combat-logging.");
            } else {
              AuthCoreServer.LOGGER.warn(
                  false,
                  "{} combat-logged, but this runtime offers no safe kill path - not punished.",
                  user.username);
            }
          }
        }
      }

      user.update("Player Leave Cache");
      if (user.connection == connection) user.connection = null;
    }
    } finally {
      LEFT_CONNECTIONS.remove(connection);
      PACKET_SEQUENCES.remove(connection);
      SERVER_INITIATED_DISCONNECTS.remove(connection);
    }
  }

  /** Server tick handler */
  public static void onEndServerTick(MinecraftServer server) {
    if (server != null) {
      AuthCoreServer.server = server;
      if (!AuthCoreServer.isServerDetected()) {
        AuthCoreServer.detectServerOnlineMode(in.potenfyr.authcore.compat.Compat.serverUsesAuthentication(server));
      }
    }

    TpsManager.onTick();
    TaskScheduler.getInstance().onTick();

    // Post-restore fall-safety windows (issue #11): pin the fall distance and re-land a player the
    // limbo restore could not place on safe ground.
    Lobby.tickRestoreGuards(server);

    // Action captcha progress measurement (per-tick physical task verification).
    in.potenfyr.authcore.security.ActionCaptcha.tickAll();

    // ClientGuard: ghost/settings watchdogs and the risk decision matrix.
    in.potenfyr.authcore.security.ClientGuard.tick(server);

    // Packet sequence validation: prune stale entries (connections that disconnected without
    // triggering the leave handler, e.g. network timeout during login).
    if (!PACKET_SEQUENCES.isEmpty()) {
      PACKET_SEQUENCES.entrySet().removeIf(e -> {
        PacketSequence seq = e.getValue();
        return seq == null || seq.isExpired();
      });
    }

    // Limbo re-assert guards (fallbacks for environments where mixins cannot apply):
    // - re-apply the lobby blindness/invisibility effects if a lobby player lost them
    // - revoke the flying ability / elytra glide every tick (fly hacks)
    // - zero upward velocity + re-anchor vertically drifting players (vertical fly hacks)
    // - teleport lobby players back when movement is disabled and they drifted
    // NOTE: no periodic inventory force-close here - the client treats a container-close
    // packet as "close the current screen", which would snap the CHAT window shut and make
    // /register / /login unusable. The inventory is fully protected by the click guards
    // (every click blocked + close-on-first-click).
    if (AuthCoreServer.config != null && !Lobby.users.isEmpty()) {
      boolean invisible = AuthCoreServer.config.lobby.invisibleUnauthorized;
      boolean blind = AuthCoreServer.config.lobby.applyBlindnessEffect;
      boolean noMove = !AuthCoreServer.config.lobby.allowMovement;

      long fingerprintNow = System.currentTimeMillis();
      for (Lobby lobby : new java.util.ArrayList<>(Lobby.users.values())) {
        User u = lobby.user;
        if (u == null || !u.isActive || u.player.get() == null) continue;
        u.checkPendingFingerprint(fingerprintNow);
        if (!u.isInLobby.get()) continue;
        ServerPlayer p = u.player.get();

        // Dead-on-join players who respawned inside the limbo (fallback for the packet hook):
        // record the respawn point before the anchor guard below moves the new entity.
        lobby.onRespawnInLimbo(p);

        // Fly/elytra bypass guards - apply to EVERY lobby player, even when basic movement
        // is allowed: flight is never part of the lobby's allowed movement. Hack clients
        // that set the flying ability or started a glide are snapped back next tick (the
        // move-cancel mixin keeps the server entity anchored in the meantime).
        net.minecraft.world.entity.player.Abilities abilities =
            in.potenfyr.authcore.compat.Compat.getAbilities(p);
        if (abilities != null && abilities.flying) abilities.flying = false;
        if (p.isFallFlying()) in.potenfyr.authcore.compat.Compat.stopFallFlying(p);

        // Vertical fly watchdog: with movement fully disabled the server entity must never
        // climb. Zero any upward velocity and re-anchor the player the moment the server
        // position drifts off the lobby anchor on ANY axis (packet-level hacks that slip
        // past the move-cancel are corrected here, and the client gets snapped back).
        if (noMove) {
          if (p.getDeltaMovement().y > 0.2) {
            p.setDeltaMovement(p.getDeltaMovement().multiply(1.0, 0.0, 1.0));
            in.potenfyr.authcore.security.SecurityLog.log(
                "LIMBO_VERTICAL_FLIGHT",
                u.username + " vertical velocity detected in limbo - velocity zeroed");
            lobby.teleportBack();
          }
          // Tight 0.25-block anchor: on runtimes without the movement-cancel mixin
          // (Fabric/Forge 1.16-1.21 without a mixin refmap) this per-tick re-assert is
          // the ONLY server-side lock - a loose radius there lets the player visibly
          // walk up to a full block before the snap-back.
          if (lobby.isFarFromLobbyPos(p.getX(), p.getY(), p.getZ(), 0.25))
            lobby.handleTeleport();
        }

        /*? if >= 1.20.5 && < 26.1 && !forge {*/
        Lobby.ensureLimboEffects(p, invisible, blind);
        /*?} else {*/
        /*if (invisible && !p.isInvisible())
          Lobby.applyLimboEffect(
              p,
              new net.minecraft.world.effect.MobEffectInstance(
                  net.minecraft.world.effect.MobEffects.INVISIBILITY,
                  Integer.MAX_VALUE,
                  1,
                  false,
                  false));
        if (blind && p.getActiveEffects().stream().noneMatch(
            e -> e.getEffect() == net.minecraft.world.effect.MobEffects.BLINDNESS))
          Lobby.applyLimboEffect(
              p,
              new net.minecraft.world.effect.MobEffectInstance(
                  net.minecraft.world.effect.MobEffects.BLINDNESS,
                  Integer.MAX_VALUE,
                  1,
                  false,
                  false));
        *//*?}*/
      }
    }
  }
}
