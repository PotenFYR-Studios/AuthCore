package in.potenfyr.authcore.models;

import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.util.Database;

import java.util.Set;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

public class Config {

  @Comment(
      """
            Internal config version used for automated migrations.
            • Do NOT edit this manually unless specifically instructed by the developer.
            • Default: "1.0.0\"""")
  public String version = "1.0.0";

  @Comment(
      """
            Language/locale used for player-facing messages.
            • "en" → messages.conf
            • "zh" → messages-zh.conf (简体中文)
            • "es" → messages-es.conf (Español)
            • "de" → messages-de.conf (Deutsch)
            • "fr" → messages-fr.conf (Français)
            • "pt" → messages-pt.conf (Português)
            • "ru" → messages-ru.conf (Русский)
            • A bundled locale file is extracted automatically on first start.
            • Default: "en\"""")
  public String language = "en";

  @Comment(
      """
            Enables detailed debug logging to the console.
            • Useful for troubleshooting issues and tracing exactly when/where the mod
              makes decisions (join, lobby, login, intelligence checks, captcha, kicks).
            • Default: false (off - recommended for production; no log spam).""")
  public boolean debugMode = false;

  @Comment(
      """
            Logging customization.""")
  public LoggingConfig logging = new LoggingConfig();

  @Comment(
      """
            In-memory user cache size (lazy-loaded from the DB).
            • Larger = fewer DB queries, more memory. Online users are never evicted.
            • For 500k+ registered accounts keep this modest (e.g. 10000).
            • Default: 20000""")
  public int cacheMaxUsers = 20000;

  @Comment(
      """
            Settings for player sessions, authentication flow, and security thresholds.
            • Changes here directly affect core authentication behaviour.
            • Handle with care.""")
  public Session session = new Session();

  @Comment(
      """
            Password complexity and security policy rules.
            • Enforced on registration and password changes.
            • Strong rules are recommended for better account security.""")
  public PasswordRules passwordRules = new PasswordRules();

  @Comment(
      """
            Database backend configuration.
            • SQLite is recommended for small-to-medium servers (simple, no external setup).
            • MySQL is available for larger or multi-server setups.""")
  public in.potenfyr.authcore.models.Config.Database database = new in.potenfyr.authcore.models.Config.Database();

  @Comment(
      """
            Restrictions applied to unauthenticated ("lobby") players.
            • Strong restrictions improve security by limiting what unauthentic players can do.
            • Recommended to keep most options disabled.""")
  public Lobby lobby = new Lobby();

  @Comment(
      """
            Permission settings for all AuthCore commands.
            • Supports both LuckPerms nodes and vanilla permission levels (op-level).""")
  public Commands commands = new Commands();

  @ConfigSerializable
  public static class Commands {
    public UserCommands user = new UserCommands();

    public AdminCommands admin = new AdminCommands();
  }

  @ConfigSerializable
  public static class UserCommands {

    @Comment(
        """
                Permissions for the /login command.
                • Usually required for all players.""")
    public CommandPermissions login =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.login";
            permissionsLevel = 0;
          }
        };

    @Comment(
        """
                Permissions for the /account logout command.
                • Allows authenticated players to log out.""")
    public CommandPermissions logout =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.logout";
            permissionsLevel = 0;
          }
        };

    @Comment(
        """
                Permissions for the /register command.
                • Required for new players to create an account.""")
    public CommandPermissions register =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.load";
            permissionsLevel = 0;
          }
        };

    @Comment(
        """
                Permissions for the /account unregister command.
                • Allows players to delete their own account.""")
    public CommandPermissions unregister =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.unregister";
            permissionsLevel = 0;
          }
        };

    @Comment(
        """
                Permissions for the /account set-password <new-password> command.
                • Allows authenticated players to change their password.""")
    public CommandPermissions changePassword =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.changepassword";
            permissionsLevel = 0;
          }
        };

    @Comment(
        """
                Permissions for the /account set-mode online|offline command.
                • Allows players to switch their own account between online (premium) and
                  offline (cracked) authentication mode.
                • Switching to offline mode clears the password and asks the player to
                  register with /register on their next join.""")
    public CommandPermissions setMode =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.user.setmode";
            permissionsLevel = 0;
          }
        };
  }

  @ConfigSerializable
  public static class AdminCommands {

    public CommandPermissions invite =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.invite";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore reload.
                • Reloads the plugin configuration without restarting.""")
    public CommandPermissions reload =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.reload";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore network-ban <name> [minutes] and
                /authcore network-unban <name>.
                • Network-wide ban list shared through Redis (database.redis must be enabled).""")
    public CommandPermissions networkBan =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.networkban";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore delete player <player>.
                • Permanently removes a player's account from the database.""")
    public CommandPermissions deletePlayer =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.deleteplayer";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore list players.
                • Lists all registered accounts.""")
    public CommandPermissions listPlayers =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.listPlayers";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore list online-players.
                • Lists currently connected premium/online-mode players.""")
    public CommandPermissions listOnlineModePlayers =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.listOnlineModePlayers";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore list offline-players.
                • Lists currently connected offline-mode players.""")
    public CommandPermissions listOfflineModePlayers =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.listOfflineModePlayers";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore destroy-session <player>.
                • Forces a player to re-authenticate by destroying their active session.""")
    public CommandPermissions destroyPlayerSession =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.destroyPlayerSession";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore set-password <player> <new-password>.
                • Admin-forced password change for a player.""")
    public CommandPermissions setPlayerPassword =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.setPlayerPassword";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore whois [<username>] [<uuid>] [<player>].
                • Shows detailed account information for a player.""")
    public CommandPermissions whoisUsername =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.whoisUsername";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore set-mode offline <player> <new-password>.
                • Forces a player into offline authentication mode.""")
    public CommandPermissions setOfflineModePlayer =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.setOfflineModePlayer";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore set-mode online <player>.
                • Forces a player into premium/online authentication mode.""")
    public CommandPermissions setOnlineModePlayer =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.setOnlineModePlayer";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Permissions for /authcore set-spawn <dimension-key> <x-cord> <y-cord> <z-cord>.
                • Sets the default spawn location used by lobby teleport configs.""")
    public CommandPermissions setSpawnLocation =
        new CommandPermissions() {
          {
            luckPermsNode = "authcore.admin.setSpawnLocation";
            permissionsLevel = 3;
          }
        };

    @Comment(
        """
                Built-in self-test / simulation command (/authcore simulate).
                • Runs the mod's simulation suite inside the live server (real hashing, live
                  database, landing/support geometry with dummy objects) and prints a PASS/FAIL
                  report. Useful after an upgrade or a config change.
                • DISABLED by default and owner-level only - it is a diagnostic, not a player
                  feature. Enable it deliberately, run it, then disable it again.""")
    public Simulate simulate = new Simulate();

    /** Settings for the owner-only self-test command. */
    @ConfigSerializable
    public static class Simulate {

      @Comment(
          """
                  Enable /authcore simulate. Default: false
                  • Keep this disabled unless you are actively diagnosing the server.""")
      public boolean enabled = false;

      @Comment(
          """
                  LuckPerms permission node required for /authcore simulate.
                  • Ignored if LuckPerms is not present.""")
      public String luckPermsNode = "authcore.admin.simulate";

      @Comment(
          """
                  Vanilla/OP permission level required (0-4).
                  • Default: 4 (owners only) - never lower this on a public server.""")
      public int permissionsLevel = 4;
    }
  }

  @ConfigSerializable
  public static class CommandPermissions {

    @Comment(
        """
                LuckPerms permission node for this command.
                • Example: "authcore.admin.reload"
                • Ignored if LuckPerms is not present.""")
    public String luckPermsNode = "";

    @Comment(
        """
                Vanilla/OP permission level required (0-4).
                • Used when LuckPerms is not loaded.
                • 0 = all players, 1 = moderators, 2 = gamemasters, 3 = admins, 4 = owners""")
    public int permissionsLevel = 0;
  }

  @ConfigSerializable
  public static class LoggingConfig {

    @Comment("Show the ASCII startup banner. Default: true")
    public boolean showBanner = true;

    @Comment("Show the version/security summary at startup. Default: true")
    public boolean showSummary = true;

    @Comment("Warn when running on an untested Minecraft version. Default: true")
    public boolean showUntestedVersionWarning = true;
  }

  @ConfigSerializable
  public static class Session {
    @Comment("""
        Verified Java players: auth signs in after verification (uses password with mojang-auth=[none]),
        password prompts every join,
        password-less remembers a linked Minecraft profile and IP after a password login,
        disable rejects verified players.""")
    public String onlinePlayers = "auth";

    @Comment("""
        Unverified Java players: server follows server.properties (password on offline servers,
        rejected on online servers). disable rejects. password prompts every join. password-less
        opts direct offline Java accounts into indefinite IP, brand and client settings matching
        after password login. WARNING: these are reproducible. Anyone sharing an IP and matching
        settings could enter another account. For private servers only. Use password for public
        servers. Missing details, changes, operators, MFA or proxy support require a password.
        Both password options permit mixed access on supported online servers with
        enforce-secure-profile=false. Restart after changes.""")
    public String offlinePlayers = "server";

    @Comment("""
        [session] checks premium claims. On service outages append retry, "http://host:port"
        or "socks://host:port" in preference order. One of each. Use trusted proxies without credentials.
        Append profile to protect paid names at registration. It proves only that a name exists,
        sends the name to Minecraft Services, can block registration during an outage, and never
        proves ownership or grants premium access. Other Mojang endpoints return public profile or
        texture data and cannot verify ownership, so they are not verification routes.
        [native] enables Minecraft's native account verification only. On online servers, verified
        sessions follow online-players, including auth. On offline servers, native has no session
        to check, so the offline policy applies. Supports retry and proxy routes for online checks.
        Start with native or session. Combining native and session uses session once.
        [none] takes precedence over every other route: AuthCore suppresses Minecraft's native
        login verification (even when online-mode=true), skips AuthCore session checks and identity
        checks, and every direct Java join follows offline-players. Premium accounts log in as
        offline accounts and bind to the offline UUID after a successful password login.
        Optional profile after none still protects paid names at registration.
        For a fully offline server set online-mode=false in server.properties as well.
        With [profile] alone only registration name protection remains active.
        Before changing verification modes, back up and test UUIDs, inventories, permissions and
        existing passwords. Verified accounts may lose access to UUID-based data.""")
    public java.util.List<String> mojangAuth = new java.util.ArrayList<>(java.util.List.of("session"));

    @Comment("""
        Opt in to temporary offline access for existing premium accounts with a local password.
        Leave false to skip recovery and let premium accounts join as ordinary offline accounts.
        Customize login-denials.recovery-unavailable in messages.conf.
        Requires exactly mojang-auth=[none], direct Java connections and an allowed offline login.
        On online servers use offline-players=password and enforce-secure-profile=false for mixed login.
        Requires the exact name, standard offline UUID, password and configured MFA every time.
        This applies even when Mojang is healthy. It cannot rescue a failed native session check.
        The premium UUID stays stored. Gameplay uses separate offline inventory and permissions.
        Use only on a trusted, encrypted network. Offline connections may expose passwords.""")
    public boolean premiumPasswordRecovery = false;

    /**
     * Effective verification routes. {@code none} takes precedence over every other entry
     * (optional {@code profile} is preserved for registration name protection). When both
     * {@code native} and {@code session} are configured, the shared session route is used once.
     */
    public java.util.List<String> sessionRoutes() {
      if (mojangAuth == null || mojangAuth.isEmpty()) return java.util.List.of();
      if (mojangAuth.contains("none")) {
        var routes = new java.util.ArrayList<String>();
        routes.add("none");
        if (mojangAuth.contains("profile")) routes.add("profile");
        return routes;
      }
      boolean combined = mojangAuth.contains("native") && mojangAuth.contains("session");
      if (!combined) return java.util.List.copyOf(mojangAuth);
      var routes = new java.util.ArrayList<>(mojangAuth);
      routes.remove("native");
      return routes;
    }

    /** Routes present in the raw list that are ignored because none takes precedence. */
    public java.util.List<String> ignoredMojangAuthRoutes() {
      if (mojangAuth == null || !mojangAuth.contains("none")) return java.util.List.of();
      return mojangAuth.stream()
          .filter(route -> route != null && !"none".equals(route) && !"profile".equals(route))
          .toList();
    }

    public boolean validLoginPolicy() {
      if (mojangAuth == null || mojangAuth.stream().filter("none"::equals).count() > 1) return false;
      var routes = sessionRoutes();
      if ((!allowsOnlinePlayers() && !"disable".equals(onlinePlayers))
          || (!allowsOfflinePlayers() && !"disable".equals(offlinePlayers))
          || routes.isEmpty() || routes.size() > 5) return false;
      int end = routes.size() - ("profile".equals(routes.get(routes.size() - 1)) ? 1 : 0);
      if (end == 0 || "none".equals(routes.get(0))) return true;
      if (!"session".equals(routes.get(0)) && !"native".equals(routes.get(0))) return false;
      var seen = new java.util.HashSet<String>();
      for (int i = 1; i < end; i++) {
        String route = routes.get(i);
        if (route == null) return false;
        if ("retry".equals(route)) {
          if (!seen.add(route)) return false;
          continue;
        }
        try {
          var uri = java.net.URI.create(route);
          if (!("http".equals(uri.getScheme()) || "socks".equals(uri.getScheme()))
              || uri.getHost() == null || uri.getPort() < 1 || uri.getPort() > 65535
              || uri.getUserInfo() != null || !uri.getPath().isEmpty() || uri.getQuery() != null
              || uri.getFragment() != null || !seen.add(uri.getScheme())) return false;
        } catch (IllegalArgumentException invalid) {
          return false;
        }
      }
      return true;
    }

    public boolean retrySession() {
      return sessionRoutes().contains("retry");
    }

    public String routeNames() {
      if (!validLoginPolicy()) return "invalid";
      return sessionRoutes().stream().map(route -> route.split(":", 2)[0]).toList().toString();
    }

    public boolean reservePremiumNames() {
      return sessionRoutes().contains("profile");
    }

    public boolean mixedLogin() {
      return !"server".equals(offlinePlayers) && allowsOfflinePlayers();
    }

    public boolean allowsOfflinePlayers() {
      return "server".equals(offlinePlayers) || "password".equals(offlinePlayers) || passwordLess(false);
    }

    public boolean acceptsOffline(boolean onlineServer) {
      return allowsOfflinePlayers()
          && (ignoresPremium() || !onlineServer || (mixedLogin() && !proxySupport.enabled));
    }

    public boolean allowsOnlinePlayers() {
      return "auth".equals(onlinePlayers) || "password".equals(onlinePlayers) || passwordLess(true);
    }

    public boolean verifiesPremium() {
      return sessionRoutes().contains("session");
    }

    /** Whether Minecraft's native login verification route is configured. */
    public boolean usesNative() {
      return sessionRoutes().contains("native");
    }

    /**
     * True when no premium verification route is configured ([none], [profile] or [none, profile]).
     * All premium handling is bypassed, native Minecraft verification is suppressed at login,
     * and every connection follows the offline player policy.
     */
    public boolean ignoresPremium() {
      if (!validLoginPolicy()) return false;
      return !verifiesPremium() && !usesNative();
    }

    public String playerPolicy(boolean verified) {
      if (!verified) return offlinePlayers;
      return "auth".equals(onlinePlayers) && !verifiesPremium() && !usesNative()
          ? "password" : onlinePlayers;
    }

    public boolean premiumAutoLogin() {
      return "auth".equals(playerPolicy(true));
    }

    public boolean passwordLess(boolean verified) {
      return "password-less".equals(playerPolicy(verified));
    }

    public long reconnectWindowMs(boolean verified) {
      if (!verified && "server".equals(offlinePlayers))
        return Math.max(0L, timeoutMs);
      return 0;
    }

    @Comment(
        """
                Authentication behaviour and security options.
                • Most options should stay at secure defaults unless you have a specific reason to change them.
                • Note: the server's online/offline mode is ALWAYS taken automatically from
                  server.properties (online-mode) - there is no config override.""" )
    public Authentication authentication = new Authentication();

    @Comment(
        """
                Short reconnects require a verified identity and matching IP under offline-players=server.
                Zero disables normal resume. The separate password-less option does not expire.
                Independent of password-less account trust. password always prompts.
                • Default: 3600000 ms (60 minutes)
                • Reasonable range: 1200000-10800000 ms""")
    public int timeoutMs = 60 * 60 * 1000;

    @Comment(
        """
                Cooldown period after a player is kicked for too many failed login attempts (ms).
                • Helps prevent brute-force attacks.
                • Default: 120000 ms (2 minute)""")
    public int cooldownAfterKickMs = 2 * 60 * 1000;

    @Comment(
        """
                Combat detection timeout (milliseconds).
                • Defines how long a player is considered in combat after damage.
                • Default: 10000 ms (10 seconds)""")
    public long combatTimeout = 10 * 1000;

    @Comment(
        """
                Interval between login reminder messages sent to unauthenticated players (ms).
                • Default: 8000 ms (8 seconds)
                • Suggested: 10000-30000 ms to avoid being too spammy""")
    public int messageReminderIntervalMs = 8 * 1000;

    @Comment(
        """
                Immediately kick players when their session expires while online.
                • false = more user-friendly (they can re-login instantly).
                • Default: false""")
    public boolean kickAfterSessionTimeout = false;

    @ConfigSerializable
    public static class Authentication {

      @Comment("Require /authcore invite <player> before a new password registration.")
      public boolean invitationOnly = false;

      @Comment(
          """
                    Maximum failed login attempts before the player is kicked.
                    • Default: 8
                    • Adjust lower for stricter security.""")
      public int maxLoginAttempts = 8;

      @Comment(
          """
                    Require unique display nicknames - no two players can use the same
                    nickname (case-insensitive).
                    • Default: true""")
      public boolean uniqueNicknames = true;

      @Comment(
          """
                   Enable support for two‑factor authentication (TOTP).
                   • Default: false (recommended for enhanced account security)
                """)
      public boolean allowTOTPSupport = false;

      @Comment(
          """
                Enable email one-time-password as a second factor (sent via SMTP).
                Requires the email/SMTP config to be enabled. Default: false""")
      public boolean emailOtpSupport = false;

      @Comment(
          """
                Require a verified second factor for sensitive actions (password change, email
                change, session transfer). Only applies to players who have 2FA enabled.
                Default: true""")
      public boolean requireMfaForSensitive = true;

      @Comment(
          """
                    Allow Bedrock/Geyser/Floodgate players to join and authenticate.
                    • Bedrock players are recognised ONLY through the Floodgate API, so this has
                      no effect on servers without Geyser/Floodgate.
                    • Default: true""")
      public boolean allowBedrockPlayers = true;

      @Comment("Trust unlinked Floodgate sessions with matching XUID and dot prefix. Reserves dot-prefixed names. Registered accounts follow the offline login policy.")
      public boolean floodgateAutoLogin = false;

      @Comment(
          """
                    Allow Unique Usernames only into the Server
                    • Default: false (Server supports multiple same username with different uuid)""")
      public boolean lookUpByUsername = false;

      @Comment(
          """
                    Show the real Mojang skin of verified premium players on OFFLINE-mode servers.
                    • An offline-mode server gives every player an offline UUID with no skin data, so
                      premium players appear with the default skin. With this enabled AuthCore attaches
                      the skin data Mojang returned during the premium verification to the player's
                      profile at login.
                    • The player keeps their OFFLINE UUID - inventory, permissions, whitelist and every
                      other mod's data are untouched. Safe to enable on existing servers.
                    • Only applies to sessions AuthCore verified with Mojang (requires
                      mojang-auth with session, an offline-mode server and proxy-support disabled).
                    • No effect on online-mode servers (vanilla already sends skins there).
                    • Default: true""")
      public boolean premiumSkins = true;

      @Comment(
          """
                    Give verified premium players their REAL Mojang UUID on OFFLINE-mode servers
                    (the same UUID an online-mode server would use), instead of the offline UUID.
                    • READ THIS BEFORE ENABLING ON AN EXISTING SERVER. The UUID is the player's
                      identity for everything on the server:
                      - AuthCore moves the player's vanilla data (playerdata, advancements, stats) from
                        the offline UUID to the real UUID on the first verified join and keeps a
                        '.authcore-bak' copy of every moved file. The whitelist and operator entries
                        are carried over, and a banned offline profile stays banned.
                      - Data kept by OTHER mods/plugins under the offline UUID (permissions, claims,
                        economy, homes ...) is NOT migrated - it must be migrated with that mod's own
                        tools or the player starts fresh there.
                    • The real UUID is only used when the Mojang session was verified AND the AuthCore
                      account for that name is new, is an online-mode (premium) account, or already
                      lives under that real UUID. A premium player whose account is still a password
                      (offline-mode) account keeps the offline UUID until they run
                      '/account set-mode online'.
                    • While this is enabled, an account stored under a real UUID can ONLY be joined
                      with a Mojang-verified session. If Mojang's session servers are unreachable those
                      players cannot join until they are back (exactly like an online-mode server);
                      offline-mode players are not affected.
                    • Turning it OFF again does not move data back: those players return to their
                      offline UUID (restore the '.authcore-bak' files, or move the files back by hand).
                    • Best enabled on a NEW server, or right after switching an online-mode server to
                      offline-mode (premium players then keep their existing data).
                    • Requires mojang-auth with session, an offline-mode server and proxy-support disabled.
                    • Default: false""")
      public boolean premiumRealUuid = false;

      @Comment("Register /l and /reg when free. Requires a command dispatcher rebuild or restart.")
      public boolean shortAliases = false;

      @Comment(
          """
                    Allow connections from known proxy/VPN services.
                    • Disabling improves security by blocking many bot attacks.
                    • Default: false""")
      public boolean allowProxyUsers = false;

      @Comment(
          """
                    Require password confirmation during registration (prevents typos).
                    • Strongly recommended.
                    • Default: true""")
      public boolean registerPasswordConfirmation = true;

      @Comment(
          """
                    Automatically log the player in immediately after successful registration.
                    • Improves user experience.
                    • Default: true""")
      public boolean allowLoginAfterRegistration = true;

      @Comment(
          """
                    Prevent the same account name from being registered from multiple locations at once.
                    • Recommended for security.
                    • Default: true""")
      public boolean blockDuplicateRegister = true;

      @Comment(
          """
                    Prevent the same account name from being authenticated from multiple locations at once.
                    • Recommended for security.
                    • Default: true""")
      public boolean blockDuplicateSession = true;

      @Comment(
          """
                    Automatically assign a LuckPerms group to newly registered accounts.
                    • Empty = disabled.
                    • Example: "member""")
      public String autoLuckPermsGroup = "";

  }

  @Comment(
      """
                Combat-log punishment: what happens when a player disconnects shortly after
                being in combat (e.g. to avoid dying).
                • killOnDisconnect kills the player entity on logout while still in the combat
                  window. Disabled by default for fairness.""")
  public CombatLogConfig combatLog = new CombatLogConfig();

  @Comment(
      """
                Progressive punishment: exponentially increasing kick cooldowns for repeated
                failed authentication (e.g. 5s -> 30s -> 5m).""")
  public ProgressivePunishmentConfig progressivePunishment = new ProgressivePunishmentConfig();

  @Comment(
      """
                Automatic account locking after repeated failed logins (persisted to the database).""")
  public AccountLockConfig accountLock = new AccountLockConfig();

  @Comment(
      """
                Login intelligence: detects new IPs / new countries for an account and can alert
                admins (webhook + security log) or block.""")
  public IntelligenceConfig intelligence = new IntelligenceConfig();

  @Comment(
      """
                Trusted players: accounts that authenticated successfully are trusted for a while
                and can skip the captcha challenge on rejoins.""")
  public TrustedConfig trusted = new TrustedConfig();

  @Comment(
      """
                Auto-whitelist: successfully registered accounts are added to the vanilla
                whitelist automatically.""")
  public AutoWhitelistConfig autoWhitelist = new AutoWhitelistConfig();

  @Comment(
      """
                Shadow-ban mode: security blocks (e.g. new-country blocking) use a generic
                "connection lost" disconnect instead of revealing the security reason.""")
  public ShadowBanConfig shadowBan = new ShadowBanConfig();

  @ConfigSerializable
  public static class TrustedConfig {

    @Comment("Enable the trusted-player system. Default: true")
    public boolean enabled = true;

    @Comment(
        """
                How long a successful login marks the account as trusted (hours).
                • Trusted players skip the captcha on rejoins.
                • Default: 24""")
    public int bypassCaptchaHours = 24;
  }

  @ConfigSerializable
  public static class AutoWhitelistConfig {

    @Comment(
        """
                Add registered accounts to the vanilla whitelist automatically.
                • Only applies while the server whitelist is enabled.
                • Default: false""")
    public boolean enabled = false;
  }

  @ConfigSerializable
  public static class ShadowBanConfig {

    @Comment(
        """
                Enable shadow-ban behavior: security blocks (ip-rules.conf deny, network bans
                and new-country blocks) disconnect with the generic reason below instead of a
                message that tells the attacker WHY they were blocked.
                • Default: false""")
    public boolean enabled = false;

    @Comment("Disconnect reason shown to shadow-banned players. Default: \"Connection lost\"")
    public String disconnectReason = "Connection lost";
  }

  @Comment(
      """
                Security events: optional Discord webhook and on-disk security log file.""")
  public SecurityConfig security = new SecurityConfig();

  @Comment(
      """
                Per-IP rate limiting to mitigate bot login floods.""")
  public RateLimitConfig rateLimit = new RateLimitConfig();

  @Comment(
      """
                Maintenance mode: temporarily block all joins with a custom message.
                • Useful for updates, backups or security incidents.
                • Toggle at runtime with /authcore maintenance on|off.""")
  public MaintenanceConfig maintenance = new MaintenanceConfig();

  @Comment(
      """
                Fake-server honeypot: an additional listening port that logs and auto-bans every
                IP that connects to it (attackers scanning for open ports).""")
  public HoneypotConfig honeypot = new HoneypotConfig();

  @Comment(
      """
                Automated database backups (independent from the /authcore backup command).""")
  public BackupConfig backup = new BackupConfig();

  @ConfigSerializable
  public static class MaintenanceConfig {

    @Comment("Enable maintenance mode. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                Kick reason shown to players while maintenance mode is active.
                • Default: Server is under maintenance! Please check back later.""")
    public String kickMessage = "Server is under maintenance! Please check back later.";

    @Comment(
        """
                Let server operators (ops.json) join while maintenance mode is active.
                • They still have to authenticate in the limbo as usual.
                • Default: true""")
    public boolean bypassOperators = true;

    @Comment(
        """
                LuckPerms permission node that lets a player join during maintenance.
                • Only checked when LuckPerms is installed. Empty = no node bypass.
                • Default: "authcore.maintenance.bypass\"""")
    public String bypassPermission = "authcore.maintenance.bypass";
  }

  @ConfigSerializable
  public static class HoneypotConfig {

    @Comment("Enable the honeypot listener. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                Interface/address the honeypot binds to.
                • Default: 0.0.0.0 (all interfaces - a honeypot is meant to be reachable).
                • Set e.g. 127.0.0.1 to keep it local, or a specific interface address.""")
    public String host = "0.0.0.0";

    @Comment(
        """
                Port the honeypot listens on (any connection = attacker).
                • Default: 25599""")
    public int port = 25599;
  }

  @ConfigSerializable
  public static class BackupConfig {

    @Comment(
        """
                Automatic backup interval in hours (0 = disabled).
                • SQLite: full file copy to config/authcore/backups/.
                • MySQL/PostgreSQL: the export command is recommended instead.
                • Default: 0 (disabled)""")
    public int intervalHours = 0;

    @Comment("Maximum number of automatic backups kept (oldest are deleted). Default: 10")
    public int keep = 10;
  }

  @Comment(
      """
                Proxy support (Velocity / BungeeCord networks).
                • bungeecord-style forwarding is parsed from the handshake so the real client
                  IP is used for GeoIP, sessions, rate limits and intelligence.
                • Enable only when your network runs a proxy in IP-forwarding mode.""")
  public ProxySupportConfig proxySupport = new ProxySupportConfig();

  @Comment(
      """
                Built-in web admin panel (lightweight HTML interface).
                • Serves read-only stats + player lists + admin actions over HTTP.
                • Keep the host at 127.0.0.1 and use an SSH tunnel or reverse proxy!
                • A token is mandatory when enabled.""")
  public WebPanelConfig webPanel = new WebPanelConfig();

  @Comment(
      """
                Email notifications & account recovery (SMTP).
                • Sends login alerts for new IPs/countries and recovery codes for
                  forgotten passwords via /account recover.""")
  public EmailConfig email = new EmailConfig();

  @Comment(
      """
                Interop with OTHER mods and the proxy (Velocity / BungeeCord).
                • AuthCore broadcasts auth-state changes as lightweight plugin messages
                  (channel "authcore:auth" + BungeeCord subchannel "AuthCore") so a network can
                  coexist with a DIFFERENT auth mod on the backend, or a proxy plugin can react.
                • Payload: AUTH_CHANGED|<uuid>|<username>|<1|0> (ASCII)""")
  public InteropConfig interop = new InteropConfig();

  /** Client detection & anti-bypass guard (ClientGuard engine). */
  @Comment(
      """
      Client detection and anti-bypass guard.
      • Detects ghost clients, macro abuse, session theft and packet floods.
      • Every signal raises the player's risk score; the decision matrix below decides the action.""")
  public ClientGuardConfig clientGuard = new ClientGuardConfig();

  /** Authentication-intelligence detections (login/logout process security). */
  @Comment(
      """
      Authentication-intelligence: detections that harden the LOGIN/LOGOUT process itself -
      password spraying, per-IP login floods, 2FA brute force, guess-then-success logins,
      registration farms and post-login account-takeover
      patterns. Every trigger writes a security log + webhook alert.""")

  public AuthIntelligenceConfig authIntelligence = new AuthIntelligenceConfig();

  /** Network-wide single sign-on (Redis). */
  @Comment(
      """
      Network single sign-on requires Redis, a shared account, fresh verification and matching IP.
      Password-only policies and second factors still require login. Default: false""")
  public SsoConfig sso = new SsoConfig();

  @ConfigSerializable
  public static class SsoConfig {

    @Comment("Master switch for network-wide single sign-on. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                SSO trust window in minutes (how long a login on one server is honoured on
                the others). Default: 30""")
    public int sessionTtlMin = 30;

  }


  @ConfigSerializable
  public static class ClientGuardConfig {

    @Comment("Master switch for the client guard. Default: true")
    public boolean enabled = true;

    @Comment(
        """
                Kick players who authenticate/chat/interact not at all for this many seconds
                after joining (ghost clients). 0 = disabled. Default: 45""")
    public int ghostKickAfterSec = 45;

    @Comment(
        """
                Seconds a player may stay connected without sending the client settings packet
                (real clients always send it right after joining). 0 = disabled. Default: 20""")
    public int settingsTimeoutSec = 20;

    @Comment(
        """
                Maximum movement packets per second before a flood signal is raised.
                0 = disabled. Default: 120""")
    public int movePacketRatePerSec = 120;

    @Comment(
        """
                Maximum inventory click / item-use actions per second in the lobby.
                0 = disabled. Default: 12""")
    public int lobbyClickRatePerSec = 12;

    @Comment(
        """
                Maximum custom-payload packets per second (unknown channels included).
                0 = disabled. Default: 15""")
    public int payloadRatePerSec = 15;

    @Comment("Exact play-channel IDs to block during limbo. Leave negotiation channels enabled.")
    public java.util.List<String> blockedLobbyChannels = new java.util.ArrayList<>();

    @Comment(
        """
                Maximum chat messages per second in the lobby. 0 = disabled. Default: 3""")
    public int lobbyChatRatePerSec = 3;

    @Comment(
        """
                Risk score at which a webhook alert + security log entry is emitted.
                Default: 40""")
    public int riskAlertThreshold = 40;

    @Comment(
        """
                Risk score at which the player is kicked from the lobby.
                Default: 70""")
    public int riskKickThreshold = 70;




    @Comment(
        """
                Concurrent login policy. "allow" = both stay, "kick-new" = the new connection
                is kicked, "kick-old" = the previous connection is kicked. Default: kick-new""")
    public String concurrentLoginPolicy = "kick-new";

    @Comment(
        """
                Username validation regex, applied when a NEW account registers (existing accounts
                are never locked out; Bedrock/Floodgate names are exempt).
                Empty = vanilla rules. Default: ASCII letters/digits/underscore, 3-16 chars""")
    public String allowedNameRegex = "^[A-Za-z0-9_]{3,16}$";

    @Comment(
        """
                Flag names that differ from a registered account only by confusable/unicode
                characters (impersonation attempts). Default: true""")
    public boolean detectConfusableNames = true;

    @Comment(
        """
                Look-pattern bot detection: analyze camera-movement regularity every N seconds.
                Bots have machine-precision look deltas; humans have natural variation.
                0 = disabled. Default: 15""")
    public int lookPatternCheckIntervalSec = 15;

    @Comment(
        """
                Hard limit for a single custom payload in the lobby (bytes).
                0 = disabled. Default: 8192""")
    public int maxPayloadBytes = 8192;
  }

  @ConfigSerializable
  public static class ProxySupportConfig {

    @Comment(
        """
                Enable proxy IP-forwarding support.
                • Default: false""")
    public boolean enabled = false;

    @Comment(
        """
                Forwarding protocol your proxy is configured with:
                • "auto"       - detect BungeeCord / Velocity-legacy payloads
                  (ip\\0uuid\\0properties) in the handshake address - default
                • "bungeecord" - same legacy payload, for proxies where auto-detection is
                  undesirable
                • "velocity"   - the proxy runs Velocity MODERN forwarding. The handshake then
                  carries a random token, not an IP, so no address is read here and AuthCore
                  logs a notice at startup: modern forwarding (identity + real IP) must be
                  provided by FabricProxy-Lite (Fabric) or Proxy-Compatible-Forge
                  (Forge/NeoForge) - AuthCore deliberately does not verify the HMAC itself.
                • Default: "auto\"""")
    public String protocol = "auto";

    @Comment(
        """
                Trusted proxy sources (IPs or IPv4/IPv6 CIDR ranges) allowed to CLAIM a forwarded
                client IP in the handshake. Forwarded data from any other source is IGNORED -
                an empty list rejects EVERY forwarded address (fail-closed), because the
                handshake address is client-controlled: without this list any direct client
                could spoof its IP and bypass IP rules, rate limits and login intelligence.
                • Example: ["10.0.0.5", "192.168.1.0/24"]
                • Default: [] (forwarding rejected until your proxy addresses are listed)""")
    public java.util.List<String> trustedProxies = new java.util.ArrayList<>();
  }

  @ConfigSerializable
  public static class InteropConfig {

    @Comment("Enable interop auth-state broadcasts. Default: true")
    public boolean enabled = true;

    @Comment(
        """
                Custom Fabric channel used for auth-state messages.
                • Other Fabric mods listen on this channel for "AUTH_CHANGED|..." payloads.
                • Default: "authcore:auth\"""")
    public String channel = "authcore:auth";

    @Comment(
        """
                Also broadcast on the BungeeCord plugin-messaging channel
                ("bungeecord:main", subchannel "AuthCore") so proxy plugins
                (Velocity / BungeeCord) can react to logins.
                • Default: true""")
    public boolean bungeeChannel = true;
  }

  @ConfigSerializable
  public static class WebPanelConfig {

    @Comment("Enable the web admin panel. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                Interface to bind to.
                • "127.0.0.1" = local only (recommended - tunnel to it)
                • "0.0.0.0"   = exposed on all interfaces (NOT recommended without a token)
                • Default: "127.0.0.1\"""")
    public String host = "127.0.0.1";

    @Comment("Panel port (HTTP). Default: 25570")
    public int port = 25570;

    @Comment(
        """
                Serve the panel over HTTPS.
                • When no keystore is configured, a self-signed certificate is generated
                  automatically on first start (config/authcore/panel-keystore.p12) and its
                  fingerprint is printed in the console.
                • The panel bearer token travels with every request - plain HTTP exposes it to
                  anyone on the path. Keep enabled unless a TLS reverse proxy fronts the panel.
                • Default: true""")
    public boolean httpsEnabled = true;

    @Comment("HTTPS port. Default: 25571")
    public int httpsPort = 25571;

    @Comment(
        """
                Path to a custom PKCS12/JKS keystore (optional).
                • When empty, the auto-generated self-signed keystore is used.
                • Example: "/etc/authcore/panel.p12\"""")
    public String httpsKeystore = "";

    @Comment("Password of the custom keystore (ignored for the auto-generated one).")
    public String httpsKeystorePassword = "";

    @Comment(
        """
                Access token (required). Send it as "Authorization: Bearer <token>".
                • Generate one, e.g.: openssl rand -hex 16
                • Default: "" (panel will not start)""")
    public String token = "";

    @Comment(
        """
                Path to a file containing the access token (optional).
                • Useful for provisioning; the token file wins over the inline token.
                • Default: "" (disabled)""")
    public String tokenFile = "";

    @Comment(
        """
                Optional read-only token: requests authenticated with this token can view data
                but cannot run actions (kick, delete, set-password, link...).
                • Default: "" (disabled)""")
    public String readonlyToken = "";
  }

  @ConfigSerializable
  public static class EmailConfig {

    @Comment("Enable SMTP email features. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                SMTP server host.
                • Example: "smtp.gmail.com\"""")
    public String host = "";

    @Comment(
        """
                SMTP server port.
                • 587 (STARTTLS) or 465 (implicit SSL).
                • Default: 587""")
    public int port = 587;

    @Comment("SMTP username (usually the full email address).")
    public String username = "";

    @Comment("SMTP password / app password.")
    public String password = "";

    @Comment("From address shown in sent emails.")
    public String from = "";

    @Comment(
        """
                Use implicit SSL (port 465). When false, STARTTLS is used (port 587).
                • Default: false""")
    public boolean useSsl = false;

    @Comment(
        """
                Send a login alert email when an account logs in from a new IP or country.
                • Default: true""")
    public boolean alertOnNewLogin = true;
  }

  @ConfigSerializable
  public static class CombatLogConfig {

    @Comment(
        """
                Enable combat-log punishment: players who disconnect while still inside the
                combat window (combat-timeout) are treated as combat loggers.
                • Detection runs on the vanilla damage path on every loader/version (damage
                  from other players by default - see detect-from-mobs).
                • Never applied to a disconnect the server caused (kick, duplicate login,
                  shutdown/restart) or to a player still unauthenticated in the limbo.
                • Default: true""")
    public boolean enabled = true;

    @Comment(
        """
                Kill the player entity when they disconnect while still inside the combat window.
                • Only the entity is removed; inventory/XP still drop on the ground.
                • Default: true""")
    public boolean killOnDisconnect = true;

    @Comment(
        """
                Count damage dealt by OTHER PLAYERS as combat.
                • Default: true""")
    public boolean detectFromPlayers = true;

    @Comment(
        """
                Count damage dealt by MOBS as combat.
                • With kill-on-disconnect, a single zombie hit followed by a disconnect costs the
                  player every item - enable only if that is intended on your server.
                • Default: false (PvP-only combat logging)""")
    public boolean detectFromMobs = false;

    @Comment(
        """
                Count environmental damage (fall, lava, fire, suffocation, etc.) as combat.
                • Default: false""")
    public boolean detectFromEnvironmental = false;
  }

  /** Authentication-intelligence detections (see {@code Session}). */
  @ConfigSerializable
  public static class AuthIntelligenceConfig {    @Comment("Password-spraying detection (same password tried on many accounts). Default: true")
    public PasswordSprayConfig passwordSpray = new PasswordSprayConfig();

    @Comment("Per-IP login-flood detection + temporary block. Default: true")
    public LoginFloodConfig loginFlood = new LoginFloodConfig();

    @Comment("2FA/TOTP brute-force detection (the password is already compromised). Default: true")
    public TotpBruteforceConfig totpBruteforce = new TotpBruteforceConfig();

    @Comment("Guess-then-success: successful login right after many failures. Default: true")
    public SuccessAfterFailuresConfig successAfterFailures = new SuccessAfterFailuresConfig();

    @Comment("Mass-registration detection (bot farms) + temporary block. Default: true")
    public RegistrationFarmConfig registrationFarm = new RegistrationFarmConfig();


    @Comment("Post-login account-takeover pattern (new device + password change). Default: true")
    public AtoPatternConfig atoPattern = new AtoPatternConfig();

    @Comment("Login-timing-synchronization detection (bot farms use synchronized timers). Default: true")
    public LoginTimingConfig loginTiming = new LoginTimingConfig();
  }

  @ConfigSerializable
  public static class PasswordSprayConfig {

    @Comment("Enable password-spraying detection. Default: true")
    public boolean enabled = true;

    @Comment("The same password tried against this many DIFFERENT accounts triggers the alert. Default: 10")
    public int maxAccounts = 10;

    @Comment("Window (minutes) the attempts must fall in. Default: 10")
    public int windowMin = 10;
  }

  @ConfigSerializable
  public static class LoginFloodConfig {

    @Comment("Enable per-IP login-flood detection. Default: true")
    public boolean enabled = true;

    @Comment("Failed logins from one IP within the window before the alert. Default: 15")
    public int maxFailuresPerIp = 15;

    @Comment("Window (minutes). Default: 10")
    public int windowMin = 10;

    @Comment("Temporarily block the IP from joining after the threshold (minutes; 0 = alert only). Default: 10")
    public int blockMinutes = 10;
  }

  @ConfigSerializable
  public static class TotpBruteforceConfig {

    @Comment("Enable 2FA brute-force detection. Default: true")
    public boolean enabled = true;

    @Comment("Failed 2FA codes on one account within the window before the CRITICAL alert. Default: 3")
    public int maxFailures = 3;

    @Comment("Window (minutes). Default: 5")
    public int windowMin = 5;
  }

  @ConfigSerializable
  public static class SuccessAfterFailuresConfig {

    @Comment("Enable guess-then-success detection. Default: true")
    public boolean enabled = true;

    @Comment("Successful login after at least this many consecutive failures triggers the alert. Default: 4")
    public int minFailures = 4;
  }

  @ConfigSerializable
  public static class RegistrationFarmConfig {

    @Comment("Enable mass-registration detection. Default: true")
    public boolean enabled = true;

    @Comment("Accounts registered from one IP within the window before the alert. Default: 3")
    public int maxAccountsPerIp = 3;

    @Comment("Simultaneous connections per IP including limbo. Zero disables the cap.")
    public int maxConcurrentSessionsPerIp = 0;

    @Comment("Record registration addresses for new accounts and cap registrations per address. Zero disables recording and the cap.")
    public int maxPersistentAccountsPerIp = 0;

    @Comment("Enforce concurrent and persistent caps. False only reports excess use.")
    public boolean blockExcess = true;

    public boolean notifyAdmins = true;
    public boolean exemptVerified = false;
    public java.util.List<String> exemptIps = new java.util.ArrayList<>();

    @Comment("Window (minutes). Default: 30")
    public int windowMin = 30;

    @Comment("Temporarily block the IP from registering after the threshold (minutes; 0 = alert only). Default: 60")
    public int blockMinutes = 60;
  }

  @ConfigSerializable
  public static class AtoPatternConfig {

    @Comment("Enable post-login account-takeover pattern detection. Default: true")
    public boolean enabled = true;

    @Comment("A password change within this many minutes of a login from a new network fingerprint triggers the alert. Default: 30")
    public int windowMin = 30;
  }

  @ConfigSerializable
  public static class LoginTimingConfig {

    @Comment("Enable login-timing-synchronization detection (bot farms use synchronized timers). Default: true")
    public boolean enabled = true;

    @Comment("Window (seconds) to collect login timestamps per IP. Default: 60")
    public int windowSec = 60;

    @Comment("Minimum distinct logins from the same IP in the window to analyze. Default: 3")
    public int minSamples = 3;

    @Comment("Coefficient-of-variation threshold below which logins are considered synchronized. Default: 0.15")
    public double cvThreshold = 0.15;
  }

  @ConfigSerializable
  public static class ProgressivePunishmentConfig {

    @Comment("Enable exponential kick cooldowns. Default: true")
    public boolean enabled = true;

    @Comment("Base cooldown in milliseconds for the first offense. Default: 5000 (5 seconds)")
    public long baseCooldownMs = 5_000;

    @Comment(
        """
                Cooldown growth factor per offense. A value of 6 roughly yields 5s -> 30s -> 3m.
                • Default: 6""")
    public double multiplier = 6.0;

    @Comment("Maximum cooldown cap in milliseconds. Default: 300000 (5 minutes)")
    public long maxCooldownMs = 5 * 60 * 1000;
  }

  @ConfigSerializable
  public static class AccountLockConfig {

    @Comment("Enable automatic account locking. Default: true")
    public boolean enabled = true;

    @Comment("Failed logins before the account is locked. Default: 8")
    public int maxFailedLogins = 8;

    @Comment("How long the account stays locked in milliseconds. Default: 600000 (10 minutes)")
    public long lockDurationMs = 10 * 60 * 1000;
  }

  @ConfigSerializable
  public static class IntelligenceConfig {

    @Comment("Enable login intelligence (new IP / country detection). Default: true")
    public boolean enabled = true;

    @Comment("Alert admins (webhook + security log) on login from a new IP. Default: true")
    public boolean alertOnNewIp = true;

    @Comment("Alert admins on login from a new country. Default: true")
    public boolean alertOnNewCountry = true;

    @Comment(
        """
                Block logins from a new country (anti account-sharing; use with caution).
                • Default: false""")
    public boolean blockOnNewCountry = false;

    @Comment(
        """
                Risk score threshold (0-100) above which admins are alerted on login.
                • Default: 60""")
    public int alertRiskThreshold = 60;
  }

  @ConfigSerializable
  public static class SecurityConfig {

    @Comment(
        """
                Discord webhook URL for login/security events (join, login, failed login, lockouts,
                suspicious logins). Leave empty to disable.
                • Example: "https://discord.com/api/webhooks/..." """)
    public String webhookUrl = "";

    @Comment(
        """
                Optional separate webhook for registration announcements (used by Discord bots
                for role sync). Falls back to webhook-url when empty.""")
    public String roleSyncWebhookUrl = "";

    @Comment(
        """
                Additional generic webhook URLs (Slack, Telegram, custom) that receive the same
                events as the Discord webhook.
                • Example: ["https://hooks.slack.com/services/..."]
                • Default: [] (disabled)""")
    public java.util.Set<String> extraWebhookUrls = java.util.Set.of();

    @Comment(
        """
                File name (in the config directory) for the security event log.
                • Set to "" to disable.
                • Default: "security.log\"""")
    public String logFile = "security.log";

    @Comment("Record successful registrations in the security log.")
    public boolean auditRegistration = true;

    @Comment("Record successful password logins in the security log. Failed attempts are always audited.")
    public boolean auditLogin = true;

    @Comment(
        """
                Maximum size of the security log before it is rotated (bytes).
                • Rotated files are kept as security.log.1, .2, .3.
                • Default: 5242880 (5 MB)""")
    public long logMaxBytes = 5 * 1024 * 1024;

    @Comment(
        """
                File (in the config directory) with per-IP allow/deny rules.
                • Format: one rule per line: "allow <ip|cidr>" or "deny <ip|cidr>"
                  e.g. "deny 5.6.7.8", "deny 45.155.0.0/16", "deny 2001:db8::/32"
                • IPv4 and IPv6 addresses / CIDR ranges are supported; first match wins.
                • Any "allow" line switches to whitelist mode (unmatched IPs are denied).
                • Lines starting with # are comments; malformed lines are logged and skipped.
                • Re-read by /authcore reload.
                • Default: "ip-rules.conf\"""")
    public String ipRulesFile = "ip-rules.conf";
  }

  @ConfigSerializable
  public static class RateLimitConfig {

    @Comment("Enable per-IP join/login rate limiting. Default: true")
    public boolean enabled = true;

    @Comment("Maximum joins per IP within the window. Default: 10")
    public int maxJoinsPerWindow = 10;

    @Comment("Rate-limit window in milliseconds. Default: 60000 (1 minute)")
    public long windowMs = 60 * 1000;

    @Comment("Kick message shown when the join rate limit is exceeded. Default: empty = generic")
    public String overLimitMessage = "Too many connections from your address. Please wait a moment!";

    @Comment(
        """
                Alert when a player rejoins extremely fast after disconnecting (bot pattern).
                • Alert-only (no kick) - webhook + security log.
                • Default: true""")
    public boolean alertOnFastRejoin = true;

    @Comment(
        """
                Minimum disconnect-to-rejoin window for the fast-rejoin alert (ms).
                • Default: 500""")
    public long fastRejoinWindowMs = 500;

    @Comment(
        """
                Minimum delay between two /login or /register executions per player (ms).
                • Prevents command spam.
                • Default: 1000""")
    public long commandCooldownMs = 1000;
  }
  }

  @ConfigSerializable
  public static class PasswordRules {

    public String registrationChecklist(Messages.HelpDialog labels) {
      StringBuilder text = new StringBuilder(labels.rulesText);
      appendRule(text, labels.ruleLength, length);
      appendRule(text, labels.ruleUppercase, upperCase);
      appendRule(text, labels.ruleLowercase, lowerCase);
      appendRule(text, labels.ruleDigits, digits);
      return text.toString();
    }

    private static void appendRule(StringBuilder text, String label, PasswordRule rule) {
      if (rule.enabled)
        text.append("\n").append(label).append("  ").append(rule.min).append("–").append(rule.max);
    }

    @Comment(
        """
                Uppercase letter (A-Z) requirements.
                • Default: enabled = true, min = 1""")
    public PasswordRule upperCase =
        new PasswordRule() {
          {
            min = 1;
            max = 10;
          }
        };

    @Comment(
        """
                Lowercase letter (a-z) requirements.
                • Default: enabled = true, min = 3""")
    public PasswordRule lowerCase =
        new PasswordRule() {
          {
            min = 3;
            max = 10;
          }
        };

    @Comment(
        """
                Digit (0-9) requirements.
                • Default: enabled = true, min = 4""")
    public PasswordRule digits =
        new PasswordRule() {
          {
            min = 4;
            max = 10;
          }
        };

    @Comment(
        """
                Overall password length requirements.
                • Automatically calculated from the sum of other rules' min/max by default.
                • You can override the defaults if needed.""")
    public PasswordRule length =
        new PasswordRule() {
          {
            min =
                PasswordRules.this.upperCase.min
                    + PasswordRules.this.lowerCase.min
                    + PasswordRules.this.digits.min;
            max =
                PasswordRules.this.upperCase.max
                    + PasswordRules.this.lowerCase.max
                    + PasswordRules.this.digits.max;
          }
        };

    @Comment(
        """
                Allow players to reuse a previously used password when changing it.
                • Disabling improves security.
                • Default: false""")
    public boolean allowReuse = false;

    @Comment(
        """
                Password hashing algorithm.
                • Recommended: "argon2" (most secure modern option)
                • Available options:
                  - "argon2"   : Memory-hard, highly resistant to GPU cracking (default)
                  - "bcrypt"   : Proven adaptive hash
                  - "scrypt"   : Memory-hard alternative
                  - "pbkdf2"   : Standard key-derivation function
                  - "sha-512" / "sha-256" : Fast unsalted hashes - NOT used for new passwords (argon2 is used
                                   instead); only existing legacy hashes of these types still verify
                  - "md5"      : Insecure - NOT used for new passwords (argon2 is used instead)""")
    public String passwordHashAlgorithm = "argon2";

    @Comment(
        """
                Password history: how many previous passwords are remembered and blocked
                from reuse (0 = disabled).
                • Default: 5""")
    public int historySize = 5;

    @ConfigSerializable
    public static class PasswordRule {

      @Comment(
          """
                    Enable or disable enforcement of this rule.
                    • Default: true for most rules""")
      public boolean enabled = true;

      @Comment(
          """
                    Minimum count required for this character type.
                    • Default varies per rule""")
      public int min = 1;

      @Comment(
          """
                    Maximum count allowed for this character type.
                    • Prevents excessively long passwords in one category.
                    • Default: 10""")
      public int max = 10;
    }
  }

  @ConfigSerializable
  public static class Database {

    @Comment(
        """
                SQLite database file name (stored in the plugin config directory).
                • Simple flat-file database - no external server required.
                • Default: "authCore-db.sqlite\"""")
    public String sqlite = "authCore-db.sqlite";

  @Comment(
      """
            MySQL/MariaDB remote database configuration.
            • Use for larger servers or when sharing data across multiple instances.""")
  public mysqlDatabase mysql = new mysqlDatabase();

  @Comment(
      """
            PostgreSQL remote database configuration.
            • Alternative to MySQL for larger setups. Requires the PostgreSQL server to exist.""")
  public postgresDatabase postgres = new postgresDatabase();

  @Comment(
      """
            Redis configuration for network-wide session & ban synchronization.
            • Optional: enables cross-server duplicate login detection and shared ban lists.
            • Requires a reachable Redis server.""")
  public redisDatabase redis = new redisDatabase();
  }

  @ConfigSerializable
  public static class mysqlDatabase {

    @Comment(
        """
                Enable MySQL instead of SQLite.
                • Requires correct credentials and reachable server.
                • Default: false""")
    public boolean enabled = false;

    @Comment(
        """
                MySQL server host address.
                • Example: "localhost" or "db.example.com\"""")
    public String host = "";

    @Comment(
        """
                MySQL server port.
                • Standard MySQL port is 3306.
                • Default here: 3306""")
    public int port = 3306;

    @Comment(
        """
                Database/schema name.""")
    public String database = "";

    @Comment(
        """
                Database username.""")
    public String username = "";

    @Comment(
        """
                Database password (stored in plain text - protect the config file).""")
    public String password = "";

    @Comment(
        """
                Use SSL/TLS encryption for the database connection.
                • Recommended for remote databases.
                • Default: false""")
    public boolean ssl = false;
  }

  @ConfigSerializable
  public static class postgresDatabase {

    @Comment(
        """
                Enable PostgreSQL instead of SQLite/MySQL.
                • Requires correct credentials and a reachable server.
                • Default: false""")
    public boolean enabled = false;

    @Comment(
        """
                PostgreSQL server host address.
                • Example: "localhost" or "db.example.com\"""")
    public String host = "";

    @Comment("PostgreSQL server port. Standard port is 5432. Default: 5432")
    public int port = 5432;

    @Comment("Database/schema name.")
    public String database = "";

    @Comment("Database username.")
    public String username = "";

    @Comment("Database password (stored in plain text - protect the config file).")
    public String password = "";

    @Comment(
        """
                Use SSL/TLS encryption for the database connection.
                • Default: false""")
    public boolean ssl = false;
  }

  @ConfigSerializable
  public static class redisDatabase {

    @Comment(
        """
                Enable Redis session & ban synchronization.
                • Default: false""")
    public boolean enabled = false;

    @Comment("Redis server host address. Example: \"localhost\"")
    public String host = "localhost";

    @Comment("Redis server port. Default: 6379")
    public int port = 6379;

    @Comment(
        """
                Redis password (empty if authentication is disabled).""")
    public String password = "";

    @Comment("Redis logical database index. Default: 0")
    public int database = 0;
  }

  @ConfigSerializable
  public static class Lobby {

    @Comment(
        """
                Teleport settings for unauthenticated players on first join or registration (limbo).
                • Commonly used to force players into a registration area.""")
    public TeleportConfig limboConfig = new TeleportConfig();

    @Comment(
        """
                Place an invisible BARRIER platform under limbo players so vanilla's
                "Flying is not enabled" floating kick can never hit a player who logged out
                mid-air (or underwater - divers are stood on a platform at the surface).
                The platform is restored to the original block 10 seconds after the
                authentication flow completes.
                • Default: true""")
    public boolean antiFloatPlatform = true;

    @Comment(
        """
                How long (ms) the invisible limbo platform stays after the player
                authenticates before the original block is restored.
                • Default: 10000 (10 seconds)""")
    public long antiFloatPlatformDelayMs = 10_000;

    @Comment(
        """
                Dynamic login timeout adjustments based on player latency/ping.
                • Gives high-ping players more time to authenticate.""")
    public Timeout timeout = new Timeout();

    @Comment(
        """
                Help screen for players who still have to log in or register.
                • Needs Minecraft 1.21.6 or later. Older versions only use the chat prompts.
                • All of its text is in the messages file: prompt-user-help-dialog.""")
    public HelpDialog helpDialog = new HelpDialog();

    /** Settings for the lobby help screen. */
    @ConfigSerializable
    public static class HelpDialog {

      @Comment("Open the help screen. Default: true")
      public boolean enabled = true;

      @Comment("Open it for players who have not registered yet. Default: true")
      public boolean forNewPlayers = true;

      @Comment("Open it for registered players who have to log in. Default: true")
      public boolean forReturningPlayers = true;

      @Comment("Show the password rules button to new players. Default: true")
      public boolean showPasswordRules = true;

      @Comment("Show the privacy tips button. Default: true")
      public boolean showPrivacyTips = true;

      @Comment("Show how long the player has to authenticate. Default: true")
      public boolean showTimeLimit = true;

      public boolean shownTo(boolean registered) {
        return enabled && (registered ? forReturningPlayers : forNewPlayers);
      }

      /** The help buttons as {label, text} pairs, in display order. */
      public java.util.List<String[]> pages(
          boolean registered, PasswordRules rules, Messages.HelpDialog text) {
        var pages = new java.util.ArrayList<String[]>();
        if (showPasswordRules && !registered)
          pages.add(new String[] {text.rulesButton, rules.registrationChecklist(text)});
        if (showPrivacyTips) pages.add(new String[] {text.privacyButton, text.privacyText});
        if (!text.customButton.isBlank() && !text.customText.isBlank())
          pages.add(new String[] {text.customButton, text.customText});
        return pages;
      }
    }

    @Comment(
        """
                Maximum number of simultaneously lobby (unauthenticated) players.
                • Helps prevent server overload from many unauthentic connections.
                • Default: 50""")
    public int maxLobbyUsers = 50;

    @Comment(
        """
                In-game map image rendering (128x128 art: QR codes, captcha/2FA hints, ...).
                • Enabled by default.
                • The map is given in the player's selected slot and removed again on logout,
                  crash recovery or when a new image replaces it.
                • The 1.19-1.21 jar needs 1.21.2+ for the data-component map API; 1.19.4-1.21.1
                  keep the feature disabled gracefully.""")
    public MapImage mapImage = new MapImage();

    /** Settings for rendering images on in-game maps. */
    @ConfigSerializable
    public static class MapImage {

      @Comment("Enable map image rendering. Default: true")
      public boolean enabled = true;

      @Comment(
          """
                  Maximum map-image displays per player per minute (anti-spam).
                  • Default: 4""")
      public int maxPerMinute = 4;
    }

    @Comment(
        """
                Enforce operator safety.
                • Temporarily removes OP status until authentication succeeds.
                • Restores OP status after successful login if originally OP.
                • Default: true
                """)
    public boolean safeOperators = true;

    @Comment(
        """
                Allow lobby players to use global chat.
                • Usually disabled to prevent spam.
                • Default: false""")
    public boolean allowChat = false;

    @Comment(
        """
                Allow lobby players to execute commands (except auth commands).
                • Default: false""")
    public boolean allowCommands = false;

    @Comment(
        """
                Single human verification for bot protection.
                • After login/register the mod observes the player; only bot-like players
                  (ghost pattern / high risk score) are challenged with a short physical task
                  (sneak / jump / look at the sky).
                • Default: true""")
    public CaptchaConfig captcha = new CaptchaConfig();

    @Comment(
        """
                Rotating server announcements shown to authenticated players.
                • Each entry is shown for announcement-interval-sec, then the next one.
                • Supports %player% placeholder.
                • Default: [] (disabled)""")
    public java.util.List<String> announcements = new java.util.ArrayList<>();

    @Comment(
        """
                Seconds between rotating announcements.
                • Default: 600 (10 minutes)""")
    public int announcementIntervalSec = 600;

    @Comment(
        """
                Server announcement shown to authenticated players on join.""")
    public AnnouncementConfig announcement = new AnnouncementConfig();

    @Comment(
        """
                List of commands affected by the whitelist/blacklist logic below.
                • Always includes core auth commands by default.""")
    public Set<String> whitelistedCommands = Set.of("login", "account", "register");

    @Comment(
        """
                Behaviour of the command list above:
                • true  → listed commands are BLOCKED (blacklist mode)
                • false → ONLY listed commands are ALLOWED (whitelist mode)
                • Default: false (whitelist mode)""")
    public boolean useWhitelistAsBlacklist = false;

    @Comment(
        """
                Allow basic movement (walking, jumping, sprinting) while lobby.
                • Default: false""")
    public boolean allowMovement = false;

    @Comment(
        """
                Allow right-click block interaction (doors, chests, buttons, etc.).
                • Default: false""")
    public boolean allowBlockInteraction = false;

    @Comment(
        """
                Allow breaking or placing blocks.
                • Default: false""")
    public boolean allowBlockBreaking = false;

    @Comment(
        """
                Allow attacking other players.
                • Default: false""")
    public boolean allowAttackingPlayer = false;

    @Comment(
        """
                Allow attacking hostile mobs.
                • Default: false""")
    public boolean allowAttackingHostileMobs = false;

    @Comment(
        """
                Allow attacking passive animals.
                • Default: false""")
    public boolean allowAttackingAnimals = false;

    @Comment(
        """
                Allow attacking villagers/traders.
                • Default: false""")
    public boolean allowAttackingFriendlyMobs = false;

    @Comment(
        """
                Allow attacking neutral mobs (endermen, piglins, etc.).
                • Default: false""")
    public boolean allowAttackNeutralMobs = false;

    @Comment(
        """
                Allow attacking mountable entities (horses, boats, etc.).
                • Default: false""")
    public boolean allowAttackMountableEntity = false;

    @Comment(
        """
                Allow attacking other entities (item frames, armor stands, etc.).
                • Default: false""")
    public boolean allowAttackEntity = false;

    @Comment(
        """
                Allow dropping items from inventory.
                • Default: false""")
    public boolean allowItemDrop = false;

    @Comment(
        """
                Allow picking up items from the ground.
                • Default: false""")
    public boolean allowItemPickup = false;

    @Comment(
        """
                Allow moving/rearranging items inside the inventory.
                • When disabled (default), EVERY inventory click is blocked in the lobby -
                  including shift-clicks and armor equipping, which previously desynced the
                  client and left ghost items after the restore.
                • Default: false""")
    public boolean allowItemMoving = false;

    @Comment(
        """
                Allow using the 2x2 crafting grid inside the player's inventory.
                • When disabled (default), every click on the crafting grid and its result
                  slot is blocked in the lobby - no crafting of any sort in limbo, even when
                  allowItemMoving is enabled.
                • Default: false""")
    public boolean allowCrafting = false;

    @Comment(
        """
                Maximum lobby restriction violations (blocked attack, block break, movement,
                chat, inventory click, etc.) before the player is kicked.
                • The player is shown how many violations remain before the kick.
                • 0 disables the kick (violations are still counted silently).
                • Default: 10""")
    public int maxViolationsBeforeKick = 10;

    @Comment(
        """
                Grace period (ms) after the lobby lock during which movement packets are NOT
                flagged/cancelled: the client legitimately lags the lobby anchor while its
                spawn position syncs (join sequence, teleport resync). The server entity is
                still anchored during this window by the movement-cancel mixin.
                • Default: 3000 (3 seconds)""")
    public long movementGracePeriodMs = 3000;

    @Comment(
        """
                How far (in blocks) a lobby player may drift from their limbo anchor before the
                client is snapped back. Higher values mean fewer corrections and more client-side
                "ghost walking" before the snap - the classic AuthMe behavior (movement packets
                are always cancelled, this only controls the client-side correction).
                • Default: 1.5""")
    public double movementCorrectionRadius = 1.5;

    @Comment(
        """
                Minimum time (ms) between client position corrections in the lobby. Prevents
                rubber-banding / screen vibration: the snap-back fires at most this often, no
                matter how fast the player spams movement packets (previously every violating
                packet triggered a snap-back, vibrating the client at up to 20Hz).
                • Default: 600""")
    public int movementCorrectionIntervalMs = 600;

    @Comment(
        """
                Allow using items (eating, shooting bows, etc.).
                • Default: false""")
    public boolean allowItemUse = false;

    @Comment(
        """
                Allow right-click interaction with other players.
                • Default: false""")
    public boolean allowPlayerInteractWith = false;

    @Comment(
        """
                Allow sleeping in beds while in the lobby.
                • When disabled, lobby players get a violation title for attempting to sleep.
                • Default: false""")
    public boolean allowSleeping = false;

    @Comment(
        """
                Allow swapping the main-hand and offhand items (the F key) while in the lobby.
                • When disabled, the swap is blocked like any other item moving.
                • Default: false""")
    public boolean allowItemSwapping = false;

    @Comment(
        """
                Allow right-click interaction with animals.
                • Default: false""")
    public boolean allowAnimalInteractWith = false;

    @Comment(
        """
                Allow right-click interaction with mountable entities.
                • Default: false""")
    public boolean allowMountableInteractWith = false;

    @Comment(
        """
                Allow right-click interaction with miscellaneous entities.
                • Default: false""")
    public boolean allowEntityInteractWith = false;

    @Comment(
        """
                Allow right-click interaction with hostile mobs.
                • Default: false""")
    public boolean allowHostileMobsInteractWith = false;

    @Comment(
        """
                Allow right-click interaction with friendly/villager mobs.
                • Default: false""")
    public boolean allowFriendlyMobsInteractWith = false;

    @Comment(
        """
                Allow right-click interaction with neutral mobs.
                • Default: false""")
    public boolean allowNeutralMobsInteractWith = false;

    @Comment(
        """
                Make unauthenticated players invisible to authenticated players.
                • Reduces visual clutter in spawn areas.
                • Default: true""")
    public boolean invisibleUnauthorized = true;

    @Comment("Use Drex Vanish while in limbo. Players who were already hidden stay hidden.")
    public boolean vanishInLobby = false;

    @Comment(
        """
                Apply permanent blindness effect to lobby players.
                • WARNING: blindness blocks the CHAT window on the client, which makes
                  /register and /login unusable - only enable this if you provide another
                  way to authenticate, such as a supported server dialog.
                • Default: false""")
    public boolean applyBlindnessEffect = false;

    @Comment(
        """
                Completely hide the player's inventory UI while lobby.
                • When enabled, the player's ENTIRE inventory (including armor and offhand) is
                  emptied for the duration of the lobby and restored exactly on login/register.
                • When disabled, items stay in the inventory but cannot be moved/equipped
                  (see allowItemMoving) - preventing client desync and ghost items.
                • Default: false""")
    public boolean hideInventory = false;

    @Comment(
        """
                Allow mobs to damage lobby players.
                • Usually disabled to prevent unfair deaths.
                • Default: false""")
    public boolean allowMobDamage = false;

    @Comment(
        """
                Force lobby players into Adventure mode.
                • Prevents accidental block breaking/placing.
                • Default: true""")
    public boolean forceAdventureMode = true;

    @Comment(
        """
                Prevent all damage to lobby players from items/projectiles.
                • Default: true""")
    public boolean preventDamage = true;

    @Comment(
        """
                Block status effects from being applied to lobby players.
                • Default: true""")
    public boolean preventStatusEffect = true;

    @Comment(
        """
                Protect lobby players from damage by authenticated players.
                • Default: true""")
    public boolean preventPlayerDamage = true;

    @ConfigSerializable
    public static class CaptchaConfig {

      @Comment("Enable the single human verification (risk-triggered action captcha). Default: true")
      public boolean enabled = true;

      @Comment(
          """
                    Observation window after login/register (seconds): the mod watches the
                    player's behavior before deciding whether to challenge. Genuine players
                    interact and are never bothered.
                    • Default: 45""")
      public int observationWindowSec = 45;

      @Comment(
          """
                    Always challenge players who show ZERO behavior after login (ghost/bot
                    pattern: never rotated the view, never clicked, never chatted, never sent
                    a settings packet). Real players always do at least one of these.
                    • Default: true""")
      public boolean autoChallengeGhosts = true;

      @Comment(
          """
                    Challenge when the player's ClientGuard risk score reaches this value during
                    the observation window. Lower = more challenges (fewer false negatives),
                    higher = fewer challenges (fewer false positives). 0 = disabled.
                    • Default: 60""")
      public int triggerRiskThreshold = 60;

      @Comment(
          """
                    Bot-score threshold. Every login is scored across many signals (ghost
                    pattern, ClientGuard risk, instant login, failed attempts, missing 2FA,
                    fresh account, fast rejoin) and the player is challenged when the total
                    reaches this value. Trust signals (premium, trusted
                    account, already-verified) subtract from the score.
                    • Default: 60""")
      public int botScoreThreshold = 60;

      @Comment(
          """
                    Login is "instant" (bot-like) when it happens within this many seconds of
                    joining - real players need time to read the chat and type.
                    0 = disabled. Default: 5""")
      public int instantLoginSec = 5;

      @Comment(
          """
                    Score added when the player logged in after 2+ failed attempts in the same
                    session (guess-then-success pattern). Default: 10""")
      public int failedAttemptScore = 10;

      @Comment(
          """
                    Score added when the account has 2FA (TOTP) configured but the login was
                    completed WITHOUT the second factor - a bot cannot answer TOTP, so a
                    password-only login on a TOTP account is suspicious. Default: 20""")
      public int missingMfaScore = 20;

      @Comment(
          """
                    Score added when the account was created within this many hours and the
                    login looks automated (bot-farm fresh accounts). Default: 24""")
      public int freshAccountHours = 24;

      @Comment(
          """
                    Score added when the player disconnects and rejoins within this many
                    seconds (reconnect-bot loop). 0 = disabled. Default: 20""")
      public int fastRejoinSec = 20;

      @Comment(
          """
                    Score subtracted for accounts that were "trusted" by a previous successful
                    login (session.trusted). Default: 20""")
      public int trustedScore = 20;

      @Comment(
          """
                    Score subtracted for premium (Mojang-verified) accounts - the server itself
                    authenticated them at join. Default: 20""")
      public int premiumScore = 20;


      @Comment(
          """
                    Score subtracted when the player already passed the human-verification
                    challenge earlier in the same session. Default: 50""")
      public int alreadyVerifiedScore = 50;

      @Comment("Time to solve the action captcha in milliseconds. Default: 60000")
      public long actionTtlMs = 60 * 1000;

      @Comment("Sneak-hold duration in seconds (sneak challenge). Default: 3")
      public int actionSneakSeconds = 3;

      @Comment("Jump count (jump challenge). Default: 5")
      public int actionJumpCount = 5;

      @Comment("Look-up duration in seconds (look-up challenge). Default: 3")
      public int actionLookUpSeconds = 3;

      @Comment(
          """
                    Disable the captcha automatically while the server TPS is below this value
                    (0 = never disable). Prevents captcha annoyance during lag spikes.
                    • Default: 0""")
      public double disableWhenTpsBelow = 0;
  }

  @ConfigSerializable
  public static class AnnouncementConfig {

    @Comment("Show a server announcement to authenticated players on join. Default: false")
    public boolean enabled = false;

    @Comment(
        """
                Announcement text. Supports %player% placeholder.
                • Default: "" (empty)""")
    public String text = "";
  }

    @ConfigSerializable
    public static class TeleportConfig {

      @Comment(
          """
                    Enable teleportation to the configured location.
                    • For limboConfig: usually true
                    • For hubConfig: optional""")
      public boolean enabled = true;

      @Comment("Only teleport the player on their first join (if enabled is true).")
      public boolean onlyOnFirstTime = true;

      @Comment(
          """
                    Destination location for the teleport.""")
      public Location location = new Location();

      @ConfigSerializable
      public static class Location {

        @Comment(
            """
                        Target dimension/resource key.
                        • Format: "minecraft:overworld", "minecraft:the_nether", etc.
                        • Default: "minecraft:overworld\"""")
        public String dimension = "minecraft:overworld";

        @Comment(
            """
                        X coordinate.
                        • Default: 0.0""")
        public double x = 0;

        @Comment(
            """
                        Y coordinate.
                        • Default: 64.0""")
        public double y = 64;

        @Comment(
            """
                        Z coordinate.
                        • Default: 0.0""")
        public double z = 0;
      }
    }

    @ConfigSerializable
    public static class Timeout {

      public int forLatency(int pingMs) {
        if (!enabled) return 0;
        if (pingMs >= 600) return timeoutAbove600LatencyMs;
        if (pingMs >= 400) return timeoutAbove400LatencyMs;
        if (pingMs >= 200) return timeoutAbove200LatencyMs;
        return timeInMs;
      }

      @Comment(
          """
                    Enable dynamic login timeout based on player ping.
                    • Gives more time to players with higher latency.
                    • Default: true""")
      public boolean enabled = true;

      @Comment(
          """
                    Base login timeout for players with ping below 200 ms.
                    • Default: 120000 ms (2 minutes)""")
      public int timeInMs = 2 * 60 * 1000;

      @Comment(
          """
                    Login timeout for players with ping from 200 to 399 ms.
                    • Default: 180000 ms (3 minutes)""")
      public int timeoutAbove200LatencyMs = 3 * 60 * 1000;

      @Comment(
          """
                    Login timeout for players with ping from 400 to 599 ms.
                    • Default: 240000 ms (4 minutes)""")
      public int timeoutAbove400LatencyMs = 4 * 60 * 1000;

      @Comment(
          """
                    Login timeout for players with ping of at least 600 ms.
                    • Default: 300000 ms (5 minutes)""")
      public int timeoutAbove600LatencyMs = 5 * 60 * 1000;
    }
  }
}
