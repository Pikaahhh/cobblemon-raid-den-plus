package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.compat.AfterPack;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;

/**
 * In a den with a shader pack, leaves the particles for compat.AfterPack to draw over the den's sky. Wraps the whole method
 * so Iris's own hooks are skipped too.
 */
@Mixin(ParticleEngine.class)
public abstract class AfterPackParticlesMixin {
    @WrapMethod(method = "render")
    private void raid_den_plus$wait(LightTexture light, Camera camera, float partial, Operation<Void> original) {
        if (!AfterPack.holdsParticles()) original.call(light, camera, partial);
    }
}
