package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.battles.dispatch.DispatchResult;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import dev.raiddenplus.compat.RaidCam;
import dev.raiddenplus.maxmove.MaxMoves;
import dev.raiddenplus.megafight.BattleMoves;
import dev.raiddenplus.megafight.MegaRaids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Runs as a move's dispatch starts playing. */
@Mixin(value = MoveInstruction.class, remap = false)
public abstract class RaidMoveDispatchMixin {
    @Inject(method = "invoke$lambda$1", at = @At("HEAD"))
    private static void raid_den_plus$movePlays(MoveInstruction move, PokemonBattle battle, BattlePokemon target, Effect effect,
            ActionEffectTimeline timeline, CallbackInfoReturnable<DispatchResult> info) {
        MaxMoves.used(move, battle, target);
        RaidCam.moved(move, battle, target);
        MegaRaids.moved(move, battle, target);
        BattleMoves.used(move, battle, target);
    }

    @ModifyVariable(method = "invoke$lambda$1", at = @At("HEAD"), argsOnly = true)
    private static ActionEffectTimeline raid_den_plus$waitsForIt(ActionEffectTimeline timeline, MoveInstruction move, PokemonBattle battle,
            BattlePokemon target) {
        return BattleMoves.timeline(move, battle, target, timeline);
    }
}
