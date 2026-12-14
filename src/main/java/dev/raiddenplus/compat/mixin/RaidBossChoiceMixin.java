package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import dev.raiddenplus.compat.RaidTurns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Holds a shared raid boss's choice when Showdown asks for it. RaidTurns.holdChoice waits for the round and then picks one attack
 * for the boss across every raider's battle. Other AI actors are untouched.
 */
@Mixin(value = AIBattleActor.class, remap = false)
public abstract class RaidBossChoiceMixin {
    @Inject(method = "onChoiceRequested", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidRound(CallbackInfo info) {
        if (RaidTurns.holdChoice((AIBattleActor) (Object) this)) info.cancel();
    }
}
