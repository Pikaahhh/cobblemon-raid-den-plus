package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.battle.BattleTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An ended battle's screen stays up while it fades to black (BattleTransition.keepsBattleScreen); it's closed at black. */
@Mixin(BattleGUI.class)
public class BattleGuiCloseMixin {
    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keep(CallbackInfo info) {
        if (BattleTransition.keepsBattleScreen()) info.cancel();
    }
}
