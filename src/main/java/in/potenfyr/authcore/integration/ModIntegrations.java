package in.potenfyr.authcore.integration;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.compat.Compat;
import net.minecraft.server.level.ServerPlayer;

/**
 * Optional runtime integrations with OTHER server mods (DiscordSRV, InteractiveChat, ...).
 *
 * <p>Every integration is best-effort and reflection-based - exactly like the Floodgate and
 * LuckPerms hooks. When the mod is not installed (or its API changed), the integration is
 * skipped silently and AuthCore keeps working. Nothing here is ever allowed to throw into the
 * gameplay path.
 *
 * <p>Compatibility contract: AuthCore's restrictions (chat, commands, movement, inventory)
 * only ever apply to players inside the auth lobby - for authenticated players AuthCore does
 * not touch chat, packets or gameplay, so other mods are unaffected.
 */
public final class ModIntegrations {

  private ModIntegrations() {}

  /** Only Carpet's own synthetic player and transport qualify. Never trust a name or UUID. */
  public static boolean carpetActor(ServerPlayer player) {
    return player != null && player.connection != null
        && player.getClass().getName().equals("carpet.patches.EntityPlayerMPFake")
        && player.connection.getClass().getName().equals("carpet.patches.NetHandlerPlayServerFake")
        && Compat.isModLoaded("carpet");
  }

  public static boolean vanished(ServerPlayer player) {
    if (player == null || !Compat.isModLoaded("vanish")) return false;
    try {
      return (boolean) Class.forName("me.drex.vanish.api.VanishAPI")
          .getMethod("isVanished", net.minecraft.world.entity.Entity.class).invoke(null, player);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
      return true; // No visibility disclosure if the installed provider is incompatible.
    }
  }

  public static boolean visibleTo(ServerPlayer actor, ServerPlayer observer) {
    if (actor == null || actor == observer || !vanished(actor)) return true;
    if (observer == null) return false;
    try {
      return (boolean) Class.forName("me.drex.vanish.api.VanishAPI")
          .getMethod("canSeePlayer", ServerPlayer.class, ServerPlayer.class).invoke(null, actor, observer);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
      return false;
    }
  }

  /** Snapshot on the game thread before filtering a query or panel response. */
  public static java.util.Set<UUID> hiddenFrom(ServerPlayer observer) {
    var server = AuthCoreServer.server;
    if (server == null || !Compat.isModLoaded("vanish")) return java.util.Set.of();
    var ids = new java.util.HashSet<UUID>();
    for (ServerPlayer actor : server.getPlayerList().getPlayers()) {
      if (visibleTo(actor, observer)) continue;
      ids.add(actor.getUUID());
      var user = in.potenfyr.authcore.models.User.getUser(actor);
      if (user != null) ids.add(user.uuid);
    }
    return ids;
  }

  public static boolean setVanish(ServerPlayer player, boolean hidden) {
    if (player == null || !Compat.isModLoaded("vanish")) return false;
    try {
      // At join the player may not be in the provider's player list yet. Its entity cache
      // still has the old value. Only claim a transition the provider actually made.
      boolean changed = (boolean) Class.forName("me.drex.vanish.api.VanishAPI")
          .getMethod("setVanish", ServerPlayer.class, boolean.class).invoke(null, player, hidden);
      try {
        Class.forName("me.drex.vanish.util.VanishedEntity").getMethod("vanish$setDirty").invoke(player);
      } catch (ReflectiveOperationException | LinkageError ignored) {
        // Older Vanish releases have no dirty flag.
      }
      return changed;
    } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
      AuthCoreServer.LOGGER.warn(false, "Vanish state change failed");
      return false;
    }
  }

  // ------------------------------------------------------------------ detection

  /** DiscordSRV account-link API shapes tried in order (best-effort, cached once). */
  private static volatile Object discordSrvAccountLinkManager = null;
  private static volatile boolean discordSrvResolved = false;

  /** Whether the DiscordSRV mod/plugin is loaded on this server. */
  public static boolean isDiscordSrvLoaded() {
    return Compat.isModLoaded("discordsrv");
  }

  /** Whether InteractiveChat (or the rec fork) is loaded on this server. */
  public static boolean isInteractiveChatLoaded() {
    return Compat.isModLoaded("interactivechat") || Compat.isModLoaded("interactivechatrec");
  }

  /** Human-readable status of every optional integration (for /authcore compat). */
  public static String status() {
    StringBuilder sb = new StringBuilder();
    sb.append("DiscordSRV    : ").append(isDiscordSrvLoaded() ? "detected" : "not installed")
        .append(isDiscordSrvLoaded() && resolveAccountLinkManager() != null ? " (link sync active)" : "")
        .append('\n');
    sb.append("InteractiveChat: ").append(isInteractiveChatLoaded() ? "detected (compatible)" : "not installed")
        .append('\n');
    for (String mod : new String[] {"luckperms", "floodgate", "vanish", "carpet"})
      sb.append(mod).append(Compat.isModLoaded(mod) ? " detected" : " absent").append('\n');
    return sb.toString();
  }

  // ------------------------------------------------------------ DiscordSRV sync

  /**
   * Resolves the DiscordSRV {@code AccountLinkManager} reflectively (API shapes changed
   * across DiscordSRV versions). Returns {@code null} when unavailable.
   */
  private static Object resolveAccountLinkManager() {
    if (discordSrvResolved) return discordSrvAccountLinkManager;
    discordSrvResolved = true;

    if (!isDiscordSrvLoaded()) return null;

    try {
      // DiscordSRV 1.26+: github.discordsrv.discordsrv.api.DiscordSRVApi.instance()
      Class<?> apiClass = Class.forName("github.discordsrv.discordsrv.api.DiscordSRVApi");
      Object api = apiClass.getMethod("instance").invoke(null);
      if (api == null) return null;
      for (String m : new String[] {"getAccountLinkManager", "getAccountLinkManager"}) {
        try {
          Object manager = api.getClass().getMethod(m).invoke(api);
          if (manager != null) {
            discordSrvAccountLinkManager = manager;
            AuthCoreServer.LOGGER.info(
                true, "DiscordSRV integration: account-link sync is active.");
            return manager;
          }
        } catch (ReflectiveOperationException ignored) {
          // try the next shape
        }
      }
    } catch (ReflectiveOperationException | RuntimeException ignored) {
      // DiscordSRV API not available on this version - integration stays off
    }
    return null;
  }

  /**
   * Reads the Discord user id DiscordSRV has linked to this player (best-effort; {@code null}
   * when DiscordSRV is absent, the player is not linked or the API is unreachable).
   *
   * @param uuid the player's UUID
   * @return the Discord snowflake as a string, or {@code null}
   */
  public static String linkedDiscordId(UUID uuid) {
    Object manager = resolveAccountLinkManager();
    if (manager == null || uuid == null) return null;
    try {
      for (String m :
          new String[] {"getDiscordIdForPlayer", "getDiscordId", "getDiscordIdForPlayer"}) {
        try {
          Object id = manager.getClass().getMethod(m, UUID.class).invoke(manager, uuid);
          if (id != null) return String.valueOf(id);
        } catch (ReflectiveOperationException ignored) {
          // try the next shape
        }
      }
    } catch (RuntimeException ignored) {
      // DiscordSRV not ready - ignore
    }
    return null;
  }

  /** Per-player cache of imported Discord ids (avoid repeated reflection/DB calls). */
  private static final ConcurrentHashMap<UUID, String> DISCORD_ID_CACHE = new ConcurrentHashMap<>();

  /**
   * Import hook called after a successful authentication: if DiscordSRV has a linked Discord
   * account for this player, it is stored on the AuthCore user so notifications and webhooks
   * can address the Discord identity (idempotent, cached, never blocks).
   *
   * @param player the authenticated player
   * @param user the AuthCore user
   */
  public static void onAuthSuccess(ServerPlayer player, in.potenfyr.authcore.models.User user) {
    if (player == null || user == null) return;
    if (!isDiscordSrvLoaded()) return;

    UUID uuid = player.getUUID();
    String cached = DISCORD_ID_CACHE.get(uuid);
    if (cached != null) {
      if (user.discordId == null || user.discordId.isEmpty())
        user.discordId = cached;
      return;
    }

    String discordId = linkedDiscordId(uuid);
    if (discordId == null || discordId.isBlank()) return;

    DISCORD_ID_CACHE.put(uuid, discordId);
    if (user.discordId == null || user.discordId.isEmpty()) {
      user.discordId = discordId;
      user.update("DiscordSRV link imported");
      in.potenfyr.authcore.compat.Compat.refreshCommandTree(user.player.get());
      AuthCoreServer.LOGGER.debug(
          true, "Imported DiscordSRV link for {} ({}).", user.username, discordId);
    }
  }

  /** Clears the per-player Discord-id cache on leave (memory hygiene). */
  public static void onLeave(UUID uuid) {
    if (uuid != null) DISCORD_ID_CACHE.remove(uuid);
  }
}
