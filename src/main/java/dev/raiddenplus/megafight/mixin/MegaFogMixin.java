package dev.raiddenplus.megafight.mixin;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.megafight.MegaFightFog;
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
public abstract class MegaFogMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void raid_den_plus$megaFog(Camera camera, FogRenderer.FogMode mode, float renderDistance, boolean thickFog,
            float partialTick, CallbackInfo info) {
        if (mode != FogRenderer.FogMode.FOG_TERRAIN || camera.getFluidInCamera() != FogType.NONE || !MegaFightFog.isActive(camera)) return;
        RenderSystem.setShaderFogStart(MegaFightFog.getFogStart());
        RenderSystem.setShaderFogEnd(Math.min(MegaFightFog.getFogEnd(), renderDistance));
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void raid_den_plus$megaFogColour(Camera camera, float partialTick, ClientLevel level, int renderDistance,
            float darkenWorld, CallbackInfo info) {
        if (camera.getFluidInCamera() != FogType.NONE || !MegaFightFog.isActive(camera)) return;
        float[] colour = MegaFightFog.getFogColour(camera);
        fogRed = colour[0];
        fogGreen = colour[1];
        fogBlue = colour[2];
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
    }
}
