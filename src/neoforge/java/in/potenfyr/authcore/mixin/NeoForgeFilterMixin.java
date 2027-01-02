/*? if neoforge && >= 26.4 {*/
package in.potenfyr.authcore.mixin;

import net.minecraft.network.Connection;
import net.neoforged.neoforge.network.filters.NetworkFilters;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = NetworkRegistry.class, remap = false)
abstract class NeoForgeFilterMixin {
  // On 26.4.x setupOutboundProtocol also installs these filters on the Netty thread.
  // Serialize the two pipeline updates before the subsequent packets on this connection.
  @Redirect(method = "initializeNeoForgeConnection", require = 0,
      at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/network/filters/NetworkFilters;injectIfNecessary(Lnet/minecraft/network/Connection;)V"))
  private static void authCore$serializeFilters(Connection connection) {
    var loop = connection.channel().eventLoop();
    if (loop.inEventLoop()) NetworkFilters.injectIfNecessary(connection);
    else loop.execute(() -> NetworkFilters.injectIfNecessary(connection));
  }
}
/*?}*/
