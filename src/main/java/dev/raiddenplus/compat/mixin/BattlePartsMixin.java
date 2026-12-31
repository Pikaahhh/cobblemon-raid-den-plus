package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.dispatch.InstructionSet;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.megafight.BattleMoves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// The first part of a two part move has to play before its battle message
@Mixin(value = InstructionSet.class, remap = false)
public abstract class BattlePartsMixin {
    @WrapOperation(method = "execute", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/battles/dispatch/InterpreterInstruction;invoke(Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;)V"))
    private void raid_den_plus$onMessage(InterpreterInstruction instruction, PokemonBattle battle, Operation<Void> queue) {
        BattleMoves.onMessage((InstructionSet) (Object) this, instruction, battle);
        queue.call(instruction, battle);
    }
}
