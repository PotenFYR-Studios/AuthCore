package in.potenfyr.authcore.mixin;

import in.potenfyr.authcore.models.Lobby;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks operator removals that happen WHILE the target is locked in the limbo.
 *
 * <p>The limbo itself strips operator status at lock time (lobby.safe-operators), so the
 * unlock-time snapshot restore cannot distinguish "our own temporary strip" from "an admin
 * deliberately deopped this account while it sat in the lobby". Without this tracking, the
 * restore would resurrect op powers over the admin's decision. The marker set is consumed
 * by {@code Lobby.Snapshot.reset}.
 *
 * <p>Method candidates cover both mapping eras ("deop(GameProfile)" before 1.21.9,
 * "deop(NameAndId)" since 1.21.9 - 1.21.9 swapped authlib GameProfile for NameAndId in the
 * PlayerList API); {@code require = 0} keeps every other version booting - a missed injection
 * only degrades to the pre-fix behavior, never breaks startup. The profile parameter is
 * {@link Coerce}d to {@code Object} so this class's bytecode never references the 1.21.9-only
 * {@code NameAndId} type - the same jar also runs on older servers (1.19-1.21 verify matrix),
 * where referencing it would fail mixin transformation outright. Profile accessors are
 * resolved reflectively (getId()/getName() on classic authlib, id()/name() record accessors
 * on 26.x).
 */
/*? if fabric {*/
@net.fabricmc.api.Environment(net.fabricmc.api.EnvType.SERVER)
/*?}*/
@Mixin(PlayerList.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class PlayerListOpMixin {

/*? if >= 1.21.9 {*/
  @Inject(
      method = "deop(Lnet/minecraft/server/players/NameAndId;)V",
      at = @At("HEAD"),
      require = 0)
  private void authCore$trackDeopWhileInLimbo(@Coerce Object profile, CallbackInfo ci) {
    Lobby.trackAdminDeop(profile);
  }
/*?} else {*/
/*  @Inject(
      method = "deop(Lcom/mojang/authlib/GameProfile;)V",
      at = @At("HEAD"),
      require = 0)
  private void authCore$trackDeopWhileInLimbo(@Coerce Object profile, CallbackInfo ci) {
    Lobby.trackAdminDeop(profile);
  }
*//*?}*/
}
