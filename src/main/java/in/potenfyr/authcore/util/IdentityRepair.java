package in.potenfyr.authcore.util;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

/** Move one unambiguous account and its authentication history, or roll back together. */
public final class IdentityRepair {
  private IdentityRepair() {}

  public static void move(Connection db, String name, UUID from, UUID to) throws SQLException {
    if (from.equals(to) || !db.getAutoCommit()) throw new SQLException("Invalid repair");
    db.setAutoCommit(false);
    try {
      try (var lookup = db.prepareStatement(
          "SELECT uuid FROM USERS WHERE LOWER(username)=LOWER(?) OR uuid=?")) {
        lookup.setString(1, name);
        lookup.setString(2, to.toString());
        try (var rows = lookup.executeQuery()) {
          if (!rows.next() || !from.toString().equals(rows.getString(1)) || rows.next())
            throw new SQLException("Missing or ambiguous identity");
        }
      }
      for (String table : new String[] {"USERS", "PASSWORD_HISTORY", "LOGIN_HISTORY"}) {
        try (var update = db.prepareStatement("UPDATE " + table + " SET uuid=? WHERE uuid=?")) {
          update.setString(1, to.toString());
          update.setString(2, from.toString());
          if (update.executeUpdate() != 1 && table.equals("USERS")) throw new SQLException("Stale account");
        }
      }
      db.commit();
    } catch (SQLException | RuntimeException failure) {
      db.rollback();
      throw failure;
    } finally {
      db.setAutoCommit(true);
    }
  }

  /** Offline operator tool. Restrict manual changes to the canonical offline UUID. */
  public static void main(String[] args) throws Exception {
    if ((args.length != 3 && args.length != 4) || !args[1].matches("[a-zA-Z0-9_]{1,16}")
        || (args.length == 4 && !args[3].equals("--confirm")))
      throw new IllegalArgumentException("database username stored-uuid [--confirm]");
    UUID old = UUID.fromString(args[2]);
    UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + args[1]).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    String path = "jdbc:sqlite:" + Path.of(args[0]).toRealPath().toUri();
    try (var db = DriverManager.getConnection(path + (args.length == 3 ? "?mode=ro" : "?mode=rw"));
         var query = db.prepareStatement("SELECT username FROM USERS WHERE uuid=? AND mode='offline-mode'"
             + " AND password IS NOT NULL AND password<>''")) {
      query.setString(1, old.toString());
      try (var rows = query.executeQuery()) {
        if (!rows.next() || !args[1].equals(rows.getString(1)) || old.equals(id))
          throw new IllegalArgumentException("No matching offline account requiring repair");
      }
      System.out.println(args[1] + " " + old + " -> " + id);
      if (args.length == 4) {
        move(db, args[1], old, id);
        System.out.println("Repaired");
      }
    }
  }
}
