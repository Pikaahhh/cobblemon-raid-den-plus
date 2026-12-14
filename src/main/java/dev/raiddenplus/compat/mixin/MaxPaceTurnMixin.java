package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.TurnInstruction;
import dev.raiddenplus.compat.MaxPace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs compat.MaxPace.turnRead when Showdown's "|turn|" line is read, before Cobblemon's own turn dispatch. In a Max raid that is
 *  where the helpers' attacks and any held Dynamax shrink are played. Other battles with nothing held are untouched. */
@Mixin(value = TurnInstruction.class, remap = false)
public abstract class MaxPaceTurnMixin {
    @Inject(method = "invoke", at = @At("HEAD"), remap = false)
    private void raid_den_plus$turnEnd(PokemonBattle battle, CallbackInfo info) {
        MaxPace.turnRead(battle);
    }
}
