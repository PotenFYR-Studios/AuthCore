package in.potenfyr.authcore.proxy;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import java.nio.file.Path;
// com.google.inject.Inject is the annotation Velocity expects and is present in both
// Guice 5 (velocity-api 3.1.x) and Guice 7 (3.5.x); javax.inject was dropped by Guice 7.
import com.google.inject.Inject;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

/**
 * Velocity plugin entrypoint - activated automatically when the AuthCore jar is dropped into a
 * Velocity proxy's {@code plugins/} folder (see {@code velocity-plugin.json}).
 *
 * <p>Auto-detects the environment, creates {@code config/authcore-proxy.properties}, listens
 * for AuthCore interop messages from backends and keeps the network session cache in sync.
 * Velocity dispatches by the exact event type of a handler, so every handler takes the real event.
 */
@Plugin(
    id = "authcore",
    name = "AuthCore",
    // Compile-time constant - keeps the plugin descriptor in step with the mod version
    // instead of a third hardcoded copy of it.
    version = in.potenfyr.authcore.AuthCoreServer.MOD_VERSION,
    description = "Network auth-state bridge: tracks which players authenticated on AuthCore backends.",
    authors = {"Ded3ec"})
public final class VelocityEntry {

  private final ProxyServer server;
  private final Logger logger;
  private ProxyConfig config;

  @Inject
  public VelocityEntry(ProxyServer server, Logger logger) {
    this.server = server;
    this.logger = logger;
  }

  @Subscribe
  public void onProxyInitialize(ProxyInitializeEvent event) {
    try {
      config = ProxyConfig.load(Path.of("config"));
      // Velocity only reports plugin messages on channels that are registered here.
      server.getChannelRegistrar().register(
          MinecraftChannelIdentifier.from(InteropMessages.CHANNEL),
          MinecraftChannelIdentifier.from(InteropMessages.BUNGEE_CHANNEL));
      if (config.logEvents)
        logger.info(
            "AuthCore proxy mode enabled (Velocity detected) - config: config/authcore-proxy.properties");
      if (config.blockUnauthenticated)
        logger.info(
            "AuthCore proxy-side auth ACTIVE - unauthenticated players may only reach auth-server '{}' (checked on backend connect).",
            config.authServer.isBlank() ? "(first landing server)" : config.authServer);
    } catch (Throwable err) {
      logger.warn("AuthCore proxy mode failed to start: {}", err.toString());
    }
  }

  /**
   * Blocks unauthenticated players from GAME servers.
   *
   * <p>The gate runs when the player is about to be connected to a backend, NOT at proxy login. A
   * login-time gate can never be satisfied: the player must first reach a backend to run /login or
   * /register, and only then do the backends broadcast the AUTH_CHANGED message that marks the
   * session. Unauthenticated players are redirected to the configured auth server (or kept on the
   * first server they land on), and blocked from any other server until they authenticate.
   */
  @Subscribe
  public void onServerPreConnect(ServerPreConnectEvent event) {
    if (config == null || !config.enabled || !config.blockUnauthenticated) return;
    try {
      var player = event.getPlayer();
      var target = event.getResult().getServer().orElse(null);
      if (target == null) return; // already denied by another plugin

      // The auth/hub server is always reachable - that is where /login and /register live.
      if (ProxyAuthGate.isAuthServer(target.getServerInfo().getName(), config)) return;
      if (ProxyAuthGate.hasValidSession(player.getUniqueId(), config, logger::warn)) return;

      if (player.getCurrentServer().isEmpty()) {
        // Initial connect: never disconnect the player here - send them to the auth server when
        // one is configured, otherwise let them stay on the first server they landed on.
        if (config.authServer.isBlank()) return;
        var auth = server.getServer(config.authServer.trim()).orElse(null);
        if (auth == null) {
          logger.error(
              "AuthCore proxy auth: auth-server '{}' is not a registered Velocity server - allowing the initial connect; fix auth-server in config/authcore-proxy.properties.",
              config.authServer);
          return;
        }
        event.setResult(ServerPreConnectEvent.ServerResult.allowed(auth));
        player.sendMessage(Component.text(config.kickMessage));
        return;
      }

      // A transfer to a game server before authenticating -> stay on the current server.
      event.setResult(ServerPreConnectEvent.ServerResult.denied());
      player.sendMessage(Component.text(config.kickMessage));
    } catch (Throwable err) {
      // Never let a gate bug crash the proxy - but an unidentifiable failure must not open the
      // gate: deny unless the operator explicitly chose fail-open behavior.
      logger.warn("AuthCore proxy auth: server gate error - {}", err.toString());
      if (config.failClosed) event.setResult(ServerPreConnectEvent.ServerResult.denied());
    }
  }

  /** The session belongs to one connection: the next one has to authenticate on a backend again. */
  @Subscribe
  public void onDisconnect(DisconnectEvent event) {
    // A rejected second login carries the same uuid and must not clear the live player's session.
    if (event.getLoginStatus() == DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN)
      SessionCache.update(event.getPlayer().getUniqueId().toString(), false);
  }

  @Subscribe
  public void onPluginMessage(PluginMessageEvent event) {
    if (config == null || !config.enabled) return;
    String channel = event.getIdentifier().getId();
    if (!InteropMessages.isInteropChannel(channel)) return;

    // SECURITY: AUTH_CHANGED payloads are client-spoofable if accepted from players. Only backend
    // connections may speak for AuthCore. Everything on the AuthCore channel is consumed here; the
    // shared BungeeCord channel is only consumed for AuthCore's own messages.
    boolean backend = event.getSource() instanceof ServerConnection;
    boolean handled = event.getSource() instanceof ServerConnection connection
        && InteropMessages.handle(channel, event.getData(), connection.getPlayer().getUniqueId());
    if (handled) SessionCache.prune(config.sessionTimeoutMs);
    if (handled || !backend || InteropMessages.CHANNEL.equals(channel))
      event.setResult(PluginMessageEvent.ForwardResult.handled());
  }
}
