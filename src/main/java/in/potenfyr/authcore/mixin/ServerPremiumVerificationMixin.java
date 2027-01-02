package in.potenfyr.authcore.mixin;


import java.util.UUID;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.security.PremiumIdentity;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundKeyPacket;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Server-side premium verification for OFFLINE-mode servers.
 *
 * <p>On offline servers vanilla skips the Mojang session check, so AuthCore re-runs it
 * without any external API calls: the login mixin forces the vanilla encryption handshake
 * ({@code ClientboundHelloPacket}), the client answers with its session token
 * ({@code ServerboundKeyPacket}), and the server verifies the session with its own
 * {@code MinecraftSessionService.hasJoinedServer(...)}, exactly like an online-mode server.
 *
 * <p>Fail-safe by design:
 * <ul>
 *   <li>If the handshake cannot be started (API shape missing), the vanilla offline flow
 *       continues untouched (no premium, lobby + register).
 *   <li>If Mojang does not confirm the session (cracked client, fake session, API down),
 *       the join continues as a normal offline player. Never kicked, never blocked.
 *   <li>If the client never answers the handshake, a watchdog replays the original hello
 *       after 15 seconds so the player joins as offline instead of hanging.
 * </ul>
 *
 * <p>The verified player keeps their offline UUID (the offline-mode account machinery stays
 * intact) and is marked premium via {@link AuthCoreServer#markPremiumVerified(UUID)}.
 */
/*? if fabric {*/
  @net.fabricmc.api.Environment(net.fabricmc.api.EnvType.SERVER)
  /*?}*/
@Pseudo
@Mixin(ServerLoginPacketListenerImpl.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class ServerPremiumVerificationMixin {

  @org.spongepowered.asm.mixin.Unique private String authCore$traceName;
  @org.spongepowered.asm.mixin.Unique private volatile String authCore$loginStage;
  @org.spongepowered.asm.mixin.Unique private long authCore$helloNanos;

  @org.spongepowered.asm.mixin.Unique
  private void authCore$traceStage(String stage) {
    if (authCore$loginStage == null) return;
    authCore$loginStage = stage;
    AuthCoreServer.LOGGER.login("{} | +{} ms | {}", authCore$traceName,
        (System.nanoTime() - authCore$helloNanos) / 1_000_000, stage);
  }

  @org.spongepowered.asm.mixin.Unique
  private void authCore$traceHello(String name, UUID claim, boolean online, boolean verify, boolean lookup) {
    var config = AuthCoreServer.config;
    if (config != null && config.debugMode) {
      authCore$traceName = in.potenfyr.authcore.util.Sanitizer.logDetail(name);
      authCore$helloNanos = System.nanoTime();
      authCore$loginStage = lookup ? "checking stored account" : verify ? "waiting for client session response" : "offline profile checks";
      AuthCoreServer.LOGGER.debug(false,
          "[Login] {} | hello | online-mode={}, online-players={}, offline-players={}, mojang-auth={}, hybrid={}, automatic verified sign-in={}, offline allowed={}, proxy={}, UUID version={} | {}",
          authCore$traceName, online, config.session.playerPolicy(true), config.session.offlinePlayers, config.session.routeNames(), config.session.mixedLogin(), config.session.premiumAutoLogin(),
          config.session.acceptsOffline(online), config.session.proxySupport.enabled, claim == null ? "absent" : claim.version(),
          authCore$loginStage);
      if (!online && verify && claim != null)
        AuthCoreServer.LOGGER.debug(false,
            "[Login] {} | A version 4 UUID triggered premium verification. Offline launchers can also send random UUIDs. For password-only servers use online-mode=false and session.mojang-auth=[none] in session.conf.",
            authCore$traceName);
    }
  }

  @org.spongepowered.asm.mixin.Unique
  private String authCore$disconnectKey(net.minecraft.network.chat.Component reason) {
    /*? if >= 1.19 {*/
    String key = reason != null && reason.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
        ? text.getKey() : "";
    /*?} else {*/
    /*String key = reason instanceof net.minecraft.network.chat.TranslatableComponent text
        ? text.getKey() : "";
    *//*?}*/
    return key;
  }

  @org.spongepowered.asm.mixin.injection.ModifyVariable(
      method = "disconnect(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"),
      argsOnly = true, ordinal = 0, require = 0)
  private net.minecraft.network.chat.Component authCore$loginDenial(net.minecraft.network.chat.Component reason) {
    if (AuthCoreServer.config == null || AuthCoreServer.messages == null) return reason;
    var messages = AuthCoreServer.messages.loginDenials;
    String key = authCore$disconnectKey(reason);
    String text;
    if ("multiplayer.disconnect.authservers_down".equals(key)) {
      text = messages.unavailable(AuthCoreServer.config.session, AuthCoreServer.isServerOnline());
    } else if ("multiplayer.disconnect.unverified_username".equals(key)) {
      text = authCore$profileMismatch ? messages.profileMismatch : messages.sessionRejected;
    } else return reason;
    authCore$traceDisconnect(reason);
    return in.potenfyr.authcore.compat.Compat.text(text);
  }

  @org.spongepowered.asm.mixin.Unique private boolean authCore$profileMismatch;

  @org.spongepowered.asm.mixin.Unique
  private void authCore$traceDisconnect(net.minecraft.network.chat.Component reason) {
    String stage = authCore$loginStage;
    String key = authCore$disconnectKey(reason);
    if ("multiplayer.disconnect.authservers_down".equals(key)) PremiumIdentity.warnSessionUnavailable(true);
    if (stage == null || AuthCoreServer.config == null || !AuthCoreServer.config.debugMode) return;
    authCore$loginStage = null;
    String hint = switch (key) {
      case "multiplayer.disconnect.unverified_username" ->
          "profile mismatch".equals(stage)
              ? "The verified name or UUID differed from the login claim. Check the launcher profile."
              : "No matching session was confirmed. Sign back in through the launcher. If several players "
                  + "are affected, check service status and server network access. This does not prove an IP block.";
      case "multiplayer.disconnect.authservers_down" -> PremiumIdentity.SESSION_UNAVAILABLE;
      case "multiplayer.disconnect.not_whitelisted" ->
          "Minecraft denied access at the whitelist. Check the whitelist entry for this profile.";
      case "multiplayer.disconnect.slow_login" -> "Login timed out. Check latency and server load.";
      default -> "waiting for client session response".equals(stage)
          ? "No session response received. Check the client log for Invalid session or a network error. "
              + "The server cannot tell whether the client's network blocked authentication."
          : "Check the adjacent Minecraft disconnect message and client log.";
    };
    AuthCoreServer.LOGGER.login("{} | +{} ms | disconnected | last stage: {} | {}", authCore$traceName,
        (System.nanoTime() - authCore$helloNanos) / 1_000_000, stage, hint);
  }

  /*? if >= 26.4 {*/
  /*@org.spongepowered.asm.mixin.Shadow private com.mojang.authlib.GameProfile resolvedUserProfile;
  @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
  private net.minecraft.network.Connection connection;
  @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
  private net.minecraft.server.MinecraftServer server;
  @org.spongepowered.asm.mixin.Unique private com.mojang.authlib.GameProfile authCore$verified;
  @org.spongepowered.asm.mixin.Unique private ServerboundHelloPacket authCore$challenge;
  @org.spongepowered.asm.mixin.Unique private in.potenfyr.authcore.security.PremiumIdentity.Plan authCore$plan;

  // Use the complete vanilla exchange, including its session check and failure handling.
  @org.spongepowered.asm.mixin.injection.Redirect(
      method = "handleHello", require = 1,
      at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;usesAuthentication()Z"))
  private boolean authCore$selectVerification(
      net.minecraft.server.MinecraftServer host, ServerboundHelloPacket hello) {
    boolean online = host.usesAuthentication();
    // NeoForge can accept the first hello before the first server tick records the mode.
    AuthCoreServer.detectServerOnlineMode(online);
    var config = AuthCoreServer.config;
    if (config != null && config.session != null && config.session.ignoresPremium()) {
      // [none]/[profile]: suppress Minecraft's native verification even on an online-mode server.
      authCore$traceHello(hello.name(), hello.profileId(), online, false, false);
      return false;
    }
    boolean verify;
    if (online) {
      verify = config == null || !config.session.mixedLogin()
          || !config.session.allowsOfflinePlayers() || config.session.proxySupport.enabled
          || !in.potenfyr.authcore.compat.Compat.isOfflineUuid(hello.name(), hello.profileId());
    } else {
      // Some offline launchers send a nil or custom name-based UUID. Only v4 claims need proof.
      verify = !host.isSingleplayer() && AuthCoreServer.isPremiumVerificationEnabled()
          && in.potenfyr.authcore.security.PremiumIdentity.isRealUuid(hello.profileId());
      if (verify) authCore$challenge = hello;
    }
    authCore$traceHello(hello.name(), hello.profileId(), online, verify, false);
    return verify;
  }

  @Inject(method = "handleKey", at = @At("HEAD"), require = 0)
  private void authCore$keyReceived(ServerboundKeyPacket packet, CallbackInfo ci) {
    authCore$traceStage("client response received, starting session verification");
  }

  @Inject(method = "onDisconnect", at = @At("HEAD"), require = 0)
  private void authCore$loginStopped(net.minecraft.network.DisconnectionDetails details, CallbackInfo ci) {
    authCore$traceDisconnect(details.reason());
  }

  // Dedicated servers only reach this callback after the session service succeeds.
  @Inject(method = "applyConnectionEncryption", at = @At("HEAD"), cancellable = true, require = 1)
  private void authCore$sessionVerified(com.mojang.authlib.GameProfile verified,
      net.minecraft.util.crypto.SessionKeys keys, CallbackInfo ci) {
    ServerboundHelloPacket hello = authCore$challenge;
    if (hello != null && (!hello.profileId().equals(verified.id()) || !hello.name().equalsIgnoreCase(verified.name()))) {
      authCore$profileMismatch = true;
      if (authCore$loginStage != null) authCore$loginStage = "profile mismatch";
      ((ServerLoginPacketListenerImpl) (Object) this).disconnect(
          net.minecraft.network.chat.Component.translatable("multiplayer.disconnect.unverified_username"));
      ci.cancel();
      return;
    }
    authCore$traceStage("session verified, preparing profile for server admission");
    if (hello == null) return;
    authCore$verified = verified;
    UUID offline = in.potenfyr.authcore.compat.Compat.offlineUuid(hello.name());
    authCore$plan = in.potenfyr.authcore.security.PremiumIdentity.plan(hello, hello.name(), offline, verified);
  }

  // The login tick owns player data. Resolve the UUID before vanilla checks bans and duplicates.
  @org.spongepowered.asm.mixin.injection.ModifyVariable(
      method = "verifyLoginAndFinishConnectionSetup", at = @At("HEAD"), argsOnly = true, require = 1)
  private com.mojang.authlib.GameProfile authCore$chooseProfile(com.mojang.authlib.GameProfile profile) {
    ServerboundHelloPacket hello = authCore$challenge;
    authCore$traceStage("checking server admission, including bans and whitelist");
    if (hello == null || profile != authCore$verified) return profile;
    authCore$challenge = null;
    resolvedUserProfile = in.potenfyr.authcore.security.PremiumIdentity.verifiedJoinProfile(
        server, hello.name(), authCore$plan);
    AuthCoreServer.markPremiumVerified(resolvedUserProfile.id(), connection, profile.id());
    AuthCoreServer.LOGGER.login("{} | verified profile selected | using {} UUID", hello.name(),
        resolvedUserProfile.id().equals(profile.id()) ? "Mojang" : "offline");
    in.potenfyr.authcore.security.SecurityLog.log("PREMIUM_VERIFIED",
        hello.name() + " verified via server session authentication");
    return resolvedUserProfile;
  }

  @Inject(method = "handleLoginAcknowledgement", at = @At("HEAD"), require = 0)
  private void authCore$loginAcknowledged(CallbackInfo ci) {
    authCore$traceStage("client acknowledged login, entering server configuration");
  }
  *//*?} else {*/
  // Successful logins switch listeners before disconnect. Keep replay state on this listener.
  @org.spongepowered.asm.mixin.Unique private volatile boolean authCore$handled;
  @org.spongepowered.asm.mixin.Unique
  private final java.util.concurrent.atomic.AtomicReference<ServerboundHelloPacket> authCore$pending =
      new java.util.concurrent.atomic.AtomicReference<>();

  /** How long to wait for the client's key packet before falling back to offline. */
  private static final long HANDSHAKE_TIMEOUT_MS = 15_000L;

  /** How long a verified login may wait for its login tick before the plain replay takes over. */
  private static final long RESUME_TIMEOUT_MS = 3_000L;

  /**
   * Regulates vanilla's own login authentication on this version range. When mojang-auth
   * has no verification route ([none]/[profile]), Minecraft's native session check is
   * suppressed even on an online-mode server and the vanilla offline flow is used.
   */
  @org.spongepowered.asm.mixin.injection.Redirect(
      method = "handleHello(Lnet/minecraft/network/protocol/login/ServerboundHelloPacket;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;usesAuthentication()Z"),
      require = 0)
  private boolean authCore$nativeVerificationChoice(
      net.minecraft.server.MinecraftServer host, ServerboundHelloPacket hello) {
    boolean online = host.usesAuthentication();
    AuthCoreServer.detectServerOnlineMode(online);
    if (!online) return false;
    var config = AuthCoreServer.config;
    if (config == null || config.session == null) return true;
    // [none]/[profile]: skip Minecraft's native session verification.
    if (config.session.ignoresPremium()) return false;
    return true;
  }

  /**
   * When premium verification is wanted (offline server + premium auto-login) and the
   * client claims a real (non-offline) account UUID: start the encryption handshake and hold the vanilla
   * offline flow until the verification completes (or times out). Only the FIRST hello of a
   * connection is intercepted - a replayed hello (after verification succeeded/failed) lets
   * the vanilla offline accept flow run untouched.
   */
  @Inject(
      method = "handleHello(Lnet/minecraft/network/protocol/login/ServerboundHelloPacket;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$verifyHello(ServerboundHelloPacket packet, CallbackInfo ci) {
    try {
      if (authCore$handled) return; // already verified (or fell back) - never re-verify

      String username = readHelloName(packet);
      UUID claimed = readHelloId(packet);
      if (username == null) return;
      var host = in.potenfyr.authcore.compat.Compat.loginServer(this);
      if (host != null)
        AuthCoreServer.detectServerOnlineMode(in.potenfyr.authcore.compat.Compat.serverUsesAuthentication(host));
      boolean enabled = AuthCoreServer.isPremiumVerificationEnabled();
      boolean challenge = enabled && in.potenfyr.authcore.security.PremiumIdentity.isRealUuid(claimed);
      boolean online = AuthCoreServer.isServerOnline();
      var cfg = AuthCoreServer.config;
      boolean nativeSuppressed = online && cfg != null && cfg.session != null
          && cfg.session.ignoresPremium();
      authCore$traceHello(username, claimed, online,
          (online && !nativeSuppressed) || challenge, enabled && claimed == null);
      if (!enabled) return;
      if (claimed == null) {
        // 1.16 - 1.19.0: the hello carries no account uuid (see verifyWithoutUuid).
        verifyWithoutUuid(this, packet, username, ci);
        return;
      }
      if (!challenge) return;

      // Start the handshake FIRST - only cancel vanilla's offline flow when it succeeded,
      // so a failure can never strand the player.
      if (!in.potenfyr.authcore.compat.Compat.loginStartHandshake(this)) {
        handshakeUnavailable();
        return;
      }

      authCore$pending.set(packet);
      ci.cancel();

      // Watchdog: if the client never answers the handshake, join as a normal offline player.
      in.potenfyr.authcore.util.TaskScheduler.getInstance()
          .setTimeout(() -> fallbackToOffline(this, packet), HANDSHAKE_TIMEOUT_MS);
    } catch (RuntimeException err) {
      // Never break the login flow - vanilla offline handling continues.
      AuthCoreServer.LOGGER.debug(
          false, "Online-mode verification setup failed - continuing as offline:", err);
    }
  }

  /**
   * Clients whose hello carries no account uuid (1.16 - 1.19.0) cannot be told apart from an
   * offline client before the challenge, and an offline client disconnects when it is challenged.
   * So only names whose STORED account is online-mode are challenged: a premium player registers
   * once and runs {@code /account set-mode online}; from then on every join is verified. The
   * account lookup may load from the database, so the hello is held and resumed from the IO pool.
   */
  private void verifyWithoutUuid(
      Object handler, ServerboundHelloPacket packet, String username, CallbackInfo ci) {
    ci.cancel();
    AuthCoreServer.IO_EXECUTOR.execute(
        () -> {
          in.potenfyr.authcore.security.PremiumIdentity.Stored stored =
              in.potenfyr.authcore.security.PremiumIdentity.stored(username);
          boolean challenge =
              in.potenfyr.authcore.security.PremiumIdentity.challengeWithoutUuid(username, stored);
          in.potenfyr.authcore.compat.Compat.loginExecute(
              handler,
              () -> {
                try {
                  authCore$traceStage(challenge ? "waiting for client session response" : "stored account allows offline profile checks");
                  if (challenge) {
                    if (in.potenfyr.authcore.compat.Compat.loginStartHandshake(handler)) {
                      in.potenfyr.authcore.security.PremiumIdentity.challengeSent(username);
                      authCore$pending.set(packet);
                      in.potenfyr.authcore.util.TaskScheduler.getInstance()
                          .setTimeout(
                              () -> fallbackToOffline(handler, packet), HANDSHAKE_TIMEOUT_MS);
                      return;
                    }
                    handshakeUnavailable();
                  }
                } catch (RuntimeException err) {
                  AuthCoreServer.LOGGER.debug(
                      false, "Online-mode verification setup failed - continuing as offline:", err);
                }
                authCore$handled = true;
                in.potenfyr.authcore.compat.Compat.loginReplayHello(handler, packet);
              });
        });
  }

  /** The handshake could not be started on this runtime: nobody can be verified here. */
  private void handshakeUnavailable() {
    authCore$traceStage("handshake unavailable, continuing without premium proof");
    if (AuthCoreServer.premiumHandshakeUnavailable) return;
    AuthCoreServer.premiumHandshakeUnavailable = true;
    AuthCoreServer.LOGGER.warn(
        false,
        "Online-mode verification could not be started on this server version - premium "
            + "auto-login is unavailable. Accounts requiring verification remain locked.");
  }

  /**
   * Completes the handshake for a pending verification and verifies the session with the
   * server's own session service (on the IO pool, never blocking the network thread).
   */
  @Inject(
      method = "handleKey(Lnet/minecraft/network/protocol/login/ServerboundKeyPacket;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$verifyKey(ServerboundKeyPacket packet, CallbackInfo ci) {
    authCore$traceStage("client response received, starting session verification");
    Object hello = authCore$pending.getAndSet(null);
    if (hello == null) return; // not our handshake - vanilla flow (online server) proceeds

    ci.cancel();

    try {
      final String digest = in.potenfyr.authcore.compat.Compat.loginFinishHandshake(this, packet);
      final Object handler = this;
      final Object helloPacket = hello;
      final String username = readHelloName((ServerboundHelloPacket) hello);
      // The join uuid on an offline server is always the OFFLINE uuid vanilla assigns to the name;
      // the verified profile must match the account the client claimed.
      final UUID offlineUuid = in.potenfyr.authcore.compat.Compat.offlineUuid(username);
      final UUID claimedUuid = readHelloId((ServerboundHelloPacket) hello);
      final java.net.InetAddress address = loginAddress();
      // The client answered the challenge - it is not an offline client (see verifyWithoutUuid).
      in.potenfyr.authcore.security.PremiumIdentity.challengeAnswered(username);

      if (digest == null) {
        authCore$traceStage("invalid handshake response, continuing without premium proof");
        authCore$handled = true;
        in.potenfyr.authcore.compat.Compat.loginReplayHello(handler, helloPacket);
        return;
      }

      AuthCoreServer.IO_EXECUTOR.execute(
          () -> {
            in.potenfyr.authcore.security.PremiumIdentity.Plan plan = null;
            boolean denied = false;
            try {
              Object server = loginServer(handler);
              if (server == null) return;

              com.mojang.authlib.GameProfile verified =
                  in.potenfyr.authcore.compat.Compat.loginVerifyProfile(
                      server, username, digest, address);

              boolean matches =
                  verified != null
                      && offlineUuid != null
                      && username != null
                      && username.equalsIgnoreCase(profileName(verified))
                      && (claimedUuid == null || claimedUuid.equals(profileId(verified)));
              authCore$traceStage(matches ? "session verified, preparing profile for server admission"
                  : verified == null ? "no session confirmed, continuing without premium proof"
                  : "profile mismatch, continuing without premium proof");
              if (matches) {
                // Bound to THIS login's network connection: the offline uuid is shared by every
                // client claiming the name, so only this connection may consume the marker.
                AuthCoreServer.markPremiumVerified(
                    offlineUuid, in.potenfyr.authcore.compat.Compat.networkConnection(handler), profileId(verified));
                AuthCoreServer.LOGGER.info(
                    true,
                    "{} online-mode session verified via the server's Mojang session service.",
                    username);
                in.potenfyr.authcore.security.SecurityLog.log(
                    "PREMIUM_VERIFIED", username + " verified via server session authentication");

                // premium-skins / premium-real-uuid: the join may use a better profile than the
                // plain offline one. The real uuid gets its own connection-bound marker.
                plan =
                    in.potenfyr.authcore.security.PremiumIdentity.plan(
                        helloPacket, username, offlineUuid, verified);
                if (plan != null && plan.wantRealUuid)
                  AuthCoreServer.markPremiumVerified(
                      profileId(verified),
                      in.potenfyr.authcore.compat.Compat.networkConnection(handler));
              } else {
                AuthCoreServer.LOGGER.debug(
                    true,
                    "{} did not pass Mojang session verification - joining as offline player.",
                    username);
              }
            } catch (com.mojang.authlib.exceptions.AuthenticationUnavailableException outage) {
              denied = true;
              String text = AuthCoreServer.messages.loginDenials.unavailable(AuthCoreServer.config.session, false);
              ((ServerLoginPacketListenerImpl) handler).disconnect(in.potenfyr.authcore.compat.Compat.text(text));
            } catch (RuntimeException err) {
              plan = null;
              AuthCoreServer.LOGGER.debug(
                  false, "Online-mode verification failed - continuing as offline:", err);
            } finally {
              if (plan != null) {
                // Resumed by the login tick on the server thread (authCore$resumeVerified), where
                // the profile can be replaced before vanilla reads it. Fallback: if no tick picks
                // it up (the tick hook is missing on this runtime), resume the plain offline join.
                final in.potenfyr.authcore.security.PremiumIdentity.Plan queued = plan;
                in.potenfyr.authcore.security.PremiumIdentity.scheduleResume(handler, queued);
                in.potenfyr.authcore.util.TaskScheduler.getInstance()
                    .setTimeout(
                        () -> {
                          if (!in.potenfyr.authcore.security.PremiumIdentity.cancelResume(
                              handler, queued)) return;
                          authCore$traceStage("profile selection timed out, resuming with offline UUID");
                          authCore$handled = true;
                          in.potenfyr.authcore.compat.Compat.loginReplayHello(handler, helloPacket);
                        },
                        RESUME_TIMEOUT_MS);
              } else if (!denied) {
                // Resume the vanilla offline join (same hello packet, state reset to HELLO).
                // Mark handled FIRST so the replayed hello never re-arms the handshake.
                authCore$handled = true;
                in.potenfyr.authcore.compat.Compat.loginReplayHello(handler, helloPacket);
              }
            }
          });
    } catch (RuntimeException err) {
      AuthCoreServer.LOGGER.debug(
          false, "Online-mode verification failed - continuing as offline:", err);
      authCore$handled = true;
      in.potenfyr.authcore.compat.Compat.loginReplayHello(this, hello);
    }
  }

  @Inject(
      method = "disconnect(Lnet/minecraft/network/chat/Component;)V",
      at = @At("HEAD"),
      require = 0)
  private void authCore$verifyDisconnect(net.minecraft.network.chat.Component reason, CallbackInfo ci) {
    authCore$traceDisconnect(reason);
    authCore$clearLogin();
  }

  @Inject(method = "onDisconnect", at = @At("HEAD"), require = 0)
  private void authCore$clientLeft(CallbackInfo ci) {
    authCore$traceDisconnect(null);
    authCore$clearLogin();
  }

  @org.spongepowered.asm.mixin.Unique
  private void authCore$clearLogin() {
    authCore$pending.set(null);
    in.potenfyr.authcore.security.PremiumIdentity.forget(this);
  }

  /**
   * Resumes a verified login on the server thread: vanilla handles the hello again and the
   * profile it created is replaced (premium-skins / premium-real-uuid) before vanilla reads it
   * later in this same tick.
   */
  // Where the hook cannot apply, the 3 second fallback resumes the plain offline join.
  @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
  private void authCore$resumeVerified(CallbackInfo ci) {
    in.potenfyr.authcore.security.PremiumIdentity.Plan plan =
        in.potenfyr.authcore.security.PremiumIdentity.takeResume(this);
    if (plan == null) return;
    // Mark handled FIRST so the replayed hello never re-arms the handshake.
    authCore$handled = true;
    authCore$traceStage("resuming verified login on server tick");
    in.potenfyr.authcore.security.PremiumIdentity.resume(this, plan);
  }

  /** Watchdog: resume the vanilla offline join when the client never answered the handshake. */
  private void fallbackToOffline(Object handler, ServerboundHelloPacket helloPacket) {
    if (!authCore$pending.compareAndSet(helloPacket, null)) return;
    authCore$traceStage("no session response after 15 seconds, resuming offline profile checks");
    authCore$handled = true;
    in.potenfyr.authcore.compat.Compat.loginReplayHello(handler, helloPacket);
  }

  // ------------------------------------------------------------------ helpers

  /** The login listener's MinecraftServer, found by field TYPE (the name differs per era). */
  private static Object loginServer(Object handler) {
    for (Class<?> c = handler.getClass(); c != null && c != Object.class; c = c.getSuperclass())
      for (java.lang.reflect.Field f : c.getDeclaredFields()) {
        if (java.lang.reflect.Modifier.isStatic(f.getModifiers())
            || !net.minecraft.server.MinecraftServer.class.isAssignableFrom(f.getType())) continue;
        try {
          f.setAccessible(true);
          Object server = f.get(handler);
          if (server != null) return server;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
          // keep looking
        }
      }
    return null;
  }

  private java.net.InetAddress loginAddress() {
    try {
      net.minecraft.network.Connection connection =
          in.potenfyr.authcore.compat.Compat.networkConnection(this);
      if (connection == null) return null;
      java.net.SocketAddress address = connection.getRemoteAddress();
      return address instanceof java.net.InetSocketAddress isa ? isa.getAddress() : null;
    } catch (RuntimeException | LinkageError err) {
      return null;
    }
  }

  private static String readHelloName(ServerboundHelloPacket packet) {
    return in.potenfyr.authcore.compat.Compat.helloName(packet);
  }

  private static UUID readHelloId(ServerboundHelloPacket packet) {
    return in.potenfyr.authcore.compat.Compat.helloId(packet);
  }

  /** authlib GameProfile name/id across authlib eras (getName()/name(), getId()/id()). */
  private static String profileName(com.mojang.authlib.GameProfile profile) {
    for (String m : new String[] {"getName", "name"}) {
      try {
        Object v = profile.getClass().getMethod(m).invoke(profile);
        if (v instanceof String s) return s;
      } catch (ReflectiveOperationException | RuntimeException ignored) {
        // next accessor
      }
    }
    return null;
  }

  private static UUID profileId(com.mojang.authlib.GameProfile profile) {
    for (String m : new String[] {"getId", "id"}) {
      try {
        Object v = profile.getClass().getMethod(m).invoke(profile);
        if (v instanceof UUID u) return u;
      } catch (ReflectiveOperationException | RuntimeException ignored) {
        // next accessor
      }
    }
    return null;
  }
  /*?}*/
}
