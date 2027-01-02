package in.potenfyr.authcore.api;

import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.security.Encrypter;
import org.jetbrains.annotations.Nullable;

/**
 * Public API for other mods and server scripts to integrate with AuthCore.
 *
 * <p>All methods are safe to call from the server thread. Use {@link #isEnabled()} to verify the
 * mod and its configuration are fully initialized.
 *
 * <pre>{@code
 * if (AuthCoreApi.isAuthenticated(player)) openMenu(player);
 * }</pre>
 */
public final class AuthCoreApi {

  private AuthCoreApi() {}

  /** Whether AuthCore finished initializing (config + database loaded). */
  public static boolean isEnabled() {
    return AuthCoreServer.config != null && AuthCoreServer.messages != null;
  }

  /** Returns the cached {@link User} for a UUID, or {@code null}. */
  public static @Nullable User getUser(UUID uuid) {
    return uuid == null ? null : User.users.get(uuid);
  }

  /** Returns the cached {@link User} for a username (case-insensitive), or {@code null}. */
  public static @Nullable User getUser(String username) {
    return User.getUserByUsername(username);
  }

  /** Whether the account exists in the cache (registered or merely seen). */
  public static boolean exists(UUID uuid) {
    return getUser(uuid) != null;
  }

  /** Whether the account has a password set (is registered). */
  public static boolean isRegistered(UUID uuid) {
    User user = getUser(uuid);
    return user != null && user.isRegistered.get();
  }

  /** Whether the player is currently authenticated on this server. */
  public static boolean isAuthenticated(UUID uuid) {
    User user = getUser(uuid);
    ServerPlayer current = user == null ? null : user.player.get();
    return current != null && uuid.equals(current.getUUID()) && isAuthenticated(current);
  }

  /** Checks the current connection, including when two players share a UUID during reconnect. */
  public static boolean isAuthenticated(ServerPlayer player) {
    if (player == null) return false;
    User user = getUser(player.getUUID());
    return user != null && user.player.get() == player && user.isAuthenticated.get();
  }

  public static boolean isVerifiedOnline(ServerPlayer player) {
    if (player == null) return false;
    User user = getUser(player.getUUID());
    return user != null && user.verifiedThisJoin && user.player.get() == player && user.isAuthenticated.get();
  }

  private static final java.util.List<java.util.function.BiConsumer<ServerPlayer, User.SessionState>>
      listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

  /** Close the returned subscription when the consuming mod stops. */
  public static AutoCloseable onSessionChange(java.util.function.BiConsumer<ServerPlayer, User.SessionState> listener) {
    listeners.add(java.util.Objects.requireNonNull(listener));
    return () -> listeners.remove(listener);
  }

  public static void notifySession(ServerPlayer player, User.SessionState state) {
    for (var listener : listeners) {
      try {
        listener.accept(player, state);
      } catch (RuntimeException | LinkageError err) {
        AuthCoreServer.LOGGER.warn(false, "AuthCore session listener failed: {}", err.getClass().getName());
      }
    }
  }

  /** Whether the player is currently restricted in the auth lobby (limbo). */
  public static boolean isInLobby(UUID uuid) {
    User user = getUser(uuid);
    return user != null && user.isInLobby.get();
  }

  /** Whether the account is locked after too many failed logins. */
  public static boolean isLocked(UUID uuid) {
    User user = getUser(uuid);
    return user != null && user.isLocked();
  }

  /** The account's last computed login risk score (0-100). */
  public static int getRiskScore(UUID uuid) {
    User user = getUser(uuid);
    return user == null ? 100 : user.riskScore;
  }

  /** Whether the player's UUID belongs to a premium (online-mode) account. */
  public static boolean isPremium(UUID uuid) {
    User user = getUser(uuid);
    return user != null && uuid.equals(user.uuid) && user.isPremium && !user.passwordRecovery;
  }

  /**
   * Verifies a password against the stored hash.
   *
   * @return {@code true} if the password matches
   */
  public static boolean verifyPassword(UUID uuid, String password) {
    User user = getUser(uuid);
    return user != null
        && user.isRegistered.get()
        && Encrypter.verify(password, user.password, user.passwordEncryption);
  }

  /**
   * Registers a new account with the given password. If the account already exists, this is a
   * no-op that returns {@code false}.
   *
   * @return {@code true} if the account was created
   */
  public static boolean register(UUID uuid, String username, String password) {
    if ((AuthCoreServer.server != null && !onServerThread()) || !isEnabled() || uuid == null || !in.potenfyr.authcore.util.Sanitizer.isSafeUsername(username)
        || AuthCoreServer.config.session.reservePremiumNames()
        || (AuthCoreServer.config.session.authentication.floodgateAutoLogin && username.startsWith("."))) return false;
    try {
      if (User.forJoin(username, uuid) != null) return false;
    } catch (java.sql.SQLException unavailable) {
      return false;
    }

    if (password == null || password.isBlank()
        || in.potenfyr.authcore.security.Security.Password.validate(password)
            != in.potenfyr.authcore.security.Security.Password.PolicyViolation.NONE) return false;
    String algorithm = Encrypter.newCredentialAlgorithm(AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
    String hash = Encrypter.hash(algorithm, password);
    if (hash == null || hash.isBlank()) return false;
    User user = new User(uuid, username, System.currentTimeMillis(), false);
    user.registerHashed(null, algorithm, hash);
    return user.password != null;
  }

  /**
   * Authenticates the account in memory (without checking the password). Equivalent to a
   * successful login.
   *
   * @return {@code true} if the account was found
   */
  public static boolean login(UUID uuid) {
    User user = getUser(uuid);
    var connection = user == null ? null : user.connection;
    if (connection == null || !user.isActive) return false;
    if (!onServerThread()) {
      // Session mutations (unlock -> restore -> teleport) belong to the server thread. A plugin
      // calling this from an async task would otherwise touch player state concurrently.
      in.potenfyr.authcore.util.TaskScheduler.getInstance().setTimeout(() -> {
          if (user.isActive && user.connection == connection && getUser(uuid) == user) user.login(connection.player);
        }, 0L);
      return true;
    }
    user.login(playerOf(user));
    return user.isAuthenticated.get();
  }

  /** Ends the active session of the account. */
  public static boolean logout(UUID uuid) {
    User user = getUser(uuid);
    if (user == null) return false;
    if (!onServerThread()) {
      in.potenfyr.authcore.util.TaskScheduler.getInstance().setTimeout(() -> logout(uuid), 0L);
      return true;
    }
    user.logout(AuthCoreServer.messages.promptUserSessionExpired);
    return true;
  }

  /** Kicks the player from the server with a custom reason. */
  public static boolean kickPlayer(UUID uuid, String reason) {
    User user = getUser(uuid);
    var connection = user == null ? null : user.connection;
    if (connection == null || !user.isActive) return false;
    if (!onServerThread()) {
      in.potenfyr.authcore.util.TaskScheduler.getInstance()
          .setTimeout(() -> {
              if (user.isActive && user.connection == connection && getUser(uuid) == user)
                connection.disconnect(in.potenfyr.authcore.compat.Compat.text(reason));
            }, 0L);
      return true;
    }

    connection.disconnect(in.potenfyr.authcore.compat.Compat.text(reason));
    return true;
  }

  /**
   * Whether the caller already runs on the server thread.
   *
   * <p>The public API can be called from any thread (other plugins, async tasks). Player/session
   * mutations - login/unlock/restore/teleport/kick - must run on the server thread, so those
   * methods hop onto it instead of mutating state concurrently.
   */
  private static boolean onServerThread() {
    net.minecraft.server.MinecraftServer server = AuthCoreServer.server;
    if (server == null) return false;
    try {
      return server.isSameThread();
    } catch (RuntimeException ignored) {
      return false;
    }
  }

  /** Sends a chat message to the player. */
  public static boolean sendMessage(UUID uuid, String message) {
    User user = getUser(uuid);
    ServerPlayer current = user == null ? null : user.player.get();
    if (current == null || !user.isActive) return false;

    in.potenfyr.authcore.compat.Compat.sendMessage(current, in.potenfyr.authcore.compat.Compat.text(message), false);
    return true;
  }

  /** Deletes the account from the database and cache. */
  public static boolean deleteAccount(UUID uuid) {
    User user = getUser(uuid);
    if (user == null) return false;
    if (AuthCoreServer.server != null && !onServerThread()) return false;
    if (user.isActive) user.kick(AuthCoreServer.messages.promptUserDataDeleted, "API");
    user.delete("Deleted via AuthCoreApi", true);
    return true;
  }

  /** Fetches the online player entity for the user, if present. */
  private static @Nullable ServerPlayer playerOf(User user) {
    try {
      return user.player.get();
    } catch (Exception err) {
      return null;
    }
  }
}
