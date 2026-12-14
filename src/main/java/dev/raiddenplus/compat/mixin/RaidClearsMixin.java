package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stops a crystal shutting down for everyone once it reaches max_clears. Players who have beaten it are refused and see it greyed
 * out (SvRaidHud); everyone else can still take it on until its next boss. A crystal with no boss still counts as done.
 */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidClearsMixin {
    @Inject(method = "isAtMaxClears", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$perPlayer(CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValueZ() && ((RaidCrystalBlockEntity) (Object) this).getRaidBoss() != null) info.setReturnValue(false);
    }
}
