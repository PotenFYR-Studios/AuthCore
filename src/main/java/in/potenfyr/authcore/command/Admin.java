package in.potenfyr.authcore.command;

import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.security.SecurityLog;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.UUID;
import in.potenfyr.authcore.integration.ModIntegrations;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.Messages;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.util.Database;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.util.TimeManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.server.level.ServerPlayer;
import in.potenfyr.authcore.util.HoconConf;
import in.potenfyr.authcore.network.McApiManager;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import static in.potenfyr.authcore.command.CommandTree.argument;
import static net.minecraft.commands.Commands.literal;


/**
 * Registers and handles all administrative commands for the AuthCoreServer mod.
 *
 * <p>This class provides a comprehensive set of server-side administration tools for managing
 * authentication-related data, player sessions, modes, passwords, and limbo spawn locations. All
 * commands are registered under the root literal {@code /authcore} and are protected by
 * configurable LuckPerms nodes and operator permission levels.
 */
public class Admin {

  /**
   * Registers all AuthCoreServer administrative commands with the server's command dispatcher.
   *
   * <p>The command tree is structured as {@code /authcore <subcommand> [arguments]} and includes
   * functionality for reloading configuration, listing players, managing player data, sessions,
   * passwords, authentication modes, and setting the limbo spawn location.
   *
   * @param dispatcher the Brigadier command dispatcher provided by the Minecraft server
   */
  public static void load(CommandDispatcher<CommandSourceStack> dispatcher) {
    // A live datapack predicate avoids leaving a trusted tag in saved player data.
    dispatcher.register(literal("authcore-authenticated").executes(ctx ->
        in.potenfyr.authcore.api.AuthCoreApi.isAuthenticated(
            McApiManager.PermissionUtil.resolvePlayer(ctx)) ? 1 : 0));
    // Pruned after building: intermediate literals whose permission sits on a deeper argument are
    // only offered when the source can actually reach something below them.
    var root = dispatcher.register(
        literal("authcore")
            .requires(CommandTree.require(CommandVisibility::canUseAdmin))
            .then(
                literal("reload")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .executes(ctx -> reloadCommand(ctx.getSource())))
            .then(
                literal("simulate")
                    .requires(CommandTree.require(CommandVisibility::canSimulate))
                    .executes(ctx -> simulateCommand(ctx.getSource())))
            .then(
                literal("map-image")
                    .requires(CommandTree.require(CommandVisibility::canMapImage))
                    .then(
                        literal("show")
                            .then(
                                argument("player", EntityArgument.player())
                                    .executes(
                                        ctx ->
                                            mapImageShowCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player")))))
                    .then(
                        literal("clear")
                            .then(
                                argument("player", EntityArgument.player())
                                    .executes(
                                        ctx ->
                                            mapImageClearCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player")))))
                    .then(
                        literal("qr")
                            .then(
                                argument("player", EntityArgument.player())
                                    .then(
                                        argument("text", StringArgumentType.greedyString())
                                            .executes(
                                                ctx ->
                                                    mapImageQrCommand(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        StringArgumentType.getString(
                                                            ctx, "text"))))))
                    .then(
                        literal("captcha")
                            .then(
                                argument("player", EntityArgument.player())
                                    .executes(
                                        ctx ->
                                            mapImageCaptchaCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player")))))
                    .then(
                        literal("captcha-verify")
                            .then(
                                argument("player", EntityArgument.player())
                                    .then(
                                        argument("code", StringArgumentType.word())
                                            .executes(
                                                ctx ->
                                                    mapImageCaptchaVerifyCommand(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        StringArgumentType.getString(
                                                            ctx, "code")))))))
            .then(
                literal("list")
                    .then(listCommand("players", a -> a.listPlayers))
                    .then(listCommand("sessions", a -> a.listPlayers))
                    .then(listCommand("online-players", a -> a.listOnlineModePlayers))
                    .then(listCommand("offline-players", a -> a.listOfflineModePlayers)))
            .then(
                literal("delete")
                    .then(
                        literal("player")
                            .then(
                                argument("player", EntityArgument.player())
                                    .requires(CommandTree.require(
                                        ctx ->
                                            McApiManager.PermissionUtil.hasForSource(                                                ctx,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .deletePlayer
                                                    .luckPermsNode,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .deletePlayer
                                                    .permissionsLevel)))
                                    .then(literal("confirm").executes(
                                        ctx ->
                                            deletePlayerCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player")))))))
            .then(
                literal("destroy-session")
                    .then(
                        argument("player", EntityArgument.player())
                            .requires(CommandTree.require(
                                ctx ->
                                    McApiManager.PermissionUtil.hasForSource(                                        ctx,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .destroyPlayerSession
                                            .luckPermsNode,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .destroyPlayerSession
                                            .permissionsLevel)))
                            .executes(
                                ctx ->
                                    destroyUserSessionCommand(
                                        ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player")))))
            .then(
                literal("network-ban")
                    .requires(CommandTree.require(CommandVisibility::canNetworkBan))
                    .then(
                        argument("name", StringArgumentType.word())
                            .executes(
                                ctx ->
                                    networkBanCommand(
                                        ctx.getSource(), StringArgumentType.getString(ctx, "name"), 0))
                            .then(
                                argument(
                                        "minutes",
                                        com.mojang.brigadier.arguments.IntegerArgumentType.integer(
                                            1, 5_256_000))
                                    .executes(
                                        ctx ->
                                            networkBanCommand(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "name"),
                                                com.mojang.brigadier.arguments.IntegerArgumentType
                                                    .getInteger(ctx, "minutes"))))))
            .then(
                literal("network-unban")
                    .requires(CommandTree.require(CommandVisibility::canNetworkBan))
                    .then(
                        argument("name", StringArgumentType.word())
                            .executes(
                                ctx ->
                                    networkUnbanCommand(
                                        ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
            .then(
                literal("set-password")
                    .then(
                        argument("player", EntityArgument.player())
                            .then(
                                argument("new-password", StringArgumentType.string())
                                    .requires(CommandTree.require(
                                        ctx ->
                                            McApiManager.PermissionUtil.hasForSource(                                                ctx,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setPlayerPassword
                                                    .luckPermsNode,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setPlayerPassword
                                                    .permissionsLevel)))
                                    .executes(
                                        ctx ->
                                            setPlayerNewPasswordCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"),
                                                StringArgumentType.getString(
                                                    ctx, "new-password"))))))
            .then(
                literal("whois")
                    .then(
                        argument("username", StringArgumentType.string())
                            .requires(CommandTree.require(
                                ctx ->
                                    McApiManager.PermissionUtil.hasForSource(                                        ctx,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .luckPermsNode,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .permissionsLevel)))
                            .executes(
                                ctx ->
                                    WhoIsUserByUsernameCommand(
                                        ctx.getSource(),
                                        null,
                                        StringArgumentType.getString(ctx, "username"),
                                        null)))
                    .then(
                        argument("uuid", UuidArgument.uuid())
                            .requires(CommandTree.require(
                                ctx ->
                                    McApiManager.PermissionUtil.hasForSource(                                        ctx,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .luckPermsNode,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .permissionsLevel)))
                            .executes(
                                ctx ->
                                    WhoIsUserByUsernameCommand(
                                        ctx.getSource(),
                                        null,
                                        null,
                                        UuidArgument.getUuid(ctx, "uuid"))))
                    .then(
                        argument("player", EntityArgument.player())
                            .requires(CommandTree.require(
                                ctx ->
                                    McApiManager.PermissionUtil.hasForSource(                                        ctx,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .luckPermsNode,
                                        AuthCoreServer.config
                                            .commands
                                            .admin
                                            .whoisUsername
                                            .permissionsLevel)))
                            .executes(
                                ctx ->
                                    WhoIsUserByUsernameCommand(
                                        ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player"),
                                        null,
                                        null))))
            .then(
                literal("set-mode")
                    .then(
                        literal("online")
                            .then(
                                argument("player", EntityArgument.player())
                                    .requires(CommandTree.require(
                                        ctx ->
                                            McApiManager.PermissionUtil.hasForSource(                                                ctx,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setOnlineModePlayer
                                                    .luckPermsNode,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setOnlineModePlayer
                                                    .permissionsLevel)))
                                    .then(literal("confirm").executes(
                                        ctx ->
                                            setOnlineModePlayerCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"))))))
                    .then(
                        literal("offline")
                            .then(
                                argument("player", EntityArgument.player())
                                    .requires(CommandTree.require(
                                        ctx ->
                                            McApiManager.PermissionUtil.hasForSource(                                                        ctx,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setOfflineModePlayer
                                                    .luckPermsNode,
                                                AuthCoreServer.config
                                                    .commands
                                                    .admin
                                                    .setOfflineModePlayer
                                                    .permissionsLevel)))
                                    .then(literal("confirm").executes(
                                        ctx ->
                                            setOfflineModePlayerCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player")))))))
            .then(
                literal("set-spawn")
                    .then(
                        literal("limbo")
                            .then(
                                argument("x-cord", DoubleArgumentType.doubleArg())
                                    .then(
                                        argument("y-cord", DoubleArgumentType.doubleArg())
                                            .then(
                                                argument("z-cord", DoubleArgumentType.doubleArg())
                                                    .requires(CommandTree.require(
                                                        ctx ->
                                                            McApiManager.PermissionUtil.hasForSource(                                                                ctx,
                                                                AuthCoreServer.config
                                                                    .commands
                                                                    .admin
                                                                    .setSpawnLocation
                                                                    .luckPermsNode,
                                                                AuthCoreServer.config
                                                                    .commands
                                                                    .admin
                                                                    .setSpawnLocation
                                                                    .permissionsLevel)))
                                                     .executes(
                                                         ctx ->
                                                             SetLimboSpawnLocationCommand(
                                                                 ctx.getSource(),
                                                                 DoubleArgumentType.getDouble(
                                                                     ctx, "x-cord"),
                                                                 DoubleArgumentType.getDouble(
                                                                      ctx, "y-cord"),
                                                                 DoubleArgumentType.getDouble(
                                                                      ctx, "z-cord"))))))))
            .then(
                literal("backup")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .executes(ctx -> backupDatabaseCommand(ctx.getSource())))
            .then(
                literal("export")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .executes(ctx -> exportUsersCommand(ctx.getSource())))
            .then(
                literal("resetpw")
                    .then(
                        argument("player", EntityArgument.player())
                            .then(
                                argument("new-password", StringArgumentType.string())
                                    .requires(CommandTree.require(
                                        ctx ->
                                            McApiManager.PermissionUtil.hasForSource(
                                                ctx,
                                                AuthCoreServer.config.commands.admin.setPlayerPassword.luckPermsNode,
                                                AuthCoreServer.config.commands.admin.setPlayerPassword.permissionsLevel)))
                                    .executes(
                                        ctx ->
                                            setPlayerNewPasswordCommand(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"),
                                                StringArgumentType.getString(
                                                    ctx, "new-password"))))))
            .then(
                literal("maintenance")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .then(
                        literal("on")
                            .executes(ctx -> maintenanceCommand(ctx.getSource(), true)))
                    .then(
                        literal("off")
                            .executes(ctx -> maintenanceCommand(ctx.getSource(), false))))
            .then(
                literal("invite")
                    .requires(CommandTree.require(ctx -> McApiManager.PermissionUtil.hasForSource(ctx,
                        AuthCoreServer.config.commands.admin.invite.luckPermsNode,
                        AuthCoreServer.config.commands.admin.invite.permissionsLevel)))
                    .then(argument("player", EntityArgument.player())
                        .executes(ctx -> {
                          ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                          User user = User.users.get(target.getUUID());
                          ServerPlayer actor = in.potenfyr.authcore.compat.Compat.sourcePlayer(ctx.getSource());
                          if (user == null || !user.invite(target))
                            return sendTemplate(actor, AuthCoreServer.messages.promptUserInvalidCredentials, 0);
                          in.potenfyr.authcore.security.SecurityLog.log("INVITE", user.username);
                          AuthCoreServer.LOGGER.toUser(1, target.connection, AuthCoreServer.messages.promptInvitationIssued);
                          return sendTemplate(actor, AuthCoreServer.messages.promptInvitationIssued, 1);
                        })))
            .then(
                literal("validate")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .executes(ctx -> validateConfigCommand(ctx.getSource(), "current"))
                    .then(literal("premium").executes(ctx -> validateConfigCommand(ctx.getSource(), "premium")))
                    .then(literal("hybrid").executes(ctx -> validateConfigCommand(ctx.getSource(), "hybrid")))
                    .then(literal("proxy").executes(ctx -> validateConfigCommand(ctx.getSource(), "proxy"))))
            .then(
                literal("compat")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .executes(ctx -> compatReportCommand(ctx.getSource())))
            .then(
                literal("history")
                    .then(
                        argument("player", EntityArgument.player())
                            .requires(CommandTree.require(
                                ctx ->
                                    McApiManager.PermissionUtil.hasForSource(
                                        ctx,
                                        AuthCoreServer.config.commands.admin.whoisUsername.luckPermsNode,
                                        AuthCoreServer.config.commands.admin.whoisUsername.permissionsLevel)))
                             .executes(
                                 ctx ->
                                     loginHistoryCommand(
                                         ctx.getSource(),
                                         EntityArgument.getPlayer(ctx, "player")))))
            .then(
                literal("import")
                    .requires(CommandTree.require(
                        ctx ->
                            McApiManager.PermissionUtil.hasForSource(
                                ctx,
                                AuthCoreServer.config.commands.admin.reload.luckPermsNode,
                                AuthCoreServer.config.commands.admin.reload.permissionsLevel)))
                    .then(
                        literal("authme")
                            .then(
                                argument("database-file", StringArgumentType.string())
                                    .executes(
                                        ctx ->
                                            importAuthMeCommand(
                                                ctx.getSource(),
                                                StringArgumentType.getString(
                                                    ctx, "database-file")))))));
    // A player must be logged in to run any admin command.
    // Feature subcommands additionally explain when their feature is off.
    CommandTree.guardExecution(root, CommandVisibility.LOGGED_IN);
    CommandTree.guardChild(root, "map-image", CommandVisibility.MAP_IMAGE);
    CommandTree.guardChild(root, "network-ban", CommandVisibility.NETWORK_BAN);
    CommandTree.guardChild(root, "network-unban", CommandVisibility.NETWORK_BAN);
    CommandTree.guardChild(root, "simulate", CommandVisibility.SIMULATE);
    CommandTree.pruneUnusable(root);
  }

  /**
   * Creates a backup copy of the local SQLite database (MySQL/PostgreSQL users get a console
   * notice instead - use the DB tooling of the respective server).
   *
   * @param source the command source (player or console)
   * @return 1 on success, 0 on failure
   */
  private static int backupDatabaseCommand(CommandSourceStack source) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player != null)
        AuthCoreServer.LOGGER.debug(
            1, "{} used '/authcore backup' command in the Server!", player.getName().getString());

      if (Database.dialect != Database.Dialect.SQLITE) {
        return sendTemplate(
            player, AuthCoreServer.messages.promptAdminBackupUnsupported, 0, String.valueOf(Database.dialect));
      }

      // One backup implementation (consistent WAL-safe snapshot + write-behind flush) for the
      // command and the automatic backups - the command used to copy the raw .db file itself.
      java.nio.file.Path backup = in.potenfyr.authcore.security.Backups.backupSqlite();

      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptAdminBackupDone, backup);
      return AuthCoreServer.LOGGER.info(1, "Database backup created: {}", backup);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore backup' Command: ", err);
    }
  }

  /**
   * Shows the recent login history for a player.
   *
   * @param source the command source
   * @param target the target player
   * @return 1 on success, 0 on failure
   */
  private static int loginHistoryCommand(CommandSourceStack source, ServerPlayer target) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (!ModIntegrations.visibleTo(target, player))
        return sendTemplate(player, AuthCoreServer.messages.promptAdminUserNotFound, 0, target.getName().getString());
      UUID uuid = target.getUUID();
      User user = User.getUser(target.getName().getString(), uuid);

      if (user == null) {
        return sendTemplate(
            player, AuthCoreServer.messages.promptAdminUserNotCached, 0, target.getName().getString());
      }

      java.util.ArrayList<String> history = User.fetchLoginHistory(uuid, 10);
      String detail =
          history.isEmpty()
              ? "No login history recorded yet."
              : String.join("\n", history);

      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            player.connection,
            AuthCoreServer.messages.promptAdminLoginHistory,
            user.username,
            detail);
      return AuthCoreServer.LOGGER.info(
          1, "Login history for '{}':\n{}", user.username, detail);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore history' Command: ", err);
    }
  }

  /**
   * Exports all user accounts to a JSON file in the backups directory (works with every
   * database backend).
   *
   * @param source the command source (player or console)
   * @return 1 on success, 0 on failure
   */
  private static int exportUsersCommand(CommandSourceStack source) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player != null)
        AuthCoreServer.LOGGER.debug(
            1, "{} used '/authcore export' command in the Server!", player.getName().getString());

      com.google.gson.JsonArray list = new com.google.gson.JsonArray();
      for (User u : User.users.values()) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("uuid", u.uuid.toString());
        o.addProperty("username", u.username);
        o.addProperty("email", u.email);
        o.addProperty("nickname", u.nickname);
        o.addProperty("mode", u.isPremium ? "online-mode" : "offline-mode");
        o.addProperty("ip", u.ipAddress);
        o.addProperty("country", u.country.get());
        o.addProperty("registered", u.isRegistered.get());
        o.addProperty("registeredAtMs", u.registeredAtMs);
        o.addProperty("userCreatedMs", u.userCreatedMs);
        o.addProperty("risk", u.riskScore);
        o.addProperty("locked", u.isLocked());
        list.add(o);
      }

      java.nio.file.Path backupDir = AuthCoreServer.configPath.resolve("backups");
      java.nio.file.Files.createDirectories(backupDir);
      String stamp =
          new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date());
      java.nio.file.Path out = backupDir.resolve("users-export-" + stamp + ".json");
      java.nio.file.Files.writeString(
          out, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(list));

      in.potenfyr.authcore.security.SecurityLog.log("DB_EXPORT", "Exported " + list.size() + " users to " + out);

      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptAdminBackupDone, out);
      return AuthCoreServer.LOGGER.info(
          1, "Exported {} user(s) to {}", list.size(), out);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore export' Command: ", err);
    }
  }

  /**
   * Toggles maintenance mode (blocks all joins with a custom message).
   *
   * @param source the command source
   * @param enabled whether maintenance should be on or off
   * @return 1 on success, 0 on failure
   */
  private static int maintenanceCommand(CommandSourceStack source, boolean enabled) {
    try {
      AuthCoreServer.config.session.maintenance.enabled = enabled;
      in.potenfyr.authcore.util.HoconConf.saveConfig();

      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
      return sendTemplate(
          player,
          enabled
              ? AuthCoreServer.messages.promptAdminMaintenanceEnabled
              : AuthCoreServer.messages.promptAdminMaintenanceDisabled,
          1);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/authcore maintenance' Command: ", err);
    }
  }

  /**
   * Validates the current configuration and reports problems (ports, algorithms, database,
   * webhooks).
   *
   * @param source the command source
   * @return 1 on success, 0 on failure
   */
  private static int validateConfigCommand(CommandSourceStack source, String target) {
    try {
      StringBuilder report = new StringBuilder("AuthCore configuration validation:\n");
      int issues = 0;

      // Language
      String lang = AuthCoreServer.config.language;
      java.util.Set<String> known =
          java.util.Set.of("en", "zh", "es", "de", "fr", "pt", "ru");
      if (lang == null || lang.isBlank()) { report.append("  [WARN] language is empty (falls back to en)\n"); issues++; }
      else if (!known.contains(lang.toLowerCase())) report.append("  [INFO] language '" + lang + "' is custom (messages-" + lang + ".conf expected)\n");

      // Password hashing
      String algo = AuthCoreServer.config.passwordRules.passwordHashAlgorithm;
      java.util.Set<String> algos = java.util.Set.of("argon2", "bcrypt", "scrypt", "pbkdf2", "sha-256", "sha-512");
      if (!algos.contains(algo == null ? "" : algo.toLowerCase())) {
        report.append("  [ERROR] password-hash-algorithm '" + algo + "' is invalid\n");
        issues++;
      }

      // Ports
      int panelPort = AuthCoreServer.config.session.webPanel.port;
      if (panelPort <= 0 || panelPort > 65535) { report.append("  [ERROR] web-panel.port out of range\n"); issues++; }
      if (AuthCoreServer.config.session.honeypot.enabled
          && (AuthCoreServer.config.session.honeypot.port <= 0 || AuthCoreServer.config.session.honeypot.port > 65535)) {
        report.append("  [ERROR] honeypot.port out of range\n");
        issues++;
      }

      // Database
      if (AuthCoreServer.config.database.mysql.enabled
          && (AuthCoreServer.config.database.mysql.host.isBlank()
              || AuthCoreServer.config.database.mysql.database.isBlank())) {
        report.append("  [ERROR] MySQL enabled but host/database missing\n");
        issues++;
      }
      if (AuthCoreServer.config.database.postgres.enabled
          && (AuthCoreServer.config.database.postgres.host.isBlank()
              || AuthCoreServer.config.database.postgres.database.isBlank())) {
        report.append("  [ERROR] PostgreSQL enabled but host/database missing\n");
        issues++;
      }

      // Web panel
      if (AuthCoreServer.config.session.webPanel.enabled) {
        String token = AuthCoreServer.config.session.webPanel.token;
        String tokenFile = AuthCoreServer.config.session.webPanel.tokenFile;
        if ((token == null || token.isBlank()) && (tokenFile == null || tokenFile.isBlank()))
          report.append("  [ERROR] web panel enabled but no token/token-file set - panel will NOT start\n");
      }

      // Webhook
      if (in.potenfyr.authcore.network.Webhook.isEnabled()) {
        String url = AuthCoreServer.config.session.security.webhookUrl;
        if (!url.startsWith("https://") && !url.startsWith("http://"))
          report.append("  [WARN] webhook-url does not look like a URL\n");
      }

      // Server mode is always taken from server.properties automatically - there is no
      // config override to validate.
      net.minecraft.server.MinecraftServer srcServer = source.getServer();
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
      if (srcServer == null && player != null) {
        srcServer = in.potenfyr.authcore.compat.Compat.getServer(player);
      }
      if (srcServer != null && !AuthCoreServer.isServerDetected()) {
        AuthCoreServer.detectServerOnlineMode(in.potenfyr.authcore.compat.Compat.serverUsesAuthentication(srcServer));
      }

      var session = AuthCoreServer.config.session;
      var auth = session.authentication;
      boolean online = AuthCoreServer.isServerOnline();
      boolean proxy = session.proxySupport.enabled;
      boolean hybrid = online && session.mixedLogin() && session.allowsOfflinePlayers() && !proxy;
      boolean handshake = AuthCoreServer.isPremiumVerificationEnabled() && !AuthCoreServer.premiumHandshakeUnavailable;
      if (!AuthCoreServer.isServerDetected()) {
        report.append("  [ERROR] Cannot determine online-mode. Check the running server.\n");
        issues++;
      } else {
        report.append("  online-mode=").append(online).append(", policy=")
            .append(proxy ? "proxy" : hybrid ? "online hybrid" : online ? "vanilla" :
                !session.allowsOfflinePlayers() ? "verified only" : handshake ? "direct hybrid" : "password only")
            .append(", server-mode=").append(session.serverMode)
            .append(", premium-login=").append(session.premiumLogin)
            .append(", sessions=").append(session.sessionsEnabled())
            .append(", premium-auto-login=").append(session.premiumAutoLogin())
            .append(", reserve-premium-names=").append(auth.reservePremiumNames).append('\n');
        report.append("  UUIDs: ").append(proxy ? "check proxy forwarding" :
            online || (handshake && auth.premiumRealUuid) ? "verified Mojang IDs, offline IDs for password players" :
            "offline IDs, including verified players").append('\n');
      }
      if (!java.util.Set.of("custom", "mixed", "premium", "offline").contains(session.serverMode)
          || !java.util.Set.of("custom", "auto", "password").contains(session.premiumLogin)
          || ("offline".equals(session.serverMode) && (online || "auto".equals(session.premiumLogin)))
          || (proxy && (!"custom".equals(session.serverMode) || !"custom".equals(session.premiumLogin)))) {
        report.append("  [ERROR] Check server-mode and premium-login. Use custom for proxies. Offline requires online-mode=false and cannot auto-login premium players.\n");
        issues++;
      }
      if (proxy && session.proxySupport.trustedProxies.isEmpty()) {
        report.append("  [ERROR] No trusted proxies configured. Forwarded IPs rejected.\n");
        issues++;
      }
      if (!online && !handshake && (!session.allowsOfflinePlayers() || auth.premiumRealUuid)) {
        report.append("  [ERROR] No direct session verification. Check proxy, runtime and premium-auto-login.\n");
        issues++;
      }
      if (!online && handshake && auth.premiumRealUuid)
        report.append("  [WARN] UUID migration can move vanilla saves. Back up worlds and check mod data separately.\n");
      report.append("  Storage: ").append(AuthCoreServer.config.database.postgres.enabled ? "PostgreSQL" :
          AuthCoreServer.config.database.mysql.enabled ? "MySQL" : "SQLite");
      var db = in.potenfyr.authcore.util.Database.connection;
      report.append(db != null && !db.isClosed() ? " (open)" : " (closed)").append('\n');
      for (String mod : new String[] {"luckperms", "floodgate", "vanish", "fabric-permissions-api-v0"})
        report.append("  ").append(mod).append('=').append(in.potenfyr.authcore.compat.Compat.isModLoaded(mod)).append('\n');
      report.append("  Dry run, no changes. ");
      switch (target) {
        case "premium" -> {
          report.append("Use online-mode=true, session.server-mode=premium and proxy-support.enabled=false.\n");
          if (!online || session.mixedLogin() || proxy) issues++;
        }
        case "hybrid" -> {
          report.append("Use online-mode=false, session.server-mode=mixed and proxy-support.enabled=false. Review premium-real-uuid before switching.\n");
          if (online || !session.allowsOfflinePlayers() || !handshake) issues++;
        }
        case "proxy" -> {
          report.append("Use online-mode=false, enable proxy-support, list trusted-proxies and restrict backend access. Verify forwarding at the proxy.\n");
          if (online || !proxy) issues++;
        }
        default -> report.append("Preview /authcore validate premium, hybrid or proxy.\n");
      }
      report.append("Validation finished with " + issues + " issue(s).");
      final String finalReport = report.toString();
      final boolean hasIssues = issues > 0;
      if (player != null)
        return AuthCoreServer.LOGGER.toUser(1, player.connection, new Messages.ColTemplate() {
          {
            message.text = finalReport;
            message.color = hasIssues ? "RED" : "GREEN";
          }
        });
      return AuthCoreServer.LOGGER.info(1, finalReport);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/authcore validate' Command: ", err);
    }
  }

  /**
   * Compatibility report: loader, version groups and the state of every optional integration
   * (DiscordSRV, InteractiveChat) plus the loader-specific hooks in use.
   */
  private static int compatReportCommand(CommandSourceStack source) {
    try {
      StringBuilder report = new StringBuilder();
      report.append("AuthCore compatibility report:\n");
      report.append("  Minecraft     : ").append(in.potenfyr.authcore.compat.Compat.getGameVersion()).append('\n');
      report.append("  Loader        : ").append(in.potenfyr.authcore.compat.Compat.getLoaderVersion()).append('\n');
      report.append("  Config Ver    : ").append(AuthCoreServer.config != null ? AuthCoreServer.config.version : "?").append('\n');
      report.append("  Server Mode   : ").append(AuthCoreServer.isServerOnline() ? "online" : "offline (detected)").append('\n');

      String integrations = in.potenfyr.authcore.integration.ModIntegrations.status();
      for (String line : integrations.split("\n"))
        if (!line.isBlank()) report.append("  ").append(line).append('\n');

      report.append("  Hooks         : ").append("commands ").append(in.potenfyr.authcore.util.FabricHooks.class.getSimpleName()).append(" / mixins / fabric-api reflectively\n");
      report.append("  Compat note   : restrictions apply ONLY to lobby players - authenticated players and other mods are unaffected.\n");

      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, new Messages.ColTemplate() {
              {
                message.text = report.toString();
                message.color = "AQUA";
              }
            });
      return AuthCoreServer.LOGGER.info(1, report.toString());
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/authcore compat' Command: ", err);
    }
  }

  /**
   * Imports accounts from an AuthMe-style SQLite database ({@code /authcore import authme <file>}).
   * Existing accounts are never overwritten; weak legacy hashes are re-hashed to the configured
   * algorithm automatically on each account's next successful login.
   *
   * @param source the command source (player or console)
   * @param dbFilePath path to the AuthMe SQLite database file
   * @return 1 on success, 0 on failure
   */
  private static int importAuthMeCommand(CommandSourceStack source, String dbFilePath) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (dbFilePath == null || dbFilePath.isBlank()) {
        return sendTemplate(player, AuthCoreServer.messages.promptAdminImportUsage, 0);
      }

      java.nio.file.Path path = java.nio.file.Path.of(dbFilePath);
      if (!path.isAbsolute())
        path = AuthCoreServer.configPath.getParent().resolve(dbFilePath);

      in.potenfyr.authcore.util.AuthMeImporter.ImportResult result =
          in.potenfyr.authcore.util.AuthMeImporter.importSqlite(path);

      String report;
      if (result.error != null) report = result.error;
      else
        report =
            result
                + " - weak legacy hashes are upgraded automatically on each account's next login.";

      SecurityLog.log("IMPORT_AUTHME", report);
      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, new Messages.ColTemplate() {
              {
                message.text = report;
                message.color = result.error != null ? "RED" : "GREEN";
              }
            });
      return AuthCoreServer.LOGGER.info(result.error != null ? 0 : 1, report);
    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/authcore import' Command: ", err);
    }
  }

  /** Sends a plain red chat message to a player, or logs it to the console. */
  /** /authcore network-ban &lt;name&gt; [minutes] - network-wide ban through Redis. */
  private static int networkBanCommand(CommandSourceStack source, String name, int minutes) {
    ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
    if (!in.potenfyr.authcore.util.Sanitizer.isSafeUsername(name))
      return sendTemplate(player, AuthCoreServer.messages.promptAdminInvalidUsername, 0, name);
    if (!AuthCoreServer.config.database.redis.enabled)
      return sendTemplate(player, AuthCoreServer.messages.promptAdminRedisRequired, 0);
    String by = player != null ? player.getName().getString() : "console";
    long ttlMs = minutes > 0 ? minutes * 60_000L : 0L;
    if (!in.potenfyr.authcore.network.RedisManager.banRemotely(name, ttlMs, "banned by " + by))
      return sendTemplate(player, AuthCoreServer.messages.promptAdminRedisUnreachable, 0);

    String duration = minutes > 0 ? TimeManager.toDuration(ttlMs) : "permanently";
    in.potenfyr.authcore.security.SecurityLog.log(
        "NETWORK_BAN", name + " banned " + duration + " by " + by);
    in.potenfyr.authcore.network.Webhook.sendEmbed(
        "Network Ban", "**" + name + "** was banned " + duration + " by **" + by + "**.", 0xE74C3C);
    // Kick here, and on every other server through the event bus.
    User target = User.getUserByUsername(name);
    if (target != null && target.isActive)
      AuthCoreServer.LOGGER.toKick(
          false, target.connection, AuthCoreServer.messages.promptUserNetworkBanned);
    in.potenfyr.authcore.network.RedisManager.publishEvent("ban", name, "banned " + duration + " by " + by);
    return sendTemplate(player, AuthCoreServer.messages.promptAdminNetworkBanned, 1, name, duration);
  }

  /** /authcore network-unban &lt;name&gt;. */
  private static int networkUnbanCommand(CommandSourceStack source, String name) {
    ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
    if (!in.potenfyr.authcore.util.Sanitizer.isSafeUsername(name))
      return sendTemplate(player, AuthCoreServer.messages.promptAdminInvalidUsername, 0, name);
    if (!AuthCoreServer.config.database.redis.enabled)
      return sendTemplate(player, AuthCoreServer.messages.promptAdminRedisRequired, 0);
    if (!in.potenfyr.authcore.network.RedisManager.unbanRemotely(name))
      return sendTemplate(player, AuthCoreServer.messages.promptAdminRedisUnreachable, 0);
    String by = player != null ? player.getName().getString() : "console";
    in.potenfyr.authcore.security.SecurityLog.log("NETWORK_UNBAN", name + " unbanned by " + by);
    return sendTemplate(player, AuthCoreServer.messages.promptAdminNetworkUnbanned, 1, name);
  }

  /**
   * Sends a configurable message (messages.conf) to the admin player, or prints its text to the
   * console. Replaces the old hard-coded, always-red plain messages.
   */
  private static int sendTemplate(
      ServerPlayer player, Messages.ColTemplate template, int result, Object... args) {
    if (player != null) return AuthCoreServer.LOGGER.toUser(result, player.connection, template, args);
    String text = template.message.text;
    if (text == null || text.isBlank()) text = template.actionBar.text;
    try {
      text = String.format(text, args);
    } catch (RuntimeException badFormat) {
      // keep the raw text
    }
    return AuthCoreServer.LOGGER.info(result, text);
  }


  /**
   * Handles the {@code /authcore reload} command.
   *
   * <p>Reloads all configuration files for the AuthCoreServer mod and notifies the command sender
   * (player or console) of the result.
   *
   * @param source the command source (player or console)
   * @return 1 on success, 0 on failure
   */
  private static int reloadCommand(CommandSourceStack source) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player != null)
        AuthCoreServer.LOGGER.debug(
            1, "{} used '/authcore reload' command in the Server!", player.getName().getString());

      HoconConf.initialize();

      // Command visibility depends on config (email, Redis, map images, TOTP...): re-send every
      // online player's tree so it matches the reloaded settings.
      in.potenfyr.authcore.compat.Compat.refreshAllCommandTrees();

      // ip-rules.conf is a separate file: without this an edited allow/deny list only took
      // effect after a restart (or by accident on the next honeypot hit).
      in.potenfyr.authcore.security.IpRules.load();

      // Rotate the per-server companion attestation key on reload (invalidates all pending
      // challenges - a live key change forces fresh re-attestation).
      in.potenfyr.authcore.security.AttestationKeyManager.rotate();

      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptAdminReloadedConfiguration);
      else
        return AuthCoreServer.LOGGER.info(
            1, "AuthCoreServer configuration files has been reloaded successfully!");

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(0, "Faced Error in '/authcore reload' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore simulate} self-test command.
   *
   * <p>Owner-only and disabled by default (see {@code commands.admin.simulate}). Runs the built-in
   * simulation suite on the live server and logs a PASS/FAIL report; returns 1 only when every
   * check passed.
   */
  private static int simulateCommand(CommandSourceStack source) {
    try {
      java.util.List<in.potenfyr.authcore.util.SelfTest.Check> checks =
          in.potenfyr.authcore.util.SelfTest.run(source.getServer());
      int passed = 0;
      for (in.potenfyr.authcore.util.SelfTest.Check check : checks) if (check.ok()) passed++;
      AuthCoreServer.LOGGER.info(
          false, "AuthCore self-test: {}/{} checks passed", passed, checks.size());
      for (in.potenfyr.authcore.util.SelfTest.Check check : checks) {
        if (check.ok())
          AuthCoreServer.LOGGER.info(false, "  [PASS] {} ({})", check.name(), check.detail());
        else AuthCoreServer.LOGGER.warn(false, "  [FAIL] {} - {}", check.name(), check.detail());
      }
      return passed == checks.size() ? 1 : 0;
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(false, "Self-test could not run: ", err);
      return 0;
    }
  }

  /**
   * Handles {@code /authcore map-image show <player>}: renders a test image on a map in the
   * player's hand. The service also removes the map again on logout, crash recovery or when a new
   * image replaces it.
   */
  private static int mapImageShowCommand(CommandSourceStack source, ServerPlayer target) {
    boolean shown =
        in.potenfyr.authcore.util.MapImageService.show(
            target, in.potenfyr.authcore.util.MapImageRenderer.testPattern());
    if (shown) {
      AuthCoreServer.LOGGER.info(true, "Map image shown to {}.", target.getName().getString());
      return 1;
    }
    AuthCoreServer.LOGGER.warn(
        false,
        "Could not show a map image to {} - feature disabled/unsupported on this version, "
            + "rate-limited, or the map could not be created.",
        target.getName().getString());
    return 0;
  }

  /** Handles {@code /authcore map-image clear <player>}: takes the map image back. */
  private static int mapImageClearCommand(CommandSourceStack source, ServerPlayer target) {
    boolean cleared = in.potenfyr.authcore.util.MapImageService.clear(target);
    if (cleared) {
      AuthCoreServer.LOGGER.info(true, "Map image cleared for {}.", target.getName().getString());
      return 1;
    }
    AuthCoreServer.LOGGER.warn(false, "{} has no active map image.", target.getName().getString());
    return 0;
  }

  /**
   * Handles {@code /authcore map-image qr <player> <text>}: renders a QR code on a map.
   *
   * <p>The payload is never echoed into chat or the log (it may be a 2FA enrolment secret); only the
   * outcome and the payload length are reported.
   */
  private static int mapImageQrCommand(
      CommandSourceStack source, ServerPlayer target, String text) {
    boolean shown = in.potenfyr.authcore.util.MapImageService.showQr(target, text);
    if (shown) {
      AuthCoreServer.LOGGER.info(
          true,
          "Map QR code ({} chars) shown to {}.",
          text.length(),
          target.getName().getString());
      return 1;
    }
    AuthCoreServer.LOGGER.warn(
        false,
        "Could not show a map QR code to {} - payload too long for a 128x128 map, feature "
            + "disabled/unsupported, rate-limited, or the map could not be created.",
        target.getName().getString());
    return 0;
  }

  /** Handles {@code /authcore map-image captcha <player>}: shows a fresh map captcha. */
  private static int mapImageCaptchaCommand(CommandSourceStack source, ServerPlayer target) {
    boolean shown = in.potenfyr.authcore.util.MapImageService.showCaptcha(target);
    if (shown) {
      // The code itself is only ever visible on the map image.
      AuthCoreServer.LOGGER.info(
          true,
          "Map captcha sent to {} (single use, expires in 2 minutes).",
          target.getName().getString());
      return 1;
    }
    AuthCoreServer.LOGGER.warn(
        false,
        "Could not send a map captcha to {} - feature disabled/unsupported or rate-limited.",
        target.getName().getString());
    return 0;
  }

  /** Handles {@code /authcore map-image captcha-verify <player> <code>}: verifies an answer. */
  private static int mapImageCaptchaVerifyCommand(
      CommandSourceStack source, ServerPlayer target, String code) {
    boolean ok = in.potenfyr.authcore.util.MapImageService.verifyCaptcha(target, code);
    if (ok) {
      AuthCoreServer.LOGGER.info(true, "Map captcha verified for {}.", target.getName().getString());
      return 1;
    }
    AuthCoreServer.LOGGER.warn(
        false, "Map captcha failed for {} (wrong, expired or no pending challenge).",
        target.getName().getString());
    return 0;
  }

  /**
   * Handles the {@code /authcore delete player <player>} command.
   *
   * <p>Permanently removes a player's authentication data from the database and kicks them if
   * online.
   *
   * @param source the command source
   * @param player the target player entity
   * @return 1 on success, 0 on failure or invalid arguments
   */
  private static int deletePlayerCommand(CommandSourceStack source, ServerPlayer player) {
    try {
      ServerPlayer sourcePlayer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (sourcePlayer != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore delete player <player>' command in the Server!",
            sourcePlayer.getName().getString());

      if (player == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "player");
      else if (player == null)
        return AuthCoreServer.LOGGER.info(
            0, "You are missing 'player' parameter in '/authcore delete player <player>' command!");

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      if (user == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0, sourcePlayer.connection, AuthCoreServer.messages.promptUserNotFoundData);
      else       if (user == null)
        return AuthCoreServer.LOGGER.info(
            0, "User '{}' not Found in the database!", player.getName().getString());

      user.kick(AuthCoreServer.messages.promptUserDataDeleted, "Server");
      user.delete("Deleted User Data By an Administrator!", true);

      if (sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserDataDeleted,
            player.getName().getString());
      else
        return AuthCoreServer.LOGGER.info(
            0,
            "User '{}' has been deleted from the database & server!",
            player.getName().getString());

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore delete player <player>' Command: ", err);
    }
  }

  private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> listCommand(
      String kind, java.util.function.Function<Config.AdminCommands, Config.CommandPermissions> permission) {
    return literal(kind)
        .requires(CommandTree.require(source -> {
          var rule = permission.apply(AuthCoreServer.config.commands.admin);
          return McApiManager.PermissionUtil.hasForSource(source, rule.luckPermsNode, rule.permissionsLevel);
        }))
        .executes(ctx -> listPlayersCommand(ctx.getSource(), kind, 1))
        .then(argument("page", IntegerArgumentType.integer(1, 1_000_000))
            .executes(ctx -> listPlayersCommand(ctx.getSource(), kind, IntegerArgumentType.getInteger(ctx, "page"))));
  }

  private static int listPlayersCommand(CommandSourceStack source, String kind, int page) {
    ServerPlayer observer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);
    var hidden = ModIntegrations.hiddenFrom(observer);
    var names = new java.util.ArrayList<String>();
    int offset = (page - 1) * 20;
    if (kind.equals("sessions")) {
      User.users.values().stream().distinct()
          .filter(u -> u.isAuthenticated.get() && !hidden.contains(u.uuid))
          .map(u -> u.username).sorted().skip(offset).limit(20).forEach(names::add);
    } else {
      if (!Database.connect()) return AuthCoreServer.LOGGER.info(0, "Account store unavailable");
      String filter = switch (kind) {
        case "online-players" -> "mode='online-mode'";
        case "offline-players" -> "mode='offline-mode' AND password IS NOT NULL AND password<>''";
        default -> "(mode='online-mode' OR (password IS NOT NULL AND password<>''))";
      };
      if (!hidden.isEmpty())
        filter += " AND uuid NOT IN (" + String.join(",", java.util.Collections.nCopies(hidden.size(), "?")) + ")";
      try (var query = Database.connection.prepareStatement(
          "SELECT username FROM USERS WHERE " + filter + " ORDER BY username,uuid LIMIT 20 OFFSET ?")) {
        int i = 1;
        for (UUID id : hidden) query.setString(i++, id.toString());
        query.setInt(i, offset);
        try (var rows = query.executeQuery()) {
          while (rows.next()) names.add(rows.getString(1));
        }
      } catch (java.sql.SQLException failure) {
        return AuthCoreServer.LOGGER.error(0, "Unable to list accounts", failure);
      }
    }
    if (observer == null) {
      String label = switch (kind) {
        case "online-players" -> "Online-Players";
        case "offline-players" -> "Offline-Players";
        case "sessions" -> "Sessions";
        default -> "Players";
      };
      return AuthCoreServer.LOGGER.info(1, "List of " + label + " in Authcore: page " + page
          + " " + String.join(", ", names));
    }
    return sendTemplate(observer, AuthCoreServer.messages.promptAdminListOfPlayers, 1,
        kind + " (page " + page + ")", names.isEmpty() ? "-" : String.join(", ", names));
  }

  /**
   * Handles the {@code /authcore destroy-session <player>} command.
   *
   * <p>Forces termination of a player's active session by kicking them from the server.
   *
   * @param source the command source
   * @param player the target player entity
   * @return 1 on success, 0 on failure or invalid state
   */
  private static int destroyUserSessionCommand(
      CommandSourceStack source, ServerPlayer player) {
    try {
      ServerPlayer sourcePlayer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (sourcePlayer != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore destroy-session <player>' command in the Server!",
            sourcePlayer.getName().getString());

      if (player == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "player");
      else if (player == null)
        return AuthCoreServer.LOGGER.info(
            0,
            "You are missing 'player' parameter in '/authcore destroy-session <player>' command!");

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      if (user == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserNotFound,
            username);
      else if (user == null)
        return AuthCoreServer.LOGGER.info(0, "User '{}' not Found in the database!", username);

      if (!user.isActive && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0, sourcePlayer.connection, AuthCoreServer.messages.promptAdminUserIsNotActive);
      else if (!user.isActive)
        return AuthCoreServer.LOGGER.info(0, "User '{}' is not Active in the Server!", username);

      // logout() destroys the session (lastAuthenticatedMs = 0 + Redis removal) before
      // kicking - a plain kick would let the player resume the session on rejoin and the
      // "destroy session" command would be a no-op.
      user.logout(AuthCoreServer.messages.promptUserKickedByAdmin);

      // Tell other mods / the proxy that this player is no longer authenticated
      in.potenfyr.authcore.network.AuthInterop.broadcast(player, false);

      if (sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserSessionDestroyed,
            player.getName().getString());
      else
        return AuthCoreServer.LOGGER.info(
            1, "User's session has been destroyed and kicked from the Server!");

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore destroy-session <player>' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore set-password <player> <new-password>} command.
   *
   * <p>Administratively changes a player's password using the configured hashing algorithm.
   *
   * @param source the command source
   * @param player the target player entity
   * @param password the new plain-text password
   * @return 1 on success, 0 on failure or invalid arguments
   */
  private static int setPlayerNewPasswordCommand(
      CommandSourceStack source, ServerPlayer player, String password) {
    try {
      ServerPlayer sourcePlayer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (sourcePlayer != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore set-password <player> <new-password>' command in the Server!",
            sourcePlayer.getName().getString());

      if (player == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "player");
      else if (player == null)
        return AuthCoreServer.LOGGER.info(
            0,
            "You are missing 'player' parameter in '/authcore set-password <player> <new-password>' command!");

      if (StringUtils.isBlank(password) && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "new-password");
      else if (StringUtils.isBlank(password))
        return AuthCoreServer.LOGGER.info(
            0,
            "You are missing 'new-password' parameter in '/authcore set-password <player> <new-password>' command!");

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      if (user == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0, sourcePlayer.connection, AuthCoreServer.messages.promptUserNotFoundData);
      else if (user == null)
        return AuthCoreServer.LOGGER.info(0, "User '{}' not Found in the database!", username);

      // The configured password policy applies to admin resets too (the rules cover every
      // password change); the previous password is kept in history so it cannot be reused.
      Security.Password.PolicyViolation violation = Security.Password.validate(password);
      if (violation != Security.Password.PolicyViolation.NONE) {
        if (sourcePlayer != null) Security.Password.reportViolation(sourcePlayer.connection, violation);
        AuthCoreServer.LOGGER.info(
            0,
            "Password for '{}' rejected by the password policy: {}",
            username,
            Security.Password.violationText(violation));
        return 0;
      }
      String algorithm = Encrypter.newCredentialAlgorithm(AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
      if (!user.replacePassword(user.password, algorithm, Encrypter.hash(algorithm, password), true)) {
        return sourcePlayer != null
            ? AuthCoreServer.LOGGER.toUser(
                0, sourcePlayer.connection, AuthCoreServer.messages.promptUserPasswordIsBlank)
            : AuthCoreServer.LOGGER.info(0, "Failed to hash the new password for '{}'!", username);
      }

      if (sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserPasswordChangedSuccessfully,
            player.getName().getString());
      else
        return AuthCoreServer.LOGGER.info(
            1, "User {}'s password has been changed Successfully!", username);

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore set-password <player> <new-password>' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore whois [<username>] [<uuid>] [<player>]} command.
   *
   * <p>Displays detailed information about a registered user, including UUID, authentication mode,
   * IP address, activity status, registration state, country, and platform (Java/Bedrock).
   *
   * @param source the command source
   * @param username the username to query
   * @return 1 on success, 0 on failure or missing arguments
   */
  private static int WhoIsUserByUsernameCommand(
      CommandSourceStack source,
      ServerPlayer targetPlayer,
      @Nullable String username,
      @Nullable UUID uuid) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore whois [<username>] [<uuid>] [<player>]' command in the Server!",
            player.getName().getString());

      if (targetPlayer != null) {
        username = targetPlayer.getName().getString();
        uuid = targetPlayer.getUUID();
      }

      User user = null;

      if (uuid != null) user = User.users.get(uuid);
      else if (username != null) user = User.getUserByUsername(username);

      if (user != null && user.isActive && !ModIntegrations.visibleTo(user.player.get(), player)) user = null;
      Object uniqueId = username != null ? username : (uuid != null ? uuid : "Empty String!");

      if (user == null && player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptAdminUserNotFound, uniqueId);
      else if (user == null)
        return AuthCoreServer.LOGGER.info(
            1,
            "User {}'s data could not be found. Please tell them to register to the server.",
            uniqueId);
      else if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1, player.connection, AuthCoreServer.messages.promptAdminWhoIsUser, user.username,
            user.uuid, user.isBedrock.get() ? "Bedrock" : "Java",
            user.isPremium ? "online-mode" : "offline-mode", "[redacted]",
            user.isActive ? "Active" : "Offline", user.isRegistered.get(), "[redacted]",
            TimeManager.toHumanDate(user.userCreatedMs), user.isAuthenticated.get());
      else
        return AuthCoreServer.LOGGER.info(
            1,
            "Information about '{}':\nUUID: {}\nPlatform: {}\nMode: {}\nIP-Address: {}\nStatus: {}\nOffline Registered: {}\nCountry: {}\nuser Created (date): {}\nAuthenticated: {}\nClientGuard: {}\nRisk Score: {}\nSignals: {}",
            user.username,
            user.uuid,
            user.isBedrock.get() ? "Bedrock" : "Java",
            user.isPremium ? "online-mode" : "offline-mode",
            user.ipAddress,
            user.isActive ? "Active" : "Offline",
            user.isRegistered.get()
                ? "True (" + TimeManager.toHumanDate(user.registeredAtMs) + ")"
                : "False",
            user.country.get(),
            TimeManager.toHumanDate(user.userCreatedMs),
            user.isAuthenticated.get()
                ? "True (" + TimeManager.toHumanDate(user.lastAuthenticatedMs) + ")"
                : "False",
            in.potenfyr.authcore.security.ClientGuard.profile(user.uuid) != null
                ? "tracked (brand="
                    + in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).brand
                    + ", settings="
                    + in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).settingsSeen
                    + ", companion="
                    + in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).claimsCompanion
                    + "/"
                    + in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).attestationOk
                    + ")"
                : "untracked (offline)",
            in.potenfyr.authcore.security.ClientGuard.profile(user.uuid) != null
                ? in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).risk
                : 0,
            in.potenfyr.authcore.security.ClientGuard.profile(user.uuid) != null
                ? in.potenfyr.authcore.security.ClientGuard.profile(user.uuid).signals
                : "[]");

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore whois [<username>] [<uuid>] [<player>]' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore set-mode online <player>} command.
   *
   * <p>Forces a player into online-mode authentication.
   *
   * @param source the command source
   * @param player the target player entity
   * @return 1 on success, 0 on failure
   */
  private static int setOnlineModePlayerCommand(
      CommandSourceStack source, ServerPlayer player) {
    try {
      ServerPlayer sourcePlayer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (sourcePlayer != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore set-mode online <player>' command in the Server!",
            sourcePlayer.getName().getString());

      if (player == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "player");
      else if (player == null)
        return AuthCoreServer.LOGGER.info(
            0,
            "You are missing 'player' parameter in '/authcore set-mode online <player>' command!");

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      if (user == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserNotFound,
            player.getName().getString());
      else if (user == null)
        return AuthCoreServer.LOGGER.info(
            0, "User '{}' not Found in the database!", player.getName().getString());

      if (!user.canChangeMode(player, true))
        return sendTemplate(sourcePlayer, AuthCoreServer.messages.promptModeProof, 0);
      in.potenfyr.authcore.security.SecurityLog.log("ADMIN_MODE", username + " online=true");
      user.isPremium = true;
      user.update("Player Mode -> Online-mode");
      user.logout(AuthCoreServer.messages.promptUserModeSetToOnline);

      if (sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminChangeUserMode,
            player.getName().getString(),
            "automatic login");
      else
        return AuthCoreServer.LOGGER.info(
            1, "User {}'s mode has been set to Online-mode!", player.getName().getString());

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore set-mode online <player>' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore set-mode offline <player>} command.
   *
   * <p>Forces a player into offline-mode (password login) authentication. A player who
   * already has a stored password keeps it and logs in with it; only auto-login accounts
   * with a null password are asked to register a new one with {@code /register}.
   *
   * @param source the command source
   * @param player the target player entity
   * @return 1 on success, 0 on failure
   */
  private static int setOfflineModePlayerCommand(
      CommandSourceStack source, ServerPlayer player) {
    try {
      ServerPlayer sourcePlayer = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (sourcePlayer != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore set-mode offline <player>' command in the Server!",
            sourcePlayer.getName().getString());

      if (player == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptMissingParameter,
            "player");
      else if (player == null)
        return AuthCoreServer.LOGGER.info(
            0,
            "You are missing 'player' parameter in '/authcore set-mode offline <player>' command!");

      UUID uuid = player.getUUID();
      String username = player.getName().getString();
      User user = User.getUser(username, uuid);

      if (user == null && sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            0,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminUserNotFound,
            player.getName().getString());
      else if (user == null)
        return AuthCoreServer.LOGGER.info(
            0, "User '{}' not Found in the database!", player.getName().getString());

      if (!user.canChangeMode(player, false))
        return sendTemplate(sourcePlayer, AuthCoreServer.messages.promptModeProof, 0);
      in.potenfyr.authcore.security.SecurityLog.log("ADMIN_MODE", username + " online=false");
      user.isPremium = false;
      user.update("Player Mode -> Offline-mode");
      user.logout(AuthCoreServer.messages.promptUserModeSetToOfflineLogin);

      if (sourcePlayer != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            sourcePlayer.connection,
            AuthCoreServer.messages.promptAdminChangeUserMode,
            player.getName().getString(),
            "password login");
      else
        return AuthCoreServer.LOGGER.info(
            1, "User {}'s mode has been set to Offline-mode!", player.getName().getString());

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0, "Faced Error in '/authcore set-mode offline <player>' Command: ", err);
    }
  }

  /**
   * Handles the {@code /authcore set-spawn limbo <x> <y> <z>} command.
   *
   * <p>Updates and saves the spawn location used for the limbo (authentication) dimension.
   *
   * @param source the command source
   * @param xcord the X coordinate
   * @param ycord the Y coordinate
   * @param zcord the Z coordinate
   * @return 1 on success, 0 on failure
   */
  private static int SetLimboSpawnLocationCommand(
      CommandSourceStack source, double xcord, double ycord, double zcord) {
    try {
      ServerPlayer player = in.potenfyr.authcore.compat.Compat.sourcePlayer(source);

      if (player != null)
        AuthCoreServer.LOGGER.debug(
            1,
            "{} used '/authcore set-spawn limbo <x-cord> <y-cord> <z-cord>' command in the Server!",
            player.getName().getString());

      if (player != null) {
        Object dimKey =
            in.potenfyr.authcore.compat.Compat.worldRegistryKey(
                in.potenfyr.authcore.compat.Compat.playerLevel(player));
        if (dimKey != null) {
          // ResourceKey.toString() = "ResourceKey[minecraft:dimension / minecraft:overworld]"
          String s = String.valueOf(dimKey);
          int sep = s.indexOf("/ ");
          int end = s.lastIndexOf(']');
          if (sep >= 0 && end > sep)
            AuthCoreServer.config.lobby.limboConfig.location.dimension =
                s.substring(sep + 2, end);
        }
      }

      if (xcord != AuthCoreServer.config.lobby.limboConfig.location.x)
        AuthCoreServer.config.lobby.limboConfig.location.x = xcord;

      if (ycord != AuthCoreServer.config.lobby.limboConfig.location.y)
        AuthCoreServer.config.lobby.limboConfig.location.y = ycord;

      if (zcord != AuthCoreServer.config.lobby.limboConfig.location.z)
        AuthCoreServer.config.lobby.limboConfig.location.z = zcord;

      HoconConf.saveConfig();
      HoconConf.loadConfig();

      if (player != null)
        return AuthCoreServer.LOGGER.toUser(
            1,
            player.connection,
            AuthCoreServer.messages.promptAdminSpawnLocationUpdated,
            AuthCoreServer.config.lobby.limboConfig.location.dimension);
      else
        return AuthCoreServer.LOGGER.info(
            1,
            "New Spawn Location for Limbo has been configured to World: {} | X Coordinate: {} | Y Coordinate: {} | Z Coordinate: {}!",
            AuthCoreServer.config.lobby.limboConfig.location.dimension,
            AuthCoreServer.config.lobby.limboConfig.location.x,
            AuthCoreServer.config.lobby.limboConfig.location.y,
            AuthCoreServer.config.lobby.limboConfig.location.z);

    } catch (Exception err) {
      return AuthCoreServer.LOGGER.error(
          0,
          "Faced Error in '/authcore set-spawn limbo <x-cord> <y-cord> <z-cord>' Command: {}",
          err);
    }
  }
}
