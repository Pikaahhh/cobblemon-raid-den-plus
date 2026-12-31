package dev.raiddenplus.look.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RenderStages;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// NeoForge has a stage for after the weather, but the weather hasn't finished drawing by then
@Mixin(LevelRenderer.class)
public class LevelLastMixin {
    @Shadow private int ticks;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderDebug(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/Camera;)V"))
    private void raid_den_plus$drawLast(DeltaTracker delta, boolean outline, Camera camera, GameRenderer game, LightTexture light,
            Matrix4f view, Matrix4f projection, CallbackInfo info, @Local(ordinal = 0) PoseStack pose) {
        LevelRenderer self = (LevelRenderer) (Object) this;
        RenderStages.drawAfterWeather(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL, self, pose, view, projection, ticks,
                delta, camera, self.getFrustum()));
    }
}
