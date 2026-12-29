package in.potenfyr.authcore.proxy;

import in.potenfyr.authcore.security.RateLimiter;
import in.potenfyr.authcore.security.LobbyPacketPolicy;
import in.potenfyr.authcore.models.Config;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.IntStream;

/** Standalone local checks. No Minecraft runtime, Redis or network required. */
public final class AuthStateTest {
  private static void check(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  private static boolean message(UUID id, String fields) {
    return InteropMessages.handle(InteropMessages.CHANNEL,
        ("AUTH_CHANGED|" + id + "|" + fields).getBytes(StandardCharsets.US_ASCII));
  }

  public static void main(String[] args) throws Exception {
    var dir = java.nio.file.Files.createTempDirectory("auth-state");
    ProxyConfig config;
    try {
      config = ProxyConfig.load(dir);
    } finally {
      java.nio.file.Files.deleteIfExists(dir.resolve("authcore-proxy.properties"));
      java.nio.file.Files.delete(dir);
    }
    config.redisHost = "";
    UUID id = UUID.randomUUID();
    check(!ProxyAuthGate.hasValidSession(null, config, null));
    check(!ProxyAuthGate.hasValidSession(id, null, null));
    check(!ProxyAuthGate.hasValidSession(id, config, null));
    check(!SessionCache.isAuthenticated(null, 1000));
    check(!message(id, "|1"));
    check(!message(id, "Invalid Name|1"));
    check(ProxyAuthGate.validSessionRecord("deadbeef:Player"));
    for (String invalid : new String[] {null, "", "unknown", "deadbeef:", "xxxxxxxx:Steve",
        "deadbeef:Player:extra", "deadbeef:Invalid Name"}) {
      check(!ProxyAuthGate.validSessionRecord(invalid));
    }
    check(message(id, "Player|1"));
    check(!message(id, "Player|unknown"));
    check(!ProxyAuthGate.hasValidSession(id, config, null));
    check(message(id, "Player|1"));
    check(ProxyAuthGate.hasValidSession(id, config, null));
    check(message(id, "Player|0"));
    check(!ProxyAuthGate.hasValidSession(id, config, null));
    for (long timeout : new long[] {0, -1, Long.MIN_VALUE}) {
      check(message(id, "Player|1"));
      check(!SessionCache.isAuthenticated(id.toString(), timeout));
      check(message(id, "Player|1"));
      SessionCache.prune(timeout);
      check(!ProxyAuthGate.hasValidSession(id, config, null));
    }
    check(!RateLimiter.tryMfa(null, id));
    check(!RateLimiter.tryMfa("127.0.0.1", null));
    long accepted = IntStream.range(0, 32).parallel()
        .filter(i -> RateLimiter.tryMfa("127.0.0.1", id)).count();
    check(accepted == 5);
    var lobby = new Config.Lobby();
    check(LobbyPacketPolicy.blocked(null, lobby));
    for (var action : LobbyPacketPolicy.Action.values()) {
      check(LobbyPacketPolicy.blocked(action, null));
      check(LobbyPacketPolicy.blocked(action, lobby));
    }
    lobby.allowMovement = true;
    check(!LobbyPacketPolicy.blocked(LobbyPacketPolicy.Action.MOVEMENT, lobby));
    check(LobbyPacketPolicy.blocked(LobbyPacketPolicy.Action.UNKNOWN, lobby));
    check(LobbyPacketPolicy.blocked(LobbyPacketPolicy.classifyPlayerCommand(""), lobby));
    System.out.println("AuthStateTest passed");
  }
}
