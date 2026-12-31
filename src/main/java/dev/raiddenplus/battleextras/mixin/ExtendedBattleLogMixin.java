package dev.raiddenplus.battleextras.mixin;

import dev.raiddenplus.compat.RaidZaLogClient;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets = "com.cobblemonextendedbattleui.BattleLogWidget", remap = false)
public class ExtendedBattleLogMixin {
    @Inject(method = "render", require = 0, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideLog(CallbackInfo info) {
        if (RaidZaLogClient.isActive()) info.cancel();
    }

    @Inject(method = {"onScroll", "isMouseOverWidget"}, require = 0, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ignoreMouse(CallbackInfoReturnable<Boolean> info) {
        if (RaidZaLogClient.isActive()) info.setReturnValue(false);
    }
}
