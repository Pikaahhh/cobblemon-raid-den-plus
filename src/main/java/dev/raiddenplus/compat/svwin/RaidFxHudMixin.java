package dev.raiddenplus.compat.svwin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the HUD the way F1 does while one of the raid's scenes holds the camera, as the game hides its gauges for them. */
@Mixin(Gui.class)
public abstract class RaidFxHudMixin {
    @Inject(method = {"renderCameraOverlays", "renderCrosshair", "renderEffects", "renderScoreboardSidebar", "renderOverlayMessage",
            "renderTitle", "renderTabList"}, at = @At("HEAD"), cancellable = true, require = 7)
    private void raid_den_plus$raidFxHidden(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (SvRaidFxClient.hidesHud()) info.cancel();
    }

    @Inject(method = {"renderHotbar", "maybeRenderJumpMeter", "maybeRenderExperienceBar", "maybeRenderVehicleHealth",
            "maybeRenderSelectedItemName", "maybeRenderSpectatorTooltip",
            "renderExperienceLevel"}, at = @At("HEAD"), cancellable = true, require = 7)
    private void raid_den_plus$raidFxBars(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (SvRaidFxClient.hidesBars()) info.cancel();
    }

    @Inject(method = {"renderHealthLevel", "renderArmorLevel", "renderFoodLevel",
            "renderAirLevel"}, at = @At("HEAD"), cancellable = true, require = 4)
    private void raid_den_plus$raidFxStatusBars(GuiGraphics graphics, CallbackInfo info) {
        if (SvRaidFxClient.hidesBars()) info.cancel();
    }

    @Inject(method = "renderChat", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxChat(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (SvRaidFxClient.hidesChat()) info.cancel();
    }

    @WrapWithCondition(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/BossHealthOverlay;render(Lnet/minecraft/client/gui/GuiGraphics;)V"), require = 1)
    private boolean raid_den_plus$raidFxBossBars(BossHealthOverlay overlay, GuiGraphics graphics) {
        return !SvRaidFxClient.hidesHud();
    }
}
