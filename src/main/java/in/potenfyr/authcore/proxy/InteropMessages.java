package in.potenfyr.authcore.proxy;

import java.nio.charset.StandardCharsets;

/**
 * Parses AuthCore interop messages received on the proxy.
 *
 * <p>Backend servers running AuthCore broadcast {@code AUTH_CHANGED|<uuid>|<username>|<1|0>}
 * on the {@code authcore:auth} channel (and on {@code bungeecord:main} subchannel
 * {@code AuthCore}). The proxy plugin consumes both and keeps {@link SessionCache} in sync.
 *
 * <p>Only a well-formed message on one of those two channels is accepted: the payload decides
 * whether a player may move through the proxy. Only an explicit login grants a session.
 * Logout and invalid state flags clear the identified local session.
 */
public final class InteropMessages {

  public static final String CHANNEL = "authcore:auth";
  public static final String BUNGEE_SUBCHANNEL = "AuthCore";
  public static final String BUNGEE_CHANNEL = "bungeecord:main";

  private InteropMessages() {}

  /** Whether {@code channel} is one of the channels this bridge reads. */
  public static boolean isInteropChannel(String channel) {
    return CHANNEL.equals(channel) || BUNGEE_CHANNEL.equals(channel);
  }

  /**
   * Attempts to parse an interop message from raw payload bytes.
   *
   * @param channel the channel the message arrived on
   * @param data the payload bytes
   * @return {@code true} when a valid AUTH_CHANGED message was parsed and cached
   */
  public static boolean handle(String channel, byte[] data) {
    return handle(channel, data, null);
  }

  /**
   * Same, for a message that arrived on {@code owner}'s own backend connection. The state is stored
   * under the id the proxy knows: a backend that does not adopt forwarded ids sends its offline id.
   */
  public static boolean handle(String channel, byte[] data, java.util.UUID owner) {
    if (!isInteropChannel(channel) || data == null || data.length == 0) return false;

    if (BUNGEE_CHANNEL.equals(channel)) {
      // The BungeeCord channel is a sequence of writeUTF strings: subchannel, then the message.
      try (var in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(data))) {
        return BUNGEE_SUBCHANNEL.equals(in.readUTF()) && apply(in.readUTF(), owner);
      } catch (java.io.IOException malformed) {
        return false;
      }
    }
    return apply(new String(data, StandardCharsets.US_ASCII), owner);
  }

  private static boolean apply(String line, java.util.UUID owner) {
    // NUL padding at the end of a plugin-message buffer must not defeat the match.
    int end = line.length();
    while (end > 0 && line.charAt(end - 1) == '\u0000') end--;
    if (end == 0) return false;
    line = line.substring(0, end);

    if (!line.startsWith("AUTH_CHANGED|")) return false;
    String[] parts = line.split("\\|", -1);
    if (parts.length != 4 || parts[1].length() != 36) return false;

    java.util.UUID uuid;
    try {
      uuid = java.util.UUID.fromString(parts[1]);
    } catch (IllegalArgumentException malformed) {
      return false;
    }

    if (!uuid.toString().equalsIgnoreCase(parts[1])) return false;
    if (owner != null) uuid = owner;
    if (!"0".equals(parts[3]) && !"1".equals(parts[3])) {
      SessionCache.update(uuid.toString(), false);
      return false;
    }
    if ("1".equals(parts[3]) && !in.potenfyr.authcore.util.Sanitizer.isSafeUsername(parts[2]))
      return false;
    // The cache is keyed by the canonical uuid string the gate queries
    // (Player#getUniqueId().toString()), so store it in exactly that form.
    SessionCache.update(uuid.toString(), "1".equals(parts[3]));
    return true;
  }
}
