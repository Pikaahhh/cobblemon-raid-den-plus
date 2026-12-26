package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Removes the raid boss's death poof in our dens. */
@Mixin(LivingEntity.class)
public abstract class RaidFxPoofMixin {
    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noBossPoof(CallbackInfo info) {
        if (((LivingEntity) (Object) this).level().isClientSide() && SvRaidFxClient.dropsPoof((LivingEntity) (Object) this)) {
            RaidDenPlus.LOGGER.debug("Skipped the raid boss's death poof");
            info.cancel();
        }
    }
}
