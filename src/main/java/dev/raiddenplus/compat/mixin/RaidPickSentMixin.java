package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.compat.RaidTurnsClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Logs this player's pick in a raid as it is sent, or why it isn't (RaidTurnsClient.picked). */
@Mixin(value = ClientBattle.class, remap = false)
public abstract class RaidPickSentMixin {
    @Inject(method = "checkForFinishedChoosing", at = @At("HEAD"))
    private void raid_den_plus$picked(CallbackInfo info) {
        RaidTurnsClient.picked((ClientBattle) (Object) this);
    }
}
