import in.potenfyr.authcore.models.Lobby;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.StaticAction;

/** Standalone test for dialog-capable mapped classpaths. No client or server is started. */
public final class DialogPrivacyTest {
  public static void main(String[] args) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    var help = Class.forName(Lobby.class.getName() + "$AuthNotice")
        .getDeclaredMethod("help", String.class, String.class);
    help.setAccessible(true);
    var button = (ActionButton) help.invoke(null, "Privacy tips", "Synthetic guidance");
    var action = (StaticAction) button.action().orElseThrow();
    var open = (ClickEvent.ShowDialog) action.value();
    var notice = (NoticeDialog) open.dialog().value();
    var page = notice.common();
    if (!page.inputs().isEmpty() || !page.canCloseWithEscape() || page.pause())
      throw new AssertionError("Help must be dismissible and have no inputs");
    if (notice.action().action().isPresent())
      throw new AssertionError("Done must not submit a command or response");
    System.out.println("DialogPrivacyTest passed");
  }
}
