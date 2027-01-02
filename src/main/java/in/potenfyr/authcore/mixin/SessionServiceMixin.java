package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.security.SessionRoutes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/*? if >= 1.20.5 {*/
@Mixin(net.minecraft.server.Services.class)
/*?} else {*/
/*@Mixin(net.minecraft.server.MinecraftServer.class)
*//*?}*/
public abstract class SessionServiceMixin {
  /*? if >= 1.20.5 {*/
  @Inject(method = "sessionService", at = @At("RETURN"), cancellable = true, require = 0)
  /*?} else {*/
  /*@Inject(method = "getSessionService", at = @At("RETURN"), cancellable = true, require = 0)
  *//*?}*/
  private void authCore$sessionRoutes(CallbackInfoReturnable<Object> callback) {
    Object original = callback.getReturnValue();
    Object routed = SessionRoutes.wrap(original);
    if (routed != original) callback.setReturnValue(routed);
  }
}
