package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.AuthCoreServer;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.server.level.ClientInformation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Standalone check with mapped 26.3 packets, without applying mixins or starting a server. */
public final class ClientDetailsTest extends ClientDetailsMixin {
  private void receive(Packet<?> packet) throws Exception {
    var capture = ClientDetailsMixin.class.getDeclaredMethod("authCore$captureDetails",
        ChannelHandlerContext.class, Packet.class, CallbackInfo.class);
    capture.setAccessible(true);
    capture.invoke(this, null, packet, null);
  }

  public static void main(String[] args) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    var settings = new ServerboundClientInformationPacket(ClientInformation.createDefault());
    var brand = new ServerboundCustomPayloadPacket(new BrandPayload("vanilla"));
    var disabled = new ClientDetailsTest();
    disabled.receive(brand);
    disabled.receive(settings);
    if (disabled.authCore$brand() != null || disabled.authCore$settings() != null)
      throw new AssertionError("Fingerprinting enabled by default");

    AuthCoreServer.config.session.offlinePlayers = "password-less";
    var first = new ClientDetailsTest();
    first.receive(settings);
    if (first.authCore$brand() != null || first.authCore$settings().isBlank())
      throw new AssertionError("Incomplete packet state");
    first.receive(brand);
    first.receive(new ServerboundCustomPayloadPacket(new BrandPayload("changed")));
    if (!"vanilla".equals(first.authCore$brand())) throw new AssertionError("Brand changed");

    var next = new ClientDetailsTest();
    next.receive(brand);
    if (next.authCore$settings() != null) throw new AssertionError("Settings carried across sockets");
    next.receive(settings);
    if (!first.authCore$settings().equals(next.authCore$settings()))
      throw new AssertionError("Packet order affected fingerprint");

    AuthCoreServer.config.session.proxySupport.enabled = true;
    var proxy = new ClientDetailsTest();
    proxy.receive(brand);
    if (proxy.authCore$brand() != null) throw new AssertionError("Proxy fingerprint enabled");
    System.out.println("ClientDetailsTest passed");
  }
}
