package dev.raiddenplus.battle.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.battle.BattleTransition;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the battle transition (BattleTransition) after the HUD and the screen so it covers both, then the raid's out of time white
 *  (SvRaidHudClient.drawFlash). The hook is in GameRenderer.render just before the toasts, so toasts stay on top. Z moves it in
 *  front of the screen but behind the toasts. */
@Mixin(GameRenderer.class)
public class GuiTransitionMixin {
    private static final float Z = 700f;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getToasts()Lnet/minecraft/client/gui/components/toasts/ToastComponent;"))
    private void raid_den_plus$transition(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo info, @Local GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, Z);
        try {
            BattleTransition.draw(graphics);
            SvRaidHudClient.drawFlash(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
