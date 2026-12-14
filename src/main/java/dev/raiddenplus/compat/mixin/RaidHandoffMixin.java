package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the raid's hand-off white (SvRaidHandoff) after the HUD and any screen, just before the toasts, so it covers both and the
 * level loading behind them.
 */
@Mixin(GameRenderer.class)
public class RaidHandoffMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getToasts()Lnet/minecraft/client/gui/components/toasts/ToastComponent;"))
    private void raid_den_plus$raidHandoff(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo info, @Local GuiGraphics graphics) {
        SvRaidHandoff.draw(graphics);
    }
}
