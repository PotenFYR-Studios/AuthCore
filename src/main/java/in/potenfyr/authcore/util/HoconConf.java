package in.potenfyr.authcore.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.models.Messages;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;
import org.spongepowered.configurate.objectmapping.ObjectMapper;

/**
 * HOCON (.conf) configuration manager.
 *
 * <p>The configuration is split across MULTIPLE files, each file owning one config block:
 *
 * <pre>
 *   settings.conf          - root-level settings (version, language, debugMode, logging, cache)
 *   lobby.conf             - the `lobby { ... }` block (limbo restrictions, captcha, timeout)
 *   session.conf           - the `session { ... }` block (auth flow, sessions, SSO, client guard)
 *   password-rules.conf    - the `password-rules { ... }` block
 *   commands.conf          - the `commands { ... }` block (permissions per command)
 *   database.conf          - the `database { ... }` block (SQLite/MySQL/PostgreSQL/Redis)
 *   messages-&lt;lang&gt;.conf   - player-facing messages (messages.conf for English)
 * </pre>
 *
 * <p>When a section file exists it OVERRIDES the same block in {@code settings.conf} (the
 * legacy sections are stripped from settings.conf on save, so there is exactly one owner per
 * setting). On first boot every file is written with the bundled defaults, so admins see the
 * full structure immediately.
 */
public class HoconConf {

  private HoconConf() {}

  /** Config directory base. */
  private static final Path CONFIG_DIR = AuthCoreServer.configPath;

  /** Config block -> file mapping for the split configuration (deterministic order). */
  private static final java.util.LinkedHashMap<String, String> SECTION_FILES =
      new java.util.LinkedHashMap<>();

  static {
    SECTION_FILES.put("lobby", "lobby.conf");
    SECTION_FILES.put("session", "session.conf");
    SECTION_FILES.put("password-rules", "password-rules.conf");
    SECTION_FILES.put("commands", "commands.conf");
    SECTION_FILES.put("database", "database.conf");
  }

  /** Builds a loader for a config file in the config directory. */
  private static HoconConfigurationLoader loader(String fileName) {
    return HoconConfigurationLoader.builder()
        .path(CONFIG_DIR.resolve(fileName))
        .defaultOptions(options -> options.shouldCopyDefaults(true))
        .build();
  }

  /**
   * Resolves the correct messages file for the configured language, extracting the bundled
   * locale from the jar when the file does not exist yet.
   *
   * @return the loader for the resolved messages file
   */
  private static HoconConfigurationLoader resolveMessagesLoader() {
    String language =
        (AuthCoreServer.config != null && AuthCoreServer.config.language != null)
            ? AuthCoreServer.config.language.trim().toLowerCase()
            : "en";

    String fileName = "messages.conf";
    if (!language.isEmpty() && !"en".equals(language)) {
      String localeFile = "messages-" + language + ".conf";
      Path localePath = CONFIG_DIR.resolve(localeFile);

      if (!Files.exists(localePath)) extractBundledLocale(language, localeFile, localePath);

      if (Files.exists(localePath)) fileName = localeFile;
      else
        AuthCoreServer.LOGGER.warn(
            false,
            "Language '{}' has no bundled or existing locale file '{}' - falling back to English.",
            language,
            localeFile);
    }

    return HoconConfigurationLoader.builder()
        .path(CONFIG_DIR.resolve(fileName))
        .defaultOptions(options -> options.shouldCopyDefaults(true))
        .build();
  }

  /** Copies the bundled locale file from the jar resources into the config directory. */
  private static void extractBundledLocale(String language, String localeFile, Path target) {
    String resource = "/assets/authcore/lang/" + localeFile;

    try (InputStream in = HoconConf.class.getResourceAsStream(resource)) {
      if (in == null) {
        AuthCoreServer.LOGGER.warn(
            false, "Bundled locale file '{}' was not found in the mod jar.", resource);
        return;
      }

      Files.createDirectories(CONFIG_DIR);
      Files.copy(in, target);
      AuthCoreServer.LOGGER.info(
          true,
          "Extracted bundled locale file for '{}' to '{}'.",
          language,
          CONFIG_DIR.resolve(localeFile));
    } catch (IOException err) {
      AuthCoreServer.LOGGER.error(
          false,
          "["
              + in.potenfyr.authcore.util.ErrorCodes.code(
                  in.potenfyr.authcore.util.ErrorCodes.Module.CONFIG, in.potenfyr.authcore.util.ErrorCodes.Kind.IO, 1)
              + "] Failed to extract bundled locale file '{}':",
          localeFile,
          err);
    }
  }

  /**
   * True when a section/settings file failed to parse during the last load. The merged config
   * falls back to defaults in that case, so SAVING would destroy the (recoverable) broken file
   * and silently replace the admin's hardening with defaults - the save is skipped and the file
   * is backed up instead.
   */
  private static volatile boolean configFilesBroken = false;

  /** True when the messages file failed to parse during the last load (save skipped). */
  private static volatile boolean messagesFileBroken = false;

  /**
   * True when runtime Redis config overrides were applied. They must NEVER be persisted into the
   * local files: anyone with write access to the shared Redis could otherwise permanently rewrite
   * the server's security configuration (and it would survive a Redis wipe).
   */
  private static volatile boolean redisOverridesActive = false;

  /** Copies a config file that failed to parse next to the original, before any save. */
  private static void backupBrokenFile(Path file) {
    try {
      if (file == null || !Files.exists(file)) return;
      Path backup =
          file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
      Files.copy(file, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      AuthCoreServer.LOGGER.warn(
          false,
          "Config file '{}' failed to parse - backup written to '{}' and the file will NOT be overwritten.",
          file.getFileName(),
          backup.getFileName());
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(false, "Failed to back up the broken config file:", err);
    }
  }

  /** Initialize the database manager! */
  public static void initialize() {
    try {
      if (!CONFIG_DIR.toFile().exists()) Files.createDirectories(CONFIG_DIR);

      loadConfig();

      // Messages must be loaded BEFORE the migration runner: message-default migrations
      // (e.g. the enriched title templates) transform the in-memory Messages model and then
      // persist it - with messages still null the refresh silently no-ops and existing
      // configs keep the old single-channel defaults forever.
      loadMessages();

      // Always-on, idempotent message-default refresh: fills the enriched titles into any
      // messages file that still holds the old single-channel defaults, regardless of the
      // stored config version (customized templates are preserved).
      in.potenfyr.authcore.util.ConfigMigrator.refreshEnrichedMessageDefaults();

      // Always-on safety normalization (blindness breaks the auth chat).
      in.potenfyr.authcore.util.ConfigMigrator.normalizeBlindness();

      // Version-gated migration runner (new keys are added automatically by Configurate;
      // this applies structural transforms between config versions and bumps the version).
      in.potenfyr.authcore.util.ConfigMigrator.migrate();

      saveConfig();
      saveMessages();

      AuthCoreServer.LOGGER.info(
          true, "Configuration from .conf files has been successfully loaded.");
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(
          false,
          "["
              + in.potenfyr.authcore.util.ErrorCodes.code(
                  in.potenfyr.authcore.util.ErrorCodes.Module.CONFIG, in.potenfyr.authcore.util.ErrorCodes.Kind.PARSE, 1)
              + "] Facing error while loading and saving .conf files: ",
          err);
    }
  }

  /**
   * Assembles the merged configuration tree: {@code settings.conf} provides the base (root
   * keys AND any legacy section copies); every existing section file then OVERRIDES its own
   * block on top. Missing section files fall back to the settings.conf copy / defaults.
   */
  private static org.spongepowered.configurate.ConfigurationNode buildMergedNode() {
    var root = loader("settings.conf").createNode();

    try {
      root.mergeFrom(loader("settings.conf").load());
    } catch (ConfigurateException err) {
      configFilesBroken = true;
      backupBrokenFile(CONFIG_DIR.resolve("settings.conf"));
      AuthCoreServer.LOGGER.error(
          false, "Facing error while loading configuration file 'settings.conf': ", err);
    }

    for (var entry : SECTION_FILES.entrySet()) {
      Path file = CONFIG_DIR.resolve(entry.getValue());
      if (!Files.exists(file)) continue;
      try {
        var section = HoconConfigurationLoader.builder()
            .path(file)
            .defaultOptions(options -> options.shouldCopyDefaults(true))
            .build()
            .load();
        if (section == null || section.empty()) continue;
        var wrapped = loader("settings.conf").createNode();
        // Section files are saved WITH their block wrapper (e.g. session { ... }),
        // so merge the wrapper's CHILDREN into the target block - merging the file
        // root directly would double-nest (session.session.*) and silently drop
        // every section-file override.
        // Older releases documented the block as passwordRules { ... }.
        var block = section.node(section.hasChild("passwordRules") ? "passwordRules" : entry.getKey());
        if (block != null && !block.empty()) wrapped.node(entry.getKey()).mergeFrom(block);
        else wrapped.node(entry.getKey()).mergeFrom(section);
        // mergeFrom fills missing values; make the section the primary tree, then
        // fill only its missing keys from the legacy block.
        wrapped.node(entry.getKey()).mergeFrom(root.node(entry.getKey()));
        root.node(entry.getKey()).set(wrapped.node(entry.getKey()));
        AuthCoreServer.LOGGER.debug(
            true, "Config override applied from '{}' (block '{}').", entry.getValue(), entry.getKey());
      } catch (ConfigurateException err) {
        configFilesBroken = true;
        backupBrokenFile(file);
        AuthCoreServer.LOGGER.error(
            false, "Facing error while loading configuration file '{}': ", entry.getValue(), err);
      }
    }

    return root;
  }

  // Translate old switches before Configurate fills missing keys with defaults.
  private static void migrateLoginPolicy(org.spongepowered.configurate.ConfigurationNode session)
      throws ConfigurateException {
    var auth = session.node("authentication");
    // Never convert server to a mixed-access policy just to retain a reconnect preference.
    boolean resume = session.node("enable-sessions").getBoolean(true);
    // Every guide used this spelling, but the generated key is allow-t-o-t-p-support: 2FA stayed off.
    var totp = auth.node("allow-totp-support");
    if (!totp.virtual()) auth.node("allow-t-o-t-p-support").set(totp.getBoolean());
    // Indefinite account trust requires explicit opt-in, even if legacy sessions were on.
    for (String key : java.util.List.of("online-players", "offline-players")) {
      String value = session.node(key).getString();
      if ("enable".equals(value))
        session.node(key).set("password");
    }
    boolean localPasswords = session.node("online-players").virtual()
        && !auth.node("premium-auto-login").getBoolean(true);
    if (localPasswords) session.node("online-players").set("password");
    if (session.node("mojang-auth").virtual()) {
      String primary = localPasswords ? "none" : "session";
      if (auth.node("reserve-premium-names").getBoolean(false))
        session.node("mojang-auth").setList(String.class, java.util.List.of(primary, "profile"));
      else if (localPasswords) session.node("mojang-auth").setList(String.class, java.util.List.of(primary));
    }
    if (session.node("offline-players").virtual()) {
      if (!auth.node("allow-offline-players").getBoolean(true)) session.node("offline-players").set("disable");
      else if (auth.node("online-mode-hybrid").getBoolean(false)) session.node("offline-players").set("password");
    }
    if (!resume && "server".equals(session.node("offline-players").getString("server")))
      session.node("timeout-ms").set(0);
  }

  /**
   * Loads the configuration from the split files. If a file does not exist, it is created with
   * the bundled defaults on the first save.
   */
  public static void loadConfig() {
    // Reset so a reload after fixing a broken file can save again.
    configFilesBroken = false;
    try {
      ObjectMapper<Config> mapper = ObjectMapper.factory().get(Config.class);

      var node = buildMergedNode();
      if (configFilesBroken && AuthCoreServer.config != null) {
        AuthCoreServer.LOGGER.warn(false, "Reload skipped: a config file is broken. The running configuration stays active.");
        return;
      }
      migrateLoginPolicy(node.node("session"));
      AuthCoreServer.config = mapper.load(node);

      // Apply distributed Redis config overrides on top of the local settings
      applyRedisConfigOverrides();

      AuthCoreServer.LOGGER.info(
          true,
          "Configuration from settings.conf + section files loaded successfully ({}).",
          String.join(", ", SECTION_FILES.values()));
    } catch (ConfigurateException err) {
      AuthCoreServer.LOGGER.error(
          false, "Facing error while loading the configuration files: ", err);
      // A wrong value type parses but does not map. Saving now would replace every file.
      configFilesBroken = true;
      if (AuthCoreServer.config == null) AuthCoreServer.config = new Config();
    } finally {
      in.potenfyr.authcore.security.SecurityConfiguration.enforce(AuthCoreServer.config);
      var session = AuthCoreServer.config.session;
      if (!session.validLoginPolicy())
        AuthCoreServer.LOGGER.warn(false, "[Login] Invalid online-players, offline-players or mojang-auth in session.conf. Logins blocked.");
      var ignoredRoutes = session.ignoredMojangAuthRoutes();
      if (!ignoredRoutes.isEmpty())
        AuthCoreServer.LOGGER.warn(false,
            "[Login] mojang-auth contains none; ignoring other verification routes {}. Effective routes: {}",
            ignoredRoutes, session.routeNames());
      if (session.validLoginPolicy() && !session.ignoresPremium()
          && !session.playerPolicy(true).equals(session.onlinePlayers))
        AuthCoreServer.LOGGER.warn(false, "[Login] online-players=auth will require a password after Minecraft verification.");
      if (session.validLoginPolicy() && session.ignoresPremium())
        AuthCoreServer.LOGGER.warn(false,
            "[Login] mojang-auth={} disables all premium verification, including Minecraft native login verification. Every direct Java join follows offline-players={}. Set online-mode=false as well if other mods must also see an offline server.",
            session.routeNames(), session.offlinePlayers);
      if (session.premiumPasswordRecovery && !session.mojangAuth.equals(java.util.List.of("none")))
        AuthCoreServer.LOGGER.warn(false, "[Login] premium-password-recovery requires exactly mojang-auth=[none]. Recovery is inactive.");
      AuthCoreServer.warnIgnoredPremiumOnOnlineServer();
      // cache-max-users was read from the config but never applied: the cache always used the
      // built-in 20000 regardless of the setting (boot and /authcore reload).
      in.potenfyr.authcore.models.User.applyCacheLimit();
    }
  }

  /**
   * Loads the messages for the configured language. If the locale file does not exist, it is
   * extracted from the jar resources first. Custom locales dropped into the config directory
   * are picked up automatically and checked for completeness.
   */
  public static void loadMessages() {
    messagesFileBroken = false;
    try {
      ObjectMapper<Messages> mapper = ObjectMapper.factory().get(Messages.class);

      HoconConfigurationLoader loader = resolveMessagesLoader();
      var node = loader.load();
      // A locale file only overrides TEXT (messages-de.conf: "message { text=... }"). Mapped on its
      // own, every such partial entry became a fresh template: the English colours, titles,
      // subtitles, click commands and delays were lost - "Click here to register" no longer
      // filled in /register and red warnings turned green on every non-English server. The
      // English defaults are merged in UNDER the file (mergeFrom only fills absent values), so the
      // file's values always win and everything it leaves out keeps the bundled default.
      var defaults = loader.createNode();
      mapper.save(new Messages(), defaults);
      node.mergeFrom(defaults);
      AuthCoreServer.messages = mapper.load(node);
      mapper.save(AuthCoreServer.messages, node);

      String language =
          AuthCoreServer.config != null && AuthCoreServer.config.language != null
              ? AuthCoreServer.config.language
              : "en";

      if (!"en".equalsIgnoreCase(language)) checkLocaleCompleteness(language);

      AuthCoreServer.LOGGER.info(
          true, "Messages loaded successfully (language: '{}').", language);
    } catch (ConfigurateException err) {
      messagesFileBroken = true;
      AuthCoreServer.LOGGER.error(false, "Facing error while loading messages file: ", err);
      if (AuthCoreServer.messages == null) AuthCoreServer.messages = new Messages();
    }
  }

  /**
   * Compares the loaded locale against the English defaults and warns about missing keys, so
   * admins adding custom locale files know exactly what still needs translating.
   */
  private static void checkLocaleCompleteness(String language) {
    try {
      ObjectMapper<Messages> mapper = ObjectMapper.factory().get(Messages.class);

      // English defaults as the reference
      Messages defaults = new Messages();
      var defaultNode = loader("messages.conf").createNode();
      mapper.save(defaults, defaultNode);

      var localeNode = resolveMessagesLoader().load();
      java.util.List<String> missing = new java.util.ArrayList<>();
      for (var entry : defaultNode.childrenMap().entrySet()) {
        if (!localeNode.hasChild(entry.getKey())) missing.add(entry.getKey().toString());
      }

      if (!missing.isEmpty())
        AuthCoreServer.LOGGER.warn(
            false,
            "Locale '{}' is missing {} message key(s) - they will fall back to English: {}",
            language,
            missing.size(),
            String.join(", ", missing));
    } catch (Exception ignored) {
      // completeness check is best-effort
    }
  }

  /**
   * Applies optional Redis-distributed config overrides on top of the local settings (for server
   * networks). The override is a HOCON snippet stored under {@code authcore:config:overrides}.
   */
  private static void applyRedisConfigOverrides() {
    redisOverridesActive = false;
    if (AuthCoreServer.config == null
        || !AuthCoreServer.config.database.redis.enabled) return;

    String overrides = in.potenfyr.authcore.network.RedisManager.getConfigOverrides();
    if (overrides == null || overrides.isBlank()) return;

    try {
      ObjectMapper<Config> mapper = ObjectMapper.factory().get(Config.class);
      var node = buildMergedNode();

      // Write the override snippet to a temp file and load it
      Path tmp = CONFIG_DIR.resolve("redis-overrides.tmp");
      Files.createDirectories(CONFIG_DIR);
      Files.writeString(tmp, overrides);

      var overrideNode =
          HoconConfigurationLoader.builder()
              .path(tmp)
              .build()
              .load();
      Files.deleteIfExists(tmp);

      int applied = 0;
      for (var entry : overrideNode.childrenMap().entrySet()) {
        // mergeFrom only fills gaps: the override wins and the rest of the block stays local.
        var local = node.node(entry.getKey());
        local.set(entry.getValue().copy().mergeFrom(local));
        applied++;
      }

      migrateLoginPolicy(node.node("session"));
      AuthCoreServer.config = mapper.load(node);
      redisOverridesActive = true;

      AuthCoreServer.LOGGER.info(
          true, "Applied {} Redis config override(s) from authcore:config:overrides", applied);
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(
          false, "Failed to apply Redis config overrides:", err);
    }
  }

  /**
   * Manually saves the current in-memory config into the split files: every section file owns
   * one config block, and {@code settings.conf} keeps only the root-level keys (the owned
   * blocks are stripped, so every setting has exactly one owner).
   */
  public static void saveConfig() {
    if (AuthCoreServer.config == null) return;
    if (configFilesBroken) {
      // The in-memory config does not hold what the admin wrote in the broken file.
      AuthCoreServer.LOGGER.warn(
          false,
          "One or more config files failed to load - NOT overwriting them (fix the files and restart/reload).");
      return;
    }
    if (redisOverridesActive) {
      // The in-memory config contains runtime Redis overrides - writing it would persist values
      // the admin never set locally (and let anyone with Redis write access own the config).
      AuthCoreServer.LOGGER.debug(
          false,
          "Redis config overrides are active - local config files are not overwritten.");
      return;
    }
    try {
      ObjectMapper<Config> mapper = ObjectMapper.factory().get(Config.class);

      var full = loader("settings.conf").createNode();
      mapper.save(AuthCoreServer.config, full);

      // Section files first - each owns one config block.
      for (var entry : SECTION_FILES.entrySet()) {
        var sectionNode = loader("settings.conf").createNode();
        org.spongepowered.configurate.ConfigurationNode child = full.node(entry.getKey());
        if (!child.empty()) sectionNode.node(entry.getKey()).set(child);
        loader(entry.getValue()).save(sectionNode);
      }

      // settings.conf keeps only the root-level keys.
      for (String key : SECTION_FILES.keySet()) full.removeChild(key);
      loader("settings.conf").save(full);

      AuthCoreServer.LOGGER.info(true, "Successfully saved configurations & default values");
    } catch (ConfigurateException err) {
      AuthCoreServer.LOGGER.error(false, "Facing error while saving configuration files: ", err);
    }
  }

  /** Manually saves the current in-memory messages to the file. */
  public static void saveMessages() {
    if (AuthCoreServer.messages == null) return;
    if (messagesFileBroken) {
      AuthCoreServer.LOGGER.warn(false, "The messages file failed to parse - NOT overwriting it.");
      return;
    }
    try {
      ObjectMapper<Messages> mapper = ObjectMapper.factory().get(Messages.class);
      HoconConfigurationLoader loader = resolveMessagesLoader();

      var node = loader.createNode();
      mapper.save(AuthCoreServer.messages, node);
      loader.save(node);
    } catch (ConfigurateException err) {
      AuthCoreServer.LOGGER.error(false, "Facing error while saving messages file: ", err);
    }
  }
}
