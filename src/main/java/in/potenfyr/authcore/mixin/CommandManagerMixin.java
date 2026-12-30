package in.potenfyr.authcore.mixin;

import com.mojang.brigadier.ParseResults;
import in.potenfyr.authcore.command.CommandTree;
/*? if fabric {*/
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
/*?}*/
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/*? if fabric {*/
  @Environment(EnvType.SERVER)
  /*?}*/
@Mixin(Commands.class)
public abstract class CommandManagerMixin {

/*? if >= 26.4 {*/
/*  @Inject(
      method = "performCommand(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/commands/ParseBox$Result;Ljava/lang/String;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private static void authCore$restrictCommands(
      CommandSourceStack source, net.minecraft.commands.ParseBox.Result result, String command, CallbackInfo ci) {
    if (CommandTree.blockLobbyCommand(source, command)) ci.cancel();
  }
*//*?}*/
/*? if >= 1.20.2 && < 26.4 {*/
  @Inject(
      method = "performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0)
  private void authCore$restrictCommands(
          ParseResults<CommandSourceStack> parseResults, String command, CallbackInfo ci) {

    if (CommandTree.blockLobbyCommand(parseResults.getContext().getSource(), command)) ci.cancel();
  }
/*?}*/
}
