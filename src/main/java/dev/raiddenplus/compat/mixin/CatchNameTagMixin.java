package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hides all names while a catch scene plays, and all through a Mega den's win. */
@Mixin(LivingEntityRenderer.class)
public abstract class CatchNameTagMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noNamesInCatch(CallbackInfoReturnable<Boolean> info) {
        if (SvRaidFxClient.catching() || SvRaidFxClient.outsideWin() || MegaDuelClient.on()) info.setReturnValue(false);
    }
}
