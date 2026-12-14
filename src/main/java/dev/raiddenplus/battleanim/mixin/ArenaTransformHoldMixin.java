package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.FormeChangeInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MegaInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.TerastallizeInstruction;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaNet;
import dev.raiddenplus.arena.ArenaTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Queues a hold ahead of an arena battle's Mega Evolution, Terastallization or form change instruction, for the transformation's camera
 *  sequence, the trainer's gesture and the music (arena.ArenaTransform, arena.ArenaShow). The instruction's own dispatch is queued
 *  right after and runs once the hold lets go. Other battles are untouched. */
@Mixin(value = {MegaInstruction.class, TerastallizeInstruction.class, FormeChangeInstruction.class}, remap = false)
public class ArenaTransformHoldMixin {
    @Inject(method = "invoke", at = @At("HEAD"), remap = false)
    private void raid_den_plus$arenaHold(PokemonBattle battle, CallbackInfo info) {
        try {
            Object self = this;
            if (self instanceof MegaInstruction mega) ArenaTransform.instruction(battle, mega.getMessage(), ArenaNet.MEGA, null);
            else if (self instanceof TerastallizeInstruction tera) ArenaTransform.instruction(battle, tera.getMessage(), ArenaNet.TERA, null);
            else if (self instanceof FormeChangeInstruction forme) ArenaTransform.instruction(battle, forme.getMessage(), ArenaNet.FORM, ArenaTransform.formOf(forme.getMessage()));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the arena hold for a transformation: {}", e.toString());
        }
    }
}
