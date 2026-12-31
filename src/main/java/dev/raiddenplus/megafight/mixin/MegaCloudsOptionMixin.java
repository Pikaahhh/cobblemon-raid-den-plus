package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightFog;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public abstract class MegaCloudsOptionMixin {
    @Inject(method = "getCloudsType", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$megaCloudsOff(CallbackInfoReturnable<CloudStatus> info) {
        if (info.getReturnValue() != CloudStatus.OFF && MegaFightFog.isActive()) info.setReturnValue(CloudStatus.OFF);
    }
}
