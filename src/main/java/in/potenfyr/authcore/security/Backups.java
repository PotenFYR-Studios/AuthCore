package in.potenfyr.authcore.security;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.util.Database;

/**
 * Shared backup/export logic used by the /authcore backup|export commands and the automated
 * backup scheduler.
 */
public final class Backups {

  private Backups() {}

  /** Copies the SQLite database to the backups folder (works for SQLite only). */
  public static Path backupSqlite() throws Exception {
    // Queued (write-behind) user rows must be in the database before it is copied/exported.
    in.potenfyr.authcore.models.User.flushWrites(10_000L);
    Path backupDir = AuthCoreServer.configPath.resolve("backups");
    Files.createDirectories(backupDir);
    String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date());
    // A raw copy can omit committed WAL pages. Publish only a complete SQLite snapshot.
    Path backup = Files.createTempFile(backupDir, "authcore-" + stamp + "-", ".db");
    try {
      synchronized (Database.monitor()) {
        if (!Database.connect() || Database.dialect != Database.Dialect.SQLITE)
          throw new java.sql.SQLException("SQLite database unavailable");
        try (var st = Database.connection.createStatement()) {
          st.execute("VACUUM INTO '" + backup.toAbsolutePath().toString().replace("'", "''") + "'");
        }
      }
      if (Files.size(backup) == 0) throw new java.io.IOException("Empty SQLite snapshot");
    } catch (Exception failure) {
      Files.deleteIfExists(backup);
      throw failure;
    }
    SecurityLog.log("DB_BACKUP", "Created " + backup);
    return backup;
  }

  /** Exports all users to a JSON file (works with every database backend). */
  public static Path exportUsersJson() throws Exception {
    // Queued (write-behind) user rows must be in the database before it is copied/exported.
    in.potenfyr.authcore.models.User.flushWrites(10_000L);
    // Read only exportable columns. Do not load password hashes into the live account cache.
    if (!Database.connect()) throw new java.sql.SQLException("Database unavailable");
    com.google.gson.JsonArray list = new com.google.gson.JsonArray();
    try (var query = Database.connection.prepareStatement(
        "SELECT uuid, username, email, nickname, mode, ipAddress, registeredMs, userCreatedMs, lockUntilMs,"
            + " CASE WHEN password IS NULL OR TRIM(password) = '' THEN 0 ELSE 1 END AS registered"
            + " FROM USERS ORDER BY username, uuid");
        var row = query.executeQuery()) {
      while (row.next()) {
        var id = java.util.UUID.fromString(row.getString("uuid"));
        var cached = in.potenfyr.authcore.models.User.getUser(id);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("uuid", id.toString());
        o.addProperty("username", row.getString("username"));
        o.addProperty("email", row.getString("email"));
        o.addProperty("nickname", row.getString("nickname"));
        o.addProperty("mode", row.getString("mode"));
        o.addProperty("ip", row.getString("ipAddress"));
        o.addProperty("country", cached == null ? null : cached.country.get());
        o.addProperty("registered", row.getInt("registered") != 0);
        o.addProperty("registeredAtMs", row.getLong("registeredMs"));
        o.addProperty("userCreatedMs", row.getLong("userCreatedMs"));
        o.addProperty("risk", cached == null ? 0 : cached.riskScore);
        o.addProperty("locked", row.getLong("lockUntilMs") > System.currentTimeMillis());
        list.add(o);
      }
    }

    Path backupDir = AuthCoreServer.configPath.resolve("backups");
    Files.createDirectories(backupDir);
    String stamp =
        new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date());
    Path out = Files.createTempFile(backupDir, "users-export-" + stamp + "-", ".json");
    Files.writeString(
        out, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(list));
    SecurityLog.log("DB_EXPORT", "Exported " + list.size() + " users to " + out);
    return out;
  }

  /** Runs the automated backup (if configured) and prunes old backups. */
  public static void runAutomaticBackup() {
    if (AuthCoreServer.config == null || AuthCoreServer.config.session.backup.intervalHours <= 0)
      return;

    try {
      if (Database.dialect == Database.Dialect.SQLITE) {
        backupSqlite();
      } else {
        exportUsersJson();
      }
      pruneBackups(AuthCoreServer.config.session.backup.keep);
    } catch (Exception err) {
      AuthCoreServer.LOGGER.error(false, "Automated backup failed:", err);
    }
  }

  /** Deletes the oldest backups beyond the configured keep count. */
  private static void pruneBackups(int keep) {
    if (keep <= 0) return;
    Path backupDir = AuthCoreServer.configPath.resolve("backups");
    if (!Files.isDirectory(backupDir)) return;

    try (Stream<Path> files = Files.list(backupDir)) {
      files
          // Both artifact kinds: the JSON exports (MySQL/PostgreSQL servers) were never pruned
          // and accumulated one file per backup interval forever.
          .filter(
              p -> {
                String name = p.getFileName().toString();
                return Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && name.matches("(authcore-|users-export-)[0-9_-]+[.](db|json)");
              })
          .sorted(Comparator.comparingLong(Backups::lastModified).reversed())
          .skip(keep)
          .forEach(
              p -> {
                try {
                  Files.deleteIfExists(p);
                  AuthCoreServer.LOGGER.debug(true, "Pruned old backup: {}", p.getFileName());
                } catch (Exception ignored) {
                  // best effort
                }
              });
    } catch (Exception ignored) {
      // best effort
    }
  }

  private static long lastModified(Path p) {
    try {
      return Files.getLastModifiedTime(p).toMillis();
    } catch (Exception e) {
      return 0;
    }
  }
}
