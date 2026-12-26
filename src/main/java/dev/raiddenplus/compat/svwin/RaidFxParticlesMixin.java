package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Queue;

/** Keeps the world's particles near the boss out of the raid's scenes, since up close to the camera they show as big blocky squares. */
@Mixin(ParticleEngine.class)
public abstract class RaidFxParticlesMixin {
    @Shadow
    @Final
    private Map<ParticleRenderType, Queue<Particle>> particles;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxNoParticle(Particle particle, CallbackInfo info) {
        if (SvRaidFxClient.dropsParticle(particle.getBoundingBox().getCenter())) info.cancel();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void raid_den_plus$raidFxClear(LightTexture lightTexture, Camera camera, float partialTick, CallbackInfo info) {
        if (!SvRaidFxClient.playing()) return;
        for (Queue<Particle> group : particles.values()) {
            for (Particle p : group) {
                if (p.isAlive() && SvRaidFxClient.dropsParticle(p.getBoundingBox().getCenter())) p.remove();
            }
        }
    }
}
