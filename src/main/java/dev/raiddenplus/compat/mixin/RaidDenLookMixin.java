package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.compat.SvRaidDens;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swaps the den a raid is fought in: a boss on the default den list gets the Scarlet/Violet crystal den in its Tera type's colours
 * instead (SvRaidDens).
 */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidDenLookMixin {
    @Inject(method = "getRandomDen", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svDen(RandomSource random, CallbackInfoReturnable<ResourceLocation> info) {
        ResourceLocation den = SvRaidDens.denFor((RaidBoss) (Object) this);
        if (den != null) info.setReturnValue(den);
    }
}
