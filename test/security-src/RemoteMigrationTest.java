import in.potenfyr.authcore.util.PlayerEntryImporter;
import in.potenfyr.authcore.security.Encrypter;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.UUID;

/** Run only against disposable local MySQL and PostgreSQL services. */
public final class RemoteMigrationTest {
  private static void check(boolean passed) {
    if (!passed) throw new AssertionError("Database rehearsal failed");
  }

  public static void main(String[] args) throws Exception {
    boolean mysql = args[0].equals("mysql");
    String url = mysql ? "jdbc:mysql://127.0.0.1:33306/lab" : "jdbc:postgresql://127.0.0.1:35432/postgres";
    String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    String table = "fixture_" + suffix;
    String reader = "reader_" + suffix;
    String role = mysql ? "'" + reader + "'@'%'" : reader;
    String secret = UUID.randomUUID().toString();
    String hash = Encrypter.hash("bcrypt", "SyntheticFixture42!");
    String json = """
        {"data_version":1,"password":"%s","registration_date":"2026-12-01T00:00:00Z","online_account":"FALSE","last_ip":"192.0.2.12"}
        """.formatted(hash);
    String id = UUID.nameUUIDFromBytes("OfflinePlayer:Sample".getBytes(StandardCharsets.UTF_8)).toString();
    try (var admin = DriverManager.getConnection(url, mysql ? "root" : "postgres", System.getenv("LAB_PASSWORD"));
         var setup = admin.createStatement()) {
      System.out.println(admin.getMetaData().getDatabaseProductName() + " " + admin.getMetaData().getDatabaseProductVersion());
      setup.execute("CREATE TABLE " + table + " (username VARCHAR(64), username_lower VARCHAR(64), uuid VARCHAR(36), data TEXT)");
      try (var insert = admin.prepareStatement("INSERT INTO " + table + " VALUES (?,?,?,?)")) {
        insert.setString(1, "Sample");
        insert.setString(2, "sample");
        insert.setString(3, id);
        insert.setString(4, json);
        insert.executeUpdate();
        insert.setString(1, "Official");
        insert.setString(2, "official");
        insert.setString(3, UUID.randomUUID().toString());
        insert.setString(4, json.replace(hash, "").replace("FALSE", "TRUE"));
        insert.executeUpdate();
      }
      setup.execute("CREATE USER " + role + (mysql ? " IDENTIFIED BY '" : " PASSWORD '") + secret + "'");
      setup.execute("GRANT SELECT ON " + table + " TO " + role);
      try (var source = DriverManager.getConnection(url, reader, secret);
           var target = DriverManager.getConnection("jdbc:sqlite::memory:");
           var sql = target.createStatement()) {
        try (var probe = source.createStatement()) {
          try {
            probe.executeUpdate("UPDATE " + table + " SET username=username WHERE 1=0");
            throw new AssertionError("Reader has write access");
          } catch (SQLException denied) {
            check("42501".equals(denied.getSQLState()) || denied.getErrorCode() == 1142);
          }
        }
        source.setReadOnly(true);
        var importer = new PlayerEntryImporter();
        importer.readSql(source, table);
        check(importer.ready() && !importer.report().contains(hash));
        sql.execute("CREATE TABLE USERS(uuid TEXT PRIMARY KEY, username, mode, password, passwordEncryption, registeredMs, userCreatedMs)");
        sql.execute("CREATE TRIGGER stop BEFORE INSERT ON USERS WHEN (SELECT count(*) FROM USERS)=1 BEGIN SELECT RAISE(ABORT,'test'); END");
        try {
          importer.apply(target);
          throw new AssertionError("Expected rollback");
        } catch (SQLException expected) {
          try (var count = sql.executeQuery("SELECT count(*) FROM USERS")) {
            check(count.next() && count.getInt(1) == 0);
          }
        }
        sql.execute("DROP TRIGGER stop");
        check(importer.apply(target) == 2);
        var replay = new PlayerEntryImporter();
        replay.readSql(source, table);
        check(replay.apply(target) == 0);
        try (var stored = sql.executeQuery("SELECT password,passwordEncryption FROM USERS WHERE username='Sample'")) {
          check(stored.next() && Encrypter.verify("SyntheticFixture42!", stored.getString(1), stored.getString(2)));
        }
        try (var rows = setup.executeQuery("SELECT username,uuid,data FROM " + table + " ORDER BY username")) {
          check(rows.next() && rows.getString(1).equals("Official"));
          check(rows.next() && rows.getString(2).equals(id) && rows.getString(3).equals(json) && !rows.next());
        }
        System.out.println("PASS SELECT-only source, preview, rollback, retry, replay, verifier and source preservation");
      } finally {
        setup.execute("DROP TABLE " + table);
        setup.execute("DROP USER " + role);
      }
    }
  }
}
