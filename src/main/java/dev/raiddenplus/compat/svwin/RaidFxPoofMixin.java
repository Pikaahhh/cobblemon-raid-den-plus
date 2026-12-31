package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class RaidFxPoofMixin {
    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noBossPoof(CallbackInfo info) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide() && SvRaidFxClient.shouldDropPoof(self)) info.cancel();
    }
}
