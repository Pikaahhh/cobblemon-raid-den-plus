package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the vanilla HUD in a Mega fight. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "renderHotbarAndDecorations", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$noVanillaHud(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (MegaFightCamera.on()) ci.cancel();
    }

    @Inject(method = "renderChat", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$noChat(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (MegaFightCamera.on()) ci.cancel();
    }

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$noCrosshair(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (MegaFightCamera.on()) ci.cancel();
    }

    @Inject(method = "renderExperienceLevel", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$noXpLevel(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (MegaFightCamera.on()) ci.cancel();
    }
}
