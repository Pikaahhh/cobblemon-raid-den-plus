package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.battles.dispatch.DispatchResult;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.maxmove.MaxMoves;
import dev.raiddenplus.megafight.BattleMoves;
import dev.raiddenplus.megafight.MegaRaids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MoveInstruction.class, remap = false)
public abstract class MoveInstructionMixin {
    @Unique
    private MoveInstruction raid_den_plus$self() { return (MoveInstruction) (Object) this; }

    @Inject(method = "invoke(Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;)V", at = @At("HEAD"))
    private void raid_den_plus$onMove(PokemonBattle battle, CallbackInfo info) {
        SvRaidShield.onMove(raid_den_plus$self(), battle);
        MaxPace.onMoveRead(raid_den_plus$self(), battle);
    }

    @Inject(method = "invoke(Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;)V", at = @At("RETURN"))
    private void raid_den_plus$helperMoved(PokemonBattle battle, CallbackInfo info) {
        SvRaidHelpers.onMoveUsed(raid_den_plus$self(), battle);
    }

    @Inject(method = "invoke$lambda$1", at = @At("HEAD"))
    private static void raid_den_plus$movePlays(MoveInstruction move, PokemonBattle battle, BattlePokemon target, Effect effect,
            ActionEffectTimeline timeline, CallbackInfoReturnable<DispatchResult> info) {
        MaxMoves.onMoveUsed(move, battle, target);
        RaidCam.onMove(move, battle, target);
        MegaRaids.onMoveUsed(move, battle, target);
        BattleMoves.showMove(move, battle, target);
    }

    @ModifyVariable(method = "invoke$lambda$1", at = @At("HEAD"), argsOnly = true)
    private static ActionEffectTimeline raid_den_plus$adjustTimeline(ActionEffectTimeline timeline, MoveInstruction move,
            PokemonBattle battle, BattlePokemon target) {
        return BattleMoves.adjustTimeline(move, battle, target, timeline);
    }
}
