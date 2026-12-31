package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.compat.*;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
public abstract class SvDenFogMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void raid_den_plus$denFog(Camera camera, FogRenderer.FogMode mode, float renderDistance, boolean thickFog,
            float partialTick, CallbackInfo info) {
        String type = SvRaidDensClient.getDenType();
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || type == null || camera.getFluidInCamera() != FogType.NONE || SvDenRenderer.fogOff
                || SvDenRenderer.getFogColour(type) < 0) {
            return;
        }
        RenderSystem.setShaderFogStart(SvRaidDensClient.isMax() ? SvDenRenderer.MAX_FOG_START : SvDenRenderer.FOG_START);
        RenderSystem.setShaderFogEnd(SvRaidDensClient.isMax() ? SvDenRenderer.MAX_FOG_END : SvDenRenderer.FOG_END);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void raid_den_plus$denFogColour(Camera camera, float partialTick, ClientLevel level, int renderDistance,
            float darkenWorld, CallbackInfo info) {
        String type = SvRaidDensClient.getDenType();
        if (type == null || camera.getFluidInCamera() != FogType.NONE) return;
        int rgb = SvDenRenderer.getFogColour(type);
        if (rgb < 0) return;
        float[] colour;
        if (SvRaidDensClient.isMax()) colour = MaxDenRenderer.getFogColour(camera);
        else colour = new float[]{(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f};
        fogRed = colour[0];
        fogGreen = colour[1];
        fogBlue = colour[2];
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
    }
}
