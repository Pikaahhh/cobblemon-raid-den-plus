package dev.raiddenplus.maxmove.mixin;

import dev.raiddenplus.maxmove.MaxMovesClient;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the crosshair during a Max Move, whose shots are in first person. */
@Mixin(Gui.class)
public abstract class MaxMoveCrosshairMixin {
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$maxMoveNoCrosshair(CallbackInfo info) {
        if (MaxMovesClient.cameraOn()) info.cancel();
    }
}
