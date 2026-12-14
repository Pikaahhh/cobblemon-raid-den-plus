package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.battle.BattleTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A battle ending on the client goes through the battle transition (BattleTransition.battleEnded). */
@Mixin(value = CobblemonClient.class, remap = false)
public class BattleEndMixin {
    @Inject(method = "endBattle()V", at = @At("HEAD"))
    private void raid_den_plus$transition(CallbackInfo info) {
        BattleTransition.battleEnded();
    }
}
