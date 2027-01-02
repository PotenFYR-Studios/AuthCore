package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.util.ReflectCache;


import java.util.UUID;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.network.McApiManager;

/*? if fabric {*/
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
/*?}*/
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Universal login interception (1.16 - 26.x).
 *
 * <p>Reads the profile from the hello packet via reflection because the packet shape changed
 * across versions ({@code getProfile()} on 1.16, {@code name()}/{@code profileId()} on 1.19.3+).
 * Enforces the bedrock restriction and leaves offline-mode handling to vanilla - on 1.16-1.20.4
 * vanilla offline servers accept the profile without session verification, on 1.21.x the modern
 * offline flow handles the rest.
 */
/*? if fabric {*/
  @Environment(EnvType.SERVER)
  /*?}*/
@Pseudo
@Mixin(ServerLoginPacketListenerImpl.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class ServerLoginNetworkHandlerMixin {

  @Shadow
  public abstract void disconnect(net.minecraft.network.chat.Component reason);

  @Inject(
      method = "handleHello(Lnet/minecraft/network/protocol/login/ServerboundHelloPacket;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$handleHello(ServerboundHelloPacket packet, CallbackInfo ci) {
    String username = readName(packet);
    UUID uuid = readProfileId(packet);

    if (username == null) return;
    var remote = in.potenfyr.authcore.compat.Compat.networkConnection(this);
    // Under modern forwarding the player's own address is not known yet, and the proxy already
    // refuses duplicate logins.
    if (remote != null && remote.getRemoteAddress() instanceof java.net.InetSocketAddress address
        && address.getAddress() != null
        && !in.potenfyr.authcore.network.ProxySupport.isModernForwardingConfigured()
        && in.potenfyr.authcore.models.User.sessionHeldElsewhere(username, address.getAddress().getHostAddress())) {
      AuthCoreServer.LOGGER.login("{} | login refused, an authenticated session from another address is active",
          in.potenfyr.authcore.util.Sanitizer.logDetail(username));
      this.disconnect(in.potenfyr.authcore.compat.Compat.text(
          AuthCoreServer.messages.promptUserAnotherAccountSession.logout.text));
      ci.cancel();
      return;
    }
    if (uuid == null) return;

    // Packet sequence validation: start tracking on first hello, record the packet.
    in.potenfyr.authcore.events.ServerEvents.startPacketTracking(this);
    in.potenfyr.authcore.events.ServerEvents.trackPacket(this, "HELLO");

    // Only intercept clients that use the offline-mode UUID convention
    if (!UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(java.nio.charset.StandardCharsets.UTF_8)).equals(uuid)) return;

    // Detect the real server.properties mode once (the mod always follows the REAL server
    // mode - no config override).
    net.minecraft.server.MinecraftServer loginServer = in.potenfyr.authcore.compat.Compat.loginServer(this);
    if (loginServer != null)
      AuthCoreServer.detectServerOnlineMode(
          in.potenfyr.authcore.compat.Compat.serverUsesAuthentication(loginServer));

    // Online-mode server: vanilla would reject this offline-UUID client at its own session
    // check ("Failed to verify username!"). Hybrid mode - when offline-mode players are
    // allowed by offline-players, accept them through vanilla's offline
    // accept flow instead (no session check, offline UUID kept); when disallowed, disconnect
    // with a clear message.
    if (AuthCoreServer.isServerOnline()) {
      var policy = AuthCoreServer.config.session;
      if (policy.proxySupport.enabled) return;
      boolean hybrid = policy.mixedLogin() && policy.allowsOfflinePlayers();
      if (!hybrid && !"disable".equals(policy.offlinePlayers) && !policy.ignoresPremium()) {
        // Strict online-mode: let Minecraft run its native session challenge. This proves the
        // connection is rejected by the real session check instead of an AuthCore-only denial.
        return;
      }
      String denial = AuthCoreServer.messages.loginDenials.denied(policy, true, false);
      if (denial != null) {
        AuthCoreServer.LOGGER.login("{} | online server rejected offline UUID | offline-players={}",
            in.potenfyr.authcore.util.Sanitizer.logDetail(username), policy.offlinePlayers);
        this.disconnect(
            in.potenfyr.authcore.compat.Compat.text(
                    denial)
                .withStyle(style -> style.withColor(ChatFormatting.RED)));
        ci.cancel();
        return;
      }
      /*? if >= 26.4 {*/
      /*// The vanilla hello handler validates login state before choosing its login path.
      return;
      *//*?} else {*/
      if (in.potenfyr.authcore.compat.Compat.loginAcceptOffline(this, username)) {
        AuthCoreServer.LOGGER.login("{} | online-mode=true, hybrid=true | accepted offline UUID for password checks",
            in.potenfyr.authcore.util.Sanitizer.logDetail(username));
        ci.cancel();
      }
      // Fail-safe: when the offline accept flow is unavailable on this version, vanilla
      // handles the connection (the cracked client is rejected by the normal session check).
      return;
      /*?}*/
    }

    // Bedrock restriction
    if (!AuthCoreServer.config.session.authentication.allowBedrockPlayers
        && McApiManager.isBedrockPlayer(uuid)) {

      this.disconnect(
          in.potenfyr.authcore.compat.Compat.text(
                  AuthCoreServer.messages.promptUserBedrockPlayersNotAllowed.logout.text)
              .withStyle(style -> style.withColor(ChatFormatting.RED)));
      ci.cancel();
      return;
    }

    // (No "Floodgate requirement" here any more: with allow-bedrock-players on and Floodgate
    // absent, that check disconnected EVERY offline-mode login with "Floodgate is not installed".
    // Bedrock players are only ever recognised through the Floodgate API, so without Floodgate
    // there is nothing to allow or block.)

    /*? if < 26.4 {*/
    AuthCoreServer.LOGGER.debug(false, "[Login] {} | hello | standard offline UUID", username);
    /*?}*/
  }

  /**
   * Captures the outcome of the server's OWN Mojang session authentication (the profile that
   * passed {@code hasJoinedServer} carries Mojang {@code textures} properties; unverified
   * profiles have none). This is the only premium signal AuthCore uses - no Mojang API calls
   * are made. Only ever fires on online-mode servers (offline servers skip session
   * verification entirely, so no player can be marked premium there).
   *
   * <p>Method names cover 1.16-1.20.1 ({@code verifyLoginAndFinishConnectionSetup}), 1.20.2+
   * ({@code finishLoginAndWaitForClient}) and 26.x (single-arg variant) - whichever exists on
   * the running version matches, the others are skipped (require = 0).
   */
/*? if >= 1.20.2 {*/
  @Inject(
      method = "finishLoginAndWaitForClient(Lcom/mojang/authlib/GameProfile;)V",
      at = @At("HEAD"),
      require = 0)
  private void authCore$onMojangVerifiedProfile(com.mojang.authlib.GameProfile profile, CallbackInfo ci) {
    onVerifiedProfile(profile);
  }
/*?}*/

  private void onVerifiedProfile(com.mojang.authlib.GameProfile profile) {
    if (profile == null) return;
    var config = AuthCoreServer.config;
    if (config != null && config.session != null && config.session.ignoresPremium()) return;

    // Online-mode servers only. On an offline-mode server a profile with textures is one AuthCore
    // attached itself (premium-skins / premium-real-uuid) after its own verification, which
    // already set a CONNECTION-BOUND marker - an unbound one here would replace it and could be
    // consumed by another connection racing the same name to the join.
    if (!AuthCoreServer.isServerOnline()) return;

    // Version-agnostic accessors: getProperties()/getId() on classic authlib, record
    // properties()/id() on 26.x.
    Object props = invoke(profile, "getProperties", "properties");
    if (!(props instanceof java.util.Map<?, ?> map)) return;

    Object textures = map.get("textures");
    boolean hasTextures =
        textures instanceof java.util.Collection<?> collection
            ? !collection.isEmpty()
            : textures != null && !String.valueOf(textures).isEmpty();
    if (!hasTextures) return;

    Object idValue = invoke(profile, "getId", "id");
    if (idValue instanceof java.util.UUID verifiedId)
      AuthCoreServer.markPremiumVerified(verifiedId, in.potenfyr.authcore.compat.Compat.networkConnection(this));
  }

  /**
   * Packet sequence validation: marks the login sequence as READY when vanilla finishes the
   * login process (same version-agnostic method set as the premium hook above).
   */
/*? if >= 1.20.2 {*/
  @Inject(
      method = "finishLoginAndWaitForClient(Lcom/mojang/authlib/GameProfile;)V",
      at = @At("TAIL"),
      require = 0)
  private void authCore$onLoginComplete(CallbackInfo ci) {
    in.potenfyr.authcore.events.ServerEvents.completePacketTracking(this);
  }
/*?}*/

  /** Reads the profile name from the hello packet (direct, remapped accessors per era). */
  private static String readName(ServerboundHelloPacket packet) {
    return in.potenfyr.authcore.compat.Compat.helloName(packet);
  }

  /**
   * The UUID the client claims (null on 1.16-1.18, whose hello carries none - every check below is
   * then skipped, exactly as before: without a claimed UUID an offline client cannot be told apart
   * from a premium one, and guessing would let cracked clients bypass the online-mode check). The
   * name-based lookups that used to run here never resolved on Fabric/Forge at all.
   */
  private static UUID readProfileId(ServerboundHelloPacket packet) {
    return in.potenfyr.authcore.compat.Compat.helloId(packet);
  }

  private static String invokeString(Object target, String method) {
    Object value = invoke(target, method);
    return value instanceof String s ? s : null;
  }

  private static Object invoke(Object target, String method) {
    try {
      return in.potenfyr.authcore.util.ReflectCache.method(target.getClass(), method).invoke(target);
    } catch (ReflectiveOperationException e) {
      return null;
    }
  }

  /** Invokes the first method name that exists on the target (version-agnostic accessors). */
  private static Object invoke(Object target, String... methodNames) {
    for (String name : methodNames) {
      Object value = invoke(target, name);
      if (value != null) return value;
    }
    return null;
  }
}
