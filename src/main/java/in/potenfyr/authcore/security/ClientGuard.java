package in.potenfyr.authcore.security;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.models.Config;
import in.potenfyr.authcore.models.User;
import net.minecraft.server.level.ServerPlayer;


/**
 * ClientGuard, the anti-bypass detection engine.
 *
 * <p>Builds a per-player behavioral profile from packet-level and gameplay signals and turns
 * them into a weighted risk score with a decision matrix (alert / 2FA-required / kick).
 * <p>Signals tracked: brand anomaly, missing client settings, ghost behaviour, packet/click/
 * chat/payload floods, tab-completion probing, confusable
 * names and concurrent logins.
 */
public final class ClientGuard {

  private ClientGuard() {}

  /** Individual detection signals (each maps to a risk weight). */
  public enum Signal {
    BRAND_ANOMALY(15, "client brand is missing or looks automated"),
    NO_SETTINGS(15, "client never sent the settings packet"),
    GHOST(20, "no chat/auth/interaction since join (ghost client)"),
    MOVE_FLOOD(25, "movement packet rate exceeded"),
    CLICK_FLOOD(15, "inventory click rate exceeded in lobby"),
    CHAT_FLOOD(10, "chat rate exceeded in lobby"),
    PAYLOAD_FLOOD(10, "custom payload rate exceeded"),
    UNKNOWN_CHANNEL(10, "unregistered channel payloads in lobby"),
    TAB_PROBE(10, "command-tab-completion probing in lobby"),
    NAME_CONFUSABLE(20, "username is confusable with a registered account"),
    CONCURRENT_FARM(25, "multiple different accounts from the same IP in a short window"),
    CONCURRENT_LOGIN(25, "same account connected from a different connection"),
    OVERSIZED_PAYLOAD(15, "custom payload exceeded the lobby size limit"),
    LOOK_PATTERN(20, "look-change pattern is too regular (bot-like camera movement)");

    public final int weight;
    public final String description;

    Signal(int weight, String description) {
      this.weight = weight;
      this.description = description;
    }
  }

  /** Simple per-second rate counter (thread-safe). */
  static final class RateCounter {
    private final long[] window = {0L, 0L}; // [windowStartMs, count]
    private final long spanMs;

    RateCounter(long spanMs) {
      this.spanMs = spanMs;
    }

    int bump() {
      long now = System.currentTimeMillis();
      synchronized (this) {
        if (now - window[0] >= spanMs) {
          window[0] = now;
          window[1] = 0;
        }
        return (int) ++window[1];
      }
    }

    int count() {
      long now = System.currentTimeMillis();
      synchronized (this) {
        if (now - window[0] >= spanMs) return 0;
        return (int) window[1];
      }
    }
  }

  /** Per-player behavioral profile. */
  public static final class Profile {
    public final UUID uuid;
    public final String username;
    public final long joinMs;
    public volatile String brand = "";
    public volatile boolean settingsSeen = false;
    public volatile long lastActivityMs;

    /** Timestamp of the last view-rotation (look) packet - bots never rotate. */
    public volatile long lastLookChangeMs = 0L;

    /** Previous look rotation for delta computation (sentinel -9999 = unset). */
    public volatile float lastPitch = -9999f;
    public volatile float lastYaw = -9999f;

    /** Timestamp of last look-pattern check (rate-limits the analysis). */
    public volatile long lastLookCheckMs = 0L;

    public volatile int chatCount = 0;
    public volatile int commandCount = 0;

    // rate counters (per-second windows)
    final RateCounter moves = new RateCounter(1000);
    final RateCounter clicks = new RateCounter(1000);
    final RateCounter payloads = new RateCounter(1000);
    final RateCounter chats = new RateCounter(1000);

    // timing-regularity detection: timestamped click events only (bounded).
    final java.util.List<Long> clickTimestamps = new java.util.ArrayList<>();
    static final int MAX_TIMESTAMP_SAMPLES = 40;

    /** Look-change delta tracking for bot-pattern detection (bounded). */
    final java.util.List<LookDelta> lookDeltas = new java.util.ArrayList<>();
    static final int MAX_LOOK_DELTAS = 30;

    /** Records a timestamped click for timing-regularity analysis. */
    void recordClickTimestamp() {
      long now = System.currentTimeMillis();
      synchronized (clickTimestamps) {
        clickTimestamps.add(now);
        if (clickTimestamps.size() > MAX_TIMESTAMP_SAMPLES) clickTimestamps.remove(0);
      }
    }

    /** Records a look-change delta for bot-pattern analysis. */
    void recordLookDelta(float dPitch, float dYaw) {
      long now = System.currentTimeMillis();
      synchronized (lookDeltas) {
        lookDeltas.add(new LookDelta(now, dPitch, dYaw));
        if (lookDeltas.size() > MAX_LOOK_DELTAS) lookDeltas.remove(0);
      }
    }

    /** Computes bot-pattern score from look-change deltas (0 = human, 1 = bot). */
    double lookPatternScore() {
      synchronized (lookDeltas) {
        int n = lookDeltas.size();
        if (n < 5) return 0.0;

        // Compute variance of delta magnitudes
        double sum = 0, sumSq = 0;
        int valid = 0;
        long now = System.currentTimeMillis();
        for (LookDelta ld : lookDeltas) {
          if (now - ld.ts > 30_000L) continue; // stale
          double mag = Math.sqrt(ld.dp * ld.dp + ld.dy * ld.dy);
          if (mag < 0.01f) continue; // no actual movement
          sum += mag;
          sumSq += mag * mag;
          valid++;
        }
        if (valid < 3) return 0.0;
        double mean = sum / valid;
        if (mean < 0.5) return 0.0; // too small to measure
        double variance = (sumSq / valid) - (mean * mean);
        if (variance < 0) variance = 0;
        double stddev = Math.sqrt(variance);
        double cv = stddev / mean;
        // cv near 0 = perfectly regular (bot), cv >= 0.3 = random (human)
        return Math.max(0, Math.min(1, 1.0 - (cv / 0.3)));
      }
    }

    /** Analyzes timing regularity from clicks only - bots have near-zero variance. */
    double timingRegularityScore() {
      synchronized (clickTimestamps) {
        int n = clickTimestamps.size();
        if (n < 4) return 0.0;
        // compute intervals between consecutive timestamps
        double[] intervals = new double[n - 1];
        for (int i = 1; i < n; i++)
          intervals[i - 1] = clickTimestamps.get(i) - clickTimestamps.get(i - 1);
        // filter out long idle gaps (> 3s) - those break bot patterns
        int valid = 0;
        double sum = 0, sumSq = 0;
        for (double d : intervals) {
          if (d <= 3000) {
            valid++;
            sum += d;
            sumSq += d * d;
          }
        }
        if (valid < 3) return 0.0;
        double mean = sum / valid;
        if (mean < 10) return 0.0; // too fast to measure
        double variance = (sumSq / valid) - (mean * mean);
        if (variance < 0) variance = 0;
        double stddev = Math.sqrt(variance);
        // coefficient of variation: 0 = perfectly regular (bot), 1 = very random (human)
        double cv = stddev / mean;
        // normalize: cv=0 -> score 1.0 (bot), cv>=0.5 -> score 0.0 (human)
        return Math.max(0, Math.min(1, 1.0 - (cv / 0.5)));
      }
    }

    // signals + risk
    public final Set<Signal> signals = ConcurrentHashMap.newKeySet();
    public volatile int risk = 0;
    public volatile boolean notified = false;
    public volatile boolean ghostArmed = false;

    Profile(UUID uuid, String username) {
      this.uuid = uuid;
      this.username = username;
      this.joinMs = System.currentTimeMillis();
      this.lastActivityMs = this.joinMs;
    }

    public void addSignal(Signal signal) {
      if (signals.add(signal)) {
        AuthCoreServer.LOGGER.debug(
            false,
            "{} | ClientGuard signal {} (+{} risk) - {}",
            username,
            signal.name(),
            signal.weight,
            signal.description);
        SecurityLog.log("CLIENT_SIGNAL", username + " | " + signal.name() + " (" + signal.description + ")");
        in.potenfyr.authcore.network.Webhook.sendEmbed(
            "AuthCore - Client Signal",
            "**" + username + "** (" + uuid + ") triggered `" + signal.name() + "` - "
                + signal.description + " (risk " + risk + ")",
            0xE67E22);
        recomputeRisk();
      }
    }

    public void recomputeRisk() {
      int total = 0;
      for (Signal s : signals) total += s.weight;
      risk = Math.min(100, total);
    }

    public void touch() {
      lastActivityMs = System.currentTimeMillis();
    }

    public void recordActionTimestamp() {
      lastActivityMs = System.currentTimeMillis();
      recordClickTimestamp();
    }
  }

  /** Look-change delta record for bot-pattern analysis. */
  public static final class LookDelta {
    public final long ts;
    public final float dp;
    public final float dy;
    public final float pitch;
    public final float yaw;

    public LookDelta(long ts, float dp, float dy) {
      this.ts = ts;
      this.dp = dp;
      this.dy = dy;
      this.pitch = dp;
      this.yaw = dy;
    }
  }

  private static final Map<net.minecraft.server.network.ServerGamePacketListenerImpl, Profile> PROFILES = new ConcurrentHashMap<>();
  private static final Map<UUID, Profile> PROFILES_BY_UUID = new ConcurrentHashMap<>();

  /** Concurrent-farm detection: IP → recent (username, timestamp) pairs. */
  private static final Map<String, Map<String, Long>> IP_RECENT_USERNAMES =
      new java.util.LinkedHashMap<>(256, 0.75f, true);

  /** Window (ms) for counting distinct usernames per IP. */
  private static final long FARM_WINDOW_MS = 5_000L;

  /** Minimum distinct usernames from the same IP to flag a farm. */
  private static final int FARM_THRESHOLD = 3;

  /** Normalized-name index for O(1) confusable-name lookups (capped: see MAX_CONFUSABLE_NAMES). */
  private static final java.util.Map<String, java.util.Set<String>> CONFUSABLE_INDEX = new ConcurrentHashMap<>();
  private static volatile long CONFUSABLE_INDEX_AT = 0L;

  /** Upper bound for the lookalike-name index (bounds memory on very large networks). */
  private static final int MAX_CONFUSABLE_NAMES = 200_000;

  // ------------------------------------------------------------------ lifecycle

  public static Profile onJoin(ServerPlayer player) {
    Profile p = new Profile(player.getUUID(), player.getName().getString());
    PROFILES.put(player.connection, p);
    PROFILES_BY_UUID.put(p.uuid, p);
    AuthCoreServer.LOGGER.debug(
        false, "{} | ClientGuard profile created (join)", p.username);
    return p;
  }

  public static void onLeave(net.minecraft.server.network.ServerGamePacketListenerImpl connection) {
    if (connection == null) return;
    Profile p = PROFILES.remove(connection);
    if (p == null) return;
    AuthCoreServer.LOGGER.debug(
        false, "{} | ClientGuard profile dropped (leave, risk {})", p.username, p.risk);
    PROFILES_BY_UUID.remove(p.uuid, p);
  }

  // --------------------------------------------------------------- concurrent-farm detection

  /**
   * Called on every join with the connection's real IP. Tracks distinct usernames per IP
   * within a short window and flags potential bot-farm connections when ≥3 different
   * usernames arrive from the same IP within {@value #FARM_WINDOW_MS}ms.
   */
  public static void checkConcurrentFarm(String ipAddress, String username) {
    checkConcurrentFarm(ipAddress, username, null);
  }

  /** Same detection with the joining player's UUID so the risk signal is attached to its profile. */
  public static void checkConcurrentFarm(String ipAddress, String username, UUID uuid) {
    if (ipAddress == null || ipAddress.isBlank() || username == null || username.isBlank())
      return;

    long now = System.currentTimeMillis();
    int distinct;
    synchronized (IP_RECENT_USERNAMES) {
      var names = IP_RECENT_USERNAMES.computeIfAbsent(ipAddress, k -> new java.util.LinkedHashMap<>());
      if (IP_RECENT_USERNAMES.size() > 4096)
        IP_RECENT_USERNAMES.remove(IP_RECENT_USERNAMES.keySet().iterator().next());
      names.values().removeIf(time -> now - time > FARM_WINDOW_MS);
      names.remove(username);
      names.put(username, now);
      if (names.size() > 64) names.remove(names.keySet().iterator().next());
      distinct = names.size();
    }
    if (distinct >= FARM_THRESHOLD) {
      AuthCoreServer.LOGGER.warn(
          false,
          "{} | CONCURRENT_FARM detected: {} distinct usernames from {} in {}ms",
          username,
          distinct,
          ipAddress,
          FARM_WINDOW_MS);
      SecurityLog.log(
          "CONCURRENT_FARM",
          ipAddress
              + " had "
              + distinct
              + " distinct usernames within "
              + FARM_WINDOW_MS
              + "ms");
      in.potenfyr.authcore.network.Webhook.sendEmbed(
          "AuthCore - Concurrent Farm",
          "**"
              + ipAddress
              + "** had **"
              + distinct
              + "** distinct usernames within "
              + FARM_WINDOW_MS
              + "ms (bot-farm signal)",
          0xE74C3C);
      if (uuid != null) {
        Profile profile = profile(uuid);
        if (profile != null) profile.addSignal(Signal.CONCURRENT_FARM);
      }
    }
  }

  /**
   * Resolves the connection IP through the version-stable player API. The proxy-forwarding
   * handshake updates the underlying connection address first, so this returns the forwarded
   * client address for a trusted proxy and the socket address otherwise.
   */
  public static String resolveRealIp(ServerPlayer player) {
    if (player == null) return null;
    try {
      return player.getIpAddress();
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  public static Profile profile(UUID uuid) {
    return PROFILES_BY_UUID.get(uuid);
  }

  public static Profile profile(net.minecraft.world.entity.player.Player player) {
    return player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null
        ? PROFILES.get(serverPlayer.connection) : null;
  }

  // --------------------------------------------------------------- rate hooks

  public static void recordMove(ServerPlayer player) {
    Profile p = profile(player);
    if (p == null) return;
    p.touch();
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg != null && cfg.movePacketRatePerSec > 0 && p.moves.bump() > cfg.movePacketRatePerSec)
      p.addSignal(Signal.MOVE_FLOOD);
  }

  /** Records a view-rotation (look) packet - genuine players rotate constantly. */
  public static void recordLook(ServerPlayer player) {
    Profile p = profile(player);
    if (p == null) return;
    p.lastLookChangeMs = System.currentTimeMillis();
    p.touch();
  }

  /** Records a look packet with rotation deltas for bot-pattern analysis. */
  public static void recordLook(ServerPlayer player, float xRot, float yRot) {
    Profile p = profile(player);
    if (p == null) return;
    p.lastLookChangeMs = System.currentTimeMillis();
    // Compute delta from previous look (best-effort; stores prev in profile)
    if (p.lastPitch != -9999f && p.lastYaw != -9999f) {
      float dp = Math.abs(xRot - p.lastPitch);
      float dy = Math.abs(yRot - p.lastYaw);
      // Normalize yaw delta for wraparound (yaw wraps at 360)
      if (dy > 180f) dy = 360f - dy;
      p.recordLookDelta(dp, dy);
    }
    p.lastPitch = xRot;
    p.lastYaw = yRot;
    p.touch();
  }

  /** Whether the player rotated their view within the given window (ms). */
  public static boolean hasLookedRecently(ServerPlayer player, long windowMs) {
    Profile p = profile(player);
    return p != null
        && p.lastLookChangeMs > 0
        && (System.currentTimeMillis() - p.lastLookChangeMs) < windowMs;
  }

  public static void recordClick(net.minecraft.world.entity.player.Player player) {
    Profile p = profile(player);
    if (p == null) return;
    p.touch();
    p.recordActionTimestamp();
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg != null && cfg.lobbyClickRatePerSec > 0 && p.clicks.bump() > cfg.lobbyClickRatePerSec)
      p.addSignal(Signal.CLICK_FLOOD);
  }

  public static void recordPayload(ServerPlayer player, String channel, int bytes) {
    Profile p = profile(player);
    if (p == null) return;
    p.touch();
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg == null || !cfg.enabled) return;
    if (cfg.maxPayloadBytes > 0 && bytes > cfg.maxPayloadBytes) {
      p.addSignal(Signal.OVERSIZED_PAYLOAD);
      return;
    }
    if (cfg.payloadRatePerSec > 0 && p.payloads.bump() > cfg.payloadRatePerSec)
      p.addSignal(Signal.PAYLOAD_FLOOD);
    if (channel != null
        && !channel.equals("minecraft:brand")
        && !channel.equals("minecraft:register")
        && !channel.equals("minecraft:unregister")
        && !channel.startsWith("authcore:")
        && !channel.startsWith("bungeecord:"))
      p.addSignal(Signal.UNKNOWN_CHANNEL);
  }

  public static void recordChat(ServerPlayer player, boolean command) {
    Profile p = profile(player);
    if (p == null) return;
    p.touch();
    p.recordActionTimestamp();
    if (command) {
      p.commandCount++;
      return;
    }
    p.chatCount++;
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg != null && cfg.lobbyChatRatePerSec > 0 && p.chats.bump() > cfg.lobbyChatRatePerSec)
      p.addSignal(Signal.CHAT_FLOOD);
  }

  public static void recordTabProbe(ServerPlayer player) {
    Profile p = profile(player);
    if (p == null) return;
    p.addSignal(Signal.TAB_PROBE);
  }

  public static void recordBrand(ServerPlayer player, String brand) {
    Profile p = profile(player);
    if (p == null) return;
    p.brand = brand == null ? "" : brand;
    p.touch();
    // Vanilla clients always send a brand ("vanilla"); empty or odd ones are suspicious.
    if (brand == null || brand.isBlank() || brand.length() > 64) p.addSignal(Signal.BRAND_ANOMALY);
  }

  public static void recordSettings(ServerPlayer player) {
    Profile p = profile(player);
    if (p == null) return;
    p.settingsSeen = true;
    p.touch();
  }

  // ------------------------------------------------------------------ tick loop

  private static void kickExpired(ServerPlayer player, long elapsedMs) {
    AuthCoreServer.LOGGER.toKick(
        false, player.connection, AuthCoreServer.messages.promptUserAuthenticationExpiredTimeout,
        in.potenfyr.authcore.util.TimeManager.toDuration(Math.max(1000L, elapsedMs)));
  }

  /** Per-tick driver: ghost/settings watchdogs, risk enforcement. */
  public static void tick(net.minecraft.server.MinecraftServer server) {
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg == null || !cfg.enabled) return;

    long now = System.currentTimeMillis();
    for (ServerPlayer player : server.getPlayerList().getPlayers()) {
      Profile p = profile(player);
      if (p == null) continue;
      User user = User.getUser(p.username, p.uuid);
      boolean inLobby = user != null && user.isInLobby.get();

      // ---- settings watchdog ------------------------------------------------
      if (cfg.settingsTimeoutSec > 0
          && !p.settingsSeen
          && now - p.joinMs > cfg.settingsTimeoutSec * 1000L
          && inLobby) {
        p.addSignal(Signal.NO_SETTINGS);
        p.settingsSeen = true; // only signal once
      }

      // ---- ghost detection ---------------------------------------------------
      if (cfg.ghostKickAfterSec > 0 && inLobby) {
        long idle = now - p.lastActivityMs;
        int ghostWarnSec = Math.max(0, cfg.ghostKickAfterSec - 5);
        if (!p.ghostArmed && idle > ghostWarnSec * 1000L) {
          p.addSignal(Signal.GHOST);
          p.ghostArmed = true;
        }
        if (idle > cfg.ghostKickAfterSec * 1000L) {
          kickExpired(player, now - p.joinMs);
          AuthCoreServer.LOGGER.warn(
              false, "{} was kicked as a ghost client (no activity for {}s)", p.username, cfg.ghostKickAfterSec);
          continue;
        }
      }

      // ---- look-pattern bot detection ------------------------------------------
      // Periodically check look-change regularity (bots have machine-precision camera movement).
      if (cfg.lookPatternCheckIntervalSec > 0 && inLobby) {
        long checkIntervalMs = cfg.lookPatternCheckIntervalSec * 1000L;
        if (now - p.lastActivityMs < 5000L // only check recently active players
            && p.lookDeltas.size() >= 5
            && (p.lastLookCheckMs == 0L || now - p.lastLookCheckMs > checkIntervalMs)) {
          p.lastLookCheckMs = now;
          double score = p.lookPatternScore();
          int lookScore = (int) Math.round(score * 20);
          if (lookScore >= 10) {
            p.addSignal(Signal.LOOK_PATTERN);
            AuthCoreServer.LOGGER.debug(
                false,
                "{} | look-pattern score {}/20 (cv-based) - bot signal added",
                p.username,
                lookScore);
          }
        }
      }

      // ---- decision matrix -----------------------------------------------------
      if (inLobby) {
        if (p.risk >= cfg.riskKickThreshold) {
          AuthCoreServer.LOGGER.debug(
              false,
              "{} | risk {} >= kick threshold {} - kicking from lobby",
              p.username,
              p.risk,
              cfg.riskKickThreshold);
          SecurityLog.log(
              "RISK_KICK",
              p.username + " kicked at risk " + p.risk + " (signals: " + p.signals + ")");
          in.potenfyr.authcore.network.Webhook.sendEmbed(
              "AuthCore - Risk Kick",
              "**" + p.username + "** kicked at risk **" + p.risk + "** - signals: `" + p.signals + "`",
              0xE74C3C);
          kickExpired(player, now - p.joinMs);
          continue;
        }
        if (p.risk >= cfg.riskAlertThreshold && !p.notified) {
          p.notified = true;
          AuthCoreServer.LOGGER.debug(
              false,
              "{} | risk {} >= alert threshold {} - alert emitted",
              p.username,
              p.risk,
              cfg.riskAlertThreshold);
          SecurityLog.log(
              "RISK_ALERT", p.username + " reached risk " + p.risk + " (signals: " + p.signals + ")");
        }
      }
    }
  }

  // ------------------------------------------------------------------ identity

  /** ASCII-normalizes a name (NFKD + confusable map) for impersonation checks. */
  public static String normalizeName(String name) {
    String normalized = Normalizer.normalize(name, Normalizer.Form.NFKD);
    StringBuilder sb = new StringBuilder(normalized.length());
    for (int i = 0; i < normalized.length(); i++) {
      char c = normalized.charAt(i);
      if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
      Character mapped = CONFUSABLES.get(c);
      sb.append(mapped != null ? mapped : c);
    }
    return sb.toString().toLowerCase(Locale.ROOT);
  }

  /** Signals a confusable-name flag when the (normalized) name is close to a registered one. */
  public static void checkConfusableName(String username) {
    Config.Session.ClientGuardConfig cfg = config();
    if (cfg == null || !cfg.detectConfusableNames) return;
    String normalized = normalizeName(username);
    if (normalized.equalsIgnoreCase(username)) return; // nothing confusable

    // Build a normalized-name index from the cached DB list (5-min TTL).
    // With 100k+ users the index makes this O(L) per join instead of O(N*L).
    java.util.Set<String> registeredNormalized = CONFUSABLE_INDEX.computeIfAbsent(
        "index", k -> java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>()));
    if (registeredNormalized.isEmpty() || CONFUSABLE_INDEX_AT + 5 * 60_000L < System.currentTimeMillis()) {
      long now = System.currentTimeMillis();
      java.util.Set<String> fresh = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
      // Cap the index: a network with millions of registered names must not turn this detection
      // aid into a multi-hundred-megabyte cache. The first MAX_CONFUSABLE_NAMES names are enough
      // for lookalike detection; newer accounts simply are not covered by the index.
      int added = 0;
      for (String registered : in.potenfyr.authcore.util.Database.getRegisteredNames()) {
        if (registered == null) continue;
        if (added++ >= MAX_CONFUSABLE_NAMES) break;
        fresh.add(normalizeName(registered));
      }
      registeredNormalized.clear();
      registeredNormalized.addAll(fresh);
      CONFUSABLE_INDEX_AT = now;
    }

    // A normalized exact match catches Unicode substitutions (for example Cyrillic "е"
    // in place of ASCII "e"). Then generate all strings within edit distance 1 to catch
    // omitted/changed characters. Both paths are O(L), not O(N * L).
    if (registeredNormalized.contains(normalized)) {
      reportConfusableName(username);
      return;
    }
    for (String candidate : neighborsWithinDistance1(normalized)) {
      if (registeredNormalized.contains(candidate)) {
        reportConfusableName(username);
        return;
      }
    }
  }

  private static void reportConfusableName(String username) {
    SecurityLog.log(
        "NAME_CONFUSABLE",
        username + " looks like a registered confusable name (impersonation risk)");
    in.potenfyr.authcore.network.Webhook.sendEmbed(
        "AuthCore - Confusable Name",
        "**" + username + "** is confusable with a registered account.",
        0xE74C3C);
  }

  /** All strings within Levenshtein distance 1 of s (deletions + substitutions + insertions). */
  private static java.util.List<String> neighborsWithinDistance1(String s) {
    java.util.List<String> out = new java.util.ArrayList<>();
    if (s.isEmpty()) return out;
    int n = s.length();
    // deletions
    for (int i = 0; i < n; i++)
      out.add(s.substring(0, i) + s.substring(i + 1));
    // substitutions
    for (int i = 0; i < n; i++) {
      char c = s.charAt(i);
      for (char r = 'a'; r <= 'z'; r++) {
        if (r != c) out.add(s.substring(0, i) + r + s.substring(i + 1));
      }
      for (char r = '0'; r <= '9'; r++) {
        if (r != c) out.add(s.substring(0, i) + r + s.substring(i + 1));
      }
    }
    // insertions
    for (int i = 0; i <= n; i++) {
      for (char r = 'a'; r <= 'z'; r++)
        out.add(s.substring(0, i) + r + s.substring(i));
      for (char r = '0'; r <= '9'; r++)
        out.add(s.substring(0, i) + r + s.substring(i));
    }
    return out;
  }

  // ------------------------------------------------------------------ helpers

  private static Config.Session.ClientGuardConfig config() {
    if (AuthCoreServer.config == null) return null;
    return AuthCoreServer.config.session.clientGuard;
  }

  /** Common Cyrillic/Greek/Latin confusables. */
  private static final Map<Character, Character> CONFUSABLES =
      Map.ofEntries(
          Map.entry('а', 'a'), Map.entry('е', 'e'), Map.entry('о', 'o'), Map.entry('р', 'p'),
          Map.entry('с', 'c'), Map.entry('у', 'y'), Map.entry('х', 'x'), Map.entry('і', 'i'),
          Map.entry('ѕ', 's'), Map.entry('ј', 'j'), Map.entry('в', 'b'),
          Map.entry('к', 'k'), Map.entry('м', 'm'), Map.entry('н', 'h'), Map.entry('т', 't'),
          Map.entry('Α', 'A'), Map.entry('Ε', 'E'), Map.entry('Ο', 'O'), Map.entry('Ι', 'I'),
          Map.entry('ν', 'v'), Map.entry('ω', 'w'));
}
