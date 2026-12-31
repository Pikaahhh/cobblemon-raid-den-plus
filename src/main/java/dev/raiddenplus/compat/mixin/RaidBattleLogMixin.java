package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleMessagePane;
import dev.raiddenplus.compat.RaidZaLogClient;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BattleMessagePane.class, remap = false, priority = 500)
public class RaidBattleLogMixin {
    @Inject(method = "getAppropriateX", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$centreLog(CallbackInfoReturnable<Integer> info) {
        if (SvRaidBattleLayout.isActive()) info.setReturnValue(SvRaidBattleLayout.getLogX());
    }

    @Unique
    private static boolean raid_den_plus$isHidden() {
        return RaidZaLogClient.isActive() || SvRaidBattleLayout.isActive() && SvRaidBattleLayout.isLogOverMoves()
                && Minecraft.getInstance().screen instanceof BattleGUI gui
                && gui.getCurrentActionSelection() instanceof BattleMoveSelection;
    }

    @Inject(method = {"renderWidget", "method_48579"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideDraw(CallbackInfo info) {
        if (raid_den_plus$isHidden()) info.cancel();
    }

    @Inject(method = {"mouseClicked", "method_25402"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideClick(CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$isHidden()) info.setReturnValue(false);
    }

    @Inject(method = {"mouseDragged", "method_25403"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideDrag(CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$isHidden()) info.setReturnValue(false);
    }
}
