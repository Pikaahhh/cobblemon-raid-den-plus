package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import dev.raiddenplus.compat.MaxPace;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.compat.SvRaidShield;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Charges a raider's Tera Orb when a move is read from Showdown. */
@Mixin(value = MoveInstruction.class, remap = false)
public abstract class RaidMoveUsedMixin {
    @Inject(method = "invoke(Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;)V", at = @At("HEAD"))
    private void raid_den_plus$svOrb(PokemonBattle battle, CallbackInfo info) {
        SvRaidShield.moved((MoveInstruction) (Object) this, battle);
        MaxPace.moveRead((MoveInstruction) (Object) this, battle);
    }

    @Inject(method = "invoke(Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;)V", at = @At("RETURN"))
    private void raid_den_plus$helperMoved(PokemonBattle battle, CallbackInfo info) {
        SvRaidHelpers.moveUsed((MoveInstruction) (Object) this, battle);
    }
}
