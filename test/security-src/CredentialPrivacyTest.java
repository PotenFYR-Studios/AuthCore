import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.api.AuthCoreApi;
import in.potenfyr.authcore.network.McApiManager.NameStatus;
import in.potenfyr.authcore.compat.Compat;
import in.potenfyr.authcore.models.Lobby;
import in.potenfyr.authcore.models.User;
import in.potenfyr.authcore.util.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;

/** Standalone host test with synthetic account fields and in-memory SQLite. */
public final class CredentialPrivacyTest {
  private static final String MARKER = "SyntheticPrivateField";

  private static void check(boolean condition, String failure) {
    if (!condition) throw new AssertionError(failure);
  }

  public static void main(String[] args) throws Exception {
    checkDispatcher();
    var user = new User(UUID.randomUUID(), "TestPlayer", 1L, false);
    check(!AuthCoreServer.config.session.authentication.onlineModeHybrid, "Vanilla online login by default");
    check(AuthCoreServer.config.session.authentication.allowOfflinePlayers, "Offline access by default");
    check(NameStatus.fromStatus(404) == NameStatus.AVAILABLE, "Absent profile");
    check(NameStatus.fromStatus(200) == NameStatus.RESERVED, "Existing profile");
    for (int code : new int[] {204, 301, 403, 429, 503})
      check(NameStatus.fromStatus(code) == NameStatus.UNAVAILABLE, "Uncertain name lookup");
    user.lastAuthenticatedMs = System.currentTimeMillis();
    check(!AuthCoreApi.isAuthenticated(user.uuid), "Cached session must not grant staff access");
    user.isActive = true;
    check(!AuthCoreApi.isAuthenticated(user.uuid), "Joining is not login");
    user.isActive = false;
    user.geoIpData = com.google.gson.JsonParser.parseString("{\"org\":null,\"CountryName\":null}").getAsJsonObject();
    check(!user.isProxy.get() && user.country.get() == null, "Missing GeoIP fields");
    user.geoIpData.addProperty("org", "VPN");
    check(user.isProxy.get(), "GeoIP organization case");
    var action = in.potenfyr.authcore.network.WebPanel.class.getDeclaredMethod("action", String.class);
    action.setAccessible(true);
    for (String request : new String[] {"{\"action\":null}", "{\"action\":\"delete\",\"uuid\":[]}",
        "{\"action\":\"set-password\",\"value\":true}"}) {
      var response = (com.google.gson.JsonObject) action.invoke(null, request);
      check(!response.get("success").getAsBoolean(), "Malformed panel action accepted");
    }
    user.email = MARKER + "@example.invalid";
    user.authSecret = MARKER + "Totp";
    user.recoveryCodes = MARKER + "Recovery";
    var messages = AuthCoreServer.messages;
    var prompt = Lobby.class.getDeclaredMethod("authButtonArgs", User.class);
    prompt.setAccessible(true);
    for (boolean registered : new boolean[] {false, true}) {
      user.password = registered ? MARKER + "StoredHash" : null;
      String prefix = registered ? "/login " : "/register ";
      var button = registered ? messages.promptUserLobbyLoginButton : messages.promptUserLobbyRegisterButton;
      var retry = registered ? messages.promptUserWrongPassword : messages.promptUserNotRegistered;
      var reminder = registered ? messages.promptUserLoginCommandReminderInterval
          : messages.promptUserRegisterCommandReminderInterval;
      for (var template : java.util.List.of(button, retry, reminder))
        check(prefix.equals(template.message.clickCommand), "Suggestion must contain only a command prefix");
      Object[] values = (Object[]) prompt.invoke(null, user);
      String usage = prefix + "<password>" + (registered ? "" : " <confirm>");
      check(usage.equals(values[0]) && "".equals(values[1]), "Default lobby usage");
      for (String text : java.util.List.of(button.message.text, button.actionBar.text))
        check(!String.format(text, values).contains(MARKER), "Private field in lobby prompt");
      check(String.format(button.actionBar.text, values).contains(usage), "Missing lobby usage");

      // Inspect the outgoing suggestion only. Client-side history is outside this test.
      var event = Compat.withClickCommand(Compat.text(button.message.text), button.message.clickCommand)
          .getStyle().getClickEvent();
      check(event != null, "Missing suggestion");
      boolean modern = event.getClass().isRecord();
      // Modern action() initializes the game registries. The record type identifies the action.
      boolean suggests = modern ? event.getClass().getSimpleName().equals("SuggestCommand")
          : ((Enum<?>) event.getClass().getMethod("getAction").invoke(event)).name().equals("SUGGEST_COMMAND");
      var command = event.getClass().getMethod(modern ? "command" : "getValue").invoke(event);
      check(suggests && prefix.equals(command),
          "Login and registration must only suggest an empty command prefix");
    }

    try (var db = DriverManager.getConnection("jdbc:sqlite::memory:");
        var statement = db.createStatement()) {
      Database.connection = db;
      statement.execute("CREATE TABLE LOGIN_HISTORY(uuid,username,ip,country,mode,result,riskScore,ts)");
      for (String outcome : new String[] {"failed", "success"})
        User.logLogin(user, "192.0.2.1", "ZZ", outcome, 0);
      var history = User.fetchLoginHistory(user.uuid, 10);
      check(history.size() == 2 && !history.toString().contains(MARKER), "Login history output");
      try (var rows = statement.executeQuery("SELECT * FROM LOGIN_HISTORY")) {
        int count = 0;
        while (rows.next()) {
          count++;
          for (int i = 1; i <= rows.getMetaData().getColumnCount(); i++)
            check(!rows.getString(i).contains(MARKER), "Private field in login history");
        }
        check(count == 2, "Both history entries must be retained");
      }
    } finally {
      Database.connection = null;
    }

    // These call sites normally require a live player or SMTP. Check their arguments offline.
    Path src = Path.of(args[0], "src/main/java/in/potenfyr/authcore");
    check(Files.readString(src.resolve("command/Account.java"))
        .contains("SecurityLog.log(\"EMAIL_SET\", username)"), "Email change audit arguments");
    check(Files.readString(src.resolve("command/Login.java"))
        .contains("SecurityLog.log(\"EMAIL_OTP_SENT\", username)"), "OTP audit arguments");
    check(Files.readString(src.resolve("network/EmailSender.java"))
        .contains("LOGGER.debug(null, \"Failed to send email:\", err)"), "Mail diagnostic arguments");
    System.out.println("CredentialPrivacyTest passed");
  }

  // Match descriptors against the loader's actual game classes without starting a game server.
  private static void checkDispatcher() throws Exception {
    int matches = 0;
    for (String suffix : new String[] {"Source", "Int", ""}) {
      Class<?> mixin = Class.forName("in.potenfyr.authcore.mixin.CommandManager" + suffix + "Mixin");
      for (var hook : mixin.getDeclaredMethods()) {
        var inject = hook.getAnnotation(org.spongepowered.asm.mixin.injection.Inject.class);
        if (inject == null) continue;
        for (var method : net.minecraft.commands.Commands.class.getDeclaredMethods()) {
          String signature = method.getName() + java.lang.invoke.MethodType.methodType(
              method.getReturnType(), method.getParameterTypes()).descriptorString();
          if (!java.util.Arrays.asList(inject.method()).contains(signature)) continue;
          check(java.lang.reflect.Modifier.isStatic(method.getModifiers())
              == java.lang.reflect.Modifier.isStatic(hook.getModifiers()), "Wrong dispatcher static binding");
          var args = hook.getParameterTypes();
          check(java.util.Arrays.equals(java.util.Arrays.copyOf(args, args.length - 1),
              method.getParameterTypes()), "Wrong dispatcher parameters");
          check(args[args.length - 1] == (method.getReturnType() == void.class
              ? org.spongepowered.asm.mixin.injection.callback.CallbackInfo.class
              : org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable.class),
              "Wrong dispatcher callback");
          matches++;
        }
      }
    }
    check(matches == 1, "Expected exactly one matching command dispatcher injection, got " + matches);
  }
}
