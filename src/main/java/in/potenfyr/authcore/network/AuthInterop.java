package in.potenfyr.authcore.network;

import in.potenfyr.authcore.compat.Compat;
import in.potenfyr.authcore.models.Config;
import net.minecraft.server.level.ServerPlayer;

/**
 * Interop bridge between AuthCore and OTHER mods / the proxy (Velocity / BungeeCord) - 26.1+
 * (Mojang names). Broadcasts auth-state changes as lightweight plugin messages so a network can
 * coexist with a DIFFERENT authentication mod on the backend, or a proxy plugin can react to
 * logins. Channels: {@code authcore:auth} (custom Fabric) + {@code bungeecord:main} subchannel
 * {@code AuthCore} (both strings in {@code writeUTF} framing). Payload:
 * {@code AUTH_CHANGED|<uuid>|<username>|<1|0>} (ASCII).
 * Best-effort: failures are silently skipped - gameplay is never affected.
 */
public final class AuthInterop {

  private AuthInterop() {}

  /** Registers the interop channels with the player's connection (sent once per join). */
  public static void register(ServerPlayer player) {
    Config.Session.InteropConfig cfg = interopConfig();
    if (cfg == null || !cfg.enabled || player == null) return;
    Compat.sendCustomPayload(player, "minecraft:register", registerPayload(cfg));
  }

  /** Broadcasts the current auth state of a player to other mods / the proxy. */
  public static void broadcast(ServerPlayer player, boolean authenticated) {
    Config.Session.InteropConfig cfg = interopConfig();
    if (cfg == null || !cfg.enabled || player == null) return;

    String line =
        "AUTH_CHANGED|"
            + player.getUUID()
            + "|"
            + player.getName().getString()
            + "|"
            + (authenticated ? "1" : "0");

    // Custom Fabric channel (other mods)
    Compat.sendCustomPayload(player, cfg.channel, line.getBytes(java.nio.charset.StandardCharsets.US_ASCII));

    // BungeeCord plugin-messaging channel (proxy plugins), subchannel "AuthCore"
    if (cfg.bungeeChannel) {
      // BungeeCord and Velocity read this channel with readUTF and drop the connection on any
      // other framing.
      var data = new java.io.ByteArrayOutputStream();
      try (var out = new java.io.DataOutputStream(data)) {
        out.writeUTF("AuthCore");
        out.writeUTF(line);
      } catch (java.io.IOException impossible) {
        return;
      }
      Compat.sendCustomPayload(player, "bungeecord:main", data.toByteArray());
    }
  }

  /** minecraft:register payload listing the channels this mod wants to receive. */
  private static byte[] registerPayload(Config.Session.InteropConfig cfg) {
    StringBuilder sb = new StringBuilder(cfg.channel);
    if (cfg.bungeeChannel) sb.append('\u0000').append("bungeecord:main");
    return sb.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  }

  private static Config.Session.InteropConfig interopConfig() {
    if (in.potenfyr.authcore.AuthCoreServer.config == null) return null;
    return in.potenfyr.authcore.AuthCoreServer.config.session.interop;
  }
}
