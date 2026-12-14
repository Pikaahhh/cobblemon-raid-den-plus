package dev.raiddenplus.battle.mixin;

import dev.raiddenplus.battle.BattleHold;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player held for a battle (BattleHold.locked, on either side) can't jump, isn't pushed by other entities and takes no knockback.
 *  The jump is cancelled here because the jump strength modifier alone still lets them hop. */
@Mixin(LivingEntity.class)
public class JumpLockMixin {
    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noJump(CallbackInfo info) {
        if (BattleHold.locked((LivingEntity) (Object) this)) info.cancel();
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$notPushable(CallbackInfoReturnable<Boolean> info) {
        if (BattleHold.locked((LivingEntity) (Object) this)) info.setReturnValue(false);
    }

    @Inject(method = "knockback(DDD)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noKnockback(double strength, double x, double z, CallbackInfo info) {
        if (BattleHold.locked((LivingEntity) (Object) this)) info.cancel();
    }
}
