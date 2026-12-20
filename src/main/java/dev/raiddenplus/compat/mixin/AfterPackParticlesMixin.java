package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.compat.AfterPack;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Predicate;

/**
 * In a den with a shader pack, leaves the particles for compat.AfterPack to draw over the den's sky. Wraps the whole method
 * so Iris's own hooks are skipped too.
 */
@Mixin(ParticleEngine.class)
public abstract class AfterPackParticlesMixin {
    // the overload the level renderer calls, once per particle pass
    @WrapMethod(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V")
    private void raid_den_plus$wait(LightTexture light, Camera camera, float partial, @Nullable Frustum frustum, Predicate<ParticleRenderType> filter,
                                    Operation<Void> original) {
        if (!AfterPack.holdsParticles()) original.call(light, camera, partial, frustum, filter);
    }
}
