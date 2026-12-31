package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import dev.raiddenplus.battleanim.SendOuts;
import net.minecraft.network.syncher.EntityDataAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class SendOutHoldMixin {
    @Inject(method = "onSyncedDataUpdated", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$battleThrow(EntityDataAccessor<?> data, CallbackInfo info) {
        if (SendOuts.shouldHoldUpdate((PokemonClientDelegate) (Object) this, data)) info.cancel();
    }
}
