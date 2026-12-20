package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.AfterPack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the raid effects over a shader pack's picture (compat.AfterPack), after Iris's last pass at the end of
 * LevelRenderer.renderLevel and before the depth is cleared for the hand. Does nothing without a pack.
 */
@Mixin(GameRenderer.class)
public abstract class AfterPackMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void raid_den_plus$afterPack(DeltaTracker tracker, CallbackInfo info) {
        AfterPack.finish();
    }
}
