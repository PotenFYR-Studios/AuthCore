import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Read-only LuckPerms export review. Never print holder names or arbitrary data from the export. */
public class PermissionPreview {
  private static final Map<String, String> COMMANDS = Map.ofEntries(
      Map.entry("login", "user.login"),
      Map.entry("logout", "user.logout"),
      Map.entry("register", "user.load"),
      Map.entry("account.changepassword", "user.changepassword"),
      Map.entry("account.unregister", "user.unregister"),
      Map.entry("account.online", "user.setmode"),
      Map.entry("auth.getonlineplayers", "admin.listPlayers"),
      Map.entry("auth.list", "admin.listPlayers"),
      Map.entry("auth.getplayerinfo", "admin.whoisUsername"),
      Map.entry("auth.getuuid", "admin.whoisUsername"),
      Map.entry("auth.markasoffline", "admin.setOfflineModePlayer"),
      Map.entry("auth.markasonline", "admin.setOnlineModePlayer"),
      Map.entry("auth.register", "admin.invite"),
      Map.entry("auth.reload", "admin.reload"),
      Map.entry("auth.remove", "admin.deleteplayer"),
      Map.entry("auth.setspawn", "admin.setSpawnLocation"),
      Map.entry("auth.update", "admin.setPlayerPassword"));

  public static void main(String[] args) {
    if (args.length != 2) {
      System.err.println("Usage: PermissionPreview <luckperms.json[.gz]> <source-namespace>");
      System.exit(2);
    }
    try {
      System.out.print(preview(Path.of(args[0]), args[1]));
    } catch (IOException | RuntimeException invalid) {
      System.err.println("Cannot read LuckPerms export. Check format and 32 MiB expanded limit.");
      System.exit(1);
    }
  }

  static String preview(Path path, String namespace) throws IOException {
    if (!namespace.matches("[a-z0-9_-]{1,64}") || namespace.equals("authcore"))
      throw new IllegalArgumentException();
    String prefix = namespace + ".commands.";
    int limit = 32 * 1024 * 1024;
    JsonObject root;
    try (var raw = new BufferedInputStream(Files.newInputStream(path))) {
      raw.mark(2);
      boolean gzip = raw.read() == 31 && raw.read() == 139;
      raw.reset();
      try (InputStream in = gzip ? new GZIPInputStream(raw) : raw) {
        byte[] bytes = in.readNBytes(limit + 1);
        if (bytes.length > limit) throw new IOException();
        root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
      }
    }
    StringBuilder report = new StringBuilder();
    int affected = 0;
    for (String section : List.of("groups", "users")) {
      int index = 0;
      for (var holder : root.getAsJsonObject(section).entrySet()) {
        var nodes = holder.getValue().getAsJsonObject().getAsJsonArray("nodes");
        Map<String, Integer> targets = new HashMap<>();
        for (JsonElement entry : nodes) {
          String key = key(entry.getAsJsonObject());
          targets.merge(target(key, prefix).toLowerCase(Locale.ROOT), 1, Integer::sum);
        }
        for (int i = 0; i < nodes.size(); i++) {
          JsonObject node = nodes.get(i).getAsJsonObject();
          String key = key(node);
          String dest = target(key, prefix);
          boolean legacy = key.startsWith(namespace + ".");
          boolean mapped = !key.equals(dest);
          StringBuilder changes = new StringBuilder();
          if (legacy) changes.append(mapped ? key + " -> " + dest : "manual permission review");
          if (mapped && (dest.startsWith("authcore.admin.") || dest.endsWith(".setmode")))
            changes.append(" [check command scope]");
          JsonObject contexts = node.has("context") ? node.getAsJsonObject("context") : new JsonObject();
          for (var context : contexts.entrySet()) {
            String name = context.getKey();
            if (!name.startsWith(namespace + ":")) continue;
            String replacement = "authcore:" + name.substring(namespace.length() + 1);
            JsonElement value = context.getValue();
            if (value.isJsonArray() && value.getAsJsonArray().size() == 1)
              value = value.getAsJsonArray().get(0);
            if (!List.of("authcore:authenticated", "authcore:online_account").contains(replacement)
                || contexts.has(replacement) || !value.isJsonPrimitive()
                || !List.of("true", "false").contains(value.getAsString())) {
              changes.append(" [manual context review]");
            } else {
              changes.append(" [").append(name).append(" -> ").append(replacement)
                  .append('=').append(value.getAsString()).append(']');
            }
          }
          if (changes.isEmpty()) continue;
          if (targets.get(dest.toLowerCase(Locale.ROOT)) > 1) changes.append(" [shared target]");
          if (!node.getAsJsonPrimitive("value").isBoolean()) throw new IllegalArgumentException();
          report.append(section).append('[').append(index).append("].nodes[").append(i)
              .append(node.get("value").getAsBoolean() ? "] GRANT " : "] DENY ")
              .append(legacy ? "" : "keep node").append(changes).append('\n');
          affected++;
        }
        index++;
      }
    }
    return report.append("Review ").append(affected).append(" rules. No changes made.\n").toString();
  }

  private static String key(JsonObject node) {
    var key = node.getAsJsonPrimitive("key");
    if (!key.isString() || key.getAsString().isBlank()) throw new IllegalArgumentException();
    return key.getAsString().toLowerCase(Locale.ROOT);
  }

  private static String target(String key, String prefix) {
    if (!key.startsWith(prefix)) return key;
    String command = COMMANDS.get(key.substring(prefix.length()));
    return command == null ? key : "authcore." + command;
  }
}
