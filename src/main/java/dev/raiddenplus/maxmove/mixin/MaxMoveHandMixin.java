package dev.raiddenplus.maxmove.mixin;

import dev.raiddenplus.maxmove.MaxMovesClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the first-person hand while a Max Move's camera is on. The game stays in first person during the shots so the player's
 *  body isn't drawn, which would otherwise leave the hand in view (maxmove.MaxMovesClient). */
@Mixin(GameRenderer.class)
public abstract class MaxMoveHandMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$maxMoveNoHand(CallbackInfo info) {
        if (MaxMovesClient.cameraOn()) info.cancel();
    }
}
