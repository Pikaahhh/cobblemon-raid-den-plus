package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.battles.dispatch.DispatchResult;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import dev.raiddenplus.compat.RaidCam;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.maxmove.MaxMoves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs as a move's dispatch starts playing (the lambda MoveInstruction.invoke queues): a Max Move's animation and hold
 * (MaxMoves.used), a raid boss's spread move landing on the raid's helpers (SvRaidHelpers.movePlays) and the Max raid camera's cut to
 * the attack (RaidCam.moved). The lambda's name is Kotlin's: check it again after a Cobblemon update.
 */
@Mixin(value = MoveInstruction.class, remap = false)
public abstract class RaidMoveDispatchMixin {
    @Inject(method = "invoke$lambda$1", at = @At("HEAD"))
    private static void raid_den_plus$movePlays(MoveInstruction move, PokemonBattle battle, BattlePokemon target, Effect effect,
                                                ActionEffectTimeline timeline, CallbackInfoReturnable<DispatchResult> info) {
        MaxMoves.used(move, battle, target);
        SvRaidHelpers.movePlays(move, battle);
        RaidCam.moved(move, battle, target);
    }
}
