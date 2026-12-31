package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Queue;

@Mixin(ParticleEngine.class)
public abstract class RaidFxParticlesMixin {
    @Shadow
    @Final
    private Map<ParticleRenderType, Queue<Particle>> particles;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxNoParticle(Particle particle, CallbackInfo info) {
        if (SvRaidFxClient.shouldDropParticle(particle.getBoundingBox().getCenter())) info.cancel();
    }

    @Inject(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V", at = @At("HEAD"))
    private void raid_den_plus$raidFxClear(CallbackInfo info) {
        if (!SvRaidFxClient.isPlaying()) return;
        for (Queue<Particle> group : particles.values()) {
            for (Particle particle : group) {
                if (particle.isAlive() && SvRaidFxClient.shouldDropParticle(particle.getBoundingBox().getCenter())) particle.remove();
            }
        }
    }
}
