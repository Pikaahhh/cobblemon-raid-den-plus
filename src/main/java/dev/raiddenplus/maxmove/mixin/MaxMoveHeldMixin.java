package dev.raiddenplus.maxmove.mixin;

import dev.raiddenplus.maxmove.MaxMovesClient;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the first-person hand during a Max Move with a shader pack on: Iris draws it without going through GameRenderer (MaxMoveHandMixin). */
@Mixin(ItemInHandRenderer.class)
public abstract class MaxMoveHeldMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$maxMoveNoHeldItem(CallbackInfo info) {
        if (MaxMovesClient.cameraOn()) info.cancel();
    }
}
