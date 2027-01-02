import java.util.UUID;
import in.potenfyr.authcore.security.PremiumIdentity;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.security.RateLimiter;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.proxy.ProxyAuthGate;
import in.potenfyr.authcore.proxy.ProxyConfig;
import in.potenfyr.authcore.proxy.InteropMessages;
import in.potenfyr.authcore.proxy.SessionCache;
import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.models.Lobby;
import in.potenfyr.authcore.network.ProxySupport;
import in.potenfyr.authcore.util.TimeManager;

/**
 * Security & business-logic tests for AuthCore. Runs standalone (no Minecraft required) against
 * the compiled mod classes with a stubbed AuthCoreServer.
 *
 * <p>Run: see tools/security-tests/run-tests.ps1
 */
public class AuthCoreSecurityTests {

  private static int passed = 0;
  private static int failed = 0;

  public static void main(String[] args) {
    testPasswordHashing();
    testPasswordGeneration();
    testLobbyHelp();
    testEmailRecovery();
    testRateLimiter();
    testProxyParsing();
    testProxySpoofGuard();
    testTrustedProxySource();
    testProxyForwardingModes();
    testProxyGate();
    testProxyConfigStrictness();
    testInteropMessages();
    testSessionCache();
    testDeviceFingerprint();
    testTimeManager();
    testConcurrentFarmDetection();
    testLookPatternDetection();
    testLoginTimingDetection();
    testPacketSequenceTracking();
    testInvulnerabilityCompat();
    testLobbyCommandGate();
    testNewCredentialAlgorithm();
    testTotpReplayProtection();
    testSecondFactorAtomicity();
    testSqliteLookupIndexAndTransaction();
    testSnapshotAndVersionSupport();
    testRestoreLandingGeometry();
    testRateLimiterHardening();
    testAccountBoundRecovery();
    testCommandTreePruning();
    testLoginModes();
    testPremiumIdentity();
    testItemUseCallbackResult();
    testImportedHashParameters();
    testIpv6FloodKeys();
    testHoneypotRuleAppend();
    testPanelScript();

    System.out.println();
    System.out.println("==============================================");
    System.out.println("  RESULT: " + passed + " passed, " + failed + " failed");
    System.out.println("==============================================");
    if (failed > 0) System.exit(1);
  }

  /** Imported hashes carry their own cost parameters; the right password must verify. */
  private static void testImportedHashParameters() {
    System.out.println("== Imported hash parameters ==");
    var type = com.password4j.types.Argon2.I;
    String salt = "0123456789abcdef";
    String argon = com.password4j.Argon2Function.getInstance(65536, 2, 1, 32, type).hash("Pw1", salt).getResult();
    String bcrypt = com.password4j.BcryptFunction.getInstance(com.password4j.types.Bcrypt.A, 10).hash("Pw1").getResult();
    String scrypt = com.password4j.ScryptFunction.getInstance(4096, 8, 1, 64).hash("Pw1").getResult();
    for (String hash : new String[] {argon, bcrypt, bcrypt.replace("$2a$", "$2y$"), scrypt}) {
      String algorithm = hash == scrypt ? "scrypt" : Encrypter.inferImportedAlgorithm(hash);
      check("imported " + algorithm + " accepts the right password", Encrypter.verify("Pw1", hash, algorithm));
      check("imported " + algorithm + " rejects a wrong password", !Encrypter.verify("pw1", hash, algorithm));
    }
  }

  /** One IPv6 client owns a whole /64 and must not rotate out of the login-flood block. */
  private static void testIpv6FloodKeys() {
    System.out.println("== IPv6 login flood ==");
    int limit = in.potenfyr.authcore.AuthCoreServer.config.session.authIntelligence.loginFlood.maxFailuresPerIp;
    for (int i = 1; i <= limit; i++)
      in.potenfyr.authcore.security.AuthIntelligence.recordFailedPassword("v6", "2001:db8:7:7::" + i, "x" + i);
    check("rotating inside a /64 is blocked",
        in.potenfyr.authcore.security.AuthIntelligence.loginBlockRemainingMs("2001:db8:7:7::ffff") > 0);
    check("another /64 is not blocked",
        in.potenfyr.authcore.security.AuthIntelligence.loginBlockRemainingMs("2001:db8:7:8::1") == 0);
  }

  private static byte[] bungeePayload(String... parts) {
    var bytes = new java.io.ByteArrayOutputStream();
    try (var out = new java.io.DataOutputStream(bytes)) {
      for (String part : parts) out.writeUTF(part);
    } catch (java.io.IOException impossible) {
      throw new java.io.UncheckedIOException(impossible);
    }
    return bytes.toByteArray();
  }

  /** A Java text block turns a single-backslash quote into a bare quote, which broke the script. */
  private static void testPanelScript() {
    System.out.println("== Panel script and SMTP ==");
    try {
      var page = in.potenfyr.authcore.network.WebPanel.class.getDeclaredField("PAGE");
      page.setAccessible(true);
      String html = (String) page.get(null);
      check("panel buttons keep their escaped quotes",
          html.contains("act(\\'' + p.uuid + '\\',\\'delete\\')") && !html.contains("act(''"));

      var stuff = in.potenfyr.authcore.network.EmailSender.class.getDeclaredMethod("dotStuff", String.class);
      stuff.setAccessible(true);
      check("mail body uses CRLF and dot stuffing", "a\r\n..\r\nb".equals(stuff.invoke(null, "a\n.\nb")));
      var expect = in.potenfyr.authcore.network.EmailSender.class
          .getDeclaredMethod("expect", java.io.BufferedReader.class, int.class);
      expect.setAccessible(true);
      expect.invoke(null, new java.io.BufferedReader(new java.io.StringReader("250-SIZE\r\n250 OK\r\n")), 250);
      boolean refused = false;
      var reply = new java.io.BufferedReader(new java.io.StringReader("535 bad login\r\n250 OK\r\n"));
      try {
        expect.invoke(null, reply, 250);
      } catch (java.lang.reflect.InvocationTargetException rejected) {
        refused = rejected.getCause() instanceof java.io.IOException && "250 OK".equals(reply.readLine());
      }
      check("mail server error stops the dialogue at once", refused);
    } catch (Exception err) {
      check("panel and mail: " + err, false);
    }
  }

  /** A hand-edited rules file without a final line break must keep its last rule. */
  private static void testHoneypotRuleAppend() {
    System.out.println("== Honeypot rule append ==");
    var server = in.potenfyr.authcore.AuthCoreServer.config.session.security;
    String previous = server.ipRulesFile;
    try {
      server.ipRulesFile = "honeypot-rules-test.conf";
      var file = in.potenfyr.authcore.AuthCoreServer.configPath.resolve(server.ipRulesFile);
      java.nio.file.Files.createDirectories(file.getParent());
      java.nio.file.Files.writeString(file, "deny 203.0.113.9");
      var ban = in.potenfyr.authcore.security.Honeypot.class.getDeclaredMethod("ban", String.class);
      ban.setAccessible(true);
      ban.invoke(null, "198.51.100.7");
      check("existing rule survives", in.potenfyr.authcore.security.IpRules.isDenied("203.0.113.9"));
      check("scanner is banned", in.potenfyr.authcore.security.IpRules.isDenied("198.51.100.7"));
      java.nio.file.Files.delete(file);
    } catch (Exception err) {
      check("honeypot append: " + err, false);
    } finally {
      server.ipRulesFile = previous;
      in.potenfyr.authcore.security.IpRules.load();
    }
  }

  // ------------------------------------------------------------------
  // fabric-api item-use callback result ("nobody can eat" report)
  // ------------------------------------------------------------------

  /** Shaped like the pre-1.21.2 result holder: a (result, object) constructor + static factories. */
  public static final class FakeResultHolder {
    public final Object result;
    public final Object object;

    public FakeResultHolder(net.minecraft.world.InteractionResult result, Object object) {
      this.result = result;
      this.object = object;
    }

    public static FakeResultHolder fail(Object object) {
      return new FakeResultHolder(in.potenfyr.authcore.compat.Compat.actionResultFail(), object);
    }

    public static FakeResultHolder pass(Object object) {
      return new FakeResultHolder(in.potenfyr.authcore.compat.Compat.actionResultPass(), object);
    }
  }

  private static void testItemUseCallbackResult() {
    System.out.println("-- item-use callback result --");
    net.minecraft.world.InteractionResult pass = in.potenfyr.authcore.compat.Compat.actionResultPass();
    net.minecraft.world.InteractionResult fail = in.potenfyr.authcore.compat.Compat.actionResultFail();
    check("PASS constant resolves", pass != null);
    check("FAIL constant resolves", fail != null);
    check("PASS and FAIL differ", pass != fail);
    check("PASS is the game's own constant", pass == net.minecraft.world.InteractionResult.PASS);
    check("FAIL is the game's own constant", fail == net.minecraft.world.InteractionResult.FAIL);
    try {
      Object stack = new Object();
      Object wrappedPass =
          in.potenfyr.authcore.util.FabricHooks.wrapUseItemResult(FakeResultHolder.class, pass, stack);
      Object wrappedFail =
          in.potenfyr.authcore.util.FabricHooks.wrapUseItemResult(FakeResultHolder.class, fail, stack);
      check(
          "holder callback: an allowed item use stays PASS",
          wrappedPass instanceof FakeResultHolder h && h.result == pass && h.object == stack);
      check(
          "holder callback: a blocked item use is FAIL",
          wrappedFail instanceof FakeResultHolder h && h.result == fail);
      check(
          "plain-result callback: the decision is returned as is",
          in.potenfyr.authcore.util.FabricHooks.wrapUseItemResult(
                  net.minecraft.world.InteractionResult.class, pass, stack)
              == pass);
    } catch (ReflectiveOperationException | RuntimeException err) {
      check("item-use result adapter: " + err, false);
    }
  }

  // ------------------------------------------------------------------
  // premium-skins / premium-real-uuid (offline-mode servers)
  // ------------------------------------------------------------------

  private static byte[] premiumNbt(java.util.UUID own, java.util.UUID other) {
    java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(128);
    buf.put((byte) 0x0A).putShort((short) 0); // root compound, empty name
    byte[] head = {0x0B, 0x00, 0x04, 'U', 'U', 'I', 'D', 0x00, 0x00, 0x00, 0x04};
    buf.put(head).putLong(own.getMostSignificantBits()).putLong(own.getLeastSignificantBits());
    buf.put(head).putLong(other.getMostSignificantBits()).putLong(other.getLeastSignificantBits());
    buf.put((byte) 0x00);
    byte[] out = new byte[buf.position()];
    buf.flip();
    buf.get(out);
    return out;
  }

  private static byte[] premiumGzip(byte[] data) throws java.io.IOException {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(out)) {
      gz.write(data);
    }
    return out.toByteArray();
  }

  private static byte[] premiumGunzip(byte[] data) throws java.io.IOException {
    try (java.util.zip.GZIPInputStream in =
        new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(data))) {
      return in.readAllBytes();
    }
  }

  private static boolean premiumContains(byte[] haystack, java.util.UUID uuid) {
    byte[] needle =
        java.nio.ByteBuffer.allocate(16)
            .putLong(uuid.getMostSignificantBits())
            .putLong(uuid.getLeastSignificantBits())
            .array();
    outer:
    for (int i = 0; i + needle.length <= haystack.length; i++) {
      for (int j = 0; j < needle.length; j++) if (haystack[i + j] != needle[j]) continue outer;
      return true;
    }
    return false;
  }

  private static void testLobbyHelp() {
    var rules = new Config.PasswordRules();
    rules.length.min = 12;
    rules.length.max = 48;
    rules.digits.enabled = false;
    var text = new in.potenfyr.authcore.models.Messages.HelpDialog();
    String guide = rules.registrationChecklist(text);
    check("registration guide reflects custom bounds", guide.contains("12–48"));
    check("disabled digit requirement omitted", !guide.contains("Digits"));
    check("guide includes enabled letter rules", guide.contains("A-Z") && guide.contains("a-z"));
    rules.upperCase.enabled = rules.lowerCase.enabled = rules.length.enabled = false;
    check("nonblank guidance remains without complexity rules",
        rules.registrationChecklist(text).contains("nonblank")
            && !rules.registrationChecklist(text).contains("\n"));

    var dialog = new Config.Lobby.HelpDialog();
    check("help is on by default for everyone", dialog.shownTo(true) && dialog.shownTo(false));
    check("new players get rules and privacy", dialog.pages(false, rules, text).size() == 2);
    check("returning players get privacy only", dialog.pages(true, rules, text).size() == 1);
    text.customButton = "Server rules";
    check("custom page needs its text", dialog.pages(true, rules, text).size() == 1);
    text.customText = "Be kind";
    check("custom page is added last",
        "Server rules".equals(dialog.pages(true, rules, text).get(1)[0]));
    dialog.showPasswordRules = dialog.showPrivacyTips = false;
    check("built-in pages can be hidden", dialog.pages(false, rules, text).size() == 1);
    dialog.forReturningPlayers = false;
    check("returning players can be skipped", !dialog.shownTo(true) && dialog.shownTo(false));
    dialog.enabled = false;
    check("help can be turned off", !dialog.shownTo(false));

    for (String lang : new String[] {"de", "es", "fr", "pt", "ru", "zh"}) {
      boolean ok = false;
      try {
        var path = java.nio.file.Path.of(System.getProperty("authcore.test.repo"),
            "src/main/resources/assets/authcore/lang/messages-" + lang + ".conf");
        var node = org.spongepowered.configurate.hocon.HoconConfigurationLoader.builder()
            .path(path).build().load().node("prompt-user-help-dialog");
        // Configurate adds defaults for missing optional fields during deserialization.
        boolean translated = node.childrenMap().keySet().containsAll(java.util.List.of(
            "login-title", "register-title", "text", "time-limit", "rules-button", "rules-text",
            "rule-length", "rule-uppercase", "rule-lowercase", "rule-digits", "privacy-button",
            "privacy-text"));
        var loaded = node.get(in.potenfyr.authcore.models.Messages.HelpDialog.class);
        var english = new in.potenfyr.authcore.models.Messages.HelpDialog();
        ok = translated && loaded != null
            && loaded.timeLimit.contains("%1$s")
            && !loaded.privacyText.equals(english.privacyText)
            && !loaded.rulesButton.equals(english.rulesButton);
      } catch (java.io.IOException err) {
        System.out.println(err);
      }
      check("help dialog translated: " + lang, ok);
    }

    var timeout = new Config.Lobby.Timeout();
    timeout.timeInMs = 1000;
    timeout.timeoutAbove200LatencyMs = 2000;
    timeout.timeoutAbove400LatencyMs = 3000;
    timeout.timeoutAbove600LatencyMs = 4000;
    check("base timeout", timeout.forLatency(199) == 1000);
    check("200 ms tier", timeout.forLatency(200) == 2000 && timeout.forLatency(399) == 2000);
    check("400 ms tier", timeout.forLatency(400) == 3000 && timeout.forLatency(599) == 3000);
    check("600 ms tier", timeout.forLatency(600) == 4000);
    timeout.enabled = false;
    check("disabled timeout has no displayed limit", timeout.forLatency(700) == 0);
  }

  private static void testLoginModes() {
    Config.Session session = new Config.Session();
    var reasons = new in.potenfyr.authcore.models.Messages.LoginDenials();
    check("strict online rejects offline clients", reasons.onlineOnly.equals(reasons.denied(session, true, false)));
    check("strict online service outage", reasons.outageOnlineOnly.equals(reasons.unavailable(session, true)));
    check("offline server allows local clients by default", reasons.denied(session, false, false) == null);
    check("normal verified session", reasons.denied(session, true, true) == null);
    check("server follows vanilla by default", !session.mixedLogin() && session.allowsOfflinePlayers()
        && !session.passwordLess(false) && session.premiumAutoLogin() && session.verifiesPremium());
    check("normal offline reconnect follows timeout", session.reconnectWindowMs(false) == session.timeoutMs
        && session.reconnectWindowMs(true) == 0);
    session.onlinePlayers = "enable";
    check("legacy verified policy requires migration", !session.validLoginPolicy());
    session.onlinePlayers = "auth";
    session.offlinePlayers = "enable";
    check("legacy offline policy cannot open mixed access", !session.validLoginPolicy() && !session.mixedLogin());
    session.onlinePlayers = "password";
    session.offlinePlayers = "password";
    check("mixed server accepts both routes", reasons.denied(session, true, false) == null
        && reasons.denied(session, true, true) == null && reasons.outageReconnect.equals(reasons.unavailable(session, true)));
    check("password never resumes", session.reconnectWindowMs(true) == 0 && session.reconnectWindowMs(false) == 0);
    check("password for both still verifies", session.mixedLogin() && session.verifiesPremium()
        && session.allowsOnlinePlayers() && session.allowsOfflinePlayers()
        && !session.premiumAutoLogin() && !session.passwordLess(true) && !session.passwordLess(false));
    session.onlinePlayers = "disable";
    session.offlinePlayers = "password-less";
    check("verified access disabled", reasons.verifiedDisabled.equals(reasons.denied(session, false, true)));
    check("disabled verified route still checks", session.verifiesPremium()
        && !session.allowsOnlinePlayers() && session.validLoginPolicy() && session.passwordLess(false));
    session.onlinePlayers = "password-less";
    check("password-less never enables fresh premium auto-login", session.passwordLess(true)
        && session.passwordLess(false) && !session.premiumAutoLogin());
    check("linked identity independent of normal reconnect timers", session.reconnectWindowMs(true) == 0
        && session.reconnectWindowMs(false) == 0 && session.passwordLess(true) && session.passwordLess(false));
    session.offlinePlayers = "auth";
    check("auth cannot sign in unverified players", !session.validLoginPolicy() && !session.allowsOfflinePlayers());
    session.onlinePlayers = "auth";
    session.offlinePlayers = "disable";
    reasons.outageOfflineDisabled = "Custom service outage";
    for (boolean online : new boolean[] {false, true}) {
      check("offline access disabled", reasons.offlineDisabled.equals(reasons.denied(session, online, false)));
      check("custom outage with offline disabled", "Custom service outage".equals(reasons.unavailable(session, online)));
    }
    check("verified only", session.premiumAutoLogin() && !session.allowsOfflinePlayers() && !session.mixedLogin());
    session.mojangAuth = java.util.List.of("none");
    check("no usable route", reasons.noRoute.equals(reasons.denied(session, false, false)));
    check("local only", session.validLoginPolicy() && !session.verifiesPremium() && session.ignoresPremium());
    session.offlinePlayers = "server";
    check("none accepts offline joins on either server mode",
        session.acceptsOffline(true) && session.acceptsOffline(false)
        && reasons.denied(session, true, false) == null);
    session.offlinePlayers = "server";
    session.mojangAuth = java.util.List.of("native");
    check("native keeps online server offline default closed",
        !session.acceptsOffline(true) && session.acceptsOffline(false)
        && reasons.onlineOnly.equals(reasons.denied(session, true, false)));
    session.mojangAuth = java.util.List.of("none");
    session.offlinePlayers = "disable";
    for (var routes : java.util.List.of(java.util.List.of("none"), java.util.List.of("none", "profile"))) {
      session.mojangAuth = routes;
      check("auth without session proof requires password", session.allowsOnlinePlayers()
          && "password".equals(session.playerPolicy(true)) && !session.premiumAutoLogin()
          && "disable".equals(session.playerPolicy(false)) && reasons.denied(session, true, true) == null);
      check("none ignores premium handling", session.ignoresPremium());
    }
    for (var routes : java.util.List.of(java.util.List.of("native"), java.util.List.of("native", "profile"))) {
      session.mojangAuth = routes;
      check("native honors verified sign-in without offline challenges", session.validLoginPolicy()
          && !session.verifiesPremium() && !session.ignoresPremium() && session.usesNative()
          && session.premiumAutoLogin()
          && session.reservePremiumNames() == routes.contains("profile")
          && reasons.denied(session, true, true) == null
          && reasons.noRoute.equals(reasons.denied(session, false, false)));
    }
    session.mojangAuth = java.util.List.of("native", "none", "retry", "http://localhost:3128", "profile");
    check("none overrides native fallbacks", session.validLoginPolicy()
        && session.routeNames().equals("[none, profile]") && !session.verifiesPremium()
        && !session.usesNative() && session.ignoresPremium()
        && !session.premiumAutoLogin() && session.reservePremiumNames());
    session.mojangAuth = java.util.List.of("native", "session", "retry", "profile");
    check("both primaries share one session check", session.validLoginPolicy()
        && session.routeNames().equals("[session, retry, profile]") && session.verifiesPremium()
        && !session.ignoresPremium() && session.reservePremiumNames());
    session.mojangAuth = java.util.List.of("native", "session", "retry", "none");
    check("none overrides both primaries", session.validLoginPolicy()
        && session.routeNames().equals("[none]") && !session.verifiesPremium()
        && !session.usesNative() && session.ignoresPremium());
    session.mojangAuth = java.util.List.of("session");
    check("session restores configured auth", session.premiumAutoLogin());
    check("single check", session.validLoginPolicy() && session.verifiesPremium() && !session.retrySession());
    session.mojangAuth = java.util.List.of("session", "retry");
    check("bounded retry", session.validLoginPolicy() && session.retrySession());
    session.mojangAuth = java.util.List.of("session", "retry", "profile");
    check("profile fallback protects names", session.validLoginPolicy() && session.reservePremiumNames()
        && session.retrySession() && session.verifiesPremium());
    session.mojangAuth = java.util.List.of("none", "profile");
    check("profile lookup is never session proof", session.validLoginPolicy() && session.reservePremiumNames()
        && !session.verifiesPremium() && !session.retrySession()
        && session.ignoredMojangAuthRoutes().isEmpty());
    session.mojangAuth = java.util.List.of("none", "session", "retry");
    check("none reports ignored routes", session.validLoginPolicy()
        && session.routeNames().equals("[none]")
        && session.ignoredMojangAuthRoutes().equals(java.util.List.of("session", "retry")));
    session.mojangAuth = java.util.List.of("session", "http://127.0.0.1:3128", "socks://localhost:1080", "profile");
    check("two ordered fallbacks with private endpoints", session.validLoginPolicy()
        && session.routeNames().equals("[session, http, socks, profile]"));
    for (String invalid : java.util.List.of("http://user:secret@host:80", "socks://host:0", "http://host:8080/path",
        "http://host", "http://host:65536", "https://example.com:443", "profile", "session")) {
      session.mojangAuth = java.util.List.of("session", invalid, "retry");
      check("reject invalid session route", !session.validLoginPolicy() && "invalid".equals(session.routeNames()));
    }
    session.mojangAuth = java.util.List.of("none", "session");
    check("none takes precedence before session", session.validLoginPolicy() && session.routeNames().equals("[none]")
        && session.ignoresPremium() && !session.verifiesPremium() && !session.usesNative()
        && session.ignoredMojangAuthRoutes().equals(java.util.List.of("session")));
    session.mojangAuth = java.util.List.of("none", "native");
    check("none takes precedence before native", session.validLoginPolicy() && session.routeNames().equals("[none]")
        && session.ignoresPremium() && !session.usesNative()
        && session.ignoredMojangAuthRoutes().equals(java.util.List.of("native")));
    session.mojangAuth = java.util.List.of("none", "retry");
    check("none ignores retry option", session.validLoginPolicy() && session.routeNames().equals("[none]")
        && session.ignoresPremium());
    session.mojangAuth = java.util.List.of("none", "none");
    check("repeated none is invalid", !session.validLoginPolicy());
    session.mojangAuth = java.util.List.of("session");
    session.offlinePlayers = "typo";
    check("invalid policy message", reasons.invalidPolicy.equals(reasons.denied(session, true, true)));
    check("unknown access denied", !session.validLoginPolicy() && !session.allowsOfflinePlayers());
  }

  private static void testPremiumIdentity() {
    System.out.println("== Premium identity (premium-skins / premium-real-uuid) ==");
    java.util.UUID offline =
        java.util.UUID.nameUUIDFromBytes(
            "OfflinePlayer:Steve".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    java.util.UUID real = java.util.UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    java.util.UUID other = java.util.UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6");

    check("a Mojang uuid is recognised as real", PremiumIdentity.isRealUuid(real));
    int warnings = in.potenfyr.authcore.AuthCoreServer.LOGGER.warnings;
    PremiumIdentity.warnSessionUnavailable(true);
    PremiumIdentity.warnSessionUnavailable(true);
    check("an outage produces one warning across consecutive logins",
        in.potenfyr.authcore.AuthCoreServer.LOGGER.warnings == warnings + 1);
    check("passwordless premium account requires verification even during an outage",
        PremiumIdentity.requiresVerifiedSession(true, false, false, offline));
    check("stored real identity requires verification in real UUID mode",
        PremiumIdentity.requiresVerifiedSession(false, true, true, real));
    check("new offline account may register",
        !PremiumIdentity.requiresVerifiedSession(false, false, true, null));
    check("password-backed offline identity retains password login",
        !PremiumIdentity.requiresVerifiedSession(true, true, false, offline));
    check("offline password registration remains available", !PremiumIdentity.rejectJoin(false, false, false, false, offline, offline));
    check("offline mode retains passwordless premium reservations", PremiumIdentity.rejectJoin(false, true, false, false, offline, offline));
    check("password fallback on the same offline UUID", !PremiumIdentity.rejectJoin(false, true, true, false, offline, offline));
    check("verified name cannot transfer a stored premium UUID", PremiumIdentity.rejectJoin(true, true, false, true, real, UUID.randomUUID()));
    check("different online identity cannot rekey a password account", PremiumIdentity.rejectJoin(true, false, true, false, offline, real));
    check("verified owner retains real UUID", !PremiumIdentity.rejectJoin(true, true, false, true, real, real));
    check("failed UUID swap cannot move account back", PremiumIdentity.rejectJoin(true, true, false, true, real, offline));
    check("an offline uuid is not real", !PremiumIdentity.isRealUuid(offline));
    check(
        "an offline uuid of a case-changed name is not real",
        !PremiumIdentity.isRealUuid(
            java.util.UUID.nameUUIDFromBytes(
                "OfflinePlayer:sTEVE".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    check("a Floodgate-style uuid is not real", !PremiumIdentity.isRealUuid(new java.util.UUID(0L, 42L)));
    check("a nil UUID needs no session challenge", !PremiumIdentity.isRealUuid(new java.util.UUID(0L, 0L)));
    check("a custom name UUID needs no session challenge",
        !PremiumIdentity.isRealUuid(java.util.UUID.nameUUIDFromBytes(new byte[] {1, 2, 3})));
    check("null uuid is not real", !PremiumIdentity.isRealUuid(null));

    check("real uuid: off when the option is disabled", !PremiumIdentity.useRealUuid(false, false, false, false, false));
    check("real uuid: new account", PremiumIdentity.useRealUuid(true, false, false, false, false));
    check("real uuid: online-mode account", PremiumIdentity.useRealUuid(true, true, true, false, false));
    check("real uuid: online-mode account with a password", PremiumIdentity.useRealUuid(true, true, true, true, false));
    check("real uuid: passwordless account", PremiumIdentity.useRealUuid(true, true, false, false, false));
    check(
        "real uuid: NOT for somebody's existing password account",
        !PremiumIdentity.useRealUuid(true, true, false, true, false));
    check(
        "real uuid: password account that already lives under the real uuid",
        PremiumIdentity.useRealUuid(true, true, false, true, true));

    byte[] nbt = premiumNbt(offline, other);
    check("uuid patch rewrites exactly the player's own uuid", PremiumIdentity.patchUuid(nbt, offline, real) == 1);
    check("uuid patch: new uuid present", premiumContains(nbt, real));
    check("uuid patch: old uuid gone", !premiumContains(nbt, offline));
    check("uuid patch: another entity's uuid untouched", premiumContains(nbt, other));
    check("uuid patch: nothing to rewrite the second time", PremiumIdentity.patchUuid(nbt, offline, real) == 0);
    check("uuid patch tolerates null", PremiumIdentity.patchUuid(null, offline, real) == 0);

    try {
      java.nio.file.Path root = java.nio.file.Files.createTempDirectory("authcore-premium");
      java.nio.file.Path data = java.nio.file.Files.createDirectories(root.resolve("playerdata"));
      java.nio.file.Path adv = java.nio.file.Files.createDirectories(root.resolve("advancements"));
      java.nio.file.Path stats = java.nio.file.Files.createDirectories(root.resolve("stats"));
      java.nio.file.Path[] dirs = {data, adv, stats};

      check(
          "move: nothing to do for a new player",
          PremiumIdentity.migrateFiles(dirs, offline, real) == PremiumIdentity.Migration.NOT_NEEDED);
      check("move: unresolvable storage is a failure", PremiumIdentity.migrateFiles(null, offline, real) == PremiumIdentity.Migration.FAILED);

      java.nio.file.Files.write(data.resolve(offline + ".dat"), premiumGzip(premiumNbt(offline, other)));
      java.nio.file.Files.writeString(adv.resolve(offline + ".json"), "{\"a\":1}");
      java.nio.file.Files.writeString(stats.resolve(offline + ".json"), "{\"s\":1}");

      check(
          "move: player data migrated",
          PremiumIdentity.migrateFiles(dirs, offline, real) == PremiumIdentity.Migration.MIGRATED);
      check("move: real-uuid player data exists", java.nio.file.Files.isRegularFile(data.resolve(real + ".dat")));
      check(
          "move: the offline file is gone (no second copy of the inventory)",
          !java.nio.file.Files.exists(data.resolve(offline + ".dat")));
      check("move: backup kept", java.nio.file.Files.isRegularFile(data.resolve(offline + ".dat.authcore-bak")));
      check("move: no temporary file left", !java.nio.file.Files.exists(data.resolve(real + ".dat.authcore-tmp")));
      byte[] moved = premiumGunzip(java.nio.file.Files.readAllBytes(data.resolve(real + ".dat")));
      check("move: stored entity uuid rewritten to the real uuid", premiumContains(moved, real) && !premiumContains(moved, offline));
      check("move: advancements follow", java.nio.file.Files.isRegularFile(adv.resolve(real + ".json")) && !java.nio.file.Files.exists(adv.resolve(offline + ".json")));
      check("move: statistics follow", java.nio.file.Files.isRegularFile(stats.resolve(real + ".json")) && !java.nio.file.Files.exists(stats.resolve(offline + ".json")));
      check(
          "move: second run changes nothing",
          PremiumIdentity.migrateFiles(dirs, offline, real) == PremiumIdentity.Migration.NOT_NEEDED);

      // existing real-uuid data is never overwritten
      java.nio.file.Files.write(data.resolve(offline + ".dat"), premiumGzip(premiumNbt(offline, other)));
      long before = java.nio.file.Files.size(data.resolve(real + ".dat"));
      check(
          "move: existing real-uuid data is never overwritten",
          PremiumIdentity.migrateFiles(dirs, offline, real) == PremiumIdentity.Migration.NOT_NEEDED
              && java.nio.file.Files.size(data.resolve(real + ".dat")) == before
              && java.nio.file.Files.exists(data.resolve(offline + ".dat")));

      // unreadable source: nothing is changed
      java.util.UUID offline2 =
          java.util.UUID.nameUUIDFromBytes(
              "OfflinePlayer:Alex".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      java.nio.file.Files.writeString(data.resolve(offline2 + ".dat"), "not gzip");
      check(
          "move: unreadable player data fails without touching anything",
          PremiumIdentity.migrateFiles(dirs, offline2, other) == PremiumIdentity.Migration.FAILED
              && java.nio.file.Files.exists(data.resolve(offline2 + ".dat"))
              && !java.nio.file.Files.exists(data.resolve(other + ".dat")));
    } catch (java.io.IOException err) {
      check("premium data move test setup: " + err, false);
    }

    check(
        "no-uuid clients: an offline-mode name is never challenged",
        !PremiumIdentity.challengeWithoutUuid("Bob", PremiumIdentity.Stored.NOT_PREMIUM));
    check(
        "no-uuid clients: an online-mode account is challenged",
        PremiumIdentity.challengeWithoutUuid("Carol", PremiumIdentity.Stored.PREMIUM_WITH_PASSWORD));
    PremiumIdentity.challengeSent("Carol");
    check(
        "no-uuid clients: still challenged after one unanswered challenge",
        PremiumIdentity.challengeWithoutUuid("carol", PremiumIdentity.Stored.PREMIUM_WITH_PASSWORD));
    PremiumIdentity.challengeSent("carol");
    check(
        "no-uuid clients: password account gets one unchallenged attempt after two misses",
        !PremiumIdentity.challengeWithoutUuid("CAROL", PremiumIdentity.Stored.PREMIUM_WITH_PASSWORD));
    check(
        "no-uuid clients: ... and is challenged again afterwards",
        PremiumIdentity.challengeWithoutUuid("Carol", PremiumIdentity.Stored.PREMIUM_WITH_PASSWORD));
    PremiumIdentity.challengeSent("Dave");
    PremiumIdentity.challengeAnswered("dave");
    PremiumIdentity.challengeSent("Dave");
    check(
        "no-uuid clients: an answered challenge resets the miss counter",
        PremiumIdentity.challengeWithoutUuid("Dave", PremiumIdentity.Stored.PREMIUM_WITH_PASSWORD));
    PremiumIdentity.challengeSent("Erin");
    PremiumIdentity.challengeSent("Erin");
    PremiumIdentity.challengeSent("Erin");
    check(
        "no-uuid clients: a passwordless online-mode account is ALWAYS challenged",
        PremiumIdentity.challengeWithoutUuid("Erin", PremiumIdentity.Stored.PREMIUM_PASSWORDLESS));
  }

  private static void check(String name, boolean condition) {
    if (condition) {
      passed++;
      System.out.println("  [PASS] " + name);
    } else {
      failed++;
      System.out.println("  [FAIL] " + name);
    }
  }

  // ------------------------------------------------------------------

  private static void testPasswordHashing() {
    System.out.println("== Password hashing ==");
    String[] algorithms = {"argon2", "bcrypt", "scrypt", "pbkdf2", "sha-256", "sha-512"};
    for (String algo : algorithms) {
      String hash = Encrypter.hash(algo, "Correct-Horse-123");
      check("hash(" + algo + ") produces a non-null hash", hash != null && !hash.isEmpty());
      if (hash != null) {
        check("verify(" + algo + ") accepts the correct password", Encrypter.verify("Correct-Horse-123", hash, algo));
        check("verify(" + algo + ") rejects a wrong password", !Encrypter.verify("Wrong-Password", hash, algo));
      }
    }
    // Unknown algorithm: the code deliberately falls back to Argon2id (never stores
    // an un-hashed password); verification of the fallback hash works
    String unknownHash = Encrypter.hash("nope", "x");
    check(
        "hash(unknown) falls back to a non-null Argon2 hash",
        unknownHash != null && unknownHash.startsWith("$argon2id$"));
    check("fallback hash verifies as argon2", Encrypter.verify("x", unknownHash, "argon2"));
    check("verify(unknown) returns false", !Encrypter.verify("x", "y", "nope"));
    check("verify(null hash) returns false", !Encrypter.verify("x", null, "argon2"));
    check("hash(null password) returns null", Encrypter.hash("argon2", null) == null);
    // Unique salts: identical passwords produce different hashes
    String a = Encrypter.hash("argon2", "SamePassword1");
    String b = Encrypter.hash("argon2", "SamePassword1");
    check("unique per-hash salt (no identical hashes)", a != null && b != null && !a.equals(b));

    // Legacy/foreign rows: a hash created with one algorithm but stored with a different (or
    // missing) algorithm declaration used to throw password4j parse errors ("Bad salt length")
    // and block the login. Verification must fall back through the supported algorithms.
    String legacy = Encrypter.hash("sha-256", "LegacyPass-1");
    check("legacy sha-256 hash produced", legacy != null);
    check(
        "legacy hash verifies with a wrong declared algorithm",
        Encrypter.verify("LegacyPass-1", legacy, "bcrypt"));
    check(
        "legacy hash verifies with null declared algorithm",
        Encrypter.verify("LegacyPass-1", legacy, null));
    check("legacy hash still rejects wrong passwords", !Encrypter.verify("Wrong", legacy, "bcrypt"));
    check(
        "verify of garbage against unknown algorithm returns false",
        !Encrypter.verify("x", "not-a-hash-at-all", "nope"));

    // AuthMe-style imported hashes: "$SHA$<salt>$<sha256(sha256(pw)+salt)>"
    String authMeSha = "$SHA$abcdef0123456789$" + authMeShaHash("AuthMePass-1", "abcdef0123456789");
    check("authme $SHA$ hash verifies", Encrypter.verify("AuthMePass-1", authMeSha, "authme-sha"));
    check("authme $SHA$ rejects wrong passwords", !Encrypter.verify("Wrong", authMeSha, "authme-sha"));
    check(
        "imported-algorithm inference ($SHA$ -> authme-sha)",
        "authme-sha".equals(Encrypter.inferImportedAlgorithm(authMeSha)));
    check(
        "imported-algorithm inference (bcrypt prefix)",
        "bcrypt".equals(Encrypter.inferImportedAlgorithm("$2a$10$abcdefghijklmnopqrstuu")));
    check(
        "imported-algorithm inference (hex sha-256)",
        "sha-256".equals(Encrypter.inferImportedAlgorithm(legacy)));
    check("weak-algorithm detection", Encrypter.isWeakAlgorithm("md5") && Encrypter.isWeakAlgorithm("sha-256"));
    check("strong-algorithm detection", !Encrypter.isWeakAlgorithm("argon2") && !Encrypter.isWeakAlgorithm("bcrypt"));
    check("unknown/null algorithm is treated as weak", Encrypter.isWeakAlgorithm(null));
  }

  private static String authMeShaHash(String password, String salt) {
    try {
      java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
      String first = toHex(d.digest(password.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      return toHex(d.digest((first + salt).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    } catch (Exception e) {
      return "";
    }
  }

  private static String toHex(byte[] bytes) {
    StringBuilder sb = new StringBuilder(bytes.length * 2);
    for (byte b : bytes)
      sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
    return sb.toString();
  }

  private static void testPasswordGeneration() {
    System.out.println("== Password generation ==");
    check("generate(20) returns 20 chars", Security.Password.generate(20).length() == 20);
    check("generate(8) returns 8 chars", Security.Password.generate(8).length() == 8);
    boolean threw = false;
    try {
      Security.Password.generate(0);
    } catch (IllegalArgumentException e) {
      threw = true;
    }
    check("generate(0) throws", threw);
  }

  private static void testEmailRecovery() {
    System.out.println("== Email recovery ==");
    check("isValidEmail accepts normal addresses", Security.EmailRecovery.isValidEmail("player@example.com"));
    check("isValidEmail rejects garbage", !Security.EmailRecovery.isValidEmail("not-an-email"));
    check("isValidEmail rejects too-long addresses", !Security.EmailRecovery.isValidEmail("a".repeat(300) + "@x.com"));

    String code = Security.EmailRecovery.generateCode("Player@Example.com");
    check("code generated", code != null && code.matches("\\d{6}"));
    check("verify accepts with different email case", Security.EmailRecovery.verifyCode("player@example.com", code));
    check("code consumed after use", !Security.EmailRecovery.verifyCode("Player@Example.com", code));

    // Anti-abuse: cooldown between code generations for the same email
    String first = Security.EmailRecovery.generateCode("cooldown@example.com");
    check("first code generated", first != null);
    check("second code blocked by cooldown", Security.EmailRecovery.generateCode("Cooldown@Example.com") == null);

    // Anti-brute-force: a code is revoked after a few wrong attempts
    String guarded = Security.EmailRecovery.generateCode("guard@example.com");
    check("guarded code generated", guarded != null);
    check("wrong attempt 1 rejected", !Security.EmailRecovery.verifyCode("guard@example.com", "000000"));
    check("wrong attempt 2 rejected", !Security.EmailRecovery.verifyCode("guard@example.com", "000001"));
    check("wrong attempt 3 rejected", !Security.EmailRecovery.verifyCode("guard@example.com", "000002"));
    check("wrong attempt 4 rejected", !Security.EmailRecovery.verifyCode("guard@example.com", "000003"));
    check("wrong attempt 5 rejected", !Security.EmailRecovery.verifyCode("guard@example.com", "000004"));
    check("code revoked after max attempts", !Security.EmailRecovery.verifyCode("guard@example.com", guarded));
  }

  /** Security pass 2026-11-09: rate-limiter bypasses (flood eviction, boundary burst, IPv6). */
  private static void testRateLimiterHardening() {
    System.out.println("== Rate limiter hardening ==");
    String acct = "mfa:account:" + UUID.randomUUID();
    for (int i = 0; i < 5; i++) RateLimiter.tryAcquire(acct, 5, 60_000L);
    check("security budget exhausted", !RateLimiter.tryAcquire(acct, 5, 60_000L));
    // A join flood from 10k+ fresh addresses lands in a different bucket.
    for (int i = 0; i < 10_050; i++)
      RateLimiter.tryAcquire("join:198.51." + (i / 250) + "." + (i % 250), 10, 60_000L);
    check("join flood cannot evict a 2FA budget", !RateLimiter.tryAcquire(acct, 5, 60_000L));

    // Same bucket: filling it evicts non-blocking windows first.
    String blocked = "sec:test-blocked-" + UUID.randomUUID();
    RateLimiter.tryAcquire(blocked, 1, 60_000L);
    check("blocking window armed", !RateLimiter.tryAcquire(blocked, 1, 60_000L));
    String prefix = "sec:test-fill-" + UUID.randomUUID() + "-";
    for (int i = 0; i < 10_050; i++) RateLimiter.tryAcquire(prefix + i, 5, 60_000L);
    check("blocking window survives bucket eviction", !RateLimiter.tryAcquire(blocked, 1, 60_000L));
    check("fresh key still admitted when full", RateLimiter.tryAcquire(prefix + "fresh", 5, 60_000L));
    check("limiter stays bounded", RateLimiter.trackedKeys() <= RateLimiter.maxTrackedKeys());

    // Sliding window: a burst straddling the boundary no longer gets 2x the limit.
    String slide = "test-slide:" + UUID.randomUUID();
    int admitted = 0;
    for (int i = 0; i < 5; i++) if (RateLimiter.tryAcquire(slide, 5, 300L)) admitted++;
    try { Thread.sleep(320L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    for (int i = 0; i < 5; i++) if (RateLimiter.tryAcquire(slide, 5, 300L)) admitted++;
    check("boundary burst limited (got " + admitted + " of 10)", admitted < 10);

    // IPv6 /64 aggregation
    check("ipv6 collapsed to /64",
        RateLimiter.ipKey("2001:db8:1:2:aaaa::1").equals(RateLimiter.ipKey("2001:db8:1:2:ffff::9"))
            && !RateLimiter.ipKey("2001:db8:1:2::1").equals(RateLimiter.ipKey("2001:db8:1:3::1")));
    check("ipv4 key unchanged", "203.0.113.7".equals(RateLimiter.ipKey("203.0.113.7")));
    check("ipv4-mapped key is ipv4", "203.0.113.7".equals(RateLimiter.ipKey("::ffff:203.0.113.7")));
    UUID mfaAccount = UUID.randomUUID();
    int mfaAdmitted = 0;
    for (int i = 0; i < 20; i++)
      if (RateLimiter.tryMfa("2001:db8:5:5::" + Integer.toHexString(i + 1), mfaAccount)) mfaAdmitted++;
    check("2fa budget not reset by ipv6 rotation (got " + mfaAdmitted + ")", mfaAdmitted <= 5);
  }

  /** Intermediate literals are only offered when something below them is usable. */
  private static void testCommandTreePruning() {
    System.out.println("== Command tree pruning ==");
    java.util.concurrent.atomic.AtomicBoolean allowed = new java.util.concurrent.atomic.AtomicBoolean(false);
    com.mojang.brigadier.CommandDispatcher<Object> d = new com.mojang.brigadier.CommandDispatcher<>();
    var root =
        d.register(
            com.mojang.brigadier.builder.LiteralArgumentBuilder.<Object>literal("admin")
                .then(
                    com.mojang.brigadier.builder.LiteralArgumentBuilder.<Object>literal("delete")
                        .then(
                            com.mojang.brigadier.builder.RequiredArgumentBuilder.<Object, String>argument(
                                    "name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .requires(src -> allowed.get())
                                .executes(ctx -> 1)))
                .then(
                    com.mojang.brigadier.builder.LiteralArgumentBuilder.<Object>literal("info")
                        .requires(src -> false)
                        .executes(ctx -> 1)));
    in.potenfyr.authcore.command.CommandTree.pruneUnusable(root);
    Object src = new Object();
    check("dead-end literal hidden", !root.getChild("delete").canUse(src));
    check("root hidden when nothing below is usable", !root.canUse(src));
    allowed.set(true);
    check("literal shown once a child is usable", root.getChild("delete").canUse(src));
    check("root shown once a branch is usable", root.canUse(src));
    check("explicit requirement still respected", !root.getChild("info").canUse(src));
    in.potenfyr.authcore.command.CommandTree.pruneUnusable(root);
    check("pruning is idempotent", root.canUse(src));
  }

  /** Recovery codes are bound to the account they were issued for. */
  private static void testAccountBoundRecovery() {
    System.out.println("== Account-bound recovery codes ==");
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    String email = "shared-" + a + "@example.com";
    String code = Security.EmailRecovery.generateCode(a, email);
    check("code issued", code != null);
    check("other account with same email cannot redeem", !Security.EmailRecovery.verifyCode(b, email, code));
    check("owner redeems", Security.EmailRecovery.verifyCode(a, email.toUpperCase(), code));
    check("redeemed once", !Security.EmailRecovery.verifyCode(a, email, code));
    check("null account rejected", Security.EmailRecovery.generateCode(null, email) == null);
  }

  private static void testRateLimiter() {
    System.out.println("== Rate limiter ==");
    check("first request allowed", RateLimiter.tryAcquire("test:ip", 3, 60000));
    check("second request allowed", RateLimiter.tryAcquire("test:ip", 3, 60000));
    check("third request allowed", RateLimiter.tryAcquire("test:ip", 3, 60000));
    check("fourth request blocked", !RateLimiter.tryAcquire("test:ip", 3, 60000));
    check("other key unaffected", RateLimiter.tryAcquire("test:other", 3, 60000));
    check("null key allowed (no limiter)", RateLimiter.tryAcquire(null, 1, 60000));
  }

  private static void testProxyParsing() {
    System.out.println("== Proxy IP parsing ==");
    check(
        "bungeecord format parsed",
        "203.0.113.5".equals(ProxySupport.parseForwardedIp("play.example.com\u0000203.0.113.5\u0000uuid\u0000[]")));
    check(
        "ipv6 forwarded parsed",
        "2001:db8::1".equals(ProxySupport.parseForwardedIp("localhost\u00002001:db8::1\u0000abc")));
    check("forge marker after the host is not forwarding",
        ProxySupport.parseForwardedIp("203.0.113.9\u0000FML3\u0000") == null);
    check("hostname rejected", ProxySupport.parseForwardedIp("localhost") == null);
    check("invalid octet rejected", ProxySupport.parseForwardedIp("256.1.1.1") == null);
    check("port suffix rejected", ProxySupport.parseForwardedIp("10.0.0.5:25565") == null);
    check("null rejected", ProxySupport.parseForwardedIp(null) == null);
    // SECURITY REGRESSION GUARD: a BARE handshake address is client-controlled - accepting
    // it let any modified client spoof its IP (rate limits, GeoIP, intelligence, IP rules).
    // Only the NUL-separated proxy forwarding payload may ever be trusted.
    check("bare address rejected (spoof guard)",
        ProxySupport.parseForwardedIp("127.0.0.1") == null
            && ProxySupport.parseForwardedIp("203.0.113.9") == null);
  }

  private static void testProxySpoofGuard() {
    System.out.println("== Proxy IP spoofing hardening ==");
    // A forwarded payload's IP must be a strict address: anything that would widen the
    // accepted set (hostnames, ports, zones, overlong strings) is rejected.
    check("forwarded payload with hostname rejected",
        ProxySupport.parseForwardedIp("localhost\u0000evil.example.com\u0000uuid") == null);
    check("forwarded payload with port suffix rejected",
        ProxySupport.parseForwardedIp("localhost\u000010.0.0.5:25565\u0000uuid") == null);
    check("forwarded ipv6 with zone id rejected",
        ProxySupport.parseForwardedIp("localhost\u0000fe80::1%eth0\u0000uuid") == null);
    check("forwarded overlong address rejected",
        ProxySupport.parseForwardedIp("localhost\u00001.2.3.4.5.6.7.8.9.0.1.2.3.4.5.6\u0000uuid") == null);
    check("forwarded payload with empty ip rejected",
        ProxySupport.parseForwardedIp("localhost\u0000\u0000uuid") == null);
    check("valid forwarded ipv4 still accepted",
        "203.0.113.5".equals(ProxySupport.parseForwardedIp("localhost\u0000203.0.113.5\u0000uuid\u0000props")));
    check("the host segment is never used as ip",
        ProxySupport.parseForwardedIp("203.0.113.5\u0000not-an-ip\u0000x") == null);
    check("payload without a uuid segment rejected",
        ProxySupport.parseForwardedIp("localhost\u0000203.0.113.5") == null);
  }

  private static void testTrustedProxySource() {
    System.out.println("== Trusted proxy source validation ==");
    Config cfg = (Config) in.potenfyr.authcore.AuthCoreServer.config;
    Config.Session session = cfg.session;
    boolean savedEnabled = session.proxySupport.enabled;
    java.util.List<String> saved = new java.util.ArrayList<>(session.proxySupport.trustedProxies);
    try {
      // Disabled / empty list: NEVER trust forwarded data (deny by default).
      session.proxySupport.enabled = false;
      session.proxySupport.trustedProxies = java.util.List.of("10.0.0.0/8", "127.0.0.1");
      check("proxy support disabled -> untrusted", !ProxySupport.isTrustedProxySource("10.1.2.3"));

      session.proxySupport.enabled = true;
      session.proxySupport.trustedProxies = java.util.List.of();
      check("empty trusted list -> untrusted (deny by default)",
          !ProxySupport.isTrustedProxySource("127.0.0.1"));

      session.proxySupport.trustedProxies = java.util.List.of("10.0.0.0/8", "127.0.0.1");
      check("exact ip trusted", ProxySupport.isTrustedProxySource("127.0.0.1"));
      check("cidr range trusted", ProxySupport.isTrustedProxySource("10.255.0.1"));
      check("outside cidr untrusted", !ProxySupport.isTrustedProxySource("8.8.8.8"));
      check("null socket ip untrusted", !ProxySupport.isTrustedProxySource(null));
      check("blank socket ip untrusted", !ProxySupport.isTrustedProxySource("  "));
      check("bracketed ipv6 loopback normalized and trusted",
          ProxySupport.isTrustedProxySource("[127.0.0.1]:25565"));

      // CIDR matching corner cases
      check("cidr /32 exact match", ProxySupport.cidrMatches("1.2.3.4", "1.2.3.4/32"));
      check("cidr /32 different ip", !ProxySupport.cidrMatches("1.2.3.4", "1.2.3.5/32"));
      check("cidr /0 matches everything", ProxySupport.cidrMatches("203.0.113.9", "0.0.0.0/0"));
      check("cidr prefix boundary respected",
          ProxySupport.cidrMatches("192.168.1.130", "192.168.1.128/25")
              && !ProxySupport.cidrMatches("192.168.1.5", "192.168.1.128/25"));
      check("cidr with garbage rejected", !ProxySupport.cidrMatches("1.2.3.4", "1.2.3.4/xx"));
      check("cidr with too-large prefix rejected", !ProxySupport.cidrMatches("1.2.3.4", "1.2.3.4/33"));
      check("cidr ipv6 network matches", ProxySupport.cidrMatches("fe80::1", "fe80::/16"));
      check("cidr ipv6 prefix boundary respected",
          ProxySupport.cidrMatches("2001:db8:abcd::1", "2001:db8::/32")
              && !ProxySupport.cidrMatches("2001:db9::1", "2001:db8::/32"));
      check("cidr ipv6 odd prefix boundary",
          ProxySupport.cidrMatches("2001:db8::1", "2001:db8::/31")
              && !ProxySupport.cidrMatches("2001:dba::1", "2001:db8::/31"));
      check("cidr ipv6 too-large prefix rejected", !ProxySupport.cidrMatches("::1", "::1/129"));
      check("cidr families never cross-match",
          !ProxySupport.cidrMatches("1.2.3.4", "::/0") && !ProxySupport.cidrMatches("::1", "0.0.0.0/0"));
      check("cidr ipv4-mapped ipv6 matches ipv4 range",
          ProxySupport.cidrMatches("::ffff:192.168.1.7", "192.168.1.0/24"));
      check("cidr hostname never resolved", !ProxySupport.cidrMatches("localhost", "127.0.0.0/8"));
      check("sameAddress normalizes ipv6 spellings",
          ProxySupport.sameAddress("::1", "0:0:0:0:0:0:0:1")
              && ProxySupport.sameAddress("::ffff:10.0.0.1", "10.0.0.1")
              && !ProxySupport.sameAddress("10.0.0.1", "10.0.0.2"));

      // ip-rules.conf value parsing / matching
      check("ip-rule values validated",
          in.potenfyr.authcore.security.IpRules.isValidRuleValue("203.0.113.0/24")
              && in.potenfyr.authcore.security.IpRules.isValidRuleValue("2001:db8::/32")
              && in.potenfyr.authcore.security.IpRules.isValidRuleValue("::1")
              && !in.potenfyr.authcore.security.IpRules.isValidRuleValue("203.0.113.0/33")
              && !in.potenfyr.authcore.security.IpRules.isValidRuleValue("2001:db8::/129")
              && !in.potenfyr.authcore.security.IpRules.isValidRuleValue("example.com")
              && !in.potenfyr.authcore.security.IpRules.isValidRuleValue("[\"1.2.3.4\"]"));
      check("ip-rule ipv6 exact rule matches other spelling",
          in.potenfyr.authcore.security.IpRules.ruleMatches("2001:db8:0:0:0:0:0:1", "2001:db8::1"));
      check("ip-rule socket address normalized",
          "1.2.3.4".equals(in.potenfyr.authcore.security.IpRules.normalizeIp("/1.2.3.4:25565"))
              && "fe80::1".equals(in.potenfyr.authcore.security.IpRules.normalizeIp("[fe80::1%eth0]:25565"))
              && "2001:db8::1".equals(in.potenfyr.authcore.security.IpRules.normalizeIp("2001:db8::1")));
    } finally {
      session.proxySupport.enabled = savedEnabled;
      session.proxySupport.trustedProxies = saved;
    }
  }

  private static void testProxyConfigStrictness() {
    System.out.println("== Proxy config parsing strictness ==");
    // Invalid boolean values must FAIL LOUD (fail-closed philosophy), not fall back silently.
    java.nio.file.Path tempDir = null;
    try {
      tempDir = java.nio.file.Files.createTempDirectory("authcore-proxycfg-test");
      java.nio.file.Path file = tempDir.resolve("authcore-proxy.properties");
      java.nio.file.Files.writeString(
          file, "enabled=true\nblock-unauthenticated=sure\n");
      boolean threw = false;
      try {
        ProxyConfig.load(tempDir);
      } catch (IllegalStateException expected) {
        threw = true;
      }
      check("invalid boolean fails loudly", threw);

      // Numeric parse errors fall back to the safe default instead of crashing boot.
      java.nio.file.Files.writeString(
          file, "redis-port=not-a-number\nsession-timeout-ms=abc\nkick-message=Go auth!\n");
      ProxyConfig cfg2 = ProxyConfig.load(tempDir);
      check("bad redis-port falls back to default", cfg2.redisPort == 6379);
      check("bad session-timeout falls back to default",
          cfg2.sessionTimeoutMs == ProxyConfig.DEFAULT_TIMEOUT);
      check("kick-message override applied", "Go auth!".equals(cfg2.kickMessage));
    } catch (java.io.IOException e) {
      check("proxy config test setup failed", false);
    } finally {
      if (tempDir != null) {
        try {
          java.nio.file.Files.deleteIfExists(tempDir.resolve("authcore-proxy.properties"));
          java.nio.file.Files.deleteIfExists(tempDir);
        } catch (Exception ignored) {}
      }
    }
  }

  private static void testInteropMessages() {
    System.out.println("== Interop message parsing (proxy <-> backend) ==");
    UUID uuid = UUID.randomUUID();
    byte[] payload = ("AUTH_CHANGED|" + uuid + "|Player|1").getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    check("valid auth message parsed", InteropMessages.handle("authcore:auth", payload));
    check("session cached after AUTH_CHANGED=1",
        SessionCache.isAuthenticated(uuid.toString(), 60_000));

    check("logout message (0) clears the session",
        InteropMessages.handle("authcore:auth",
            ("AUTH_CHANGED|" + uuid + "|Player|0").getBytes(java.nio.charset.StandardCharsets.US_ASCII))
            && !SessionCache.isAuthenticated(uuid.toString(), 60_000));

    // Reject everything that is not a well-formed AUTH_CHANGED on our channel.
    check("foreign channel rejected", !InteropMessages.handle("minecraft:register", payload));
    check("malformed payload rejected",
        !InteropMessages.handle("authcore:auth", "AUTH_CHANGED|tooshort".getBytes()));
    check("wrong message type rejected",
        !InteropMessages.handle("authcore:auth", "HELLO|x".getBytes()));
    check("null payload rejected", !InteropMessages.handle("authcore:auth", null));
    check("empty payload rejected", !InteropMessages.handle("authcore:auth", new byte[0]));

    // The BungeeCord channel is a sequence of writeUTF strings. Proxies read it with readUTF.
    byte[] bungee = bungeePayload("AuthCore", "AUTH_CHANGED|" + uuid + "|Player|1");
    check("bungeecord subchannel parsed",
        InteropMessages.handle("bungeecord:main", bungee)
            && SessionCache.isAuthenticated(uuid.toString(), 60_000));
    check("bungeecord channel without subchannel prefix rejected",
        !InteropMessages.handle("bungeecord:main", payload));
    check("bungeecord wrong subchannel rejected",
        !InteropMessages.handle("bungeecord:main",
            bungeePayload("Connect", "AUTH_CHANGED|" + uuid + "|Player|1")));
    check("bungeecord truncated payload rejected",
        !InteropMessages.handle("bungeecord:main", java.util.Arrays.copyOf(bungee, bungee.length - 4)));

    // Buffers can be NUL-padded; the parser must still see the message.
    byte[] padded = new byte[bungee.length + 3];
    System.arraycopy(bungee, 0, padded, 0, bungee.length);
    check("NUL-padded payload still parsed", InteropMessages.handle("bungeecord:main", padded));
    java.util.UUID proxyId = java.util.UUID.randomUUID();
    check("login is stored under the id the proxy knows",
        InteropMessages.handle("authcore:auth", payload, proxyId)
            && in.potenfyr.authcore.proxy.SessionCache.isAuthenticated(proxyId.toString(), 60_000));

    // SECURITY: only a canonical, well-formed uuid may reach the cache.
    UUID other = UUID.randomUUID();
    check("non-uuid rejected",
        !InteropMessages.handle("authcore:auth",
            ("AUTH_CHANGED|not-a-uuid|Player|1").getBytes(java.nio.charset.StandardCharsets.US_ASCII))
            && !SessionCache.isAuthenticated("not-a-uuid", 60_000));
    check("extra field rejected",
        !InteropMessages.handle("authcore:auth",
            ("AUTH_CHANGED|" + other + "|Player|1|extra").getBytes(java.nio.charset.StandardCharsets.US_ASCII))
            && !SessionCache.isAuthenticated(other.toString(), 60_000));
    check("trailing separator rejected",
        !InteropMessages.handle("authcore:auth",
            ("AUTH_CHANGED|" + other + "|").getBytes(java.nio.charset.StandardCharsets.US_ASCII)));

    // The backend may send an upper-case uuid; the gate queries the canonical lower-case form.
    check("uuid is canonicalized for the cache",
        InteropMessages.handle("authcore:auth",
            ("AUTH_CHANGED|" + other.toString().toUpperCase(java.util.Locale.ROOT) + "|Player|1")
                .getBytes(java.nio.charset.StandardCharsets.US_ASCII))
            && SessionCache.isAuthenticated(other.toString(), 60_000));

    // Logout on both channels clears the session again.
    check("logout on bungeecord channel clears the session",
        InteropMessages.handle("bungeecord:main",
            bungeePayload("AuthCore", "AUTH_CHANGED|" + uuid + "|Player|0"))
            && !SessionCache.isAuthenticated(uuid.toString(), 60_000));
  }

  private static void testSessionCache() {
    System.out.println("== Proxy-side session cache ==");
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    SessionCache.update(a.toString(), true);
    SessionCache.update(b.toString(), true);
    check("both sessions tracked (size >= 2)", SessionCache.size() >= 2);
    try { Thread.sleep(3); } catch (InterruptedException ignored) {}
    check("authenticated within timeout", SessionCache.isAuthenticated(a.toString(), 60_000));
    check("not authenticated with zero timeout", !SessionCache.isAuthenticated(a.toString(), 0));
    SessionCache.update(a.toString(), false);
    check("logout removes the session", !SessionCache.isAuthenticated(a.toString(), 60_000));
    // null / blank safety
    SessionCache.update(null, true);
    SessionCache.update("", true);
    check("null/blank uuid ignored", true);
    check("unknown uuid not authenticated", !SessionCache.isAuthenticated(b + "-x", 60_000));
    // tiny sleep so the prune cutoff cannot land in the same millisecond as the update
    try { Thread.sleep(3); } catch (InterruptedException ignored) {}
    SessionCache.prune(0); // everything already expired -> bounded memory
    check("prune(0) clears expired sessions", SessionCache.size() == 0);
  }

  private static void testProxyForwardingModes() {
    System.out.println("== Proxy forwarding modes ==");
    Config cfg = (Config) in.potenfyr.authcore.AuthCoreServer.config;
    Config.Session session = cfg.session;
    String savedProtocol = session.proxySupport.protocol;
    boolean savedEnabled = session.proxySupport.enabled;
    try {
      session.proxySupport.enabled = true;

      session.proxySupport.protocol = "auto";
      check("auto: legacy forwarding expected", !ProxySupport.isModernForwardingConfigured());
      session.proxySupport.protocol = "bungeecord";
      check("bungeecord: legacy forwarding expected", !ProxySupport.isModernForwardingConfigured());
      session.proxySupport.protocol = "velocity";
      check("velocity: modern forwarding declared", ProxySupport.isModernForwardingConfigured());
      session.proxySupport.protocol = " MODERN ";
      check("mode is case/space tolerant", ProxySupport.isModernForwardingConfigured());
      session.proxySupport.protocol = null;
      check("null protocol does not throw", !ProxySupport.isModernForwardingConfigured());

      // A modern-forwarding proxy puts a token in the handshake address, never a payload -
      // so no address is ever claimed from it.
      check("velocity token is not a forwarded IP",
          ProxySupport.parseForwardedIp("a1b2c3d4e5f6a7b8") == null);

      session.proxySupport.enabled = false;
      session.proxySupport.protocol = "velocity";
      check("disabled proxy support -> no mode claimed",
          !ProxySupport.isModernForwardingConfigured());
    } finally {
      session.proxySupport.protocol = savedProtocol;
      session.proxySupport.enabled = savedEnabled;
    }

    check("interop channels recognized",
        InteropMessages.isInteropChannel(InteropMessages.CHANNEL)
            && InteropMessages.isInteropChannel(InteropMessages.BUNGEE_CHANNEL)
            && !InteropMessages.isInteropChannel("minecraft:register"));
  }

  private static void testProxyGate() {
    System.out.println("== Proxy Auth Gate (Full Auth & Fail-Closed) ==");
    UUID testUuid = UUID.randomUUID();

    // Null safety
    check("null uuid returns false", !ProxyAuthGate.hasValidSession(null, null, null));

    // Default configuration loading & verification
    java.nio.file.Path tempDir = null;
    try {
      tempDir = java.nio.file.Files.createTempDirectory("authcore-proxy-test");
      ProxyConfig cfg = ProxyConfig.load(tempDir);
      check("proxy config defaults: enabled", cfg.enabled);
      check("proxy config defaults: fail-closed is true", cfg.failClosed);
      check("proxy config defaults: block-unauthenticated is false", !cfg.blockUnauthenticated);
      check("proxy config defaults: redis host", "127.0.0.1".equals(cfg.redisHost));
      check("proxy config defaults: redis port", cfg.redisPort == 6379);

      // Null uuid with valid config returns false
      check("null uuid with config returns false", !ProxyAuthGate.hasValidSession(null, cfg, null));

      // Point Redis to an unused port to simulate unreachable Redis
      cfg.redisPort = 59998;
      java.util.List<String> warnings = new java.util.ArrayList<>();

      // 1. Fail-closed test: Redis unreachable -> session denied (false)
      cfg.failClosed = true;
      boolean allowedFailClosed = ProxyAuthGate.hasValidSession(testUuid, cfg, warnings::add);
      check("fail-closed blocks when Redis unreachable", !allowedFailClosed);
      check("fail-closed produces warning", warnings.stream().anyMatch(w -> w.contains("fail-closed")));

      // 2. Fail-open test: Redis unreachable -> session allowed (true)
      warnings.clear();
      cfg.failClosed = false;
      boolean allowedFailOpen = ProxyAuthGate.hasValidSession(testUuid, cfg, warnings::add);
      check("fail-open allows when Redis unreachable", allowedFailOpen);
      check("fail-open produces warning", warnings.stream().anyMatch(w -> w.contains("fail-open")));
    } catch (Exception e) {
      check("proxy gate test completed without error", false);
    } finally {
      if (tempDir != null) {
        try {
          java.nio.file.Files.deleteIfExists(tempDir.resolve("authcore-proxy.properties"));
          java.nio.file.Files.deleteIfExists(tempDir);
        } catch (Exception ignored) {}
      }
    }
  }

  private static void testDeviceFingerprint() {
    System.out.println("== Device fingerprint ==");
    String f1 = Security.DeviceFingerprint.compute("1.2.3.4", "United States");
    String f2 = Security.DeviceFingerprint.compute("1.2.3.4", "United States");
    String f3 = Security.DeviceFingerprint.compute("1.2.3.4", "China");
    String f4 = Security.DeviceFingerprint.compute("5.6.7.8", "United States");
    check("fingerprint deterministic", f1 != null && f1.equals(f2));
    check("fingerprint is 16 hex chars", f1 != null && f1.matches("[0-9a-f]{16}"));
    check("country change changes fingerprint", f1 != null && !f1.equals(f3));
    check("ip change changes fingerprint", f1 != null && !f1.equals(f4));
  }

  private static void testTimeManager() {
    System.out.println("== Time manager ==");
    String d = TimeManager.toDuration(120000);
    check("toDuration formats 120s", d != null && !d.isBlank());
    check("toHumanDate formats", TimeManager.toHumanDate(1700000000000L) != null);
  }

  // ------------------------------------------------------------------
  // Detection hardening tests (post-1.0.0)

  private static void testConcurrentFarmDetection() {
    System.out.println("== Concurrent-farm detection ==");
    // checkConcurrentFarm is a public static method - it should not throw
    // for null/bad input and should track distinct usernames per IP.
    try {
      in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm(null, null);
      check("concurrent farm null input handled", true);
    } catch (Exception e) {
      check("concurrent farm null input handled", false);
    }
    try {
      in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm("10.0.0.1", "Player1");
      in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm("10.0.0.1", "Player2");
      in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm("10.0.0.1", "Player3");
      check("concurrent farm tracking (3 distinct usernames)", true);
      var field = in.potenfyr.authcore.security.ClientGuard.class.getDeclaredField("IP_RECENT_USERNAMES");
      field.setAccessible(true);
      var entries = (java.util.Map<?, ?>) field.get(null);
      for (int i = 0; i < 4200; i++)
        in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm("test-" + i, "Alice");
      in.potenfyr.authcore.security.ClientGuard.checkConcurrentFarm("test-4199", "Alice");
      check("farm tracking caps addresses and deduplicates names",
          entries.size() <= 4096 && ((java.util.Map<?, ?>) entries.get("test-4199")).size() == 1);
    } catch (Exception e) {
      check("concurrent farm tracking (3 distinct usernames)", false);
    }
  }

  private static void testLookPatternDetection() {
    System.out.println("== Look-pattern bot detection ==");
    // LookDelta tracking: bots have zero variance; humans have random variation.
    try {
      in.potenfyr.authcore.security.ClientGuard.LookDelta delta = new in.potenfyr.authcore.security.ClientGuard.LookDelta(
          System.currentTimeMillis(), 45.0f, 90.0f);
      check("LookDelta created", delta != null && Math.abs(delta.pitch - 45.0f) < 0.01f);
    } catch (Exception e) {
      check("LookDelta created", false);
    }
    // The lookPatternScore() is called on a Profile; without a live player the profile
    // path is guarded. Verify the inner class structure is sane.
    check("LookDelta is static inner class", in.potenfyr.authcore.security.ClientGuard.LookDelta.class.getEnclosingClass() != null);
    check("Signal.LOOK_PATTERN has weight 20", in.potenfyr.authcore.security.ClientGuard.Signal.LOOK_PATTERN.weight == 20);
  }

  private static void testLoginTimingDetection() {
    System.out.println("== Login timing distribution analysis ==");
    // recordLoginTiming is a public static method; it should handle null/bad input.
    try {
      in.potenfyr.authcore.security.AuthIntelligence.recordLoginTiming(null, null);
      check("login timing null input handled", true);
    } catch (Exception e) {
      check("login timing null input handled", false);
    }
    try {
      in.potenfyr.authcore.security.AuthIntelligence.recordLoginTiming("127.0.0.1", "TestUser");
      check("login timing valid input handled", true);
    } catch (Exception e) {
      check("login timing valid input handled", false);
    }
  }

  private static void testPacketSequenceTracking() {
    System.out.println("== Packet sequence validation ==");
    // The PacketSequence class is an inner class of ServerEvents and requires a live
    // connection to fully test. We verify the class structure and the static helpers
    // handle null gracefully.
    try {
      in.potenfyr.authcore.events.ServerEvents.trackPacket(null, null);
      check("packet tracking null connection handled", true);
    } catch (Exception e) {
      check("packet tracking null connection handled", false);
    }
    try {
      in.potenfyr.authcore.events.ServerEvents.startPacketTracking(null);
      check("packet tracking start null handled", true);
    } catch (Exception e) {
      check("packet tracking start null handled", false);
    }
    try {
      in.potenfyr.authcore.events.ServerEvents.completePacketTracking(null);
      check("packet tracking complete null handled", true);
    } catch (Exception e) {
      check("packet tracking complete null handled", false);
    }
    try {
      in.potenfyr.authcore.events.ServerEvents.cleanupPacketTracking(null);
      check("packet tracking cleanup null handled", true);
    } catch (Exception e) {
      check("packet tracking cleanup null handled", false);
    }
  }

  private static void testSnapshotAndVersionSupport() {
    System.out.println("== Minecraft version & snapshot detection ==");
    check("1.16.5 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("1.16.5"));
    check("1.18.2 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("1.18.2"));
    check("1.21.11 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("1.21.11"));
    check("26.1 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26.1"));
    check("26.2 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26.2"));
    check("26.3 recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26.3"));
    check("26w09a snapshot recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26w09a"));
    check("24w45a snapshot recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("24w45a"));
    check("23w12a snapshot recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("23w12a"));
    check("26.2-pre1 snapshot recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26.2-pre1"));
    check("26.1-rc2 snapshot recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("26.1-rc2"));
    check("future 27.0 release recognized as tested", in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("27.0"));
    check("null handled safely", !in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion(null));
    check("empty string handled safely", !in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion(""));
    check("invalid string handled safely", !in.potenfyr.authcore.AuthCoreServer.isTestedMinecraftVersion("invalid"));
  }

  /**
   * Regression tests for issue #10: the limbo damage shield (invulnerability flag) must
   * resolve the setter/getter the RUNNING server actually provides. Minecraft 26.3 renamed
   * Entity#setInvulnerable -> setPermanentlyInvulnerable while the 26.1-26.3 jar stays a
   * single artifact, so a compile-time choice of one name crashes the other end of the
   * range with NoSuchMethodError during the join-time limbo lock.
   *
   * <p>The era shapes are simulated with synthetic classes (no live server needed); the
   * real game classes are probed reflectively so the suite stays "no Minecraft required"
   * and works against whichever variant's libraries were exported.
   */
  private static void testInvulnerabilityCompat() {
    System.out.println("== Invulnerability compat (issue #10) ==");

    // 26.2-era runtime shape: ONLY the legacy name exists.
    class Era262 {
      boolean flag;
      public void setInvulnerable(boolean v) { this.flag = v; }
      public boolean isInvulnerable() { return this.flag; }
    }
    // 26.3-era runtime shape: ONLY the renamed API exists.
    class Era263 {
      boolean flag;
      public void setPermanentlyInvulnerable(boolean v) { this.flag = v; }
      public boolean isPermanentlyInvulnerable() { return this.flag; }
    }
    // A runtime exposing BOTH names: the 26.3+ canonical name must win.
    class EraBoth {
      boolean legacyFlag;
      boolean permanentFlag;
      public void setInvulnerable(boolean v) { this.legacyFlag = v; }
      public void setPermanentlyInvulnerable(boolean v) { this.permanentFlag = v; }
      public boolean isInvulnerable() { return this.legacyFlag; }
      public boolean isPermanentlyInvulnerable() { return this.permanentFlag; }
    }
    // An unknown future shape without either name must resolve to null (never throw).
    class EraNone {}

    Class<?> compatClass = in.potenfyr.authcore.compat.Compat.class;

    // --- setter resolution per era -------------------------------------------------
    java.lang.reflect.Method legacySetter =
        in.potenfyr.authcore.compat.Compat.invulnerableSetter(Era262.class);
    check(
        "26.2-era shape resolves the legacy setInvulnerable(boolean)",
        legacySetter != null && "setInvulnerable".equals(legacySetter.getName()));
    java.lang.reflect.Method modernSetter =
        in.potenfyr.authcore.compat.Compat.invulnerableSetter(Era263.class);
    check(
        "26.3-era shape resolves setPermanentlyInvulnerable(boolean)",
        modernSetter != null && "setPermanentlyInvulnerable".equals(modernSetter.getName()));
    java.lang.reflect.Method bothSetter =
        in.potenfyr.authcore.compat.Compat.invulnerableSetter(EraBoth.class);
    check(
        "canonical 26.3+ setter preferred when both names exist",
        bothSetter != null && "setPermanentlyInvulnerable".equals(bothSetter.getName()));
    check(
        "no setter found resolves to null instead of throwing",
        in.potenfyr.authcore.compat.Compat.invulnerableSetter(EraNone.class) == null);

    // --- the toggle actually reaches the flag on each era's join/unlock path --------
    Era262 legacyPlayer = new Era262();
    invokeQuietly(legacySetter, legacyPlayer, true);
    check("legacy (<=26.2) join path: shield applied", legacyPlayer.flag);
    invokeQuietly(legacySetter, legacyPlayer, false);
    check("legacy (<=26.2) unlock path: shield cleared", !legacyPlayer.flag);

    Era263 modernPlayer = new Era263();
    invokeQuietly(modernSetter, modernPlayer, true);
    check("26.3+ join path: shield applied", modernPlayer.flag);
    invokeQuietly(modernSetter, modernPlayer, false);
    check("26.3+ unlock path: shield cleared", !modernPlayer.flag);

    EraBoth bothPlayer = new EraBoth();
    invokeQuietly(bothSetter, bothPlayer, true);
    check(
        "only the canonical flag is touched when both names exist",
        bothPlayer.permanentFlag && !bothPlayer.legacyFlag);

    // --- getter resolution per era (pre-limbo state capture) ------------------------
    java.lang.reflect.Method legacyGetter =
        in.potenfyr.authcore.compat.Compat.invulnerableGetter(Era262.class);
    check(
        "26.2-era shape resolves isInvulnerable()",
        legacyGetter != null && "isInvulnerable".equals(legacyGetter.getName()));
    java.lang.reflect.Method modernGetter =
        in.potenfyr.authcore.compat.Compat.invulnerableGetter(Era263.class);
    check(
        "26.3-era shape resolves isPermanentlyInvulnerable()",
        modernGetter != null && "isPermanentlyInvulnerable".equals(modernGetter.getName()));
    check(
        "no getter found resolves to null instead of throwing",
        in.potenfyr.authcore.compat.Compat.invulnerableGetter(EraNone.class) == null);

    // --- the real game classes of the built variant ---------------------------------
    // (reflective: the suite must compile and run without Minecraft types on the
    // classpath, and must stay valid whichever variant's libraries were exported.
    // The classes are loaded WITHOUT initialization - Entity's static initializer
    // bootstraps the vanilla registries, which a bare JVM has not done - method
    // resolution does not need it.)
    try {
      ClassLoader loader = compatClass.getClassLoader();
      Class<?> entity = Class.forName("net.minecraft.world.entity.Entity", false, loader);
      Class<?> serverPlayer =
          Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
      Object realSetter =
          compatClass
              .getMethod("invulnerableSetter", Class.class)
              .invoke(null, entity);
      check(
          "invulnerability setter resolves against this build's real Entity class",
          realSetter != null);
      Object realGetter =
          compatClass
              .getMethod("invulnerableGetter", Class.class)
              .invoke(null, entity);
      check(
          "invulnerability getter resolves against this build's real Entity class",
          realGetter != null);

      // Null-safety: a null player (mid-join entity not resolvable) must never throw.
      compatClass
          .getMethod("setInvulnerable", serverPlayer, boolean.class)
          .invoke(null, null, true);
      check("Compat.setInvulnerable(null, true) is a safe no-op", true);
      Object nullRead =
          compatClass
              .getMethod("isInvulnerable", serverPlayer)
              .invoke(null, (Object) null);
      check("Compat.isInvulnerable(null) reads false", Boolean.FALSE.equals(nullRead));
    } catch (ClassNotFoundException missing) {
      System.out.println("  [SKIP] real Entity class not on the test classpath");
    } catch (ReflectiveOperationException | RuntimeException broken) {
      check("invulnerability compat against the real Entity class (unexpected failure)", false);
      System.out.println("    " + broken);
    }
  }

  /**
   * Regression: the lobby command gate sliced the command at the first '/' ANYWHERE in the
   * string. Commands reach the server without a leading slash, so "msg bob hi /login" was
   * judged as the whitelisted root "login" and every command could be smuggled through.
   */
  private static void testLobbyCommandGate() {
    System.out.println("== Lobby command gate (slash smuggling) ==");
    Config cfg = (Config) in.potenfyr.authcore.AuthCoreServer.config;
    boolean oldAllow = cfg.lobby.allowCommands;
    boolean oldBlack = cfg.lobby.useWhitelistAsBlacklist;
    java.util.Set<String> oldList = cfg.lobby.whitelistedCommands;
    try {
      cfg.lobby.allowCommands = false;
      cfg.lobby.useWhitelistAsBlacklist = false;
      cfg.lobby.whitelistedCommands = new java.util.HashSet<>(java.util.List.of("help"));
      in.potenfyr.authcore.models.User u =
          new in.potenfyr.authcore.models.User(UUID.randomUUID(), "GateTester", 0L, false);
      java.util.function.Predicate<String> ok = c -> Security.isCommandAllowedInLobby(u, c);
      check("unregistered aliases stay blocked", !ok.test("l secret") && !ok.test("reg secret"));
      check("other mods cannot inherit aliases", !ok.test("other:l secret"));
      check("login allowed (no slash)", ok.test("login secret"));
      check("login allowed (leading slash)", ok.test("/login secret"));
      check("register allowed (namespaced)", ok.test("authcore:register a a"));
      check("unrelated namespaces do not inherit login", !ok.test("other:login secret"));
      check("unrelated namespaces do not inherit allowlist", !ok.test("other:help"));
      check("empty command label", Security.commandLabel("    ").equals("?"));
      check("command arguments stay private", Security.commandLabel(" /LOGIN secret").equals("/login"));
      check("whitelisted command allowed", ok.test("help"));
      check("unlisted command blocked", !ok.test("tp @s 0 0 0"));
      check("smuggle 'x /login' blocked", !ok.test("msg bob hi /login"));
      check("smuggle 'x/login' blocked", !ok.test("tp @s 0 0 0/login"));
      check("smuggle '/x /register' blocked", !ok.test("/give @s diamond /register"));
      check("double slash root blocked", !ok.test("//login"));
      check("null command blocked", !ok.test(null));
      check("blank command blocked", !ok.test("   "));
      cfg.lobby.useWhitelistAsBlacklist = true;
      cfg.lobby.whitelistedCommands = new java.util.HashSet<>(java.util.List.of("tp"));
      check("blacklist: listed command blocked", !ok.test("tp @s 0 0 0"));
      check("blacklist: listed namespace root blocked", !ok.test("minecraft:tp @s 0 0 0"));
      check("blacklist: listed command cannot hide behind '/login'", !ok.test("tp @s 0 0 0 /login"));
      check("blacklist: unlisted command passes", ok.test("list"));
    } catch (Throwable t) {
      check("lobby command gate harness (unexpected failure: " + t + ")", false);
    } finally {
      cfg.lobby.allowCommands = oldAllow;
      cfg.lobby.useWhitelistAsBlacklist = oldBlack;
      cfg.lobby.whitelistedCommands = oldList;
    }
  }

  /** Regression: weak/unknown algorithms are never used to create NEW credentials. */
  private static void testNewCredentialAlgorithm() {
    System.out.println("== New-credential algorithm policy ==");
    for (String strong : new String[] {"argon2", "bcrypt", "scrypt", "pbkdf2", "ARGON2", " bcrypt "})
      check("strong '" + strong + "' kept", Encrypter.newCredentialAlgorithm(strong).equals(strong.trim().toLowerCase()));
    for (String weak : new String[] {"md5", "sha-256", "sha-512", "SHA-256", "nope", "", null})
      check("weak/unknown '" + weak + "' replaced by argon2", "argon2".equals(Encrypter.newCredentialAlgorithm(weak)));
    // The stored label must always match the hash that is produced with it.
    String algo = Encrypter.newCredentialAlgorithm("md5");
    String hash = Encrypter.hash(algo, "Policy-Pass-1");
    check("hash created under the replaced algorithm verifies with its label", Encrypter.verify("Policy-Pass-1", hash, algo));
    check("hash is not a bare unsalted digest", hash != null && !hash.matches("(?i)[0-9a-f]{32,128}"));
    // Legacy hashes keep verifying (backward compatibility).
    String legacy = Encrypter.hash("sha-256", "Legacy-Pass-1");
    check("legacy sha-256 hash still verifies", Encrypter.verify("Legacy-Pass-1", legacy, "sha-256"));
  }

  /** Regression: an accepted TOTP code must not be accepted a second time (RFC 6238 5.2). */
  private static void testTotpReplayProtection() {
    System.out.println("== TOTP replay protection ==");
    try {
      String secret = Security.TOTPManager.getSecret();
      String code =
          com.j256.twofactorauth.TimeBasedOneTimePasswordUtil.generateCurrentNumberString(secret);
      UUID a = UUID.randomUUID();
      UUID b = UUID.randomUUID();
      check("plain verify still accepts a fresh code", Security.TOTPManager.verify(code, secret));
      // Clock tolerance: the code of the PREVIOUS 30 s step must still be accepted (a phone a few
      // seconds behind, or a code typed at the end of its step). The window argument used to be
      // 1 ms, so only the exact current step ever matched.
      long nowMs = System.currentTimeMillis();
      String previousStep =
          com.j256.twofactorauth.TimeBasedOneTimePasswordUtil.generateNumberString(
              secret, nowMs - 30_000L, 30, 6);
      String longExpired =
          com.j256.twofactorauth.TimeBasedOneTimePasswordUtil.generateNumberString(
              secret, nowMs - 5 * 60_000L, 30, 6);
      check("code of the previous 30s step accepted", Security.TOTPManager.verify(previousStep, secret));
      check(
          "code from five minutes ago rejected",
          longExpired.equals(code) || longExpired.equals(previousStep)
              || !Security.TOTPManager.verify(longExpired, secret));
      check("first use accepted", Security.TOTPManager.verifyOnce(a, code, secret));
      check("replay of the same code rejected", !Security.TOTPManager.verifyOnce(a, code, secret));
      check(
          "replay with surrounding whitespace rejected",
          !Security.TOTPManager.verifyOnce(a, " " + code + " ", secret));
      check(
          "same code for another account is independent",
          Security.TOTPManager.verifyOnce(b, code, secret));
      String wrongCode = "000000".equals(code) ? "111111" : "000000";
      check(
          "wrong code rejected",
          !Security.TOTPManager.verifyOnce(UUID.randomUUID(), wrongCode, secret));
      check("null uuid rejected", !Security.TOTPManager.verifyOnce(null, code, secret));
      Security.TOTPManager.clearReplayHistory(a);
      check(
          "history cleared allows reuse in-window",
          Security.TOTPManager.verifyOnce(a, code, secret));

      // Concurrent submissions of one valid code: exactly one may win.
      UUID c = UUID.randomUUID();
      java.util.concurrent.atomic.AtomicInteger wins = new java.util.concurrent.atomic.AtomicInteger();
      runParallel(
          32,
          () -> {
            if (Security.TOTPManager.verifyOnce(c, code, secret)) wins.incrementAndGet();
          });
      check(
          "32 parallel submissions of one code -> exactly 1 accepted (got " + wins.get() + ")",
          wins.get() == 1);
    } catch (Throwable t) {
      check("TOTP replay harness (unexpected failure: " + t + ")", false);
    }
  }

  /** Regression: attempt caps / single-use of email codes must hold under parallel guessing. */
  private static void testSecondFactorAtomicity() {
    System.out.println("== Second-factor attempt caps under concurrency ==");
    // EmailRecovery: the right code is consumed exactly once even when raced.
    String email = "race-" + UUID.randomUUID() + "@example.test";
    String code = Security.EmailRecovery.generateCode(email);
    check("recovery code issued", code != null);
    java.util.concurrent.atomic.AtomicInteger redeemed = new java.util.concurrent.atomic.AtomicInteger();
    runParallel(
        16,
        () -> {
          if (Security.EmailRecovery.verifyCode(email, code)) redeemed.incrementAndGet();
        });
    check(
        "recovery code redeemed exactly once under 16 racers (got " + redeemed.get() + ")",
        redeemed.get() == 1);

    // EmailRecovery: parallel wrong guesses may never exceed the 5-attempt budget.
    String email2 = "cap-" + UUID.randomUUID() + "@example.test";
    String real = Security.EmailRecovery.generateCode(email2);
    java.util.concurrent.atomic.AtomicInteger counter = new java.util.concurrent.atomic.AtomicInteger();
    runParallel(64, () -> Security.EmailRecovery.verifyCode(email2, "x" + counter.incrementAndGet()));
    check(
        "recovery code revoked after the attempt cap (correct code now fails)",
        !Security.EmailRecovery.verifyCode(email2, real));

    // Backup recovery codes: single-use under parallel redemption, others stay valid.
    try {
      in.potenfyr.authcore.models.User ru =
          new in.potenfyr.authcore.models.User(UUID.randomUUID(), "RecoveryRacer", 0L, false);
      ru.recoveryCodes = "AAAAA-BBBBB,CCCCC-DDDDD";
      java.util.concurrent.atomic.AtomicInteger rcWins = new java.util.concurrent.atomic.AtomicInteger();
      runParallel(
          16,
          () -> {
            if (Security.RecoveryCodes.verifyAndConsume(ru, "aaaaa-bbbbb")) rcWins.incrementAndGet();
          });
      check(
          "backup recovery code consumed exactly once under 16 racers (got " + rcWins.get() + ")",
          rcWins.get() == 1);
      check("other recovery codes survive the consumption", "CCCCC-DDDDD".equals(ru.recoveryCodes));
      check("consumed code cannot be reused", !Security.RecoveryCodes.verifyAndConsume(ru, "AAAAA-BBBBB"));
    } catch (Throwable t) {
      check("recovery code harness (unexpected failure: " + t + ")", false);
    }

    // EmailOtp: same guarantees.
    UUID u = UUID.randomUUID();
    String otp = Security.EmailOtp.issue(u);
    java.util.concurrent.atomic.AtomicInteger otpWins = new java.util.concurrent.atomic.AtomicInteger();
    runParallel(
        16,
        () -> {
          if (Security.EmailOtp.verify(u, otp)) otpWins.incrementAndGet();
        });
    check(
        "email OTP accepted exactly once under 16 racers (got " + otpWins.get() + ")",
        otpWins.get() == 1);

    UUID u2 = UUID.randomUUID();
    String otp2 = Security.EmailOtp.issue(u2);
    String wrong = "000000".equals(otp2) ? "111111" : "000000";
    runParallel(64, () -> Security.EmailOtp.verify(u2, wrong));
    check(
        "email OTP revoked after the attempt cap (correct code now fails)",
        !Security.EmailOtp.verify(u2, otp2));
  }

  /**
   * Regression: schema indexes are created idempotently and used by the case-insensitive
   * lookup; a rolled-back multi-statement write leaves nothing behind.
   */
  private static void testSqliteLookupIndexAndTransaction() {
    System.out.println("== SQLite lookup index + transactional write ==");
    java.nio.file.Path dir = null;
    try {
      dir = java.nio.file.Files.createTempDirectory("authcore-sqlite-test");
      try (java.sql.Connection c =
              java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("t.db"));
          java.sql.Statement st = c.createStatement()) {
        st.execute("CREATE TABLE USERS (uuid TEXT NOT NULL PRIMARY KEY, username TEXT, password TEXT)");
        st.execute("CREATE TABLE LOGIN_HISTORY (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT)");
        java.lang.reflect.Method m =
            in.potenfyr.authcore.util.Database.class.getDeclaredMethod(
                "createLookupIndexes", java.sql.Statement.class);
        m.setAccessible(true);
        java.lang.reflect.Field dialect =
            in.potenfyr.authcore.util.Database.class.getDeclaredField("dialect");
        dialect.setAccessible(true);
        Object sqlite =
            java.util.Arrays.stream(dialect.getType().getEnumConstants())
                .filter(e -> e.toString().equals("SQLITE"))
                .findFirst()
                .orElseThrow();
        dialect.set(null, sqlite);
        m.invoke(null, st);
        m.invoke(null, st); // idempotent
        boolean usedIndex = false;
        try (java.sql.ResultSet rs =
            st.executeQuery(
                "EXPLAIN QUERY PLAN SELECT * FROM USERS WHERE LOWER(username) = LOWER('abc') LIMIT 1")) {
          while (rs.next()) usedIndex |= rs.getString("detail").contains("idx_users_lower_username");
        }
        check("case-insensitive username lookup uses the functional index", usedIndex);

        c.setAutoCommit(false);
        st.execute("INSERT INTO USERS VALUES ('u1','Alice','h')");
        c.rollback();
        c.setAutoCommit(true);
        try (java.sql.ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM USERS")) {
          check("rolled-back write leaves no partial row", rs.next() && rs.getInt(1) == 0);
        }
      }
    } catch (Throwable t) {
      check("SQLite index/transaction harness (unexpected failure: " + t + ")", false);
    } finally {
      if (dir != null) {
        try (var walk = java.nio.file.Files.walk(dir)) {
          walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (java.io.IOException ignored) {
          // temp dir cleanup is best-effort
        }
      }
    }
  }

  /** Runs {@code task} on {@code threads} threads released simultaneously; waits for all. */
  private static void runParallel(int threads, Runnable task) {
    java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(threads);
    java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
    java.util.List<Thread> ts = new java.util.ArrayList<>();
    for (int i = 0; i < threads; i++) {
      Thread t =
          new Thread(
              () -> {
                ready.countDown();
                try {
                  go.await();
                } catch (InterruptedException e) {
                  return;
                }
                task.run();
              });
      t.setDaemon(true);
      ts.add(t);
      t.start();
    }
    try {
      ready.await();
      go.countDown();
      for (Thread t : ts) t.join(10_000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  // ------------------------------------------------------------------
  // Limbo restore landing geometry (issue #11 follow-up)
  // ------------------------------------------------------------------

  /**
   * Pins the pure restore-landing rules:
   *
   * <ul>
   *   <li>headroom is decided by COLLISION height (decorated/partial blocks are landable) - the
   *       1.0.2 code required strict air, so every restore above grass/flowers was classified
   *       "blocked", no landing was issued and the player was dropped from their logout height;
   *   <li>the ground search must reach below Y=0 (the world-bottom helper reflected a method
   *       renamed in the 26.x era and silently returned 0);
   *   <li>dead/NaN snapshot health is clamped to max health instead of restoring 0 HP.
   * </ul>
   */
  private static void testRestoreLandingGeometry() {
    System.out.println("== Limbo restore landing geometry ==");

    // --- decorated / partial blocks are usable headroom ---
    check("empty block is landable headroom", Lobby.Snapshot.isClearanceHeight(0.0D));
    check("snow layer is landable headroom", Lobby.Snapshot.isClearanceHeight(0.125D));
    check("carpet is landable headroom", Lobby.Snapshot.isClearanceHeight(0.0625D));
    check("slab is landable headroom", Lobby.Snapshot.isClearanceHeight(0.5D));
    check("threshold height is landable headroom", Lobby.Snapshot.isClearanceHeight(0.6D));
    check("full block is NOT landable headroom", !Lobby.Snapshot.isClearanceHeight(1.0D));
    check("tall partial block is NOT landable headroom", !Lobby.Snapshot.isClearanceHeight(1.5D));

    // --- the vertical search reaches the deep world (bottom Y < 0) ---
    java.util.Map<Integer, Lobby.Snapshot.GroundType> deep = new java.util.HashMap<>();
    deep.put(-59, Lobby.Snapshot.GroundType.LANDING);
    Integer deepY =
        Lobby.Snapshot.findGroundBelow(
            -58, -64, y -> deep.getOrDefault(y, Lobby.Snapshot.GroundType.AIR));
    check("landing below Y=0 is found", Integer.valueOf(-59).equals(deepY));
    check(
        "decorated (passable) blocks above the surface are skipped",
        Integer.valueOf(63)
            .equals(
                Lobby.Snapshot.findGroundBelow(
                    65,
                    0,
                    y -> {
                      if (y == 63) return Lobby.Snapshot.GroundType.LANDING;
                      if (y == 64) return Lobby.Snapshot.GroundType.PASSABLE;
                      return Lobby.Snapshot.GroundType.AIR;
                    })));
    check(
        "air-only column has no landing",
        Lobby.Snapshot.findGroundBelow(64, 0, y -> Lobby.Snapshot.GroundType.AIR) == null);

    // --- support geometry (footprint + one block lower tolerance) ---
    check(
        "support found under the footprint",
        Lobby.Snapshot.hasSupportBelow(0.2, 0.8, 64.0, 0.2, 0.8, (x, y, z) -> y == 63));
    check(
        "no support in mid-air",
        !Lobby.Snapshot.hasSupportBelow(0.2, 0.8, 64.0, 0.2, 0.8, (x, y, z) -> false));
    check(
        "one block lower still counts",
        Lobby.Snapshot.hasSupportBelow(0.2, 0.8, 64.0, 0.2, 0.8, (x, y, z) -> y == 62));

    // --- restored health is never a dead value ---
    check("dead snapshot health -> max", Lobby.Snapshot.clampRestoredHealth(0.0F, 20.0F) == 20.0F);
    check(
        "negative snapshot health -> max",
        Lobby.Snapshot.clampRestoredHealth(-4.0F, 20.0F) == 20.0F);
    check("NaN snapshot health -> max", Lobby.Snapshot.clampRestoredHealth(Float.NaN, 20.0F) == 20.0F);
    check("normal snapshot health is kept", Lobby.Snapshot.clampRestoredHealth(7.5F, 20.0F) == 7.5F);
    check("sub-heart health is clamped up", Lobby.Snapshot.clampRestoredHealth(0.25F, 20.0F) == 1.0F);
    check("above-max health is capped", Lobby.Snapshot.clampRestoredHealth(40.0F, 20.0F) == 20.0F);

    // Issue #11 (1.0.3 second pass): a player captured at 0 HP is DEAD - never healed by the limbo, never
    // revived by the restore.
    check("0 HP snapshot is dead", Lobby.Snapshot.isDeadState(0.0F));
    check("negative HP snapshot is dead", Lobby.Snapshot.isDeadState(-1.0F));
    check("NaN HP snapshot is dead", Lobby.Snapshot.isDeadState(Float.NaN));
    check("sub-heart HP snapshot is alive", !Lobby.Snapshot.isDeadState(0.5F));
    check("full HP snapshot is alive", !Lobby.Snapshot.isDeadState(20.0F));

    // ReflectCache: the key includes the parameter TYPES (arity-only keys returned the wrong
    // overload), and a cached miss is still reported as a miss.
    try {
      java.lang.reflect.Method byInt =
          in.potenfyr.authcore.util.ReflectCache.method(StringBuilder.class, "append", int.class);
      java.lang.reflect.Method byString =
          in.potenfyr.authcore.util.ReflectCache.method(StringBuilder.class, "append", String.class);
      check("reflect cache keeps overloads apart",
          byInt.getParameterTypes()[0] == int.class && byString.getParameterTypes()[0] == String.class);
    } catch (ReflectiveOperationException err) {
      check("reflect cache keeps overloads apart", false);
    }
    boolean missTwice = true;
    for (int i = 0; i < 2; i++) {
      try {
        in.potenfyr.authcore.util.ReflectCache.method(String.class, "authCoreNoSuchMethod");
        missTwice = false;
      } catch (NoSuchMethodException expected) {
        // expected on both the uncached and the cached lookup
      }
    }
    check("reflect cache reports a cached miss", missTwice);
  }

  /** Invokes a resolved boolean setter, swallowing failures (checks below observe state). */
  private static void invokeQuietly(java.lang.reflect.Method setter, Object target, boolean value) {
    try {
      if (setter != null) setter.invoke(target, value);
    } catch (Exception ignored) {
      // the flag stays untouched - the check on the flag reports the failure
    }
  }
}
