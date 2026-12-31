package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.battle.BattleTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BattleGUI.class)
public class BattleGuiCloseMixin {
    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keepScreenOpen(CallbackInfo info) {
        if (BattleTransition.shouldKeepBattleScreen()) info.cancel();
    }
}
