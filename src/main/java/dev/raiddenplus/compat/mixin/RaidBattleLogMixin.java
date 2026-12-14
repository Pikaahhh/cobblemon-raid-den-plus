package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleMessagePane;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In a raid den battle, puts Cobblemon's battle log at the bottom centre (compat.SvRaidBattleLayout) and leaves it out, not drawn
 *  and not clickable, while the moves are up where it would overlap them. renderWidget, mouseClicked and mouseDragged are Minecraft
 *  overrides, so their intermediary names are listed too. */
@Mixin(value = BattleMessagePane.class, remap = false)
public class RaidBattleLogMixin {
    @Inject(method = "getAppropriateX", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$centred(CallbackInfoReturnable<Integer> info) {
        if (SvRaidBattleLayout.active()) info.setReturnValue(SvRaidBattleLayout.logX());
    }

    @Unique
    private static boolean raid_den_plus$hidden() {
        return SvRaidBattleLayout.active() && SvRaidBattleLayout.logOverMoves() && Minecraft.getInstance().screen instanceof BattleGUI gui
                && gui.getCurrentActionSelection() instanceof BattleMoveSelection;
    }

    @Inject(method = {"renderWidget", "method_48579"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideDraw(GuiGraphics context, int mx, int my, float delta, CallbackInfo info) {
        if (raid_den_plus$hidden()) info.cancel();
    }

    @Inject(method = {"mouseClicked", "method_25402"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$hidden()) info.setReturnValue(false);
    }

    @Inject(method = {"mouseDragged", "method_25403"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideDrag(double mouseX, double mouseY, int button, double dx, double dy, CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$hidden()) info.setReturnValue(false);
    }
}
