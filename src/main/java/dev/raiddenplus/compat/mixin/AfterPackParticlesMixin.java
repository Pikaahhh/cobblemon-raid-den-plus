package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.compat.AfterPack;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;

// With a shader pack on the den's sky covers up particles
@Mixin(ParticleEngine.class)
public abstract class AfterPackParticlesMixin {
    @WrapMethod(method = "render")
    private void raid_den_plus$drawAfterPack(LightTexture light, Camera camera, float partial, Operation<Void> original) {
        if (!AfterPack.holdsParticles()) original.call(light, camera, partial);
    }
}
