package dev.raiddenplus.battle.mixin;

import dev.raiddenplus.battle.BattleHold;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player held for a battle isn't pushed. */
@Mixin(Entity.class)
public class BattlePushMixin {
    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noPush(double x, double y, double z, CallbackInfo info) {
        if (BattleHold.locked((Entity) (Object) this)) info.cancel();
    }
}
