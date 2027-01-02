package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.util.ReflectCache;


import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.User;

/*? if fabric {*/
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
/*?}*/
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Universal chat restriction for lobby players (1.16 - 26.x).
 *
 * <p>The chat packet handler changed across versions ({@code onGameMessage(ChatMessageC2SPacket)}
 * on 1.16-1.20.4, the signed-message handler on 1.19.3+, {@code handleChat} on 26.x). All
 * descriptors are listed as injection targets; only the ones present on the running version
 * apply, and the restriction only depends on the player state.
 *
 * <p>On 1.16-1.18.2 chat commands are sent as chat packets starting with "/" - those must NOT
 * be cancelled here: the lobby command whitelist is enforced at the command dispatcher (auth
 * commands like /login and /register stay allowed). Only plain chat is blocked for lobby
 * players when {@code allowChat} is disabled.
 */
/*? if fabric {*/
  @Environment(EnvType.SERVER)
  /*?}*/
@Pseudo
@Mixin(ServerGamePacketListenerImpl.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class ServerPlayNetworkHandlerChatMixin {

  @Shadow public ServerPlayer player;



  /**
   * Packet-based chat handler (1.16-1.18.2 legacy + 26.x modern).
   *
   * <p>On 1.16-1.18.2 commands are sent as ServerboundChatPacket starting with "/". Those must
   * NOT be cancelled here: the command dispatcher enforces the lobby whitelist (auth commands
   * like /login and /register stay allowed).
   */
  @Inject(
      method = "handleChat(Lnet/minecraft/network/protocol/game/ServerboundChatPacket;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$onChatPacket(
      net.minecraft.network.protocol.game.ServerboundChatPacket packet, CallbackInfo ci) {

    /*? if < 1.19 {*/
    /*// Commands are chat packets starting with "/" here. Let them through - the command dispatcher
    // enforces the lobby whitelist. Since 1.19 such a packet is ordinary chat.
    String message = readChatMessage(packet);
    if (message != null && message.startsWith("/")) return;
    *//*?}*/

    restrictChat(ci);
  }

  /** Shared restriction logic for every version. */
  private void restrictChat(CallbackInfo ci) {
    if (in.potenfyr.authcore.models.Lobby.users.isEmpty()) return; // fast path: nobody in limbo
    User user = User.getUser(player);

    // ClientGuard: chat-rate accounting (flood detection in the lobby).
    in.potenfyr.authcore.security.ClientGuard.recordChat(player, false);

    if (user != null && user.isInLobby.get() && !AuthCoreServer.config.lobby.allowChat) {

      AuthCoreServer.LOGGER.violation(
          false,
          user,
          user.connection, AuthCoreServer.messages.promptUserChatNotAllowed);

      ci.cancel();
    }
  }

  /** Reads the chat text from the packet across every version (message()/getMessage()/field). */
  private static String readChatMessage(Object packet) {
    if (packet == null) return null;
    // 1. Known method names (Mojang / Forge / NeoForge / Yarn dev)
    for (String m : new String[] {"message", "getMessage", "getStrippedMessage"}) {
      try {
        Object value = in.potenfyr.authcore.util.ReflectCache.method(packet.getClass(), m).invoke(packet);
        if (value instanceof String s) return s;
      } catch (Throwable ignored) {
        // try the next name
      }
    }
    // 2. Field inspection (works on Fabric Intermediary where method names are obfuscated)
    for (java.lang.reflect.Field f : packet.getClass().getDeclaredFields()) {
      try {
        if (f.getType() == String.class) {
          f.setAccessible(true);
          Object value = f.get(packet);
          if (value instanceof String s) return s;
        }
      } catch (Throwable ignored) {
        // next field
      }
    }
    // 3. Any 0-arg method returning String
    for (java.lang.reflect.Method m : packet.getClass().getDeclaredMethods()) {
      try {
        if (m.getParameterCount() == 0 && m.getReturnType() == String.class) {
          m.setAccessible(true);
          Object value = m.invoke(packet);
          if (value instanceof String s) return s;
        }
      } catch (Throwable ignored) {
        // next method
      }
    }
    return null;
  }
}
