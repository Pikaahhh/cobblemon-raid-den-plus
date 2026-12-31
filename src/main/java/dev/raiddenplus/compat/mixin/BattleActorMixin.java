package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import dev.raiddenplus.compat.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = BattleActor.class, remap = false)
public abstract class BattleActorMixin {
    @Unique
    private BattleActor raid_den_plus$self() { return (BattleActor) (Object) this; }

    @Inject(method = "canFitForcedAction", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$raidNoItems(CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValue() && SvRaidNoItems.blockBattleItem(raid_den_plus$self())) info.setReturnValue(false);
    }

    @Inject(method = "setRequest", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keepRequest(ShowdownActionRequest request, CallbackInfo info) {
        if (request == null && SvRaidHelpers.shouldKeepRequest(raid_den_plus$self())) info.cancel();
    }

    @Inject(method = "setActionResponses", at = @At("HEAD"))
    private void raid_den_plus$maxChance(List<? extends ShowdownActionResponse> responses, CallbackInfo info) {
        MaxChance.onActionsPicked(raid_den_plus$self(), responses);
        SvRaidShield.onActionsPicked(raid_den_plus$self(), responses);
    }
}
