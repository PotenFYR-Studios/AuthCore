package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.command.CommandTree;
/*? if fabric {*/
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
/*?}*/
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lobby command restriction for Minecraft 1.16.5 - 1.18.2, where
 * {@code CommandManager.execute(ServerCommandSource, String)} returns {@code int}.
 */
/*? if fabric {*/
@Environment(EnvType.SERVER)
/*?}*/
@Mixin(net.minecraft.commands.Commands.class)
public abstract class CommandManagerSourceMixin {

/*? if < 1.19 {*/
/*  @Inject(
      method = "performCommand(Lnet/minecraft/commands/CommandSourceStack;Ljava/lang/String;)I",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$restrictCommands(
      CommandSourceStack source, String command, CallbackInfoReturnable<Integer> cir) {

    if (CommandTree.blockLobbyCommand(source, command)) cir.setReturnValue(0);
  }
*//*?}*/
}
