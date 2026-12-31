package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.battles.interpreter.instructions.BoostInstruction;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BoostInstruction.class, remap = false)
public abstract class RaidCheerBoostMixin {
    @Shadow @Final private BattleMessage message;

    @Inject(method = "runActionEffect", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideBoostEffect(CallbackInfo info) {
        if (message.hasOptionalArgument("raidcheer")) info.cancel();
    }
}
