package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.particle.ParticleStorm;
import dev.raiddenplus.megafight.MegaShowdownEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sizes Mega Showdown's Mega Evolution effect to our scenes. */
@Mixin(value = ParticleStorm.class, remap = false)
public abstract class MegaEffectSizeMixin {
    @Inject(method = "spawn", at = @At("TAIL"), require = 0, remap = false)
    private void raid_den_plus$size(CallbackInfo ci) {
        MegaShowdownEffect.started((ParticleStorm) (Object) this);
    }
}
