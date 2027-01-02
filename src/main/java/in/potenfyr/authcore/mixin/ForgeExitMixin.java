/*? if forge && >= 1.21 && < 26.1 {*/
/*package in.potenfyr.authcore.mixin;

import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DedicatedServer.class, remap = false)
abstract class ForgeExitMixin {
  @Inject(method = "onServerExit", at = @At("TAIL"), require = 0)
  private void authCore$stopConfigWatcher(CallbackInfo ci) {
    DedicatedServer server = (DedicatedServer) (Object) this;
    try {
      switch (server.getServerVersion()) {
        // 51.0.33 leaves the shared NightConfig watcher running at JVM exit.
        case "1.21" -> com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().stop();
        // 59.0.5 calls forceUnload only in showGui. 60.x moved it to onServerExit.
        case "1.21.9" -> {
          if (Boolean.FALSE.equals(server.getClass().getMethod("hasGui").invoke(server)))
            net.minecraftforge.fml.config.ConfigTracker.INSTANCE.forceUnload();
        }
      }
    } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
      in.potenfyr.authcore.AuthCoreServer.LOGGER.warn(false,
          "Forge config watcher cleanup failed at server exit: {}", unavailable.toString());
    }
  }
}
*//*?}*/
