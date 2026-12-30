import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

public class PermissionPreviewTest {
  public static void main(String[] args) throws Exception {
    var file = Files.createTempFile("authcore-permissions-", ".json");
    try {
      Files.writeString(file, """
          {"groups":{"private-role":{"nodes":[
            {"key":"legacy.commands.auth.getOnlinePlayers","value":false,
             "context":{"server":"private-server","legacy:authenticated":"true"},"expiry":123},
            {"key":"authcore.admin.listplayers","value":true},
            {"key":"private.staff","value":true,"context":{"legacy:online_account":["false"]}},
            {"key":"group.private","value":false,"context":{"legacy:authenticated":"false","authcore:authenticated":"true"}},
            {"key":"legacy.*","value":true},
            {"key":"private.other","value":true}
          ]}},"users":{"private-id":{"nodes":[
            {"key":"legacy.commands.register","value":true},
            {"key":"private.node","value":false,"context":{"legacy:online_account":["true","false"]}}
          ]}}}
          """);
      byte[] original = Files.readAllBytes(file);
      String report = PermissionPreview.preview(file, "legacy");
      if (!PermissionPreview.preview(file, "unrelated").contains("Review 0 rules."))
        throw new AssertionError("Mixed permission namespaces");
      if (!Arrays.equals(original, Files.readAllBytes(file)) || report.contains("private")
          || !report.contains("groups[0].nodes[0] DENY legacy.commands.auth.getonlineplayers -> authcore.admin.listPlayers [check command scope] [legacy:authenticated -> authcore:authenticated=true] [shared target]")
          || !report.contains("GRANT keep node [legacy:online_account -> authcore:online_account=false]")
          || !report.contains("nodes[3] DENY keep node [manual context review]")
          || !report.contains("nodes[4] GRANT manual permission review")
          || !report.contains("users[0].nodes[0] GRANT legacy.commands.register -> authcore.user.load")
          || !report.contains("nodes[1] DENY keep node [manual context review]")
          || !report.contains("Review 6 rules.")) throw new AssertionError("Incorrect preview");
      try (var gzip = new GZIPOutputStream(Files.newOutputStream(file))) {
        gzip.write(original);
      }
      if (!report.equals(PermissionPreview.preview(file, "legacy"))) throw new AssertionError("gzip differs");
      Files.writeString(file, "{\"groups\":{},\"users\":{\"private\":{\"nodes\":[{\"key\":\"legacy.*\",\"value\":\"false\"}]}}}");
      try {
        PermissionPreview.preview(file, "legacy");
        throw new AssertionError("Invalid permission value accepted");
      } catch (IllegalArgumentException expected) {
        System.out.println("LuckPerms permission preview passed");
      }
    } finally {
      Files.deleteIfExists(file);
    }
  }
}
