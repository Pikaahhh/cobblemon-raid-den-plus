package dev.raiddenplus.compat.mixin;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.BoostInstruction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A stat raised by a Max raid cheer has the cheer's own effect instead of Cobblemon's. */
@Mixin(value = BoostInstruction.class, remap = false)
public abstract class RaidCheerBoostMixin {
    @Shadow
    @Final
    private BattleMessage message;

    @Inject(method = "runActionEffect", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$cheered(PokemonBattle battle, MoLangRuntime runtime, CallbackInfo info) {
        if (message.hasOptionalArgument("raidcheer")) info.cancel();
    }
}
