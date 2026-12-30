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
 * Lobby command restriction for Minecraft 1.19 through 1.20.1, where
 * {@code CommandManager.execute(ParseResults, String)} returns {@code int}.
 */
/*? if fabric {*/
@Environment(EnvType.SERVER)
/*?}*/
@Mixin(net.minecraft.commands.Commands.class)
public abstract class CommandManagerIntMixin {

/*? if >= 1.19 && < 1.20.2 {*/
/*  @Inject(
      method = "performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)I",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$restrictCommands(
      com.mojang.brigadier.ParseResults<CommandSourceStack> parseResults,
      String command,
      CallbackInfoReturnable<Integer> cir) {

    if (CommandTree.blockLobbyCommand(parseResults.getContext().getSource(), command)) cir.setReturnValue(0);
  }
*//*?}*/
}
