package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import dev.raiddenplus.compat.SvRaidHelpers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the requests of a helper's raid battle until they are answered. */
@Mixin(value = BattleActor.class, remap = false)
public abstract class RaidHelperRequestMixin {
    @Inject(method = "setRequest", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keep(ShowdownActionRequest request, CallbackInfo info) {
        if (request == null && SvRaidHelpers.keeps((BattleActor) (Object) this)) info.cancel();
    }
}
