package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides all names while a catch scene plays. Cobblemon draws its Pokémon's labels itself, past RaidNameTagMixin, but checks
 * this first, as NPCs and players do.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class CatchNameTagMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noNamesInCatch(CallbackInfoReturnable<Boolean> info) {
        if (SvRaidFxClient.catching()) info.setReturnValue(false);
    }
}
