import java.sql.DriverManager;
import java.util.jar.JarFile;

/** Run with only the packaged Forge jar on the classpath, without Gradle's dependencies. */
public final class LegacyForgeJarTest {
  public static void main(String[] args) throws Exception {
    try (var jar = new JarFile(args[0])) {
      if (jar.isMultiRelease()) throw new AssertionError("Expected a flat Java 17 jar");
      if (jar.stream().anyMatch(e -> e.getName().endsWith(".jar")
          || e.getName().equals("META-INF/jarjar/metadata.json"))) {
        throw new AssertionError("Legacy Forge cannot load nested libraries");
      }
    }
    Class.forName("in.potenfyr.authcore.libs.org.spongepowered.configurate.ConfigurationNode");
    DriverManager.getDriver("jdbc:mysql://localhost/test");
    DriverManager.getDriver("jdbc:postgresql://localhost/test");
    try (var db = DriverManager.getConnection("jdbc:sqlite::memory:");
         var query = db.createStatement();
         var rows = query.executeQuery("SELECT 1")) {
      if (!rows.next() || rows.getInt(1) != 1) throw new AssertionError("SQLite failed");
    }
  }
}
