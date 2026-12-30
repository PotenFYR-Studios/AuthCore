package in.potenfyr.authcore.command;

import in.potenfyr.authcore.network.Webhook;
import in.potenfyr.authcore.security.SecurityLog;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.string;
import static in.potenfyr.authcore.command.CommandTree.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import java.util.UUID;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.network.McApiManager;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.util.TimeManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Handles the `/register` command for registering new players on the server. This command allows
 * players to register with a password and optionally confirm it.
 */
public class Register {

  /**
   * Registers the `/register (password) (confirm-password)` command with the provided dispatcher.
   *
   * @param dispatcher The command dispatcher to load the command with. This allows the server to
   *     recognize and handle the `/register` command.
   */
  public static void load(CommandDispatcher<CommandSourceStack> dispatcher) {
    var root = dispatcher.register(
        literal("register")
            .requires(CommandTree.require(CommandVisibility::canRegister))
            .then(
                argument("password", string())
                    .executes(
                        ctx ->
                            registerCommand(
                                ctx.getSource(), getString(ctx, "password"), null, null))
                    .then(
                        argument("confirm-password", string())
                            .requires(CommandTree.require(
                                ctx ->
                                    AuthCoreServer.config
                                        .session
                                        .authentication
                                        .registerPasswordConfirmation))
                            .executes(
                                ctx ->
                                    registerCommand(
                                        ctx.getSource(),
                                        getString(ctx, "password"),
                                        getString(ctx, "confirm-password"),
                                        null))
                            .then(
                                // Add the "2fa-code" argument to the command.
                                argument("2fa-code", string())
                                    .executes(
                                        ctx ->
                                            registerCommand(
                                                ctx.getSource(),
                                                getString(ctx, "password"),
                                                getString(ctx, "confirm-password"),
                                                getString(ctx, "2fa-code")))))
                    .then(
                        // Both arguments parse strings. Only one may consume the second value.
                        argument("2fa-code", string())
                            .requires(CommandTree.require(
                                ctx -> !AuthCoreServer.config.session.authentication.registerPasswordConfirmation))
                            .executes(
                                ctx ->
                                    registerCommand(
                                        ctx.getSource(),
                                        getString(ctx, "password"),
                                        null,
                                        getString(ctx, "2fa-code"))))));
    // State guard: run only in the right state, otherwise explain why (see CommandVisibility).
    CommandTree.guardExecution(root, CommandVisibility.REGISTER);
    CommandTree.shortAlias(dispatcher, "reg", root);
  }

  /**
   * Executes the `/register` command logic.
   *
   * @param source The source of the command, typically the player executing it.
   * @param password The password provided by the player.
   * @param confirmPassword The confirmation password provided by the player (nullable).
   * @param authCode The 2fa code provided by the player.
   * @return An integer result indicating the outcome of the command execution.
   */
  private static int registerCommand(
      CommandSourceStack source,
      @NotNull String password,
      @Nullable String confirmPassword,
      String authCode) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player == null)
        return AuthCoreServer.LOGGER.info(0, "This command can't be executed from console!");

      // Command cooldown (anti-spam)
      if (!in.potenfyr.authcore.security.RateLimiter.tryAcquire(
          "cmd:register:" + player.getUUID(),
          1,
          AuthCoreServer.config.session.rateLimit.commandCooldownMs))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");

      AuthCoreServer.LOGGER.debug(
          0, "{} used '/register' command in the Server!", player.getName().getString());

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      // Handle cases where the user data is not found or the user is already registered.
      if (user == null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserInvalidCredentials);

      if (user.isRegistered.get())
        return AuthCoreServer.LOGGER.toUser(
            0, player.connection, AuthCoreServer.messages.promptUserAlreadyRegistered);

      // Defense in depth: re-verify the command prerequisites at execution time
      if (!user.inLimbo(player))
        return AuthCoreServer.LOGGER.toUser(
            0, player.connection, AuthCoreServer.messages.promptUserAlreadyRegistered);

      if (!user.enrollmentAllowed(player))
        return AuthCoreServer.LOGGER.toUser(
            0, player.connection, AuthCoreServer.messages.promptInvitationRequired);

      // Account lock check (persistent auto-lock after repeated failed logins)
      if (AuthCoreServer.config.session.accountLock.enabled && user.isLocked()) {
        long remainingMs = user.lockUntilMs - System.currentTimeMillis();
        return AuthCoreServer.LOGGER.toUser(
            1,
            player.connection,
            AuthCoreServer.messages.promptUserAccountLocked,
            TimeManager.toDuration(Math.max(remainingMs, 1000)));
      }

      // Mass-registration penalty: this IP was flagged as a registration farm.
      // client-guard.allowed-name-regex (read nowhere before): applied to NEW registrations only,
      // so existing accounts with older/shorter names are never locked out. Bedrock (Floodgate)
      // names carry their own prefix and are exempt.
      if (!isNameAllowed(username, uuid))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserNameNotAllowed);

      if (in.potenfyr.authcore.security.AuthIntelligence.isRegistrationBlocked(player.getIpAddress()))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserInvalidCredentials);

      // Validate the password and load the user if valid.
      if (checkPassword(player, password, confirmPassword)) {

        // 2FA at registration applies ONLY to re-registering an account that already has a
        // TOTP secret (e.g. after admin deletion + same-name rejoin). A FRESH account has no
        // secret yet (it is generated after registration), so demanding a code there would
        // make registration impossible. Mirrors the mfaConfigured pattern of /login.
        boolean mfaConfigured =
            AuthCoreServer.config.session.authentication.allowTOTPSupport
                && user.authSecret != null
                && !user.authSecret.isBlank();
        if (mfaConfigured && (authCode == null || authCode.isBlank()))
          return AuthCoreServer.LOGGER.toUser(
              1, player.connection, AuthCoreServer.messages.promptUserMissing2faCode);
        if (mfaConfigured) {
          // Same budget, replay protection and lockout as /login: this path used the plain
          // verify() with only the 1 s command cooldown - an unlimited 2FA guessing oracle for
          // any account that still carried a TOTP secret.
          if (!in.potenfyr.authcore.security.RateLimiter.tryMfa(player.getIpAddress(), user.uuid))
            return AuthCoreServer.LOGGER.toUser(
                1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "one minute");
          if (!Security.TOTPManager.verifyOnce(user.uuid, authCode, user.authSecret)) {
            in.potenfyr.authcore.security.AuthIntelligence.recordFailed2fa(
                user.uuid, username, player.getIpAddress());
            user.failed2faAttempts++;
            if (user.failed2faAttempts >= 5) {
              user.failed2faAttempts = 0;
              in.potenfyr.authcore.security.SecurityLog.log(
                  "2FA_LOCKOUT", username + " | repeated wrong 2FA codes on /register");
              if (AuthCoreServer.config.session.accountLock.enabled)
                user.lock(AuthCoreServer.config.session.accountLock.lockDurationMs);
              return AuthCoreServer.LOGGER.toKick(
                  1,
                  player.connection,
                  AuthCoreServer.messages.promptUserExceededLoginAttempts,
                  5,
                  TimeManager.toDuration(AuthCoreServer.config.session.accountLock.lockDurationMs));
            }
            return AuthCoreServer.LOGGER.toUser(
                1, player.connection, AuthCoreServer.messages.promptUserWrong2faCode);
          }
          user.failed2faAttempts = 0;
        }

        // The memory-hard hash (Argon2id: 64 MiB, 3 passes) ran on the server thread: a handful
        // of fresh bots spamming /register stalled every tick. Hash on the IO pool, then apply
        // on the server thread after re-validating the limbo state (the player may have left,
        // or a second /register may have raced this one).
        final net.minecraft.server.MinecraftServer server =
            in.potenfyr.authcore.compat.Compat.getServer(player);
        boolean checkName = AuthCoreServer.config.session.authentication.reservePremiumNames
            && !user.verifiedThisJoin && !McApiManager.isBedrockPlayer(uuid);
        if (server != null) {
          if (!user.passwordCheckInFlight.compareAndSet(false, true))
            return AuthCoreServer.LOGGER.toUser(
                1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
          if (!Login.VERIFY_PERMITS.tryAcquire()) {
            user.passwordCheckInFlight.set(false);
            return AuthCoreServer.LOGGER.toUser(
                1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
          }
          final String algorithm =
              in.potenfyr.authcore.security.Encrypter.newCredentialAlgorithm(
                  AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
          try {
            AuthCoreServer.IO_EXECUTOR.execute(
                () -> {
                  var status = checkName ? McApiManager.checkJavaName(username) : McApiManager.NameStatus.AVAILABLE;
                  String hash = null;
                  try {
                    if (status == McApiManager.NameStatus.AVAILABLE)
                      hash = in.potenfyr.authcore.security.Encrypter.hash(algorithm, password);
                  } catch (Throwable err) {
                    AuthCoreServer.LOGGER.debug(false, "Password hashing failed:", err);
                  } finally {
                    Login.VERIFY_PERMITS.release();
                  }
                  final String computed = hash;
                  server.execute(
                      () -> {
                        try {
                          if (!user.inLimbo(player) || user.isRegistered.get()) return;
                          if (status != McApiManager.NameStatus.AVAILABLE) {
                            in.potenfyr.authcore.security.SecurityLog.log("NAME_" + status, username);
                            if (status == McApiManager.NameStatus.RESERVED)
                              AuthCoreServer.LOGGER.toKick(false, player.connection, AuthCoreServer.messages.promptUserPremiumSessionUnverified);
                            else AuthCoreServer.LOGGER.toUser(false, player.connection, AuthCoreServer.messages.promptUserNameLookupUnavailable);
                            return;
                          }
                          completeRegistration(user, player, username, algorithm, computed);
                        } catch (Exception err) {
                          AuthCoreServer.LOGGER.error(0, "Faced Error in '/register' Command: ", err);
                        } finally {
                          user.passwordCheckInFlight.set(false);
                        }
                      });
                });
          } catch (java.util.concurrent.RejectedExecutionException busy) {
            Login.VERIFY_PERMITS.release();
            user.passwordCheckInFlight.set(false);
            return AuthCoreServer.LOGGER.toUser(
                1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
          }
          return 1;
        }

        if (checkName) return AuthCoreServer.LOGGER.toUser(0, player.connection, AuthCoreServer.messages.promptUserNameLookupUnavailable);
        // No server handle (cannot happen for a live player): hash inline.
        String algorithm =
            in.potenfyr.authcore.security.Encrypter.newCredentialAlgorithm(
                AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
        completeRegistration(
            user, player, username, algorithm,
            in.potenfyr.authcore.security.Encrypter.hash(algorithm, password));
        return 1;
      }

      return 0;
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/register' Command: ", err);
    }
  }

  /** Applies a computed registration hash (server thread). */
  private static void completeRegistration(
      User user, ServerPlayer player, String username, String algorithm, String hash) {
    if (hash == null) {
      AuthCoreServer.LOGGER.error(
          false, "Failed to hash the password for '{}' with algorithm '{}'!", username, algorithm);
      AuthCoreServer.LOGGER.toUser(
          1, player.connection, AuthCoreServer.messages.promptUserPasswordIsBlank);
      return;
    }

    if (!user.enrollmentAllowed(player)) {
      AuthCoreServer.LOGGER.toUser(0, player.connection, AuthCoreServer.messages.promptInvitationRequired);
      return;
    }
    if (!user.allowRegistrationAddress(player.getIpAddress())) {
      AuthCoreServer.LOGGER.toUser(0, player.connection, AuthCoreServer.messages.promptUserRegistrationLimit);
      return;
    }
    user.registerHashed(player, algorithm, hash);
    if (!user.isRegistered.get()) return;
    user.passwordProvenOn = player.connection;
    AuthCoreServer.LOGGER.debug(
        1, "{} has been registered to the Server!", player.getName().getString());
    AuthCoreServer.LOGGER.toUser(
        1, player.connection, AuthCoreServer.messages.promptUserRegisteredSuccessfully);

    AuthCoreServer.LOGGER.debug(
        false,
        "{} | /register completed from {} (2FA configured: {})",
        username,
        player.getIpAddress(),
        AuthCoreServer.config.session.authentication.allowTOTPSupport);

    // authentication.auto-luck-perms-group: give newly registered accounts their group.
    String autoGroup = AuthCoreServer.config.session.authentication.autoLuckPermsGroup;
    if (user.isRegistered.get() && autoGroup != null && !autoGroup.isBlank())
      McApiManager.PermissionUtil.addGroup(user.uuid, autoGroup);

    if (AuthCoreServer.config.session.security.auditRegistration)
      in.potenfyr.authcore.security.SecurityLog.log("REGISTER", username);
    in.potenfyr.authcore.security.AuthIntelligence.recordRegistration(username, player.getIpAddress());
    in.potenfyr.authcore.network.Webhook.sendRegistration(
        ":white_check_mark: **" + username + "** registered on the server.");
  }

  private static volatile String cachedNameRegex;
  private static volatile java.util.regex.Pattern cachedNamePattern;

  /** Whether the name satisfies client-guard.allowed-name-regex (empty / invalid = allowed). */
  static boolean isNameAllowed(String username, UUID uuid) {
    if (username == null) return false;
    String regex = AuthCoreServer.config.session.clientGuard.allowedNameRegex;
    if (regex == null || regex.isBlank()) return true;
    if (McApiManager.isBedrockPlayer(uuid)) return true;
    java.util.regex.Pattern pattern = cachedNamePattern;
    if (pattern == null || !regex.equals(cachedNameRegex)) {
      try {
        pattern = java.util.regex.Pattern.compile(regex);
      } catch (java.util.regex.PatternSyntaxException invalid) {
        AuthCoreServer.LOGGER.warn(
            false, "client-guard.allowed-name-regex is not a valid regex - ignored: {}", regex);
        return true;
      }
      cachedNamePattern = pattern;
      cachedNameRegex = regex;
    }
    return pattern.matcher(username).matches();
  }

  /**
   * Validates the password and confirmation password (if required).
   *
   * @param player The player attempting to load.
   * @param password The password provided by the player.
   * @param confirmPassword The confirmation password provided by the player (nullable).
   * @return True if the password is valid, false otherwise.
   */
  private static boolean checkPassword(
      @NotNull ServerPlayer player,
      @NotNull String password,
      @Nullable String confirmPassword) {
    if (StringUtils.isBlank(password))
      return AuthCoreServer.LOGGER.toUser(
          false, player.connection, AuthCoreServer.messages.promptUserPasswordIsBlank);
    else if (AuthCoreServer.config.session.authentication.registerPasswordConfirmation
        && StringUtils.isBlank(confirmPassword))
      return AuthCoreServer.LOGGER.toUser(
          false, player.connection, AuthCoreServer.messages.promptUserConfirmPasswordIsBlank);
    else if (AuthCoreServer.config.session.authentication.registerPasswordConfirmation
        && !password.equals(confirmPassword))
      return AuthCoreServer.LOGGER.toUser(
          false, player.connection, AuthCoreServer.messages.promptUserPasswordDoesNotMatch);
    else return (Security.Password.check(player, password));
  }
}
