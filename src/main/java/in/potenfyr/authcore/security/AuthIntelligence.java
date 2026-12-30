package in.potenfyr.authcore.security;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.models.User;

/**
 * Authentication-intelligence: detections that harden the LOGIN and LOGOUT process itself.
 *
 * <p>Every detection writes a security log + webhook alert and, where configured, blocks the
 * offending IP for a while. All counters are time-windowed and self-pruning, so memory stays
 * bounded no matter how many attempts arrive.
 *
 * <p>Detections: password spraying, per-IP login floods, 2FA brute force, guess-then-success
 * logins, mass registration, session-token replay and post-login account takeover patterns.
 * All configurable under {@code session.auth-intelligence}.
 */
public final class AuthIntelligence {

  private AuthIntelligence() {}

  // ------------------------------------------------------------------ windows

  /** Sliding-window timestamp list (bounded by pruning on access). */
  /**
   * Bounds a windowed per-IP/per-account map. A botnet rotating source IPs would otherwise grow
   * these maps without limit; expired windows are dropped first and a hard cap clears the rest.
   */
  private static void boundWindows(
      Map<?, ? extends Window> map, int max) {
    if (map.size() <= max) return;
    long now = System.currentTimeMillis();
    map.entrySet().removeIf(e -> e.getValue().isEmptyAt(now));
    if (map.size() > max) map.clear();
  }

  private static final class Window {
    final long windowMs;
    final java.util.ArrayDeque<Long> stamps = new java.util.ArrayDeque<>();

    Window(long windowMs) {
      this.windowMs = windowMs;
    }

    /** Adds a stamp and returns how many events are inside the window. */
    synchronized int add() {
      long now = System.currentTimeMillis();
      long cutoff = now - windowMs;
      while (!stamps.isEmpty() && stamps.peekFirst() < cutoff) stamps.pollFirst();
      stamps.addLast(now);
      return stamps.size();
    }

    /** True when no event inside the window remains (safe to drop the entry). */
    synchronized boolean isEmptyAt(long now) {
      long cutoff = now - windowMs;
      while (!stamps.isEmpty() && stamps.peekFirst() < cutoff) stamps.pollFirst();
      return stamps.isEmpty();
    }

    synchronized int count() {
      long cutoff = System.currentTimeMillis() - windowMs;
      while (!stamps.isEmpty() && stamps.peekFirst() < cutoff) stamps.pollFirst();
      return stamps.size();
    }
  }

  // ------------------------------------------------------------------ state

  /** password -> (window, accounts that tried it). */
  private static final Map<String, SprayEntry> PASSWORD_SPRAY = new ConcurrentHashMap<>();

  private static final class SprayEntry {
    final Window window;
    final java.util.Set<String> accounts =
        java.util.concurrent.ConcurrentHashMap.newKeySet();

    SprayEntry(long windowMs) {
      this.window = new Window(windowMs);
    }
  }

  /** ip -> failed-login window. */
  private static final Map<String, Window> IP_LOGIN_FAILURES = new ConcurrentHashMap<>();

  /** account uuid -> failed-2FA window. */
  private static final Map<UUID, Window> ACCOUNT_2FA_FAILURES = new ConcurrentHashMap<>();

  /** ip -> registrations window. */
  private static final Map<String, Window> IP_REGISTRATIONS = new ConcurrentHashMap<>();

  /** ip -> blocked-until timestamp (registration-farm penalty). */
  private static final Map<String, Long> IP_BLOCKS = new ConcurrentHashMap<>();

  /** ip -> blocked-until timestamp (login-flood penalty). */
  private static final Map<String, Long> IP_LOGIN_BLOCKS = new ConcurrentHashMap<>();

  // ------------------------------------------------------------------ alerts

  private static void alert(String event, String message) {
    AuthCoreServer.LOGGER.debug(false, "AuthIntelligence {} - {}", event, message);
    SecurityLog.log(event, message);
    AuthCoreServer.LOGGER.info(true, "{} - {}", event, message);
    in.potenfyr.authcore.network.Webhook.sendEmbed("AuthCore - " + event, message, 0xE74C3C);
  }

  private static boolean isIpBlocked(String ip) {
    return isBlockedIn(IP_BLOCKS, ip);
  }

  private static boolean isBlockedIn(Map<String, Long> blocks, String ip) {
    if (ip == null) return false;
    Long until = blocks.get(ip);
    if (until == null) return false;
    if (until > System.currentTimeMillis()) return true;
    blocks.remove(ip, until);
    return false;
  }

  private static void blockIp(String ip, int minutes) {
    blockIn(IP_BLOCKS, ip, minutes);
  }

  /**
   * Records a temporary block. The guard used to cover only the pruning step (a missing pair of
   * braces), so the block was stored even for {@code minutes <= 0} - and a null address would
   * have thrown inside the map.
   */
  private static void blockIn(Map<String, Long> blocks, String ip, int minutes) {
    if (minutes <= 0 || ip == null || ip.isBlank()) return;
    if (blocks.size() > 8192) {
      long nowMs = System.currentTimeMillis();
      blocks.entrySet().removeIf(e -> e.getValue() < nowMs);
      // Still full of LIVE blocks: keep them (dropping every block would lift the penalty of
      // exactly the addresses being punished) and skip the new one.
      if (blocks.size() > 8192) return;
    }
    blocks.put(ip, System.currentTimeMillis() + minutes * 60_000L);
  }

  /**
   * Whether the address is serving a login-flood penalty. The flood detection always logged
   * "IP blocked for N minutes" but nothing ever enforced it: the block was only consulted by
   * /register, so a flagged address kept guessing passwords at full speed.
   */
  public static boolean isLoginBlocked(String ip) {
    if (ip == null || ip.isBlank()) return false;
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || !cfg.loginFlood.enabled) return false;
    return isBlockedIn(IP_LOGIN_BLOCKS, ip);
  }

  /** Remaining login-flood penalty in milliseconds (0 when not blocked). */
  public static long loginBlockRemainingMs(String ip) {
    if (!isLoginBlocked(ip)) return 0L;
    Long until = IP_LOGIN_BLOCKS.get(ip);
    return until == null ? 0L : Math.max(0L, until - System.currentTimeMillis());
  }

  // ------------------------------------------------------------------ login

  /** Called on every FAILED password attempt. Detects password spraying and login floods. */
  public static void recordFailedPassword(String username, String ip, String password) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null) return;

    // Per-IP login flood (and temporary block).
    Config.Session.LoginFloodConfig flood = cfg.loginFlood;
    if (flood.enabled && ip != null && !ip.isBlank()) {
      Window w =
          IP_LOGIN_FAILURES.computeIfAbsent(ip, k -> new Window(flood.windowMin * 60_000L));
      boundWindows(IP_LOGIN_FAILURES, 8192);
      int inWindow = w.add();
      AuthCoreServer.LOGGER.debug(
          false,
          "{} | failed login from {} ({} failures in {}min window)",
          username,
          ip,
          inWindow,
          flood.windowMin);
      if (inWindow >= flood.maxFailuresPerIp && !isBlockedIn(IP_LOGIN_BLOCKS, ip)) {
        alert(
            "LOGIN_FLOOD",
            "**" + username + "** from `" + ip + "` exceeded " + flood.maxFailuresPerIp
                + " failed logins in " + flood.windowMin + " minutes.");
        blockIn(IP_LOGIN_BLOCKS, ip, flood.blockMinutes);
        AuthCoreServer.LOGGER.debug(
            false, "{} | IP {} blocked for {} minutes (login flood)", username, ip, flood.blockMinutes);
      }
    }

    // Password spraying: the same password against many different accounts.
    // Keyed by a SHA-256 DIGEST of the attempt - never the raw password - so plaintext
    // credentials from mistyped logins are never held in memory or echoed into alerts
    // (an attacker deliberately "mis-typing" their own password could otherwise make the
    // server broadcast it to every webhook/console).
    Config.Session.PasswordSprayConfig spray = cfg.passwordSpray;
    if (!spray.enabled || password == null || password.isBlank()) return;
    String digest = sprayDigest(password);
    SprayEntry entry =
        PASSWORD_SPRAY.computeIfAbsent(
            digest, k -> new SprayEntry(spray.windowMin * 60_000L));
    if (PASSWORD_SPRAY.size() > 8192) {
      long nowMs = System.currentTimeMillis();
      PASSWORD_SPRAY.entrySet().removeIf(e -> e.getValue().window.isEmptyAt(nowMs));
      if (PASSWORD_SPRAY.size() > 8192) PASSWORD_SPRAY.clear();
    }
    if (entry.window.add() <= 1) entry.accounts.clear();
    entry.accounts.add(username);
    if (entry.accounts.size() >= spray.maxAccounts) {
      alert(
          "PASSWORD_SPRAY",
          "The SAME wrong password was tried against **" + entry.accounts.size()
              + "** different accounts within " + spray.windowMin
              + " minutes (credential stuffing). The attempted password is NOT included "
              + "in this alert.");
      PASSWORD_SPRAY.remove(digest);
    }
  }

  /** Hex SHA-256 of a password attempt (spray-correlation without storing plaintext). */
  private static String sprayDigest(String password) {
    try {
      byte[] hash =
          java.security.MessageDigest.getInstance("SHA-256")
              .digest(password.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder(hash.length * 2);
      for (byte b : hash) hex.append(String.format("%02x", b));
      return hex.toString();
    } catch (java.security.NoSuchAlgorithmException impossible) {
      return Integer.toHexString(password.hashCode()); // unreachable on any JVM
    }
  }

  /** Called when the password was RIGHT but the 2FA code was WRONG (ATO in progress). */
  public static void recordFailed2fa(UUID accountUuid, String username, String ip) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || accountUuid == null) return;
    Config.Session.TotpBruteforceConfig totp = cfg.totpBruteforce;
    if (!totp.enabled) return;
    Window w =
        ACCOUNT_2FA_FAILURES.computeIfAbsent(accountUuid, k -> new Window(totp.windowMin * 60_000L));
      boundWindows(ACCOUNT_2FA_FAILURES, 8192);
    int inWindow = w.add();
    AuthCoreServer.LOGGER.debug(
        false,
        "{} | wrong 2FA code from {} ({} failures in {}min window)",
        username,
        ip,
        inWindow,
        totp.windowMin);
    if (inWindow >= totp.maxFailures) {
      alert(
          "TOTP_BRUTEFORCE",
          "**" + username + "** (`" + ip + "`) failed the 2FA code " + totp.maxFailures
              + " times in " + totp.windowMin + " minutes. The password is already compromised "
              + "- the account holder should be notified.");
      ACCOUNT_2FA_FAILURES.remove(accountUuid);
    }
  }

  /**
   * Called on a SUCCESSFUL login. Detects guess-then-success logins.
   *
   * @param failedAttempts the failures counted BEFORE this login. It must be captured by the
   *     caller ahead of {@code User.login()}, which resets the counter - reading it from the
   *     user afterwards always saw 0, so this alert could never fire.
   */
  public static void recordSuccessfulLogin(User user, String ip, int failedAttempts) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || user == null) return;
    Config.Session.SuccessAfterFailuresConfig guess = cfg.successAfterFailures;
    if (guess.enabled && failedAttempts >= guess.minFailures) {
      alert(
          "LOGIN_AFTER_BRUTEFORCE",
          "**" + user.username + "** logged in successfully from `" + ip + "` after "
              + failedAttempts + " failed attempts (guess-then-success - possible compromise).");
    }
  }

  // ------------------------------------------------------------------ register

  public static boolean exemptAddress(String ip, boolean verified) {
    var farm = AuthCoreServer.config.session.authIntelligence.registrationFarm;
    if (verified && farm.exemptVerified) return true;
    for (String rule : farm.exemptIps)
      if (rule != null && IpRules.isValidRuleValue(rule) && IpRules.ruleMatches(rule, ip)) return true;
    return false;
  }

  public static boolean blockExcess(String event) {
    var farm = AuthCoreServer.config.session.authIntelligence.registrationFarm;
    if (farm.notifyAdmins) alert(event, "Configured per-address limit reached.");
    return farm.blockExcess;
  }

  public static void recordRegistration(String username, String ip) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || ip == null || ip.isBlank()) return;
    Config.Session.RegistrationFarmConfig farm = cfg.registrationFarm;
    if (!farm.enabled) return;
    Window w =
        IP_REGISTRATIONS.computeIfAbsent(ip, k -> new Window(farm.windowMin * 60_000L));
      boundWindows(IP_REGISTRATIONS, 8192);
    int inWindow = w.add();
    AuthCoreServer.LOGGER.debug(
        false,
        "{} | registration from {} ({} in {}min window)",
        username,
        ip,
        inWindow,
        farm.windowMin);
    if (inWindow >= farm.maxAccountsPerIp && !isIpBlocked(ip)) {
      alert(
          "REGISTRATION_FARM",
          "`" + ip + "` registered " + farm.maxAccountsPerIp + " accounts in "
              + farm.windowMin + " minutes (last: **" + username + "**).");
      blockIp(ip, farm.blockMinutes);
      AuthCoreServer.LOGGER.debug(
          false, "{} | IP {} blocked for {} minutes (registration farm)", username, ip, farm.blockMinutes);
    }
  }

  /** Whether the IP is currently blocked from registering (mass-registration penalty). */
  public static boolean isRegistrationBlocked(String ip) {
    if (ip == null || ip.isBlank()) return false;
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null) return false;
    return (cfg.registrationFarm.enabled && isIpBlocked(ip)) || isLoginBlocked(ip);
  }

  // ------------------------------------------------------------------ login-timing distribution

  /** ip -> recent login timestamps (for bot-farm timing-synchronization detection). */
  private static final Map<String, java.util.List<Long>> IP_LOGIN_TIMESTAMPS = new ConcurrentHashMap<>();

  /** Window (ms) for collecting login timestamps per IP. */
  private static final long TIMING_WINDOW_MS = 60_000L; // 1 minute

  /** Minimum logins from same IP in the window to analyze timing. */
  private static final int TIMING_MIN_SAMPLES = 3;

  /** Threshold for coefficient of variation below which logins are considered synchronized. */
  private static final double TIMING_CV_THRESHOLD = 0.15;

  /** Called on every successful login. Detects bot-farm synchronized login timers. */
  public static void recordLoginTiming(String ip, String username) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || ip == null || ip.isBlank()) return;

    Config.Session.LoginTimingConfig timingCfg = cfg.loginTiming;
    if (timingCfg == null || !timingCfg.enabled) return;

    // The thresholds come from session.intelligence.login-timing (they used to be hardcoded, so
    // window-sec / min-samples / cv-threshold had no effect). Sanitised: a 0/negative value falls
    // back to the built-in default instead of disabling the guard by accident.
    final long windowMs =
        timingCfg.windowSec > 0 ? timingCfg.windowSec * 1000L : TIMING_WINDOW_MS;
    final int minSamples = timingCfg.minSamples >= 3 ? timingCfg.minSamples : TIMING_MIN_SAMPLES;
    final double cvThreshold =
        timingCfg.cvThreshold > 0 && timingCfg.cvThreshold < 1
            ? timingCfg.cvThreshold
            : TIMING_CV_THRESHOLD;

    long now = System.currentTimeMillis();
    java.util.List<Long> stamps =
        IP_LOGIN_TIMESTAMPS.computeIfAbsent(ip, k -> new java.util.ArrayList<>());

    synchronized (stamps) {
      stamps.add(now);
      // Prune stale entries
      long cutoff = now - windowMs;
      int before = stamps.size();
      stamps.removeIf(t -> t < cutoff);
      if (stamps.size() < minSamples) return;

      // Compute coefficient of variation of intervals between consecutive logins.
      // Bots use synchronized timers → near-zero variance. Humans have natural variation.
      if (stamps.size() < minSamples) return;
      double[] intervals = new double[stamps.size() - 1];
      double sum = 0, sumSq = 0;
      int valid = 0;
      for (int i = 1; i < stamps.size(); i++) {
        double d = stamps.get(i) - stamps.get(i - 1);
        if (d <= 0 || d > windowMs) continue; // skip outliers
        intervals[valid++] = d;
        sum += d;
        sumSq += d * d;
      }
      if (valid < minSamples - 1) return;
      double mean = sum / valid;
      if (mean < 100) return; // too fast to measure
      double variance = (sumSq / valid) - (mean * mean);
      if (variance < 0) variance = 0;
      double stddev = Math.sqrt(variance);
      double cv = stddev / mean;

      if (cv < cvThreshold) {
        alert(
            "LOGIN_TIMING_SYNC",
            "**" + username + "** from `" + ip + "` had "
                + stamps.size()
                + " logins with CV="
                + String.format("%.3f", cv)
                + " in "
                + (windowMs / 1000)
                + "s - bot-farm synchronized timers detected.");
      }
    }

    // Keep attacker-controlled IP cardinality bounded.
    if (IP_LOGIN_TIMESTAMPS.size() > 4096) {
      long cutoff = now - windowMs;
      IP_LOGIN_TIMESTAMPS.entrySet().removeIf(e -> {
        java.util.List<Long> l = e.getValue();
        synchronized (l) {
          l.removeIf(t -> t < cutoff);
          return l.isEmpty();
        }
      });
    }
  }

  // ------------------------------------------------------------------ session

  /** Called when a session token is claimed. Detects token replay from a different IP. */
  public static void recordSessionClaim(User user, String claimIp) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || user == null || claimIp == null || claimIp.isBlank()) return;
    if (!cfg.sessionReplay.enabled) return;
    String issuedIp = user.lastLoginIp;
    AuthCoreServer.LOGGER.debug(
        false,
        "{} | session token claimed from {} (issued to {})",
        user.username,
        claimIp,
        issuedIp == null || issuedIp.isBlank() ? "unknown" : issuedIp);
    if (issuedIp != null && !issuedIp.isBlank() && !issuedIp.equals(claimIp)) {
      alert(
          "SESSION_REPLAY",
          "**" + user.username + "** presented a session token from `" + claimIp
              + "` but the session was issued to `" + issuedIp + "` (possible token theft).");
    }
  }

  // ------------------------------------------------------------------ account changes

  /** Called on a password change. Detects the post-login account-takeover pattern. */
  public static void recordPasswordChange(User user, String ip) {
    Config.Session.AuthIntelligenceConfig cfg = config();
    if (cfg == null || user == null) return;
    Config.Session.AtoPatternConfig ato = cfg.atoPattern;
    if (!ato.enabled) return;

    // ATO pattern: a successful login from a NEW network, then a password change soon after.
    long lastLogin = user.lastAuthenticatedMs;
    String lastLoginIp = user.lastLoginIp;
    AuthCoreServer.LOGGER.debug(
        false,
        "{} | password change from {} (last login {} from {})",
        user.username,
        ip,
        lastLogin <= 0 ? "n/a" : in.potenfyr.authcore.util.TimeManager.toDuration(System.currentTimeMillis() - lastLogin) + " ago",
        lastLoginIp == null || lastLoginIp.isBlank() ? "unknown" : lastLoginIp);
    if (lastLogin <= 0 || lastLoginIp == null || lastLoginIp.isBlank()) return;
    boolean withinWindow =
        System.currentTimeMillis() - lastLogin < ato.windowMin * 60_000L;
    boolean newNetwork =
        ip != null && !ip.isBlank() && !lastLoginIp.equals(ip);
    if (withinWindow && newNetwork) {
      alert(
          "POSSIBLE_ATO",
          "**" + user.username + "** changed their password from `" + ip + "` within "
              + ato.windowMin + " minutes of a login from `" + lastLoginIp
              + "` (possible account takeover).");
    }
  }

  // ------------------------------------------------------------------ helpers

  private static Config.Session.AuthIntelligenceConfig config() {
    return AuthCoreServer.config != null ? AuthCoreServer.config.session.authIntelligence : null;
  }
}
