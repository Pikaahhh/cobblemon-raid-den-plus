package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.registry.generator.RaidGenerator;
import dev.raiddenplus.compat.StandardDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidGenerator.class, remap = false)
public abstract class StandardPoolMixin {
    @Inject(method = "generate", at = @At("HEAD"))
    private void raid_den_plus$readHeldBosses(CallbackInfo info) { StandardDens.readHeldBosses(); }

    @Inject(method = "registerRaids", at = @At("HEAD"))
    private void raid_den_plus$addGeneratedTwins(CallbackInfo info) { StandardDens.addGeneratedTwins(); }
}
