package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.StandardDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stops a crystal shutting down for everyone once it reaches max_clears. */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidClearsMixin {
    @Inject(method = "isAtMaxClears", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$perPlayer(CallbackInfoReturnable<Boolean> info) {
        RaidCrystalBlockEntity crystal = (RaidCrystalBlockEntity) (Object) this;
        if (info.getReturnValueZ() && crystal.getRaidBoss() != null && !StandardDens.is(crystal)) info.setReturnValue(false);
    }
}
