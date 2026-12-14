package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.compat.MaxDenRenderer;
import dev.raiddenplus.compat.SvDenRenderer;
import dev.raiddenplus.compat.SvRaidDensClient;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A light fog inside the raid dens (SvRaidDensClient.type): terrain fog from SvDenRenderer.FOG_START to FOG_END blocks, fading to
 * a near-black in the walls' hue so the far plinths fall dark like the walls. It is measured as a sphere round the camera; terrain
 * fog's usual cylinder squashes it and draws flat bands across the den. The sky fog is left alone and fluids keep their own.
 */
@Mixin(FogRenderer.class)
public abstract class SvDenFogMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void raid_den_plus$denFog(Camera camera, FogRenderer.FogMode mode, float renderDistance, boolean thickFog, float partialTick,
                                             CallbackInfo ci) {
        String type = SvRaidDensClient.type();
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || type == null || camera.getFluidInCamera() != FogType.NONE || SvDenRenderer.fogOff) return;
        if (SvDenRenderer.fogColour(type) < 0) return;
        RenderSystem.setShaderFogStart(SvRaidDensClient.max() ? SvDenRenderer.MAX_FOG_START : SvDenRenderer.FOG_START);
        RenderSystem.setShaderFogEnd(SvRaidDensClient.max() ? SvDenRenderer.MAX_FOG_END : SvDenRenderer.FOG_END);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void raid_den_plus$denFogColour(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorld,
                                                   CallbackInfo ci) {
        String type = SvRaidDensClient.type();
        if (type == null || camera.getFluidInCamera() != FogType.NONE) return;
        int rgb = SvDenRenderer.fogColour(type);
        if (rgb < 0) return;
        if (SvRaidDensClient.max()) {
            float[] c = MaxDenRenderer.fogColour(camera);
            fogRed = c[0];
            fogGreen = c[1];
            fogBlue = c[2];
        } else {
            fogRed = (rgb >> 16 & 255) / 255f;
            fogGreen = (rgb >> 8 & 255) / 255f;
            fogBlue = (rgb & 255) / 255f;
        }
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
    }
}
