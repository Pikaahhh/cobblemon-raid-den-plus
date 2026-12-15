package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidTier;
import dev.raiddenplus.compat.SvRaidStars;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Re-rolls Raid Dens' weighted star pick when it lands on a star that is turned off (SvRaidStars), or on one with no bosses, which
 * Raid Dens' pick doesn't skip.
 */
@Mixin(value = RaidTier.class, remap = false)
public abstract class RaidTierWeightMixin {
    // The selector isn't remapped, so it is written with both Mojang (dev) and intermediary (production, class_5819 is
    // RandomSource) names. Only one matches in each environment. Every other overload ends up here.
    @Inject(method = {"getWeightedRandom(Lnet/minecraft/util/RandomSource;Ljava/lang/String;Ljava/util/List;)Lcom/necro/raid/dens/common/data/raid/RaidTier;",
            "getWeightedRandom(Lnet/minecraft/class_5819;Ljava/lang/String;Ljava/util/List;)Lcom/necro/raid/dens/common/data/raid/RaidTier;"},
            at = @At("RETURN"), cancellable = true)
    private static void raid_den_plus$offered(RandomSource random, String dimension, List<RaidTier> tiers, CallbackInfoReturnable<RaidTier> info) {
        RaidTier tier = info.getReturnValue();
        if (tier != null && (!SvRaidStars.offered(tier.ordinal() + 1) || !tier.isPresent())) info.setReturnValue(SvRaidStars.again(random));
    }
}
