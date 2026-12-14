package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.network.syncher.EntityDataAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds back a battle send-out's beam mode update while its trainer winds up the throw, and spots recalls (BattleAnims.synced). */
@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class SendOutHoldMixin {
    @Inject(method = "onSyncedDataUpdated", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$battleThrow(EntityDataAccessor<?> data, CallbackInfo ci) {
        if (BattleAnims.synced((PokemonClientDelegate) (Object) this, data)) ci.cancel();
    }
}
