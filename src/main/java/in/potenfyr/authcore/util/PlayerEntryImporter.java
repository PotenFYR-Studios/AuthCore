package in.potenfyr.authcore.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.ZonedDateTime;
import java.util.*;

/** Offline staging tool for PlayerEntryV1 snapshots. No live User cache or session writes. */
public final class PlayerEntryImporter {
  private record Account(UUID id, String name, String mode, String hash, String algorithm, long created) {}

  private final List<Account> accounts = new ArrayList<>();
  private final Set<UUID> ids = new HashSet<>();
  private final Set<String> names = new HashSet<>();
  private final List<String> review = new ArrayList<>();

  public List<String> reviewQueue() {
    return List.copyOf(review);
  }

  private int rows, premium, collisions, forced, recovery, invalid;

  public void read(String name, String lower, String uuid, String data) {
    rows++;
    int prior = accounts.size(), duplicates = collisions, overrides = forced;
    try {
      if (!name.matches("[A-Za-z0-9_]{1,16}") || !name.toLowerCase(Locale.ROOT).equals(lower))
        throw new IllegalArgumentException();
      UUID id = UUID.fromString(uuid);
      if (!id.toString().equalsIgnoreCase(uuid)) throw new IllegalArgumentException();
      if (!names.add(lower) | !ids.add(id)) collisions++;
      JsonObject entry = JsonParser.parseString(data).getAsJsonObject();
      if (!entry.get("data_version").toString().equals("1")) throw new IllegalArgumentException();
      if (entry.has("forced_uuid") && !entry.get("forced_uuid").isJsonNull()) forced++;
      String mode = entry.get("online_account").getAsString();
      String hash = entry.get("password").getAsString();
      long created = ZonedDateTime.parse(entry.get("registration_date").getAsString()).toInstant().toEpochMilli();
      String algorithm = null;
      if ("TRUE".equals(mode)) {
        premium++;
        if (id.version() != 4 || !hash.isEmpty()) { recovery++; return; }
      } else {
        UUID offline = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        if (!"FALSE".equals(mode) || !offline.equals(id)) { recovery++; return; }
        if (hash.matches("[$]2[aby][$]12[$][./A-Za-z0-9]{53}")) algorithm = "bcrypt";
        else if (hash.matches("[$]argon2i[$]v=19[$]m=65536,t=10,p=1[$][A-Za-z0-9+/]{22}[$][A-Za-z0-9+/]{43}"))
          algorithm = "argon2i";
        else { recovery++; return; }
      }
      accounts.add(new Account(id, name, algorithm == null ? "online-mode" : "offline-mode",
          algorithm == null ? null : hash, algorithm, created));
    } catch (RuntimeException malformed) {
      invalid++;
    } finally {
      if (prior == accounts.size() || collisions != duplicates || forced != overrides) {
        String key = name != null && name.matches("[A-Za-z0-9_]{1,16}") ? name : "[invalid name]";
        review.add("row=" + rows + " account=" + key + " review="
            + (collisions != duplicates ? "collision" : forced != overrides ? "forced-id" : "recovery"));
      }
    }
  }

  public void readSql(Connection source, String table) throws SQLException {
    if (!table.matches("[A-Za-z_][A-Za-z_0-9]*")) throw new IllegalArgumentException();
    try (var statement = source.createStatement();
         var result = statement.executeQuery("SELECT username, username_lower, uuid, data FROM " + table)) {
      while (result.next()) read(result.getString(1), result.getString(2), result.getString(3), result.getString(4));
    }
  }

  public void readMongo(Path export) throws java.io.IOException {
    try (var input = Files.newBufferedReader(export)) {
      for (String line; (line = input.readLine()) != null; ) {
        var doc = JsonParser.parseString(line).getAsJsonObject();
        read(doc.get("username").getAsString(), doc.get("username_lower").getAsString(),
            doc.get("uuid").getAsString(), doc.get("data").getAsString());
      }
    }
  }

  public boolean ready() {
    return rows > 0 && accounts.size() == rows && collisions == 0 && forced == 0;
  }

  public String report() {
    return "rows=" + rows + " onlineFlags=" + premium + " collisions=" + collisions
        + " forcedIds=" + forced + " recovery=" + recovery + " malformedOrLegacy=" + invalid
        + " ready=" + ready();
  }

  /** Only an empty AuthCore SQLite target or an exact replay is accepted. */
  public int apply(Connection target) throws SQLException {
    if (!ready() || !target.getAutoCommit() || !target.getMetaData().getDatabaseProductName().equals("SQLite"))
      throw new IllegalStateException();
    target.setAutoCommit(false);
    try (var statement = target.createStatement()) {
      statement.execute("CREATE TABLE IF NOT EXISTS AUTHCORE_IMPORT (uuid TEXT PRIMARY KEY)");
      int existing;
      try (var count = statement.executeQuery("SELECT count(*) FROM USERS")) {
        count.next();
        existing = count.getInt(1);
      }
      if (existing != 0 && existing != rows) throw new SQLException();
      try (var find = target.prepareStatement("SELECT 1 FROM USERS JOIN AUTHCORE_IMPORT USING(uuid) "
               + "WHERE uuid=? AND username=? AND mode=? AND password IS ? AND passwordEncryption IS ? AND registeredMs=?");
           var insert = target.prepareStatement("INSERT INTO USERS "
               + "(uuid,username,mode,password,passwordEncryption,registeredMs,userCreatedMs) VALUES (?,?,?,?,?,?,?)");
           var ledger = target.prepareStatement("INSERT INTO AUTHCORE_IMPORT VALUES (?)")) {
        for (var account : accounts) {
          var query = existing == 0 ? insert : find;
          query.setString(1, account.id.toString());
          query.setString(2, account.name);
          query.setString(3, account.mode);
          query.setString(4, account.hash);
          query.setString(5, account.algorithm);
          query.setLong(6, account.created);
          if (existing != 0) {
            try (var match = find.executeQuery()) {
              if (!match.next()) throw new SQLException();
            }
          } else {
            insert.setLong(7, account.created);
            insert.executeUpdate();
            ledger.setString(1, account.id.toString());
            ledger.executeUpdate();
          }
        }
      }
      target.commit();
      return rows - existing;
    } catch (SQLException | RuntimeException failure) {
      target.rollback();
      throw failure;
    } finally {
      target.setAutoCommit(true);
    }
  }

  public static void main(String[] args) {
    try {
      if (args.length != 1 && args.length != 3 || args.length == 3 && !"--apply".equals(args[1]))
        throw new IllegalArgumentException();
      String source = Objects.requireNonNull(System.getenv("AUTHCORE_IMPORT_SOURCE"));
      PlayerEntryImporter importer = new PlayerEntryImporter();
      if ("mongo-export".equals(args[0])) importer.readMongo(Path.of(source));
      else {
        boolean remote = source.startsWith("jdbc:mysql://") || source.startsWith("jdbc:postgresql://");
        try (Connection db = remote
            ? DriverManager.getConnection(source, System.getenv("AUTHCORE_IMPORT_USER"), System.getenv("AUTHCORE_IMPORT_PASSWORD"))
            : DriverManager.getConnection("jdbc:sqlite:" + Path.of(source).toRealPath().toUri() + "?mode=ro")) {
          if (remote) db.setReadOnly(true);
          importer.readSql(db, args[0]);
        }
      }
      System.out.println(importer.report());
      if (!importer.ready()) {
        importer.reviewQueue().forEach(System.err::println);
        System.exit(2);
      }
      if (args.length == 3) {
        Path target = Path.of(args[2]).toRealPath();
        if (!source.startsWith("jdbc:") && Files.isSameFile(target, Path.of(source))) throw new IllegalArgumentException();
        try (var db = DriverManager.getConnection("jdbc:sqlite:" + target.toUri() + "?mode=rw")) {
          System.out.println("Inserted=" + importer.apply(db));
        }
      }
    } catch (Exception failure) {
      System.err.println("Migration stopped. Check the snapshot, permissions and empty staging database. "
          + failure.getClass().getSimpleName());
      System.exit(1);
    }
  }
}
