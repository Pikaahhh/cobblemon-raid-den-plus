package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.registry.generator.RaidGenerator;
import dev.raiddenplus.compat.StandardDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the standard dens' bosses when they are wanted. */
@Mixin(value = RaidGenerator.class, remap = false)
public abstract class StandardPoolMixin {
    @Inject(method = "generate", at = @At("HEAD"))
    private void raid_den_plus$prepare(CallbackInfo info) {
        StandardDens.prepare();
    }

    @Inject(method = "registerRaids", at = @At("HEAD"))
    private void raid_den_plus$generated(CallbackInfo info) {
        StandardDens.generated();
    }
}
