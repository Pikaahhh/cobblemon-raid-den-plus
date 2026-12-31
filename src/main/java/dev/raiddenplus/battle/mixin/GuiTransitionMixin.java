package dev.raiddenplus.battle.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.battle.BattleTransition;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GuiTransitionMixin {
    private static final float DEPTH = 700f;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getToasts()Lnet/minecraft/client/gui/components/toasts/ToastComponent;"))
    private void raid_den_plus$drawTransition(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo info,
            @Local GuiGraphics graphics) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, DEPTH);
        try {
            BattleTransition.draw(graphics);
            SvRaidHudClient.drawWhiteScreen(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
