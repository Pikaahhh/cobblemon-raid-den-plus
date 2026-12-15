package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.SvRaidWin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks a raid won in one of the Scarlet/Violet dens (SvRaidWin). RaidInstance.stopInstance(true) runs as normal, except the boss
 * isn't set to 0 health, and closeInstance, which Raid Dens runs on the next tick, doesn't blow it away (the explosion particle and
 * discard are skipped). The players' win sequence starts once stopInstance returns.
 */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidWinInstanceMixin {
    @Inject(method = "stopInstance(Z)V", at = @At("HEAD"))
    private void raid_den_plus$winBegins(boolean success, CallbackInfo info) {
        SvRaidWin.stopping((RaidInstance) (Object) this, success);
    }

    @Inject(method = "stopInstance(Z)V", at = @At("RETURN"))
    private void raid_den_plus$winStopped(boolean success, CallbackInfo info) {
        SvRaidWin.stopped((RaidInstance) (Object) this, success);
    }

    // setHealth and isRemoved are Minecraft methods, so these targets are remapped
    @WrapOperation(method = "stopInstance(Z)V", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;setHealth(F)V", remap = true))
    private void raid_den_plus$noFaint(PokemonEntity boss, float health, Operation<Void> original) {
        if (!SvRaidWin.keepsStanding((RaidInstance) (Object) this)) original.call(boss, health);
    }

    @ModifyExpressionValue(method = "closeInstance()V",
            at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;isRemoved()Z", remap = true))
    private boolean raid_den_plus$bossStays(boolean removed) {
        return removed || SvRaidWin.keepsStanding((RaidInstance) (Object) this);
    }
}
