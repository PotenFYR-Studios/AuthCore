package in.potenfyr.authcore.command;


import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.string;
import static in.potenfyr.authcore.command.CommandTree.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.CommandDispatcher;
import java.util.UUID;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.util.TimeManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import in.potenfyr.authcore.network.EmailSender;
import in.potenfyr.authcore.network.McApiManager;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.security.SecurityLog;
import in.potenfyr.authcore.network.Webhook;
import org.jetbrains.annotations.NotNull;

/** Handles the `/login` command for players to authenticate themselves on the server. */
public class Login {

  /**
   * Registers the `/login` command with the provided command dispatcher.
   *
   * @param dispatcher The command dispatcher to load the command with.
   */
  public static void load(CommandDispatcher<CommandSourceStack> dispatcher) {
    var root = dispatcher.register(
        literal("login")
            .requires(CommandTree.require(CommandVisibility::canLogin))
            .then(
                // Add the "password" argument to the command.
                argument("password", string())
                    .executes(ctx -> execute(ctx.getSource(), getString(ctx, "password"), null))
                    .then(
                        // Add the "2fa-code" argument to the command.
                        argument("2fa-code", string())
                            .executes(
                                ctx ->
                                    execute(
                                        ctx.getSource(),
                                        getString(ctx, "password"),
                                        getString(ctx, "2fa-code"))))));
    CommandTree.guardExecution(root, CommandVisibility.LOGIN);
    CommandTree.shortAlias(dispatcher, "l", root);
  }

  /**
   * Executes the `/login` command logic.
   *
   * @param source The source of the command, typically the player executing it.
   * @param password The password provided by the player.
   * @param authCode The 2fa code provided by the player.
   * @return An integer result indicating the outcome of the command execution.
   */
  private static int execute(
      CommandSourceStack source, @NotNull String password, String authCode) {
    try {
      // Retrieve the player executing the command.
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player == null)
        return AuthCoreServer.LOGGER.info(0, "This command can't be executed from console!");

      // Command cooldown (anti-spam)
      if (!in.potenfyr.authcore.security.RateLimiter.tryAcquire(
          "cmd:login:" + player.getUUID(),
          1,
          AuthCoreServer.config.session.rateLimit.commandCooldownMs))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");

      // Log the usage of the `/login` command.
      AuthCoreServer.LOGGER.login("{} | /login received", player.getName().getString());

      // Retrieve the user data associated with the player.
      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      // Handle the case where the user data is not found. A generic error is shown instead of
      // revealing whether the account exists (prevents username enumeration).
      if (user == null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserInvalidCredentials);

      // Defense in depth: re-verify the command prerequisites at execution time (the
      // requires() predicate may have been evaluated earlier or bypassed)
      if (!user.inLimbo(player))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserAlreadyRegistered);

      AuthCoreServer.LOGGER.login("{} | checking login eligibility | previous failures={}", username, user.loginAttempts);

      // Account lock check (persistent auto-lock after repeated failures)
      if (AuthCoreServer.config.session.accountLock.enabled && user.isLocked()) {
        long remainingMs = user.lockUntilMs - System.currentTimeMillis();
        AuthCoreServer.LOGGER.debug(
            false, "{} | /login blocked - account locked ({} left)", username, TimeManager.toDuration(Math.max(remainingMs, 1000)));
        SecurityLog.log(
            "LOGIN_LOCKED",
            username + " tried to login while locked (" + TimeManager.toDuration(remainingMs) + " left)");
        return AuthCoreServer.LOGGER.toUser(
            1,
            player.connection,
            AuthCoreServer.messages.promptUserAccountLocked,
            TimeManager.toDuration(Math.max(remainingMs, 1000)));
      }

      // Login-flood penalty of this address (armed by AuthIntelligence after too many failed
      // logins): refuse BEFORE spending a hash. The same generic cooldown text as every other
      // throttle, so the reply tells a guesser nothing about the account.
      long floodBlockMs =
          in.potenfyr.authcore.security.AuthIntelligence.loginBlockRemainingMs(
              player.getIpAddress());
      if (floodBlockMs > 0)
        return AuthCoreServer.LOGGER.toUser(
            1,
            player.connection,
            AuthCoreServer.messages.promptUserCommandCooldown,
            TimeManager.toDuration(Math.max(floodBlockMs, 1000)));

      // Failure budget already spent (e.g. max-login-attempts was lowered by a reload): punish
      // BEFORE spending another hash. Failures are counted only when a password check actually
      // fails (finishLogin) - a locked/cooldown/in-flight rejection is not a guess.
      if (user.loginAttempts >= Math.max(1, AuthCoreServer.config.session.authentication.maxLoginAttempts)) {
        AuthCoreServer.LOGGER.debug(
            false,
            "{} | /login brute-force limit reached ({} attempts) - kicking",
            username,
            user.loginAttempts);
        return handleBruteForce(user, player);
      } else if (!user.isRegistered.get())
        // Inform the user if they are not registered.
        return AuthCoreServer.LOGGER.toUser(
            0, player.connection, AuthCoreServer.messages.promptUserNotRegistered);

      // Password hashing is deliberately CPU/memory hard (Argon2id: 64 MiB, 3 passes). Running
      // it on the server thread stalled the whole server for every /login attempt, so a few
      // unauthenticated players spamming wrong passwords could lag everyone. The check runs on
      // the IO executor instead and the outcome is applied back on the server thread.
      if (!user.passwordCheckInFlight.compareAndSet(false, true))
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
      if (!VERIFY_PERMITS.tryAcquire()) {
        user.passwordCheckInFlight.set(false);
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
      }

      final String storedHash = user.password;
      final String storedAlgo = user.passwordEncryption;
      final net.minecraft.server.MinecraftServer server =
          in.potenfyr.authcore.compat.Compat.getServer(player);
      if (server == null) {
        // No server handle (cannot happen for a live player): verify inline rather than fail open.
        try {
          return finishLogin(
              user, player, password, authCode, Encrypter.verify(password, storedHash, storedAlgo));
        } finally {
          VERIFY_PERMITS.release();
          user.passwordCheckInFlight.set(false);
        }
      }
      try {
        AuthCoreServer.IO_EXECUTOR.execute(
            () -> {
              boolean matches = false;
              try {
                matches = Encrypter.verify(password, storedHash, storedAlgo);
              } catch (Throwable err) {
                AuthCoreServer.LOGGER.debug(false, "Password verification failed:", err);
              } finally {
                VERIFY_PERMITS.release();
              }
              final boolean passwordOk = matches;
              server.execute(
                  () -> {
                    try {
                      if (java.util.Objects.equals(storedHash, user.password)
                          && java.util.Objects.equals(storedAlgo, user.passwordEncryption))
                        finishLogin(user, player, password, authCode, passwordOk);
                    } catch (Exception err) {
                      AuthCoreServer.LOGGER.error(0, "Faced Error in '/login' Command: ", err);
                    } finally {
                      user.passwordCheckInFlight.set(false);
                    }
                  });
            });
      } catch (java.util.concurrent.RejectedExecutionException err) {
        VERIFY_PERMITS.release();
        user.passwordCheckInFlight.set(false);
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "a moment");
      }
      return 1;
    } catch (Exception err) {
      // Log any errors encountered during command execution.
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/login' Command: ", err);
    }
  }

  /** Max simultaneous password verifications (each Argon2 check holds ~64 MiB). */
  static final java.util.concurrent.Semaphore VERIFY_PERMITS =
      new java.util.concurrent.Semaphore(4);

  /**
   * Applies the outcome of the password check on the server thread: second factor, session
   * creation and failure bookkeeping. Re-validates the lobby state first - the player may have
   * disconnected, been logged in by another path or been kicked while the hash was computed.
   */
  private static int finishLogin(
      User user, ServerPlayer player, String password, String authCode, boolean passwordOk) {
    UUID uuid = player.getUUID();
    String username = player.getName().getString();
    if (!user.inLimbo(player))
      return 0;

    if (passwordOk) {
      AuthCoreServer.LOGGER.login("{} | password verified, checking second factor requirements", username);
      // Authenticate the user if the password matches.

      // Transparent password-hash upgrade: weak (md5 / sha-256 / sha-512) or outdated
      // stored hashes - including AuthMe-style imported ones - are re-hashed with the
      // configured algorithm on the next successful login (best-effort; a failure never
      // blocks the login).

      boolean mfaConfigured =
          AuthCoreServer.config.session.authentication.allowTOTPSupport
              && user.authSecret != null
              && !user.authSecret.isBlank();
      boolean emailMfa =
          AuthCoreServer.config.session.authentication.emailOtpSupport
              && user.email != null
              && !user.email.isBlank();

      if (mfaConfigured || emailMfa) {
        if (authCode == null || authCode.isBlank()) {
          AuthCoreServer.LOGGER.login("{} | waiting for second factor", username);
          // Missing the second factor: for email OTP, issue + send the code on this attempt.
          if (emailMfa && !mfaConfigured && !Security.EmailOtp.isPending(uuid)) {
            String code = Security.EmailOtp.issue(uuid);
            EmailSender.sendAsync(
                user.email,
                "AuthCore - Login verification code",
                "Hello " + username + ",\n\nYour login verification code is: " + code
                    + "\nIt expires in 10 minutes. If this wasn't you, contact the server staff immediately.");
            SecurityLog.log("EMAIL_OTP_SENT", username);
          }
          return AuthCoreServer.LOGGER.toUser(
              1, player.connection, AuthCoreServer.messages.promptUserMissing2faCode);
        }

        if (!in.potenfyr.authcore.security.RateLimiter.tryMfa(player.getIpAddress(), user.uuid))
          return AuthCoreServer.LOGGER.toUser(
              1, player.connection, AuthCoreServer.messages.promptUserCommandCooldown, "one minute");

        boolean mfaOk =
            (mfaConfigured && Security.TOTPManager.verifyOnce(user.uuid, authCode, user.authSecret))
                || (mfaConfigured && Security.RecoveryCodes.verifyAndConsume(user, authCode))
                || (emailMfa && Security.EmailOtp.verify(uuid, authCode));
        if (!mfaOk) {
          AuthCoreServer.LOGGER.login("{} | second factor rejected", username);
          // 2FA brute force: the password was correct, the code was not - the account is
          // likely compromised and the attacker is guessing the second factor.
          in.potenfyr.authcore.security.AuthIntelligence.recordFailed2fa(
              uuid, username, player.getIpAddress());

          // Hard stop after a small number of wrong codes: the 6-digit space is only
          // 1M, so an unbounded guess budget (in-memory counters die on restart/cache
          // eviction) is brute-forceable. Destroying the session forces a FULL re-login
          // (password + code) and counts as a failed attempt for the account lock.
          user.failed2faAttempts++;
          user.failedLoginStreak++;
          if (user.failed2faAttempts >= 5) {
            SecurityLog.log(
                "2FA_LOCKOUT",
                username + " | " + user.failed2faAttempts + " wrong 2FA codes this session");
            Webhook.sendEmbed(
                "AuthCore - 2FA Brute Force",
                "**" + username + "** had its session destroyed after repeated wrong "
                    + "2FA codes from `" + player.getIpAddress() + "`.",
                0xE74C3C);
            // The password is known to the attacker: always lock (when locking is enabled),
            // independent of the password-failure counters.
            user.failed2faAttempts = 0;
            handleBruteForce(user, player, true);
            return 1;
          }
          return AuthCoreServer.LOGGER.toUser(
              1, player.connection, AuthCoreServer.messages.promptUserWrong2faCode);
      } else {
          user.mfaVerified = true;
          user.failed2faAttempts = 0;
        }
      }

      AuthCoreServer.LOGGER.login("{} | credential checks passed", username);
      upgradeHashIfNeeded(user, password);

      // The password just proved ownership: this account uses offline-mode auth, so the
      // downgrade may be persisted NOW (the join path only downgrades in memory - a pre-auth
      // join claiming a premium name must never be able to rewrite that account's stored mode).
      if (user.isPremium || user.premiumDowngradePending) {
        user.isPremium = false;
        user.premiumDowngradePending = false;
        user.update("Online-mode flag cleared after password login");
      }

      // Captured BEFORE login(): it resets the counters the guess-then-success check reads.
      final int failuresBeforeLogin = Math.max(user.loginAttempts, user.failedLoginStreak);

      user.passwordProvenOn = player.connection;
      user.login(player); // broadcasts the auth state to other mods / the proxy

      // Login-timing distribution analysis (bot-farm synchronized timers)
      in.potenfyr.authcore.security.AuthIntelligence.recordLoginTiming(
          player.getIpAddress(), player.getName().getString());

      // Security events (log + webhook + login history - the history row is written by
      // user.login() so every login path is recorded consistently)
      int risk = user.riskScore;
      if (AuthCoreServer.config.session.security.auditLogin)
        SecurityLog.log("LOGIN_SUCCESS", username + " | Risk: " + risk);

      if (risk >= AuthCoreServer.config.session.intelligence.alertRiskThreshold)
        Webhook.sendEmbed(
            "High-Risk Login",
            "**" + username + "** logged in with risk score **" + risk + "/100** from `" + player.getIpAddress() + "`",
            0xE67E22);

      // Auth intelligence: guess-then-success detection.
      in.potenfyr.authcore.security.AuthIntelligence.recordSuccessfulLogin(
          user, player.getIpAddress(), failuresBeforeLogin);

      // Notify the user of successful login.
      return AuthCoreServer.LOGGER.toUser(
          1, player.connection, AuthCoreServer.messages.promptUserLoggedInSuccessfully);
    } else {
      // Count the failure only now that a password check really failed.
      user.loginAttempts++;
      user.failedLoginStreak++;
      AuthCoreServer.LOGGER.login("{} | password check failed | attempts={}", username, user.loginAttempts);

      // Notify the user of an incorrect password.
      SecurityLog.log(
          "LOGIN_FAILED",
          username + " | IP: " + player.getIpAddress() + " | Attempt: " + user.loginAttempts);
      User.logLogin(user, player.getIpAddress(), user.country.get(), "failed", user.riskScore);

      // Auth intelligence: password spraying + per-IP login floods.
      in.potenfyr.authcore.security.AuthIntelligence.recordFailedPassword(
          username, player.getIpAddress(), password);

      if (user.loginAttempts >= Math.max(1, AuthCoreServer.config.session.authentication.maxLoginAttempts)
          || (AuthCoreServer.config.session.accountLock.enabled
              && user.failedLoginStreak >= Math.max(1, AuthCoreServer.config.session.accountLock.maxFailedLogins)))
        return handleBruteForce(user, player);

      return AuthCoreServer.LOGGER.toUser(
          1, player.connection, AuthCoreServer.messages.promptUserWrongPassword);
    }
  }

  /**
   * Transparent password-hash upgrade: when the stored hash uses a weak algorithm (md5,
   * sha-256, sha-512) or an algorithm different from the configured one (e.g. AuthMe-style
   * imported hashes), it is re-hashed with the configured algorithm and persisted.
   * Best-effort: any failure is logged at debug and never blocks the login.
   */
  private static void upgradeHashIfNeeded(User user, String password) {
    try {
      String configured = AuthCoreServer.config.passwordRules.passwordHashAlgorithm;
      if (configured == null || configured.isBlank()) return;
      if (in.potenfyr.authcore.security.Encrypter.isWeakAlgorithm(configured)) return; // never downgrade

      String storedAlgo = user.passwordEncryption;
      boolean weak = in.potenfyr.authcore.security.Encrypter.isWeakAlgorithm(storedAlgo);
      boolean outdated = storedAlgo == null || !storedAlgo.equalsIgnoreCase(configured);
      if (!weak && !outdated) return;

      // The re-hash (argon2/bcrypt/scrypt: tens to hundreds of ms) runs on the IO pool - it used to
      // run on the server thread inside /login and stalled the whole tick for every legacy-hash
      // login. The swap is applied back on the server thread, and only if the stored hash is still
      // the one that was just verified (a concurrent password change always wins).
      final String verifiedHash = user.password;
      final net.minecraft.server.MinecraftServer server = AuthCoreServer.server;
      Runnable upgrade =
          () -> {
            String fresh = in.potenfyr.authcore.security.Encrypter.hash(configured, password);
            if (fresh == null || fresh.equals(verifiedHash)) return;
            Runnable apply =
                () -> {
                  if (User.getUser(user.uuid) != user || !java.util.Objects.equals(user.password, verifiedHash)
                      || !java.util.Objects.equals(user.passwordEncryption, storedAlgo)) return;
                  user.passwordEncryption = configured;
                  user.password = fresh;
                  user.update("Password hash upgraded on login");
                  SecurityLog.log(
                      "PASSWORD_HASH_UPGRADED",
                      user.username + " hash upgraded from '" + storedAlgo + "' to '" + configured + "'");
                };
            if (server != null) server.execute(apply);
            else apply.run();
          };
      try {
        AuthCoreServer.IO_EXECUTOR.execute(upgrade);
      } catch (java.util.concurrent.RejectedExecutionException busy) {
        // pool shutting down - the upgrade is retried on the next login
      }
    } catch (Exception err) {
      AuthCoreServer.LOGGER.debug(
          false, "Password hash upgrade failed for {}:", user != null ? user.username : "?", err);
    }
  }

  /**
   * Applies the brute-force response: progressive punishment cooldown, optional account lock and
   * kick with the configured cooldown message.
   */
  private static int handleBruteForce(User user, ServerPlayer player) {
    return handleBruteForce(user, player, false);
  }

  /**
   * Brute-force response. The punishment is ARMED here and enforced at the next join:
   *
   * <ul>
   *   <li>{@code kickCooldownUntilMs} = now + (progressive) cooldown - the old code only printed
   *       the cooldown and kicked via a path that never armed {@code lastKickedMs}, so the attacker
   *       could rejoin instantly;
   *   <li>the per-session counter is reset (the punishment is the wait), while
   *       {@code failedLoginStreak} keeps counting toward the persistent account lock;
   *   <li>when the account is locked the streak is reset too. Previously {@code loginAttempts}
   *       stayed at the limit forever, so after the lock expired the owner's FIRST /login - even
   *       with the right password - was kicked and re-locked: eight wrong guesses by anyone locked
   *       an account out permanently.
   * </ul>
   */
  private static int handleBruteForce(User user, ServerPlayer player, boolean forceLock) {
    long cooldownMs = AuthCoreServer.config.session.cooldownAfterKickMs;

    // Progressive (exponential) punishment: base * multiplier ^ offenses
    if (AuthCoreServer.config.session.progressivePunishment.enabled) {
      double factor =
          Math.pow(
              AuthCoreServer.config.session.progressivePunishment.multiplier,
              Math.min(user.kickAttempts, 10));
      cooldownMs =
          (long)
              Math.min(
                  AuthCoreServer.config.session.progressivePunishment.baseCooldownMs * factor,
                  AuthCoreServer.config.session.progressivePunishment.maxCooldownMs);
    }

    final int attempts = user.loginAttempts;
    final long now = System.currentTimeMillis();
    user.kickCooldownUntilMs = now + Math.max(cooldownMs, 0L);
    user.lastKickedMs = now;
    user.kickAttempts = Math.min(user.kickAttempts + 1, 1_000);
    user.loginAttempts = 0;

    // Persistent account lock
    boolean locked = false;
    if (AuthCoreServer.config.session.accountLock.enabled
        && (forceLock
            || user.failedLoginStreak >= Math.max(1, AuthCoreServer.config.session.accountLock.maxFailedLogins))) {
      user.lock(AuthCoreServer.config.session.accountLock.lockDurationMs);
      user.failedLoginStreak = 0;
      locked = true;
    }

    SecurityLog.log(
        "LOGIN_BRUTE_FORCE",
        user.username + " exceeded " + attempts + " attempts | cooldown " + TimeManager.toDuration(cooldownMs)
            + (locked ? " | account locked" : ""));
    Webhook.sendEmbed(
        "Brute Force Detected",
        "**" + user.username + "** exceeded the maximum login attempts. Kicked for " + TimeManager.toDuration(cooldownMs) + ".",
        0xE74C3C);

    return AuthCoreServer.LOGGER.toKick(
        0,
        player.connection,
        AuthCoreServer.messages.promptUserExceededLoginAttempts,
        AuthCoreServer.config.session.authentication.maxLoginAttempts,
        TimeManager.toDuration(cooldownMs));
  }
}
