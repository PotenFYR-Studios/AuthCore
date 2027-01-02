package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.models.Lobby;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.DeOpCommands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sees {@code /deop} for a player whose operator status the limbo already took away. Vanilla skips
 * {@code PlayerList.deop} for a target that is no operator at that moment, so {@link
 * PlayerListOpMixin} never fires and the unlock would hand the status back.
 */
/*? if fabric {*/
@net.fabricmc.api.Environment(net.fabricmc.api.EnvType.SERVER)
/*?}*/
@Mixin(DeOpCommands.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class DeOpCommandsMixin {

  @Inject(
      method = "deopPlayers(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;)I",
      at = @At("HEAD"),
      require = 0)
  private static void authCore$trackDeopCommand(
      CommandSourceStack source, java.util.Collection<?> targets, CallbackInfoReturnable<Integer> cir) {
    for (Object profile : targets) Lobby.trackAdminDeop(profile);
  }
}
