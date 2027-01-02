package in.potenfyr.authcore.mixin;

/*? if fabric {*/
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
/*?}*/
import in.potenfyr.authcore.AuthCoreServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Universal combat-log detection on the VANILLA damage path - loader-independent and
 * version-agnostic (the fabric-api damage callback alone only covers fabric).
 *
 * <p>The {@code hurt}/{@code actuallyHurt} descriptors below are matched at RUNTIME by the
 * mixin (string descriptors, never compile-checked): the boolean {@code hurt} covers
 * 1.16-1.21.1, the void {@code hurt} covers 1.21.2+ / 26.x, and the ServerLevel
 * {@code actuallyHurt} covers 1.20.5+ (including the 1.20.5-1.21.1 gap). Every inject is
 * {@code require = 0} - whichever descriptor does not exist on the running version is
 * skipped. Damage marks the player's combat window when the attacker type matches the
 * configured combat-log rules (players / mobs / environmental).
 */
/*? if fabric {*/
  @Environment(EnvType.SERVER)
  /*?}*/
@Mixin(LivingEntity.class)
@SuppressWarnings({"mapping", "unresolvable-target"})
abstract class ServerPlayerCombatMixin {

/*? if < 1.21.2 {*/
/*  @Inject(
      method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
      at = @At("HEAD"),
      require = 0)
  private void authCore$onHurtLegacy(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
    recordCombat(source);
  }
*//*?} else {*/
  @Inject(
      method =
          "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
      at = @At("HEAD"),
      require = 0)
  private void authCore$onHurt(
      net.minecraft.server.level.ServerLevel level,
      DamageSource source,
      float amount,
      CallbackInfoReturnable<Boolean> cir) {
    recordCombat(source);
  }
/*?}*/

/*? if >= 1.20.5 {*/
  /** 1.20.5+ shape: void actuallyHurt(ServerLevel, DamageSource, float). */
  @Inject(
      method =
          "actuallyHurt(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)V",
      at = @At("HEAD"),
      require = 0)
  private void authCore$onActuallyHurt(
      net.minecraft.server.level.ServerLevel level,
      DamageSource source,
      float amount,
      CallbackInfo ci) {
    recordCombat(source);
  }
/*?}*/

  /** Blocks elytra gliding while in the lobby - hack clients use it to "fly".
   *  <p>{@code updateFallFlying} is the per-tick glide driver on every version
   *  ({@code startFallFlying} was removed from the mappings long ago): cancelling it
   *  prevents gliding from starting or continuing, and the shared-flag reset ends any
   *  active glide immediately.
   */
  @Inject(method = "updateFallFlying()V", at = @At("HEAD"), cancellable = true, require = 0)
  private void authCore$blockElytra(CallbackInfo ci) {
    if (!((Object) this instanceof net.minecraft.server.level.ServerPlayer player)) return;

    in.potenfyr.authcore.models.User user = in.potenfyr.authcore.models.User.getUser(player);
    if (user != null && user.isInLobby.get()) {
      in.potenfyr.authcore.compat.Compat.stopFallFlying(player);
      ci.cancel();
    }
  }

  /**
   * Blocks jumping while lobby movement is fully disabled.
   */
  @Inject(method = "jumpFromGround()V", at = @At("HEAD"), cancellable = true, require = 0)
  private void authCore$blockJump(CallbackInfo ci) {
    if (!((Object) this instanceof net.minecraft.server.level.ServerPlayer player)) return;

    in.potenfyr.authcore.models.User user = in.potenfyr.authcore.models.User.getUser(player);
    if (user != null
        && user.isInLobby.get()
        && !AuthCoreServer.config.lobby.allowMovement) {
      ci.cancel();
    }
  }


  /** Tags both sides: leaving mid-fight is combat-logging for the attacker as well. */
  private void recordCombat(DamageSource source) {
    Object victim = this;
    net.minecraft.world.entity.Entity attacker = source.getEntity();
    tagCombat(victim, attacker);
    if (attacker != null && attacker != victim) tagCombat(attacker, victim);
  }

  /** Marks the player's combat window when the opponent matches the combat rules. */
  private static void tagCombat(Object fighter, Object opponent) {
    if (!(fighter instanceof net.minecraft.server.level.ServerPlayer player)) return;
    in.potenfyr.authcore.models.User user = in.potenfyr.authcore.models.User.getUser(player);
    if (user == null || user.isInLobby.get() || AuthCoreServer.config == null) return;

    in.potenfyr.authcore.models.Config.Session.CombatLogConfig cfg =
        AuthCoreServer.config.session.combatLog;
    if (!cfg.enabled) return;
    if ((opponent instanceof net.minecraft.server.level.ServerPlayer && cfg.detectFromPlayers)
        || (opponent instanceof Mob && cfg.detectFromMobs)
        || (opponent == null && cfg.detectFromEnvironmental))
      user.lastCombatDetectMs = System.currentTimeMillis();
  }
}
