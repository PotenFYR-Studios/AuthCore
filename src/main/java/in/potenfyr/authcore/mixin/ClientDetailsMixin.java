package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.security.VerifiedLogin;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
/*? if < 1.20.2 {*/
/*import net.minecraft.network.protocol.game.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
*//*?} else {*/
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
/*?}*/
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Configuration packets can precede player creation. Keep the first observations on this socket only.
@Mixin(Connection.class)
abstract class ClientDetailsMixin implements VerifiedLogin.ClientDetails {
  @Unique private volatile String authCore$clientBrand;
  @Unique private volatile String authCore$clientSettings;

  public String authCore$brand() { return authCore$clientBrand; }
  public String authCore$settings() { return authCore$clientSettings; }

  @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
      at = @At("HEAD"), require = 0)
  private void authCore$captureDetails(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
    if (!(packet instanceof ServerboundClientInformationPacket)
        && !(packet instanceof ServerboundCustomPayloadPacket)) return;
    var config = AuthCoreServer.config;
    if (config == null || !config.session.passwordLess(false) || config.session.proxySupport.enabled) return;
    try {
      if (authCore$clientSettings == null && packet instanceof ServerboundClientInformationPacket info) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer(64, 256));
        try {
          /*? if < 1.20.2 {*/
          /*info.write(buffer);
          *//*?} else {*/
          info.information().write(buffer);
          /*?}*/
          authCore$clientSettings = ByteBufUtil.hexDump(buffer);
        } finally {
          buffer.release();
        }
      }
      if (authCore$clientBrand == null && packet instanceof ServerboundCustomPayloadPacket payload) {
        /*? if < 1.17 {*/
        /*if ("minecraft:brand".equals(payload.getName().toString()))
          authCore$clientBrand = new FriendlyByteBuf(payload.getInternalData().duplicate()).readUtf(64);
        *//*?} else if < 1.20.2 {*/
        /*try {
          if ("minecraft:brand".equals(payload.getIdentifier().toString()))
            authCore$clientBrand = new FriendlyByteBuf(payload.getData().duplicate()).readUtf(64);
        } catch (NoSuchMethodError legacy) {
          if ("minecraft:brand".equals(in.potenfyr.authcore.compat.Compat.legacyField(payload, "field_12830").toString())) {
            var data = (FriendlyByteBuf) in.potenfyr.authcore.compat.Compat.legacyField(payload, "field_12832");
            authCore$clientBrand = new FriendlyByteBuf(data.duplicate()).readUtf(64);
          }
        }
        *//*?} else {*/
        if (payload.payload() instanceof net.minecraft.network.protocol.common.custom.BrandPayload brand)
          authCore$clientBrand = brand.brand();
        /*?}*/
      }
    } catch (Exception | LinkageError unavailable) {
      authCore$clientSettings = "";
    }
  }
}
