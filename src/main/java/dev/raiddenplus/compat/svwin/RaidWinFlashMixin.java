package dev.raiddenplus.compat.svwin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.SvRaidWinClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the rewards screen's Next flash (SvRaidWinClient) after the HUD and any screen, just before the toasts, so it covers both
 * and the level loading between the den and home.
 */
@Mixin(GameRenderer.class)
public class RaidWinFlashMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getToasts()Lnet/minecraft/client/gui/components/toasts/ToastComponent;"))
    private void raid_den_plus$raidFlash(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo info, @Local GuiGraphics graphics) {
        // in front of the screen's items and tooltips, since the GUI is depth tested
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 800f);
        try {
            SvRaidWinClient.drawFlash(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
