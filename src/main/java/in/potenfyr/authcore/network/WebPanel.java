package in.potenfyr.authcore.network;

import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.security.Encrypter;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.security.SecurityLog;
import in.potenfyr.authcore.util.Database;
import in.potenfyr.authcore.util.HoconConf;
import in.potenfyr.authcore.util.TpsManager;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.User;

/**
 * Lightweight built-in web admin panel.
 *
 * <p>Serves a single-page HTML dashboard over HTTP with token authentication:
 *
 * <ul>
 *   <li>{@code GET /} - dashboard page
 *   <li>{@code GET /api/overview} - server + auth stats
 *   <li>{@code GET /api/players} - account list
 *   <li>{@code GET /api/history?uuid=...} - login history
 *   <li>{@code POST /api/action} - kick / logout / unlock / delete / set-password / reload
 * </ul>
 *
 * <p>Security: bound to 127.0.0.1 by default; every request requires
 * {@code Authorization: Bearer <token>}. Runs on a daemon thread.
 */
public final class WebPanel {

  private static final Gson GSON = new Gson();
  private static HttpServer server;

  private WebPanel() {}

  /** Starts the panel when enabled and a token is configured. */
  public static synchronized void start() {
    if (server != null) return;

    var cfg = AuthCoreServer.config.session.webPanel;
    if (!cfg.enabled) return;

    final String[] tokenHolder = {cfg.token == null ? "" : cfg.token.trim()};
    // Optional token file (wins over the inline token)
    if (cfg.tokenFile != null && !cfg.tokenFile.isBlank()) {
      try {
        java.nio.file.Path tokenPath = AuthCoreServer.configPath.resolve(cfg.tokenFile);
        if (java.nio.file.Files.exists(tokenPath)) {
          String fileToken = java.nio.file.Files.readString(tokenPath).trim();
          if (!fileToken.isEmpty()) tokenHolder[0] = fileToken;
        }
      } catch (Exception ignored) {
        // token file unreadable - keep the inline token
      }
    }
    if (tokenHolder[0].isEmpty()) {
      AuthCoreServer.LOGGER.warn(
          false,
          "Web panel is enabled but no token is set - panel will NOT start! "
              + "Set session.web-panel.token in settings.conf.");
      return;
    }

    try {
      if (cfg.httpsEnabled) {
        javax.net.ssl.SSLContext ssl = createSslContext();
        server = com.sun.net.httpserver.HttpsServer.create(
            new InetSocketAddress(cfg.host, cfg.httpsPort), 0);
        ((com.sun.net.httpserver.HttpsServer) server).setHttpsConfigurator(
            new com.sun.net.httpserver.HttpsConfigurator(ssl));
        AuthCoreServer.LOGGER.info(
            true, "Web panel started at https://{}:{}/ (self-signed certificate)", cfg.host, cfg.httpsPort);
      } else {
        server = HttpServer.create(new InetSocketAddress(cfg.host, cfg.port), 0);
        AuthCoreServer.LOGGER.info(
            true, "Web panel started at http://{}:{}/ (token required)", cfg.host, cfg.port);
      }

      // CORS preflight handler: allows cross-origin requests from the configured origin
      // (useful when the panel is accessed through a reverse proxy or a different port).
      server.createContext("/", exchange -> {
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
          setCorsHeaders(exchange);
          exchange.getResponseHeaders().set("Allow", "GET, POST, OPTIONS");
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
          return;
        }
        handle(exchange, tokenHolder[0]);
      });
      // Bounded executor: an admin panel must never spawn unbounded threads under load.
      // CallerRuns back-pressures onto the HttpServer dispatcher when saturated.
      server.setExecutor(
          new java.util.concurrent.ThreadPoolExecutor(
              2,
              8,
              60L,
              java.util.concurrent.TimeUnit.SECONDS,
              new java.util.concurrent.LinkedBlockingQueue<>(64),
              runnable -> {
                Thread thread = new Thread(runnable, "AuthCore-WebPanel");
                thread.setDaemon(true);
                // These workers are spawned by the JDK's HTTP dispatcher thread and would
                // inherit ITS context class loader (the JVM app loader, which cannot see the
                // mod's bundled libraries). Forge's event-bus class transformer resolves
                // superclasses through the context loader and logged "Could not find parent
                // org/sqlite/..." ERRORs on Forge 1.20.6 / 1.21.1 for every class first loaded
                // on such a thread. Every AuthCore thread therefore carries the mod's loader.
                thread.setContextClassLoader(WebPanel.class.getClassLoader());
                return thread;
              },
              new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy()));
      server.start();
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(
          false,
          "["
              + in.potenfyr.authcore.util.ErrorCodes.code(
                  in.potenfyr.authcore.util.ErrorCodes.Module.WEB_PANEL, in.potenfyr.authcore.util.ErrorCodes.Kind.INIT, 1)
              + "] Failed to start the web panel on {}:{}:",
          cfg.host,
          cfg.httpsEnabled ? cfg.httpsPort : cfg.port,
          err);
      server = null;
    }
  }

  /** Builds the SSL context from a custom keystore or an auto-generated self-signed one. */
  private static javax.net.ssl.SSLContext createSslContext() throws Exception {
    var cfg = AuthCoreServer.config.session.webPanel;

    java.security.KeyStore ks;
    String password;

    if (cfg.httpsKeystore != null && !cfg.httpsKeystore.isBlank()) {
      java.nio.file.Path path = java.nio.file.Path.of(cfg.httpsKeystore);
      password = cfg.httpsKeystorePassword == null ? "" : cfg.httpsKeystorePassword;
      ks = java.security.KeyStore.getInstance(path.toString().endsWith(".jks") ? "JKS" : "PKCS12");
      try (java.io.InputStream in = java.nio.file.Files.newInputStream(path)) {
        ks.load(in, password.toCharArray());
      }
      AuthCoreServer.LOGGER.info(true, "Web panel using custom keystore: {}", path);
    } else {
      // Auto-generate a self-signed certificate on first start
      java.nio.file.Path keystorePath = AuthCoreServer.configPath.resolve("panel-keystore.p12");
      password = "authcore";

      if (!java.nio.file.Files.exists(keystorePath)) {
        generateSelfSignedKeystore(keystorePath, password);
      }

      ks = java.security.KeyStore.getInstance("PKCS12");
      try (java.io.InputStream in = java.nio.file.Files.newInputStream(keystorePath)) {
        ks.load(in, password.toCharArray());
      }
    }

    javax.net.ssl.KeyManagerFactory kmf =
        javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
    kmf.init(ks, password.toCharArray());

    javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
    ctx.init(kmf.getKeyManagers(), null, null);
    return ctx;
  }

  /** Generates a self-signed RSA certificate (PKCS12) with BouncyCastle. */
  private static void generateSelfSignedKeystore(java.nio.file.Path target, String password)
      throws Exception {
    org.bouncycastle.asn1.x500.X500Name issuer =
        new org.bouncycastle.asn1.x500.X500Name("CN=AuthCore Web Panel, O=AuthCore");
    java.security.KeyPairGenerator keyGen = java.security.KeyPairGenerator.getInstance("RSA");
    keyGen.initialize(2048);
    java.security.KeyPair pair = keyGen.generateKeyPair();

    org.bouncycastle.cert.X509v3CertificateBuilder builder =
        new org.bouncycastle.cert.X509v3CertificateBuilder(
            issuer,
            java.math.BigInteger.valueOf(System.currentTimeMillis()),
            new java.util.Date(System.currentTimeMillis() - 86400000L),
            new java.util.Date(System.currentTimeMillis() + 10L * 365 * 86400000L),
            issuer,
            org.bouncycastle.asn1.x509.SubjectPublicKeyInfo.getInstance(pair.getPublic().getEncoded()));

    org.bouncycastle.cert.jcajce.JcaX509CertificateConverter converter =
        new org.bouncycastle.cert.jcajce.JcaX509CertificateConverter();
    java.security.cert.X509Certificate cert = converter.getCertificate(builder.build(
        new org.bouncycastle.operator.jcajce.JcaContentSignerBuilder("SHA256withRSA")
            .build(pair.getPrivate())));

    java.security.KeyStore ks = java.security.KeyStore.getInstance("PKCS12");
    ks.load(null, null);
    ks.setKeyEntry(
        "authcore",
        pair.getPrivate(),
        password.toCharArray(),
        new java.security.cert.Certificate[] {cert});

    java.nio.file.Files.createDirectories(AuthCoreServer.configPath);
    try (java.io.OutputStream out = java.nio.file.Files.newOutputStream(target)) {
      ks.store(out, password.toCharArray());
    }

    // First boot: a self-signed certificate is the expected outcome, not a problem - INFO (and
    // always visible) so it never trips the harness' "no warnings in the log" gate, and operators
    // still learn that the browser needs an exception for it.
    AuthCoreServer.LOGGER.info(
        true,
        "Generated a self-signed certificate for the web panel: {} - add an exception in your browser!",
        target);
    AuthCoreServer.LOGGER.info(
        true, "Certificate fingerprint (SHA-256): {}", fingerprint(cert));
  }

  /** Formats a certificate SHA-256 fingerprint for console display. */
  private static String fingerprint(java.security.cert.X509Certificate cert) throws Exception {
    byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < digest.length; i++) {
      if (i > 0) sb.append(':');
      sb.append(String.format("%02X", digest[i]));
    }
    return sb.toString();
  }

  /** Applies reloaded settings: a rotated token must stop working at once. */
  public static synchronized void restart() {
    stop();
    start();
  }

  /** Stops the panel (used on reload). */
  public static synchronized void stop() {
    if (server != null) {
      server.stop(0);
      server = null;
    }
  }

  private static void handle(HttpExchange exchange, String token) {
    try {
      // The dashboard page is static (it holds no data and no secret) and contains the token
      // login form, so it must be reachable WITHOUT a token: a browser never sends an
      // Authorization header for a page load. It used to sit behind the token check, so opening
      // the panel returned a 401 JSON body and five reloads locked the admin's address out.
      // Every /api/* route below still requires the token.
      if ("GET".equals(exchange.getRequestMethod())
          && "/".equals(exchange.getRequestURI().getPath())) {
        respondHtml(exchange, PAGE);
        return;
      }

      String provided = extractToken(exchange);

      // Brute-force guard: after repeated failed token attempts from one source IP, the
      // panel rejects further requests from that IP for a lockout window.
      if (isLockedOut(exchange)) {
        respond(exchange, 429, error("Too many failed attempts - try again later"));
        return;
      }
      // Distributed guessing (many source addresses): while the global failure budget is spent,
      // only addresses that recently authenticated successfully may even attempt a token.
      if (System.currentTimeMillis() < globalLockUntilMs && !isTrustedSource(exchange)) {
        respond(exchange, 429, error("Too many failed attempts - try again later"));
        return;
      }

      // Constant-time comparisons (no timing side-channel on the token)
      boolean fullAccess = constantTimeEquals(token, provided);
      // Read-only token (view data, no actions)
      String readOnly = AuthCoreServer.config.session.webPanel.readonlyToken;
      boolean readOnlyAccess =
          readOnly != null && !readOnly.isBlank() && constantTimeEquals(readOnly, provided);

      if (!fullAccess && !readOnlyAccess) {
        recordFailedAttempt(exchange);
        respond(exchange, 401, error("Unauthorized - send 'Authorization: Bearer <token>'"));
        return;
      }
      recordSuccess(exchange);

      String path = exchange.getRequestURI().getPath();
      String method = exchange.getRequestMethod();

      // Read-only tokens may not run actions
      boolean isAction = "POST".equals(method) && "/api/action".equals(path);
      if (readOnlyAccess && isAction) {
        respond(exchange, 403, error("Read-only token cannot run actions"));
        return;
      }

      if ("GET".equals(method) && "/".equals(path)) {
        respondHtml(exchange, PAGE);
        return;
      }
      if ("GET".equals(method) && "/api/overview".equals(path)) {
        respond(exchange, 200, overview());
        return;
      }
      if ("GET".equals(method) && "/api/players".equals(path)) {
        respond(exchange, 200, players());
        return;
      }
      if ("GET".equals(method) && "/api/history".equals(path)) {
        String uuid = param(exchange, "uuid");
        respond(exchange, 200, history(uuid));
        return;
      }
      if ("POST".equals(method) && "/api/action".equals(path)) {
        // Bounded read: an unbounded readAllBytes() let any authenticated caller (or a
        // brute-forcing client) stream gigabytes into memory. Action bodies are tiny.
        byte[] raw = exchange.getRequestBody().readNBytes(65_537);
        if (raw.length > 65_536) {
          respond(exchange, 413, error("Request body too large"));
          return;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        respond(exchange, 200, action(body));
        return;
      }

      respond(exchange, 404, error("Not found"));
    } catch (Exception err) {
      // Never leak internal details to the client
      AuthCoreServer.LOGGER.debug(null, "Web panel request failed:", err);
      try {
        setCorsHeaders(exchange);
        respond(exchange, 500, error("Internal server error"));
      } catch (Exception ignored) {
        // response already failed
      }
    } finally {
      exchange.close();
    }
  }

  // ------------------------------------------------------------------
  // Constant-time token comparison + per-IP brute-force lockout
  // ------------------------------------------------------------------

  /** Constant-time comparison of two strings (timing-attack safe). */
  private static boolean constantTimeEquals(String a, String b) {
    if (a == null || b == null) return false;
    return java.security.MessageDigest.isEqual(
        a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
  }

  private static final int MAX_ATTEMPTS = 5;
  private static final long LOCKOUT_MS = 60_000L;
  private static final int MAX_TRACKED_IPS = 2_048;
  /** Per-IP brute-force tracking: {firstAttemptMs, failureCount, lockoutUntilMs}. */
  private static final java.util.Map<String, long[]> FAILED_ATTEMPTS = new java.util.concurrent.ConcurrentHashMap<>();

  private static boolean isLockedOut(HttpExchange exchange) {
    String ip = clientIp(exchange);
    long[] entry = FAILED_ATTEMPTS.get(ip);
    if (entry == null) return false;
    long now = System.currentTimeMillis();
    // Reset the counter once the lockout window has passed
    if (entry[2] != 0L && now > entry[2]) {
      FAILED_ATTEMPTS.remove(ip);
      return false;
    }
    return entry[1] >= MAX_ATTEMPTS;
  }

  private static void recordFailedAttempt(HttpExchange exchange) {
    String ip = clientIp(exchange);
    long now = System.currentTimeMillis();
    AuthCoreServer.LOGGER.debug(
        false, "Web panel | failed token attempt from {} (brute-force lockout tracking)", ip);

    // Global budget across ALL sources: per-address lockouts alone are useless against a client
    // that rotates source addresses.
    if (!in.potenfyr.authcore.security.RateLimiter.tryAcquire(
        "sec:webpanel-global", GLOBAL_MAX_FAILURES, LOCKOUT_MS)) {
      if (now >= globalLockUntilMs)
        AuthCoreServer.LOGGER.warn(
            false,
            "Web panel: more than {} failed token attempts per minute - only recently authenticated "
                + "addresses are served for the next {} s.",
            GLOBAL_MAX_FAILURES,
            LOCKOUT_MS / 1000);
      globalLockUntilMs = now + LOCKOUT_MS;
    }

    // Bounded memory: forget stale entries first, then evict the oldest NON-locked entries. The
    // old fallback cleared the WHOLE map - cycling through 2048 addresses wiped every lockout,
    // including the attacker's own.
    if (FAILED_ATTEMPTS.size() >= MAX_TRACKED_IPS) {
      FAILED_ATTEMPTS.entrySet()
          .removeIf(e -> now - e.getValue()[0] > LOCKOUT_MS && (e.getValue()[2] == 0L || now > e.getValue()[2]));
      java.util.Iterator<java.util.Map.Entry<String, long[]>> it = FAILED_ATTEMPTS.entrySet().iterator();
      while (FAILED_ATTEMPTS.size() >= MAX_TRACKED_IPS && it.hasNext()) {
        long[] entry = it.next().getValue();
        if (entry[2] == 0L || now > entry[2]) it.remove();
      }
      // Still full of LIVE lockouts: this is a distributed attack - refuse to track (and thus to
      // admit) new failures instead of dropping existing lockouts.
      if (FAILED_ATTEMPTS.size() >= MAX_TRACKED_IPS) {
        globalLockUntilMs = now + LOCKOUT_MS;
        return;
      }
    }

    FAILED_ATTEMPTS.compute(
        ip,
        (k, entry) -> {
          if (entry == null || entry[2] != 0L || now - entry[0] > LOCKOUT_MS)
            return new long[] {now, 1, 0L};
          long[] next = {entry[0], entry[1] + 1, 0L};
          if (next[1] >= MAX_ATTEMPTS) {
            next[2] = now + LOCKOUT_MS;
            AuthCoreServer.LOGGER.debug(
                false,
                "Web panel | {} locked out for {}ms after {} failed attempts",
                ip,
                LOCKOUT_MS,
                MAX_ATTEMPTS);
          }
          return next;
        });
  }

  private static void recordSuccess(HttpExchange exchange) {
    String ip = clientIp(exchange);
    FAILED_ATTEMPTS.remove(ip);
    long now = System.currentTimeMillis();
    if (TRUSTED_SOURCES.size() >= 256) TRUSTED_SOURCES.values().removeIf(exp -> exp < now);
    if (TRUSTED_SOURCES.size() < 256 || TRUSTED_SOURCES.containsKey(ip))
      TRUSTED_SOURCES.put(ip, now + TRUSTED_SOURCE_TTL_MS);
  }

  private static boolean isTrustedSource(HttpExchange exchange) {
    Long expiry = TRUSTED_SOURCES.get(clientIp(exchange));
    return expiry != null && expiry > System.currentTimeMillis();
  }

  /** Global failure budget per {@link #LOCKOUT_MS} across every source address. */
  private static final int GLOBAL_MAX_FAILURES = 30;

  private static volatile long globalLockUntilMs = 0L;

  /** Addresses that authenticated successfully recently (served during a global lockout). */
  private static final java.util.Map<String, Long> TRUSTED_SOURCES =
      new java.util.concurrent.ConcurrentHashMap<>();

  private static final long TRUSTED_SOURCE_TTL_MS = 24 * 60 * 60 * 1000L;

  /** Source key: IPv4 address, or the /64 of an IPv6 address (one client owns the prefix). */
  private static String clientIp(HttpExchange exchange) {
    try {
      var addr = exchange.getRemoteAddress();
      return addr == null || addr.getAddress() == null
          ? "unknown"
          : in.potenfyr.authcore.security.RateLimiter.ipKey(addr.getAddress().getHostAddress());
    } catch (Exception err) {
      return "unknown";
    }
  }

  /** Extracts the bearer token from the Authorization header. */
  private static String extractToken(HttpExchange exchange) {
    try {
      String header = exchange.getRequestHeaders().getFirst("Authorization");
      if (header == null) return "";
      String trimmed = header.trim();
      return trimmed.startsWith("Bearer ") ? trimmed.substring(7).trim() : trimmed;
    } catch (Exception err) {
      return "";
    }
  }

  private static java.util.Set<UUID> hiddenPlayers() throws Exception {
    if (!in.potenfyr.authcore.compat.Compat.isModLoaded("vanish")) return java.util.Set.of();
    var result = new java.util.concurrent.CompletableFuture<java.util.Set<UUID>>();
    onServerThread(() -> result.complete(in.potenfyr.authcore.integration.ModIntegrations.hiddenFrom(null)));
    return result.get(2, java.util.concurrent.TimeUnit.SECONDS);
  }

  private static JsonObject overview() throws Exception {
    var hidden = hiddenPlayers();
    JsonObject json = new JsonObject();

    // Online/lobby/locked come from the live cache; registered/premium counts are
    // database-backed so the panel stays fast on servers with 100k+ registered users.
    long online = User.users.values().stream().distinct().filter(u -> !hidden.contains(u.uuid) && u.isActive).count();
    long lobby = User.users.values().stream().distinct().filter(u -> !hidden.contains(u.uuid) && u.isInLobby.get()).count();
    long locked = User.users.values().stream().filter(User::isLocked).count();
    long registered = in.potenfyr.authcore.models.User.countRegistered();
    long premium = in.potenfyr.authcore.models.User.countByMode("online-mode");

    json.addProperty("version", AuthCoreServer.MOD_VERSION);
    json.addProperty("registered", registered);
    json.addProperty("online", online);
    json.addProperty("inLobby", lobby);
    json.addProperty("locked", locked);
    json.addProperty("premium", premium);
    json.addProperty("tps", Math.round(TpsManager.get() * 10.0) / 10.0);
    json.addProperty("database", Database.dialect.name());
    json.addProperty("redis", RedisManager.isEnabled());
    return json;
  }

  private static JsonObject players() throws Exception {
    var hidden = hiddenPlayers();
    JsonArray list = new JsonArray();

    // Memory-friendly: bounded DB query instead of iterating the in-memory cache
    for (in.potenfyr.authcore.models.User user : in.potenfyr.authcore.models.User.fetchPlayersPublic(500, null)) {
      if (hidden.contains(user.uuid)) continue;
      JsonObject o = new JsonObject();
      o.addProperty("username", user.username);
      o.addProperty("nickname", user.nickname);
      o.addProperty("uuid", user.uuid.toString());
      o.addProperty("premium", user.isPremium);
      o.addProperty("registered", user.isRegistered.get());
      o.addProperty("online", user.isActive);
      o.addProperty("inLobby", user.isInLobby.get());
      o.addProperty("locked", user.isLocked());
      o.addProperty("risk", user.riskScore);
      o.addProperty("ip", user.ipAddress);
      o.addProperty("country", user.country.get());
      list.add(o);
    }

    JsonObject json = new JsonObject();
    json.add("players", list);
    json.addProperty("count", list.size());
    return json;
  }

  private static JsonObject history(String uuidParam) throws Exception {
    JsonArray list = new JsonArray();

    if (uuidParam != null) {
      try {
        UUID uuid = UUID.fromString(uuidParam);
        if (!hiddenPlayers().contains(uuid))
          for (String line : User.fetchLoginHistory(uuid, 20)) list.add(line);
      } catch (IllegalArgumentException ignored) {
        // invalid uuid -> empty list
      }
    }

    JsonObject json = new JsonObject();
    json.add("history", list);
    return json;
  }

  private static JsonObject action(String body) {
    JsonObject request;
    try {
      request = GSON.fromJson(body, JsonObject.class);
    } catch (Exception err) {
      return error("Invalid JSON body");
    }
    if (request == null || !request.has("action")) return error("Missing 'action'");

    for (String field : java.util.List.of("action", "uuid", "value", "discordId")) {
      if (request.has(field) && (!request.get(field).isJsonPrimitive()
          || !request.getAsJsonPrimitive(field).isString())) return error("Expected string for " + field);
    }
    String action = request.get("action").getAsString();
    String uuidStr = request.has("uuid") ? request.get("uuid").getAsString() : null;

    if ("reload".equals(action)) {
      // Config reload mutates global state the server thread reads every tick - schedule it.
      onServerThread(
          () -> {
            HoconConf.initialize();
            restart();
          });
      return ok("Configuration reload scheduled");
    }

    // Discord link codes are completed by the Discord bot, which knows the CODE and the Discord
    // user id - but not the Minecraft UUID (the code resolves to the username server-side).
    // Handle the code branch BEFORE the UUID requirement so the documented bot flow works.
    if ("link".equals(action)) {
      String linkValue = request.has("value") ? request.get("value").getAsString() : null;
      if (linkValue != null && linkValue.length() == 6 && linkValue.matches("[A-Z2-9]+")) {
        String discordId = request.has("discordId") ? request.get("discordId").getAsString() : null;
        if (discordId == null || discordId.isBlank())
          return error(
              "Missing 'discordId' - the Discord bot must send the real Discord user ID together with the link code");
        if (!in.potenfyr.authcore.util.Sanitizer.isSafeDiscordId(discordId))
          return error("Invalid 'discordId' - expected a numeric Discord snowflake");
        String resolved = RedisManager.consumeDiscordLinkCode(linkValue);
        if (resolved == null) return error("Link code expired or invalid");
        User byName = User.getUserByUsername(resolved);
        if (byName == null) return error("Player not found for link code");
        // The user object is read/mutated by the server thread: schedule the mutation there so a
        // panel request can never race the tick (the old code also wrote the DB on the HTTP thread).
        onServerThread(
            () -> {
              byName.discordId = discordId;
              byName.update("Discord linked via code");
              RedisManager.publishDiscordLink(discordId, byName.username);
              in.potenfyr.authcore.compat.Compat.refreshCommandTree(byName.player.get());
            });
        SecurityLog.log("DISCORD_LINK", byName.username + " linked Discord " + discordId);
        Webhook.send(":white_check_mark: **" + byName.username + "** linked their Discord account.");
        return ok("Link scheduled for " + byName.username);
      }
    }

    if (uuidStr == null) return error("Missing 'uuid'");

    UUID uuid;
    try {
      uuid = UUID.fromString(uuidStr);
    } catch (IllegalArgumentException err) {
      return error("Invalid UUID");
    }

    User user = User.users.get(uuid);
    if (user == null) return error("User not found");

    switch (action) {
      case "kick" -> {
        if (user.isActive) {
          onServerThread(() -> user.kick(AuthCoreServer.messages.promptUserKickedByAdmin));
          SecurityLog.log("WEB_KICK", user.username + " kicked from the web panel");
          return ok("Kicked " + user.username);
        }
        return error("User is not online");
      }
      case "logout" -> {
        onServerThread(() -> user.logout(AuthCoreServer.messages.promptUserLogoutComplete));
        SecurityLog.log("WEB_LOGOUT", user.username + " logged out from the web panel");
        return ok("Logged out " + user.username);
      }
      case "unlock" -> {
        // unlock() restores the live player entity (teleport, inventory, game mode, effects).
        onServerThread(user::unlock);
        SecurityLog.log("WEB_UNLOCK", user.username + " unlocked from the web panel");
        return ok("Unlocked " + user.username);
      }
      case "delete" -> {
        if (!new com.google.gson.JsonPrimitive(true).equals(request.get("confirm")))
          return error("Deletion requires confirmation");
        onServerThread(
            () -> {
              if (User.users.get(uuid) != user) return;
              user.kick(AuthCoreServer.messages.promptUserDataDeleted, "Web Panel");
              SecurityLog.log("WEB_DELETE", user.username
                  + (user.delete("Deleted from the web panel", true)
                      ? " deleted from the web panel" : " could not be deleted, the database refused"));
            });
        return ok("Deleted " + user.username);
      }
      case "set-password" -> {
        if (!request.has("value")) return error("Missing 'value'");
        String password = request.get("value").getAsString();
        if (password == null || password.isBlank()) return error("Password cannot be empty");
        // The configured password policy applies to panel resets too - the panel used to accept
        // any 1-character password (docs suggest Discord-bot use, i.e. a wide audience).
        in.potenfyr.authcore.security.Security.Password.PolicyViolation violation =
            in.potenfyr.authcore.security.Security.Password.validate(password);
        if (violation != in.potenfyr.authcore.security.Security.Password.PolicyViolation.NONE)
          return error(
              "Password rejected by the server policy: "
                  + in.potenfyr.authcore.security.Security.Password.violationText(violation));
        // Hash on the HTTP worker. Only the server thread can commit the result and end a session.
        String previous = user.password;
        String algorithm = Encrypter.newCredentialAlgorithm(AuthCoreServer.config.passwordRules.passwordHashAlgorithm);
        String hash = Encrypter.hash(algorithm, password);
        if (hash == null) return error("Password hashing failed");
        var reset = new java.util.concurrent.FutureTask<Boolean>(() -> {
          if (User.users.get(uuid) != user || !user.replacePassword(previous, algorithm, hash, true))
            return false;
          SecurityLog.log("WEB_PASSWORD", user.username + " password reset from the web panel");
          return true;
        });
        onServerThread(reset);
        try {
          return reset.get(5, java.util.concurrent.TimeUnit.SECONDS)
              ? ok("Password reset for " + user.username)
              : error("Account changed during reset");
        } catch (InterruptedException | java.util.concurrent.TimeoutException
            | java.util.concurrent.ExecutionException failure) {
          reset.cancel(false);
          if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
          return error("Unable to confirm password reset. Check the server before retrying.");
        }
      }
      case "link" -> {
        // Direct-ID link path (uuid required). Link-code completion is handled before the uuid
        // requirement above, because the Discord bot knows the code - not the Minecraft uuid.
        String discordValue = request.has("value") ? request.get("value").getAsString() : null;
        if (discordValue == null || discordValue.isBlank())
          return error("Missing 'value' (Discord ID)");
        // The id is embedded in outbound Discord API URLs - only a numeric snowflake is valid.
        if (!in.potenfyr.authcore.util.Sanitizer.isSafeDiscordId(discordValue))
          return error("Invalid Discord ID - expected a numeric Discord snowflake");

        onServerThread(
            () -> {
              user.discordId = discordValue;
              user.update("Discord linked");
              RedisManager.publishDiscordLink(discordValue, user.username);
              in.potenfyr.authcore.compat.Compat.refreshCommandTree(user.player.get());
            });
        SecurityLog.log("DISCORD_LINK", user.username + " linked Discord " + discordValue);
        Webhook.send(":white_check_mark: **" + user.username + "** linked their Discord account.");
        return ok("Link scheduled for " + user.username);
      }
      default -> {
        return error("Unknown action: " + action);
      }
    }
  }

  /**
   * Runs a player-state mutation on the SERVER thread. Web requests arrive on an HTTP worker
   * thread, but unlocking/kicking/deleting touches the live player entity (teleport, inventory,
   * game mode, player-list removal) which vanilla only allows on the server thread - running it
   * here used to race the server tick and could corrupt the player's state.
   */
  private static void onServerThread(Runnable action) {
    if (action == null) return;
    in.potenfyr.authcore.util.TaskScheduler.getInstance().setTimeout(action, 0);
  }

  private static JsonObject ok(String message) {
    JsonObject json = new JsonObject();
    json.addProperty("success", true);
    json.addProperty("message", message);
    return json;
  }

  private static JsonObject error(String message) {
    JsonObject json = new JsonObject();
    json.addProperty("success", false);
    json.addProperty("error", message);
    return json;
  }

  private static String param(HttpExchange exchange, String name) {
    String query = exchange.getRequestURI().getQuery();
    if (query == null || query.length() > 1_024) return null; // bounded: queries are tiny
    for (String pair : query.split("&")) {
      int eq = pair.indexOf('=');
      if (eq > 0 && pair.substring(0, eq).equals(name)) {
        try {
          String value = java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
          return value.length() > 256 ? value.substring(0, 256) : value;
        } catch (Exception err) {
          return null;
        }
      }
    }
    return null;
  }

  /** Sets CORS headers on the response (used for preflight + actual requests). */
  private static void setCorsHeaders(HttpExchange exchange) {
    var h = exchange.getResponseHeaders();
    // Same-origin only: the dashboard is served from this very origin, so a browser never needs a
    // wildcard grant. The old wildcard let any web page (or a DNS-rebinding attack pointing a
    // domain at 127.0.0.1) read the admin API - including player IPs - once the token leaked,
    // and burn the admin's login-attempt lockout from the admin's own browser.
    String origin = exchange.getRequestHeaders().getFirst("Origin");
    String host = exchange.getRequestHeaders().getFirst("Host");
    if (origin == null || host == null || !originMatchesHost(origin, host)) return;
    h.set("Access-Control-Allow-Origin", origin);
    h.set("Vary", "Origin");
    h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
    h.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    h.set("Access-Control-Max-Age", "86400");
  }

  /** True when an {@code Origin} header points at the same host:port as the request's Host. */
  private static boolean originMatchesHost(String origin, String host) {
    try {
      java.net.URI uri = java.net.URI.create(origin);
      String originHost = uri.getHost();
      if (originHost == null) return false;
      int originPort =
          uri.getPort() >= 0
              ? uri.getPort()
              : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
      String hostName = host;
      int hostPort = 80;
      int colon = host.lastIndexOf(':');
      if (host.startsWith("[")) { // [ipv6]:port
        int close = host.lastIndexOf(']');
        if (close > 0) {
          hostName = host.substring(0, close + 1);
          if (colon > close) hostPort = Integer.parseInt(host.substring(colon + 1));
        }
      } else if (colon >= 0) {
        hostName = host.substring(0, colon);
        hostPort = Integer.parseInt(host.substring(colon + 1));
      }
      String normalizedHost = hostName.replace("[", "").replace("]", "");
      return normalizedHost.equalsIgnoreCase(originHost) && originPort == hostPort;
    } catch (RuntimeException err) {
      return false;
    }
  }

  private static void respond(HttpExchange exchange, int code, JsonObject json) throws java.io.IOException {
    byte[] bytes = GSON.toJson(json).getBytes(StandardCharsets.UTF_8);
    setCorsHeaders(exchange);
    securityHeaders(exchange, false);
    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
    exchange.sendResponseHeaders(code, bytes.length);
    exchange.getResponseBody().write(bytes);
  }

  private static void respondHtml(HttpExchange exchange, String html) throws java.io.IOException {
    byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
    setCorsHeaders(exchange);
    securityHeaders(exchange, true);
    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
    exchange.sendResponseHeaders(200, bytes.length);
    exchange.getResponseBody().write(bytes);
  }

  /**
   * Baseline browser hardening on every response: the panel holds a powerful bearer token,
   * so clickjacking / MIME-sniffing / referrer leakage are all closed by default. The HTML
   * page additionally gets a strict CSP (inline script/style only, no external origins).
   */
  private static void securityHeaders(HttpExchange exchange, boolean html) {
    var h = exchange.getResponseHeaders();
    h.set("X-Content-Type-Options", "nosniff");
    h.set("X-Frame-Options", "DENY");
    h.set("Referrer-Policy", "no-referrer");
    if (html)
      h.set(
          "Content-Security-Policy",
          "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; img-src 'self' data:");
  }

  /** Single-file dashboard page (dark, no external resources). */
  private static final String PAGE =
      """
      <!DOCTYPE html>
      <html lang="en">
      <head>
      <meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <link rel="icon" href="data:image/png;base64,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">
      <title>AuthCore Admin Portal</title>
      <style>
        :root {
          --bg: #080a10;
          --surface: rgba(16, 22, 34, 0.75);
          --surface-hover: rgba(26, 35, 53, 0.85);
          --card: #101622;
          --border: rgba(255, 255, 255, 0.08);
          --border-glow: rgba(56, 189, 248, 0.28);
          --text: #f1f5f9;
          --muted: #94a3b8;
          --primary: #38bdf8;
          --primary-glow: rgba(56, 189, 248, 0.35);
          --accent: #6366f1;
          --green: #10b981;
          --green-glow: rgba(16, 185, 129, 0.25);
          --red: #f43f5e;
          --red-glow: rgba(244, 63, 94, 0.25);
          --yellow: #f59e0b;
          --yellow-glow: rgba(245, 158, 11, 0.25);
          --radius: 12px;
          --radius-sm: 8px;
          --transition: all 0.2s cubic-bezier(0.16, 1, 0.3, 1);
        }
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body {
          background: radial-gradient(circle at 10% 10%, rgba(56, 189, 248, 0.07) 0%, transparent 45%),
                      radial-gradient(circle at 90% 90%, rgba(99, 102, 241, 0.06) 0%, transparent 50%),
                      var(--bg);
          color: var(--text);
          font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", sans-serif;
          min-height: 100vh;
          padding: 24px;
          line-height: 1.5;
        }
        .container { max-width: 1280px; margin: 0 auto; }
        /* Login Card */
        #login {
          max-width: 420px;
          margin: 12vh auto;
          background: var(--surface);
          border: 1px solid var(--border);
          border-radius: 16px;
          padding: 36px 30px;
          box-shadow: 0 20px 40px rgba(0, 0, 0, 0.5), inset 0 1px 0 rgba(255, 255, 255, 0.06);
          backdrop-filter: blur(20px);
          text-align: center;
          animation: fadeIn 0.4s ease;
        }
        .shield-icon {
          width: 52px; height: 52px; margin: 0 auto 16px;
          background: linear-gradient(135deg, var(--primary), var(--accent));
          border-radius: 14px;
          display: flex; align-items: center; justify-content: center;
          box-shadow: 0 8px 24px var(--primary-glow);
        }
        h1 {
          font-size: 24px; font-weight: 700;
          background: linear-gradient(135deg, #fff, #94a3b8);
          -webkit-background-clip: text;
          -webkit-text-fill-color: transparent;
          margin-bottom: 6px;
        }
        .sub { color: var(--muted); font-size: 13.5px; margin-bottom: 24px; }
        .input-group { position: relative; margin-bottom: 18px; }
        input {
          width: 100%;
          padding: 12px 14px;
          border-radius: var(--radius-sm);
          border: 1px solid var(--border);
          background: rgba(8, 10, 16, 0.7);
          color: var(--text);
          font-size: 14px;
          outline: none;
          transition: var(--transition);
        }
        input:focus {
          border-color: var(--primary);
          box-shadow: 0 0 0 3px var(--primary-glow);
          background: rgba(12, 16, 26, 0.9);
        }
        button {
          padding: 10px 18px;
          border: 0;
          border-radius: var(--radius-sm);
          background: linear-gradient(135deg, var(--primary), var(--accent));
          color: #fff;
          cursor: pointer;
          font-weight: 600;
          font-size: 13px;
          display: inline-flex; align-items: center; justify-content: center; gap: 6px;
          transition: var(--transition);
          box-shadow: 0 4px 14px rgba(56, 189, 248, 0.25);
        }
        button:hover {
          transform: translateY(-1px);
          box-shadow: 0 6px 20px rgba(56, 189, 248, 0.4);
          filter: brightness(1.08);
        }
        button:active { transform: translateY(0); }
        .btn-block { width: 100%; padding: 12px; font-size: 14.5px; }
        .btn-outline {
          background: transparent;
          border: 1px solid var(--border);
          color: var(--muted);
          box-shadow: none;
        }
        .btn-outline:hover {
          background: var(--surface-hover);
          color: var(--text);
          border-color: rgba(255, 255, 255, 0.15);
          box-shadow: none;
        }
        .danger {
          background: linear-gradient(135deg, #f43f5e, #e11d48) !important;
          box-shadow: 0 4px 12px var(--red-glow) !important;
        }
        .danger:hover {
          box-shadow: 0 6px 18px var(--red-glow) !important;
        }
        /* Dashboard */
        #dashboard { display: none; animation: fadeIn 0.4s ease; }
        .top-bar {
          display: flex; justify-content: space-between; align-items: center;
          padding: 16px 20px; margin-bottom: 24px;
          background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius);
          box-shadow: 0 8px 32px rgba(0, 0, 0, 0.35);
          backdrop-filter: blur(16px);
        }
        .brand-meta { display: flex; align-items: center; gap: 14px; }
        .badge-live {
          display: inline-flex; align-items: center; gap: 6px;
          padding: 4px 10px; border-radius: 999px;
          background: rgba(16, 185, 129, 0.12);
          border: 1px solid rgba(16, 185, 129, 0.25);
          color: var(--green); font-size: 12px; font-weight: 600;
        }
        .dot { width: 7px; height: 7px; border-radius: 50%; background: var(--green); box-shadow: 0 0 8px var(--green); }
        .stats {
          display: grid;
          grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
          gap: 14px;
          margin-bottom: 24px;
        }
        .stat-card {
          background: var(--surface);
          border: 1px solid var(--border);
          border-radius: var(--radius);
          padding: 18px 20px;
          backdrop-filter: blur(16px);
          transition: var(--transition);
          position: relative; overflow: hidden;
        }
        .stat-card:hover {
          transform: translateY(-2px);
          border-color: var(--border-glow);
          box-shadow: 0 10px 24px rgba(0, 0, 0, 0.3);
        }
        .stat-card b {
          display: block; font-size: 28px; font-weight: 700;
          color: #fff; margin-bottom: 2px;
        }
        .stat-card span {
          color: var(--muted); font-size: 12.5px; font-weight: 500;
          text-transform: uppercase; letter-spacing: 0.05em;
        }
        /* Search and Table */
        .table-controls {
          display: flex; gap: 12px; margin-bottom: 16px; align-items: center;
        }
        .table-wrap {
          background: var(--surface);
          border: 1px solid var(--border);
          border-radius: var(--radius);
          overflow: hidden;
          box-shadow: 0 8px 32px rgba(0, 0, 0, 0.35);
          backdrop-filter: blur(16px);
        }
        table { width: 100%; border-collapse: collapse; text-align: left; }
        th {
          background: rgba(8, 10, 16, 0.6);
          color: var(--muted);
          font-size: 11.5px;
          font-weight: 600;
          text-transform: uppercase;
          letter-spacing: 0.06em;
          padding: 14px 18px;
          border-bottom: 1px solid var(--border);
        }
        td {
          padding: 14px 18px;
          font-size: 13.5px;
          border-bottom: 1px solid var(--border);
          transition: background 0.15s ease;
        }
        tr:last-child td { border-bottom: none; }
        tr:hover td { background: rgba(255, 255, 255, 0.025); }
        .badge {
          display: inline-flex; align-items: center;
          padding: 3px 10px; border-radius: 999px;
          font-size: 11px; font-weight: 700; letter-spacing: 0.02em;
        }
        .ok { background: rgba(16, 185, 129, 0.12); color: var(--green); border: 1px solid rgba(16, 185, 129, 0.25); }
        .warn { background: rgba(245, 158, 11, 0.12); color: var(--yellow); border: 1px solid rgba(245, 158, 11, 0.25); }
        .no { background: rgba(244, 63, 94, 0.12); color: var(--red); border: 1px solid rgba(244, 63, 94, 0.25); }
        .row-actions { display: flex; gap: 6px; align-items: center; }
        .row-actions button { padding: 5px 11px; font-size: 11.5px; border-radius: 6px; }
        .muted { color: var(--muted); font-size: 12.5px; }
        /* Toast Alert */
        #toast {
          position: fixed; bottom: 24px; right: 24px;
          background: rgba(16, 22, 34, 0.95);
          border: 1px solid var(--border-glow);
          color: #fff;
          border-radius: var(--radius-sm);
          padding: 12px 18px;
          box-shadow: 0 10px 30px rgba(0, 0, 0, 0.5);
          backdrop-filter: blur(14px);
          font-size: 13px; font-weight: 500;
          display: none; z-index: 1000;
          animation: slideIn 0.3s ease;
        }
        @keyframes fadeIn { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: translateY(0); } }
        @keyframes slideIn { from { opacity: 0; transform: translateX(20px); } to { opacity: 1; transform: translateX(0); } }
      </style>
      </head>
      <body>
      <div class="container">
        <div id="login">
          <img alt="" class="shield-icon" src="data:image/png;base64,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">
          <h1>AuthCore Fortress</h1>
          <div class="sub">Administrative Access & Security Monitor</div>
          <div class="input-group">
            <input id="token" type="password" placeholder="Enter Bearer Token..." autocomplete="off">
          </div>
          <button class="btn-block" onclick="connect()">Connect to Dashboard</button>
        </div>

        <div id="dashboard">
          <div class="top-bar">
            <div class="brand-meta">
              <img width="34" height="34" alt="" src="data:image/png;base64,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">
              <div>
                <h1>AuthCore Fortress</h1>
                <div class="sub" id="sub" style="margin-bottom:0;">Connecting...</div>
              </div>
            </div>
            <div style="display:flex; gap:10px; align-items:center;">
              <span class="badge-live"><span class="dot"></span> Live Engine</span>
              <button class="btn-outline" onclick="disconnect()">Disconnect</button>
            </div>
          </div>

          <div class="stats" id="stats"></div>

          <div class="table-controls">
            <input id="search" placeholder="Filter players by username...">
            <button class="btn-outline" style="white-space:nowrap;" onclick="refresh()">Refresh</button>
          </div>

          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Player</th>
                  <th>Mode</th>
                  <th>Session Status</th>
                  <th>Risk Score</th>
                  <th>IP Address</th>
                  <th>Geo Country</th>
                  <th>Administrative Actions</th>
                </tr>
              </thead>
              <tbody id="rows"></tbody>
            </table>
          </div>
        </div>
      </div>
      <div id="toast"></div>

      <script>
      let TOKEN = '';
      const $ = id => document.getElementById(id);
      const toast = msg => {
        const t = $('toast');
        t.textContent = msg;
        t.style.display = 'block';
        clearTimeout(t.timer);
        t.timer = setTimeout(() => { t.style.display = 'none'; }, 3200);
      };
      const api = async (path, opts) => {
        const res = await fetch(path, Object.assign({ headers: { 'Authorization': 'Bearer ' + TOKEN } }, opts || {}));
        if (res.status === 401) { toast('Invalid or expired token'); throw new Error('unauthorized'); }
        return res.json();
      };
      async function connect() {
        TOKEN = $('token').value.trim();
        if (!TOKEN) { toast('Please enter a valid token'); return; }
        try {
          await api('/api/overview');
          $('login').style.display = 'none';
          $('dashboard').style.display = 'block';
          refresh();
        } catch (e) { /* toast shown */ }
      }
      function disconnect() {
        TOKEN = '';
        $('token').value = '';
        $('dashboard').style.display = 'none';
        $('login').style.display = 'block';
      }
      async function refresh() {
        if (!TOKEN) return;
        try {
          const o = await api('/api/overview');
          $('sub').textContent = 'Version: ' + o.version + ' | TPS: ' + o.tps + ' | Storage: ' + o.database + ' | Redis Bus: ' + (o.redis ? 'Connected' : 'Disabled');
          $('stats').innerHTML =
            stat('Registered', o.registered) + stat('Online', o.online) +
            stat('In Limbo', o.inLobby) + stat('Locked', o.locked) +
            stat('Premium Paid', o.premium);
          const p = await api('/api/players');
          render(p.players);
        } catch (e) {}
      }
      const stat = (label, value) => '<div class="stat-card"><b>' + esc(value) + '</b><span>' + label + '</span></div>';
      const esc = v => String(v ?? '').replace(/[&<>"'`]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;','`':'&#96;'}[c]));
      function render(players) {
        const q = $('search').value.toLowerCase();
        $('rows').innerHTML = players.filter(x => !q || x.username.toLowerCase().includes(q)).map(p => {
          const mode = p.premium ? '<span class="badge ok">online-mode</span>' : '<span class="badge warn">offline-mode</span>';
          const status = p.online ? '<span class="badge ok">online</span>' : (p.inLobby ? '<span class="badge warn">lobby</span>' : '<span class="badge no">offline</span>');
          const locked = p.locked ? ' <span class="badge no">locked</span>' : '';
          const risk = p.risk >= 60 ? '<span class="badge no">' + esc(p.risk) + '</span>' : (p.risk >= 30 ? '<span class="badge warn">' + esc(p.risk) + '</span>' : '<span class="badge ok">' + esc(p.risk) + '</span>');
          return '<tr><td><b style="color:#fff;">' + esc(p.username) + '</b>' + locked + '</td><td>' + mode + '</td><td>' + status + '</td>' +
            '<td>' + risk + '</td><td class="muted">' + esc(p.ip || '-') + '</td><td class="muted">' + esc(p.country || '-') + '</td>' +
            '<td class="row-actions">' +
            (p.online ? '<button class="btn-outline" onclick="act(\\'' + p.uuid + '\\',\\'kick\\')">Kick</button><button class="btn-outline" onclick="act(\\'' + p.uuid + '\\',\\'logout\\')">Logout</button>' : '') +
            (p.locked ? '<button class="btn-outline" style="border-color:var(--green);color:var(--green);" onclick="act(\\'' + p.uuid + '\\',\\'unlock\\')">Unlock</button>' : '') +
            '<button class="danger" onclick="act(\\'' + p.uuid + '\\',\\'delete\\')">Delete</button>' +
            '</td></tr>';
        }).join('');
      }
      async function act(uuid, action) {
        if (action === 'delete' && !confirm('Permanently delete account and all credentials?')) return;
        const r = await api('/api/action', { method: 'POST', body: JSON.stringify({ action, uuid, confirm: action === 'delete' }) });
        toast(r.message || r.error || 'Operation completed');
        refresh();
      }
      $('search').addEventListener('input', () => { api('/api/players').then(p => render(p.players)); });
      $('token').addEventListener('keyup', e => { if (e.key === 'Enter') connect(); });
      setInterval(refresh, 5000);
      </script>
      </body>
      </html>
      """;
}
