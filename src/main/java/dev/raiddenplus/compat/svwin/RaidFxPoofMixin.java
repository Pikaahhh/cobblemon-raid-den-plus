package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No death poof for the raid boss in a den (SvRaidFxClient.dropsPoof): when Raid Dens removes the boss at the win, the poof would
 * cover it as the beaten scene starts. The poof is made client side (entity event 60). No's puff of smoke is sent by the server
 * and isn't affected.
 */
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
