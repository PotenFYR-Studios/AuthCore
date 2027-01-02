import java.nio.file.Files;
import java.nio.file.Path;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.util.HoconConf;
import in.potenfyr.authcore.util.PlayerEntryImporter;
import in.potenfyr.authcore.util.Database;
import in.potenfyr.authcore.security.VerifiedLogin;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.security.Backups;
import java.sql.DriverManager;
import java.util.UUID;

/**
 * Verifies the message-enrichment migration end-to-end: an OLD-style messages.conf (blank
 * titles, action-bar-only validation messages) must be refreshed with the enriched defaults
 * ("Violation Detected!" titles) when the migration runs, and a re-boot with the bumped
 * config version must keep the enriched values.
 */
public class AuthCoreMigrationTest {

  public static void main(String[] args) throws Exception {
    testPlayerEntryImport();
    for (String lang : new String[] {"de", "es", "fr", "pt", "ru", "zh"}) {
      String path = "assets/authcore/lang/messages-" + lang + ".conf";
      var resource = AuthCoreMigrationTest.class.getClassLoader().getResource(path);
      if (resource == null)
        resource = Path.of(System.getProperty("authcore.test.repo"), "src/main/resources", path).toUri().toURL();
      var locale = org.spongepowered.configurate.hocon.HoconConfigurationLoader.builder().url(resource).build().load();
      for (String key : new String[] {"invalid-policy", "no-route", "verified-disabled", "online-only",
          "offline-disabled", "recovery-unavailable", "outage-online-only", "outage-offline-disabled", "outage-reconnect",
          "session-rejected", "profile-mismatch"})
        check(lang + " " + key, !locale.node("login-denials", key).getString("").isBlank());
      for (String key : new String[] {"invitation-required", "invitation-issued", "mode-proof",
          "user-registration-limit", "user-name-lookup-unavailable"})
        check(lang + " " + key, !locale.node("prompt-" + key, "message", "text").getString("").isBlank());
    }
    try (var db = DriverManager.getConnection("jdbc:sqlite::memory:"); var sql = db.createStatement()) {
      UUID old = UUID.randomUUID(), next = UUID.randomUUID();
      sql.execute("CREATE TABLE USERS(uuid TEXT PRIMARY KEY, username TEXT)");
      sql.execute("INSERT INTO USERS VALUES('" + old + "','Alice')");
      sql.execute("CREATE TABLE PASSWORD_HISTORY(uuid TEXT)");
      sql.execute("INSERT INTO PASSWORD_HISTORY VALUES('" + old + "')");
      try {
        in.potenfyr.authcore.util.IdentityRepair.move(db, "Alice", old, next);
        throw new AssertionError("Missing history table");
      } catch (java.sql.SQLException expected) {
        check("repair rolls back history", sql.executeQuery("SELECT uuid FROM PASSWORD_HISTORY").getString(1).equals(old.toString()));
      }
      sql.execute("CREATE TABLE LOGIN_HISTORY(uuid TEXT)");
      in.potenfyr.authcore.util.IdentityRepair.move(db, "Alice", old, next);
      check("repair moves history", sql.executeQuery("SELECT uuid FROM PASSWORD_HISTORY").getString(1).equals(next.toString()));
      sql.execute("INSERT INTO USERS VALUES('" + old + "','Bob')");
      try {
        in.potenfyr.authcore.util.IdentityRepair.move(db, "Alice", next, old);
        throw new AssertionError("Occupied UUID");
      } catch (java.sql.SQLException expected) {
        check("occupied ID rejected", db.getAutoCommit());
      }
    }
    Path dir = AuthCoreServer.configPath;
    Files.createDirectories(dir);

    testLoginMigration(dir);

    // --- Boot 1: old config version + old-style messages ---------------------
    Files.writeString(dir.resolve("settings.conf"), "version = \"1.0.0\"\n");
    Files.writeString(
        dir.resolve("messages.conf"),
        """
        prompt-user-upper-case-not-present {
            title { text = "" }
            actionBar { text = "Password must contain between %1$d - %2$d uppercase letter!" }
        }
        prompt-user-lower-case-not-present {
            title { text = "" }
            actionBar { text = "Password must contain between %1$d - %2$d lowercase letter" }
        }
        prompt-user-digit-not-present {
            title { text = "" }
            actionBar { text = "Password must contain between %1$d - %2$d digits" }
        }
        prompt-user-password-length-issue {
            title { text = "" }
            actionBar { text = "Password length should be between %1$d - %2$d!" }
        }
        prompt-user-not-registered {
            title { text = "" }
            actionBar { text = "You are not registered" }
        }
        prompt-user-logged-in-successfully {
            title { text = "" }
            actionBar { text = "Logged in" }
        }
        """);

    HoconConf.initialize();

    check(
        "migration refreshes upper-case title",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.title.text));
    check(
        "migration refreshes lower-case title",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserLowerCaseNotPresent.title.text));
    check(
        "migration refreshes digit title",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserDigitNotPresent.title.text));
    check(
        "migration refreshes length title",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserPasswordLengthIssue.title.text));
    check(
        "migration refreshes lobby/auth title",
        "You are Not Registered!".equals(
            AuthCoreServer.messages.promptUserNotRegistered.title.text));
    check(
        "migration refreshes login-success title",
        "Logged In!".equals(
            AuthCoreServer.messages.promptUserLoggedInSuccessfully.title.text));
    check(
        "migration preserves subtitles",
        "Password must contain between %1$d - %2$d uppercase letter!".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.title.subtitle.text));
    check(
        "config version stays at 1.0.0",
        "1.0.0".equals(AuthCoreServer.config.version));
    check(
        "blindness normalized off (chat must stay usable)",
        !AuthCoreServer.config.lobby.applyBlindnessEffect);
    check(
        "debug mode disabled by default",
        !AuthCoreServer.config.debugMode);

    // The refreshed values must have been persisted to disk
    String persisted = Files.readString(dir.resolve("messages.conf"));
    check(
        "enriched titles persisted to messages.conf",
        persisted.contains("Violation Detected!"));

    // --- Boot 2: re-boot (values already migrated) -----------------------------
    HoconConf.initialize();

    check(
        "re-boot keeps enriched titles",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.title.text));
    check(
        "re-boot keeps lobby/auth titles",
        "You are Not Registered!".equals(
            AuthCoreServer.messages.promptUserNotRegistered.title.text));

    // --- Boot 3: custom title is preserved ------------------------------------
    Files.writeString(
        dir.resolve("messages.conf"),
        """
        prompt-user-upper-case-not-present {
            title {
                text = "Custom Violation"
                subtitle { text = "Custom subtitle" }
            }
        }
        """);
    HoconConf.initialize();
    check(
        "custom titles are preserved",
        "Custom Violation".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.title.text));

    // --- Boot 4: stale duplicated channels are cleared -------------------------
    Files.writeString(
        dir.resolve("messages.conf"),
        """
        prompt-user-logged-in-successfully {
            title {
                text = "Logged In!"
                subtitle { text = "Welcome to the Server!" }
            }
            actionBar { text = "Welcome to the Server!" }
        }
        prompt-user-upper-case-not-present {
            title {
                text = "Violation Detected!"
                subtitle { text = "Password must contain between %1$d - %2$d uppercase letter!" }
            }
            actionBar { text = "Password must contain between %1$d - %2$d uppercase letter!" }
        }
        """);
    HoconConf.initialize();
    check(
        "stale duplicate action-bar cleared (login success)",
        "".equals(
            AuthCoreServer.messages.promptUserLoggedInSuccessfully.actionBar.text));
    check(
        "stale duplicate action-bar cleared (validation)",
        "".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.actionBar.text));
    check(
        "custom title preserved while clearing duplicates",
        "Violation Detected!".equals(
            AuthCoreServer.messages.promptUserUpperCaseNotPresent.title.text));
    check(
        "duplicate cleanup persisted to messages.conf",
        !Files.readString(dir.resolve("messages.conf"))
            .contains("Password must contain between %1$d - %2$d uppercase letter!\"\n            }"));

    testConfigFiles(dir);

    System.out.println();
    System.out.println(
        "MIGRATION TEST RESULT: " + passed + " passed, " + failed + " failed");
    if (failed > 0) System.exit(1);
  }

  private static void testPlayerEntryImport() throws Exception {
    var source = Files.createTempFile("player-entry-source", ".db");
    var export = Files.createTempFile("player-entry-mongo", ".json");
    String password = "SyntheticOnly42!";
    String hash = Encrypter.hash("bcrypt", password);
    String argon = com.password4j.Argon2Function.getInstance(65536, 10, 1, 32, com.password4j.types.Argon2.I)
        .hash(password, "0123456789abcdef").getResult();
    // Synthetic record serialized by PlayerEntryV1 3.5.3 with a fresh verifier per run.
    String data = """
        {"password":"%s","last_ip":"192.0.2.17","last_authenticated_date":"1970-01-01T00:00:00Z","login_tries":2,"last_kicked_date":"1970-01-01T00:00:00Z","online_account":"FALSE","registration_date":"2024-03-31T01:58:00+01:00[Europe/Berlin]","data_version":1}
        """.formatted(hash);
    String id = UUID.nameUUIDFromBytes("OfflinePlayer:Alice".getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    String real = UUID.randomUUID().toString();
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + source);
         var insert = db.createStatement()) {
      insert.execute("CREATE TABLE players(username, username_lower, uuid, data)");
      try (var row = db.prepareStatement("INSERT INTO players VALUES (?,?,?,?)")) {
        row.setString(1, "Alice"); row.setString(2, "alice"); row.setString(3, id); row.setString(4, data);
        row.executeUpdate();
        row.setString(1, "Bob"); row.setString(2, "bob"); row.setString(3, real);
        row.setString(4, data.replace(hash, "").replace("FALSE", "TRUE")); row.executeUpdate();
      }
    }
    var snapshot = Files.readAllBytes(source);
    var importer = new PlayerEntryImporter();
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + source.toUri() + "?mode=ro")) {
      importer.readSql(db, "players");
    }
    check("read-only source", java.util.Arrays.equals(snapshot, Files.readAllBytes(source)));
    check("sanitized preview", importer.ready() && !importer.report().contains(hash)
        && !importer.report().contains("Alice") && !importer.report().contains(real));
    try (var db = DriverManager.getConnection("jdbc:sqlite::memory:"); var sql = db.createStatement()) {
      Database.connection = db;
      Database.load();
      check("staging schema initialized", !Database.migrationBlocked);
      testVerifiedLogin();
      sql.execute("CREATE TRIGGER interrupt BEFORE INSERT ON USERS WHEN NEW.username='Bob' BEGIN SELECT RAISE(ABORT,'test'); END");
      try {
        importer.apply(db);
        throw new AssertionError("expected interruption");
      } catch (java.sql.SQLException expected) {
        try (var result = sql.executeQuery("SELECT count(*) FROM USERS")) {
          check("interruption rolls back", result.next() && result.getInt(1) == 0);
        }
      }
      sql.execute("DROP TRIGGER interrupt");
      check("import repeated", importer.apply(db) == 2 && importer.apply(db) == 0);
      try (var result = sql.executeQuery("SELECT * FROM USERS ORDER BY username")) {
        check("offline verifier works without IP", result.next() && result.getString("ipAddress") == null
            && Encrypter.verify(password, result.getString("password"), result.getString("passwordEncryption")));
        check("premium identity preserved", result.next() && real.equals(result.getString("uuid"))
            && result.getString("password") == null && "online-mode".equals(result.getString("mode")));
      }
      User alice = User.forJoin("Alice", UUID.fromString(id));
      check("imported password row resolves", alice != null && alice.isRegistered.get());
      testCredentialLifecycle(db, alice);
      UUID next = UUID.randomUUID();
      var bind = User.class.getDeclaredMethod("bindJoinedId", UUID.class);
      bind.setAccessible(true);
      var previous = AuthCoreServer.config.session;
      var policy = new in.potenfyr.authcore.models.Config.Session();
      AuthCoreServer.config.session = policy;
      try {
        UUID offline = UUID.nameUUIDFromBytes("OfflinePlayer:Bob".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        User bob = User.forJoin("Bob", offline);
        policy.offlinePlayers = "password";
        policy.mojangAuth = java.util.List.of("none");
        check("recovery off by default", !policy.premiumPasswordRecovery);
        policy.premiumPasswordRecovery = true;
        check("recovery requires existing password", !bob.canRecoverOffline("Bob", offline, true));
        bob.password = hash;
        policy.premiumPasswordRecovery = false;
        check("admin can block recovery", !bob.canRecoverOffline("Bob", offline, true));
        policy.premiumPasswordRecovery = true;
        check("eligible in either mode", bob.canRecoverOffline("Bob", offline, true)
            && bob.canRecoverOffline("Bob", offline, false));
        check("exact offline identity required", !bob.canRecoverOffline("bob", offline, true)
            && !bob.canRecoverOffline("Bob", UUID.randomUUID(), false));
        policy.offlinePlayers = "server";
        check("server policy respected", bob.canRecoverOffline("Bob", offline, true)
            && bob.canRecoverOffline("Bob", offline, false));
        policy.offlinePlayers = "disable";
        check("disabled offline access respected", !bob.canRecoverOffline("Bob", offline, false));
        policy.offlinePlayers = "password-less";
        policy.proxySupport.enabled = true;
        check("proxy cannot recover", !bob.canRecoverOffline("Bob", offline, true));
        policy.proxySupport.enabled = false;
        policy.mojangAuth = java.util.List.of("session");
        check("session verification cannot trigger recovery", !bob.canRecoverOffline("Bob", offline, true));
        policy.mojangAuth = java.util.List.of("none", "profile");
        check("registration lookup cannot trigger recovery", !bob.canRecoverOffline("Bob", offline, true));
        policy.mojangAuth = java.util.List.of("none");
        bob.authSecret = "test";
        policy.authentication.allowTOTPSupport = false;
        check("disabled MFA cannot bypass enrolled factor", !bob.canRecoverOffline("Bob", offline, true));
        bob.authSecret = null;
        bob.passwordRecovery = true;
        User.users.put(offline, bob);
        check("recovery cannot migrate stored UUID", Boolean.FALSE.equals(bind.invoke(bob, offline)));
        bob.update("Recovery test");
        User.logLogin(bob, "192.0.2.2", "test", "success", 0);
        try (var result = sql.executeQuery("SELECT mode FROM LOGIN_HISTORY WHERE username='Bob'")) {
          check("recovery history records offline access", result.next() && "offline-mode".equals(result.getString(1)));
        }
        bob.releaseJoinUuid(offline);
        bob.passwordRecovery = false;
        check("temporary alias removed", User.getUser(offline) == null && User.getUser(UUID.fromString(real)) == bob);
        try (var result = sql.executeQuery("SELECT uuid,mode,password FROM USERS WHERE username='Bob'")) {
          check("single premium account preserved", result.next() && real.equals(result.getString(1))
              && "online-mode".equals(result.getString(2)) && hash.equals(result.getString(3)) && !result.next());
        }
      } finally {
        AuthCoreServer.config.session = previous;
      }
      check("UUID update succeeds", Boolean.TRUE.equals(bind.invoke(alice, next)));
      try (var result = sql.executeQuery("SELECT uuid FROM USERS WHERE username='Alice'")) {
        check("UUID update leaves a single row", result.next() && next.toString().equals(result.getString(1)) && !result.next());
      }
      sql.execute("INSERT INTO USERS(uuid,username) VALUES ('" + id + "','ALICE')");
      try {
        User.forJoin("Alice", next);
        throw new AssertionError("Ambiguous identity admitted");
      } catch (java.sql.SQLException expected) {
        check("case collision rejected", true);
      }
      var farm = AuthCoreServer.config.session.authIntelligence.registrationFarm;
      farm.maxPersistentAccountsPerIp = 1;
      farm.notifyAdmins = false;
      check("first registration permitted", alice.allowRegistrationAddress("2001:db8::1"));
      alice.update("test");
      var second = new User(UUID.randomUUID(), "Other", 0L, false);
      check("same IPv6 address capped", !second.allowRegistrationAddress("2001:db8:0:0:0:0:0:1"));
      farm.blockExcess = false;
      check("warning mode", second.allowRegistrationAddress("2001:db8::1"));
      farm.blockExcess = true;
      farm.exemptIps.add("2001:db8::/32");
      check("CIDR exemption", second.allowRegistrationAddress("2001:db8::1"));
      testSharedDatabase(sql, hash);
      testAuthMeImport(hash);
    } finally {
      Database.connection = null;
    }
    var doc = new com.google.gson.JsonObject();
    doc.addProperty("username", "Alice"); doc.addProperty("username_lower", "alice");
    doc.addProperty("uuid", id); doc.addProperty("data", data.replace(hash, argon));
    Files.writeString(export, doc.toString());
    var mongo = new PlayerEntryImporter();
    mongo.readMongo(export);
    check("Mongo export and Argon2i compatibility", mongo.ready() && Encrypter.verify(password, argon, "argon2i"));
    check("earlier provider labels still verify", Encrypter.verify(password, argon, "legacy-argon2i"));
    mongo.read("ALICE", "alice", id, data);
    check("duplicate name and ID", !mongo.ready() && mongo.report().contains("collisions=1"));
    for (String rejected : new String[] {"{}", data.replace(hash, "unsupported"), data.replace(hash, ""),
        data.replace("FALSE", "UNKNOWN"), data.replace("{", "{\"forced_uuid\":\"" + real + "\",")}) {
      var review = new PlayerEntryImporter();
      review.read("Alice", "alice", id, rejected);
      check("requires reviewed recovery", !review.ready() && review.reviewQueue().size() == 1
          && !review.reviewQueue().toString().contains(hash));
    }
    Files.delete(source);
    Files.delete(export);
  }

  /** Several servers can share one database, so a cached account must follow the stored row. */
  private static void testSharedDatabase(java.sql.Statement sql, String hash) throws Exception {
    UUID id = UUID.randomUUID();
    User user = new User(id, "Shared", 1L, false);
    user.password = hash;
    user.passwordEncryption = "bcrypt";
    check("shared account stored", User.importUser(user));
    user.failedLoginStreak = 3;
    sql.execute("UPDATE USERS SET password='changed', authSecret='totp' WHERE uuid='" + id + "'");
    User joined = User.forJoin("Shared", id);
    check("password and 2FA changed elsewhere are used", joined == user
        && "changed".equals(user.password) && "totp".equals(user.authSecret) && user.failedLoginStreak == 3);
    sql.execute("DELETE FROM USERS WHERE uuid='" + id + "'");
    check("account deleted elsewhere is gone", User.forJoin("Shared", id) == null && User.getUser(id) == null);

    sql.execute("CREATE TRIGGER failImport BEFORE INSERT ON USERS BEGIN SELECT RAISE(ABORT,'test'); END");
    check("failed insert leaves no account",
        !User.importUser(new User(id, "Shared", 1L, false)) && User.getUser(id) == null);
    sql.execute("DROP TRIGGER failImport");
  }

  private static void testAuthMeImport(String hash) throws Exception {
    Path file = Files.createTempFile("authme", ".db");
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = db.createStatement()) {
      // The column set of a current AuthMe release.
      sql.execute("CREATE TABLE authme(id INTEGER PRIMARY KEY, username TEXT, realname TEXT, password TEXT,"
          + " email TEXT DEFAULT 'your@email.com', regdate INTEGER, totp TEXT)");
      sql.execute("INSERT INTO authme(username, realname, password, regdate, totp) VALUES"
          + " ('steve','Steve','" + hash + "',1700000000000,'SECRET'),"
          + " ('plain','Player','" + hash + "',0,NULL), ('bad name','bad name','" + hash + "',0,NULL)");
    }
    var result = in.potenfyr.authcore.util.AuthMeImporter.importSqlite(file);
    check("AuthMe import: " + result + " " + result.error,
        result.error == null && result.imported == 2 && result.skippedInvalid == 1 && result.withoutTotp == 1);
    User steve = User.getUserByUsername("steve");
    check("AuthMe name keeps its spelling and UUID", steve != null && "Steve".equals(steve.username)
        && steve.uuid.equals(UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
        && steve.email == null && steve.registeredAtMs == 1700000000000L);
    check("AuthMe placeholder spelling ignored", "plain".equals(User.getUserByUsername("plain").username));
    Files.delete(file);
  }

  /** A mistake in one file must never reset or overwrite the others. */
  private static void testConfigFiles(Path dir) throws Exception {
    Path rules = dir.resolve("password-rules.conf");
    Files.writeString(rules, "password-rules { history-size = 9 }\n");
    HoconConf.initialize();
    check("password-rules.conf is applied", AuthCoreServer.config.passwordRules.historySize == 9);
    check("password-rules.conf is kept on save", Files.readString(rules).contains("history-size=9"));

    Path session = dir.resolve("session.conf");
    String valid = Files.readString(session);
    String wrong = "session { timeout-ms = abc }\n";
    Files.writeString(session, wrong);
    HoconConf.initialize();
    HoconConf.saveConfig();
    check("a wrong value type overwrites nothing",
        wrong.equals(Files.readString(session)) && Files.readString(rules).contains("history-size=9"));
    check("a failed reload keeps the running settings", AuthCoreServer.config.passwordRules.historySize == 9);

    Files.writeString(session, "session { timeout-ms = \n");
    HoconConf.initialize();
    check("a syntax error keeps the running settings", AuthCoreServer.config.passwordRules.historySize == 9);
    Files.writeString(session, valid);
    HoconConf.initialize();
    HoconConf.saveConfig();
    check("a repaired file loads again", Files.readString(session).contains("timeout-ms"));
  }

  private static int passed = 0;
  private static void testCredentialLifecycle(java.sql.Connection db, User account) throws Exception {
    String original = account.password;
    String algorithm = account.passwordEncryption;
    int keep = AuthCoreServer.config.passwordRules.historySize;
    AuthCoreServer.config.passwordRules.historySize = 2;
    String proof = VerifiedLogin.proof(account.uuid, account.username, UUID.randomUUID(), "192.0.2.3", original);
    check("linked before reset", proof != null && VerifiedLogin.replace(account.uuid, proof));
    account.lastAuthenticatedMs = System.currentTimeMillis();
    account.mfaVerified = true;
    account.verifiedThisJoin = true;
    account.passwordProvenOn = new Object();
    try (var sql = db.createStatement()) {
      check("empty reset keeps old credential", !account.replacePassword(original, algorithm, null, true)
          && original.equals(account.password) && algorithm.equals(account.passwordEncryption));
      check("stale reset ignored", !account.replacePassword("old", algorithm, "replacement", true));
      sql.execute("CREATE TRIGGER failCredentials BEFORE INSERT ON USERS BEGIN SELECT RAISE(ABORT,'test'); END");
      check("failed password write keeps session and credential",
          !account.replacePassword(original, algorithm, "replacement", true)
              && original.equals(account.password) && VerifiedLogin.matches(account.uuid, proof));
      try (var history = sql.executeQuery("SELECT count(*) FROM PASSWORD_HISTORY")) {
        check("history rolls back with failed password write", history.next() && history.getInt(1) == 0);
      }
      var candidate = new User(UUID.randomUUID(), "NewAccount", 1, false);
      candidate.registerHashed(null, algorithm, original);
      check("failed registration is not cached", !candidate.isRegistered.get() && User.getUser(candidate.uuid) == null);
      sql.execute("DROP TRIGGER failCredentials");
      String replacement = Encrypter.hash("pbkdf2", "Synthetic-test-245!");
      check("reset committed", account.replacePassword(original, "pbkdf2", replacement, true));
      check("admin reset revokes proofs and resume", !VerifiedLogin.matches(account.uuid, proof)
          && account.lastAuthenticatedMs == 0
          && !account.mfaVerified && !account.verifiedThisJoin && account.passwordProvenOn == null);
      check("delayed result cannot overwrite reset", !account.replacePassword(original, algorithm, original, false));
      try (var rows = sql.executeQuery("SELECT u.password, h.passwordHash FROM USERS u JOIN PASSWORD_HISTORY h ON u.uuid=h.uuid")) {
        check("password and history committed together", rows.next() && replacement.equals(rows.getString(1))
            && original.equals(rows.getString(2)) && !rows.next());
      }
      int cached = User.users.size();
      Path export = Backups.exportUsersJson();
      Path first = Backups.backupSqlite();
      Path second = Backups.backupSqlite();
      try {
        String json = Files.readString(export);
        check("export contains both users without credentials or new cached sessions",
            com.google.gson.JsonParser.parseString(json).getAsJsonArray().size() == 2
                && !json.contains(replacement) && !json.contains(original) && User.users.size() == cached);
        check("consecutive snapshots keep both files", !first.equals(second) && Files.exists(first));
        try (var copy = DriverManager.getConnection("jdbc:sqlite:" + second.toAbsolutePath());
            var read = copy.createStatement();
            var rows = read.executeQuery("SELECT password FROM USERS WHERE username='Alice'")) {
          check("snapshot reopens with updated credential", rows.next() && replacement.equals(rows.getString(1)));
        }
      } finally {
        Files.deleteIfExists(export);
        Files.deleteIfExists(first);
        Files.deleteIfExists(second);
      }
    } finally {
      AuthCoreServer.config.passwordRules.historySize = keep;
    }
  }

  static void testLoginMigration(Path dir) throws Exception {
    Path file = dir.resolve("session.conf");
    Files.writeString(file, """
        session {
          enable-sessions=false
          session-from-same-ip-only=false
          client-guard.require-token-for-resume=true
          client-guard.re-challenge-interval-sec=30
          sso.trust-vanilla=true
          authentication {
            premium-auto-login=false
            allow-offline-players=true
            online-mode-hybrid=true
            reserve-premium-names=true
          }
        }
        """);
    HoconConf.loadConfig();
    var session = AuthCoreServer.config.session;
    check("legacy mixed requires passwords without linking an identity",
        session.mixedLogin() && "password".equals(session.onlinePlayers)
        && "password".equals(session.offlinePlayers) && !session.verifiesPremium() && session.reservePremiumNames());
    HoconConf.saveConfig();
    String saved = Files.readString(file);
    check("upgrades leave recovery disabled", !session.premiumPasswordRecovery && saved.contains("premium-password-recovery"));
    check("client challenge and legacy SSO settings removed", !saved.contains("require-token-for-resume")
        && !saved.contains("re-challenge-interval-sec") && !saved.contains("trust-vanilla"));
    check("retired keys removed", !saved.contains("enable-sessions") && !saved.contains("session-from-same-ip-only")
        && !saved.contains("online-mode-hybrid") && !saved.contains("premium-auto-login")
        && !saved.contains("reserve-premium-names") && !saved.contains("allow-offline-players"));
    HoconConf.loadConfig();
    check("migration survives restart", AuthCoreServer.config.session.mixedLogin()
        && AuthCoreServer.config.session.mojangAuth.equals(java.util.List.of("none", "profile")));
    Files.writeString(file, "session { authentication { allow-totp-support=true } }");
    HoconConf.loadConfig();
    check("documented 2FA key turns 2FA on", AuthCoreServer.config.session.authentication.allowTOTPSupport);
    HoconConf.saveConfig();
    HoconConf.loadConfig();
    check("2FA stays on after the file is saved", AuthCoreServer.config.session.authentication.allowTOTPSupport);
    Files.writeString(file, "session { online-players=enable, offline-players=enable }");
    HoconConf.loadConfig();
    check("old enable never opts into indefinite trust", "password".equals(AuthCoreServer.config.session.onlinePlayers)
        && "password".equals(AuthCoreServer.config.session.offlinePlayers));
    Files.writeString(file, "session { enable-sessions=false, authentication.allow-offline-players=true }");
    HoconConf.loadConfig();
    check("legacy local only stays strict online", !AuthCoreServer.config.session.mixedLogin()
        && AuthCoreServer.config.session.reconnectWindowMs(false) == 0);
    Files.writeString(file, "session { authentication { online-mode-hybrid=true, allow-offline-players=false } }");
    HoconConf.loadConfig();
    check("disabled access wins over old hybrid flag", !AuthCoreServer.config.session.allowsOfflinePlayers());
    Files.writeString(file, "session { online-players=auth, offline-players=disable, mojang-auth=[none] }");
    HoconConf.loadConfig();
    check("auth without session becomes password without enabling offline access",
        "password".equals(AuthCoreServer.config.session.playerPolicy(true))
        && !AuthCoreServer.config.session.allowsOfflinePlayers());
    Files.writeString(file, "session { premium-password-recovery=true, offline-players=password, mojang-auth=[none] }");
    HoconConf.loadConfig();
    check("explicit recovery opt-in loads", AuthCoreServer.config.session.premiumPasswordRecovery);
    HoconConf.saveConfig();
    HoconConf.loadConfig();
    check("explicit recovery opt-in persists", AuthCoreServer.config.session.premiumPasswordRecovery);
    Files.writeString(file, "session { mojang-auth=[none, native, retry, profile], online-players=auth }");
    HoconConf.loadConfig();
    HoconConf.saveConfig();
    HoconConf.loadConfig();
    check("stacked routes let none take precedence after reload",
        AuthCoreServer.config.session.routeNames().equals("[none, profile]")
        && !AuthCoreServer.config.session.premiumAutoLogin()
        && AuthCoreServer.config.session.ignoresPremium()
        && !AuthCoreServer.config.session.verifiesPremium()
        && !AuthCoreServer.config.session.usesNative());
    Files.writeString(file, "session { enable-sessions=false, offline-players=password-less, timeout-ms=0 }");
    HoconConf.loadConfig();
    check("explicit linked sign-in independent of reconnect settings",
        AuthCoreServer.config.session.passwordLess(false) && AuthCoreServer.config.session.reconnectWindowMs(false) == 0);
    Files.writeString(file, "session {}");
    HoconConf.loadConfig();
  }

  static void testVerifiedLogin() throws Exception {
    UUID id = UUID.randomUUID();
    UUID verified = UUID.randomUUID();
    String proof = VerifiedLogin.proof(id, "Alice", verified, "192.0.2.1", "hash");
    check("link verified account", proof != null && VerifiedLogin.replace(id, proof));
    for (String mismatch : new String[] {
        VerifiedLogin.proof(id, "Alice", null, "192.0.2.1", "hash"),
        VerifiedLogin.proof(id, "Alice", UUID.randomUUID(), "192.0.2.1", "hash"),
        VerifiedLogin.proof(id, "Alice", verified, "192.0.2.2", "hash"),
        VerifiedLogin.proof(id, "Bob", verified, "192.0.2.1", "hash"),
        VerifiedLogin.proof(id, "Alice", verified, "192.0.2.1", "new")})
      check("missing or changed identity, address or credential rejected", !VerifiedLogin.matches(id, mismatch));
    String offline = VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", "vanilla", "abcd");
    check("offline cannot use verified link", offline != null && !VerifiedLogin.matches(id, offline));
    check("persistent link", VerifiedLogin.matches(id, proof) && VerifiedLogin.matches(id, proof));
    check("offline enrollment replaces verified link", VerifiedLogin.replace(id, offline)
        && !VerifiedLogin.matches(id, proof) && VerifiedLogin.matches(id, offline));
    for (String mismatch : new String[] {
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", null, "abcd"),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", "vanilla", ""),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", "a".repeat(65), "abcd"),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", "fabric", "abcd"),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "hash", "vanilla", "abce"),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.2", "hash", "vanilla", "abcd"),
        VerifiedLogin.offlineProof(id, "alice", "192.0.2.1", "hash", "vanilla", "abcd"),
        VerifiedLogin.offlineProof(id, "Alice", "192.0.2.1", "new", "vanilla", "abcd"),
        VerifiedLogin.offlineProof(UUID.randomUUID(), "Alice", "192.0.2.1", "hash", "vanilla", "abcd")})
      check("offline match requires all enrolled values", !VerifiedLogin.matches(id, mismatch));
    check("revocation", VerifiedLogin.replace(id, null) && !VerifiedLogin.matches(id, offline));
  }

  private static int failed = 0;

  private static void check(String name, boolean condition) {
    if (condition) {
      passed++;
      System.out.println("  [PASS] " + name);
    } else {
      failed++;
      System.out.println("  [FAIL] " + name);
    }
  }
}
