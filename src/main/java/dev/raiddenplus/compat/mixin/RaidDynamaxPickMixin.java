package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import dev.raiddenplus.compat.MaxChance;
import dev.raiddenplus.compat.SvRaidShield;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Watches raiders' move choices: in a Max raid, choosing to Dynamax uses up the raid's one Dynamax (compat.MaxChance.picked).
 *  The choices themselves are not changed. */
@Mixin(value = BattleActor.class, remap = false)
public abstract class RaidDynamaxPickMixin {
    @Inject(method = "setActionResponses", at = @At("HEAD"))
    private void raid_den_plus$maxChance(List<? extends ShowdownActionResponse> responses, CallbackInfo info) {
        MaxChance.picked((BattleActor) (Object) this, responses);
        SvRaidShield.picked((BattleActor) (Object) this, responses);
    }
}
