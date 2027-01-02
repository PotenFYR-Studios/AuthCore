import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.*;

/** Read-only policy preview for a stopped AuthCore SQLite snapshot. */
class Setup {
  public static void main(String[] args) throws Exception {
    if (args.length != 1) throw new IllegalArgumentException("Expected an AuthCore SQLite snapshot");
    var input = new Scanner(System.in);
    System.out.println("Choose premium, hybrid, online-hybrid or proxy");
    String profile = input.nextLine().strip();
    boolean proxy = profile.equals("proxy");
    boolean mixed = profile.equals("hybrid") || profile.equals("online-hybrid");
    boolean online = profile.equals("premium") || profile.equals("online-hybrid");
    if (!proxy && !mixed && !online) throw new IllegalArgumentException("Unknown profile");
    boolean real = online;
    if (profile.equals("hybrid")) {
      System.out.println("Use Mojang UUIDs for verified players? Type yes or no");
      real = switch (input.nextLine().strip()) {
        case "yes" -> true;
        case "no" -> false;
        default -> throw new IllegalArgumentException("Expected yes or no");
      };
    }
    System.out.println("Preview only. No files changed.");
    System.out.println("server.properties online-mode=" + online);
    if (mixed && online) System.out.println("server.properties enforce-secure-profile=false");
    System.out.println("session.proxy-support.enabled=" + proxy);
    if (proxy) System.out.println("Restrict backend access and configure trusted-proxies before use.");
    System.out.println("session.online-players=" + (proxy ? "disable" : "auth"));
    System.out.println("session.offline-players=" + (proxy ? "server" : mixed ? "password" : "disable"));
    System.out.println("session.mojang-auth=[" + (mixed || online ? "session" : "none") + "]");
    System.out.println("session.authentication.premium-real-uuid=" + real);
    var names = new HashSet<String>();
    int review = 0;
    try (var db = DriverManager.getConnection("jdbc:sqlite:" + Path.of(args[0]).toRealPath().toUri() + "?mode=ro");
         var stmt = db.createStatement();
         var rows = stmt.executeQuery("SELECT username,uuid,mode FROM USERS ORDER BY username")) {
      while (rows.next()) {
        String name = rows.getString(1);
        UUID stored = UUID.fromString(rows.getString(2));
        String reason;
        if (name == null || !name.matches("[.A-Za-z0-9_]{1,17}")) reason = "invalid name";
        else if (!names.add(name.toLowerCase(Locale.ROOT))) reason = "case collision";
        else if (proxy || name.startsWith(".")) reason = "verify provider UUID";
        else {
          boolean premium = "online-mode".equals(rows.getString(3));
          UUID offline = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
          if (online && !mixed && !premium) reason = "password player excluded";
          else if (premium && real) {
            if (stored.version() == 4) continue;
            reason = "verify Mojang UUID and migrate saves";
          } else {
            if (stored.equals(offline)) continue;
            reason = "compare offline UUID " + offline;
          }
        }
        review++;
        System.out.println("Review " + stored + " " + reason);
      }
    }
    System.out.println("Review count " + review + ". Verify external world and role data separately.");
    if (review != 0) System.exit(2);
  }
}
