package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.*;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.TransformPackets;
import dev.raiddenplus.arena.ArenaTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {MegaInstruction.class, TerastallizeInstruction.class, FormeChangeInstruction.class}, remap = false)
public class ArenaTransformHoldMixin {
    @Inject(method = "invoke", at = @At("HEAD"), remap = false)
    private void raid_den_plus$arenaHold(PokemonBattle battle, CallbackInfo info) {
        try {
            Object self = this;
            if (self instanceof MegaInstruction mega) ArenaTransform.onInstruction(battle, mega.getMessage(), TransformPackets.MEGA, null);
            if (self instanceof TerastallizeInstruction tera) {
                ArenaTransform.onInstruction(battle, tera.getMessage(), TransformPackets.TERA, null);
            }
            if (self instanceof FormeChangeInstruction forme) {
                ArenaTransform.onInstruction(battle, forme.getMessage(), TransformPackets.FORM_CHANGE,
                        ArenaTransform.getForm(forme.getMessage()));
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the arena hold for a transformation: {}", e.toString());
        }
    }
}
