package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.SvRaidTiers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Checks every boss pick against the kind of Pokémon its star allows and re-rolls it when it doesn't fit (SvRaidTiers). */
@Mixin(value = RaidRegistry.class, remap = false)
public abstract class RaidTierPickMixin {
    // The selector isn't remapped, so it is written with both Mojang (dev) and intermediary (production) names.
    @Inject(method = {"getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/class_2960;"},
            at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$fitTier(RandomSource random, Level level, List<RaidTier> tiers, List<RaidType> types, List<String> features,
                                       Boolean adventure, CallbackInfoReturnable<ResourceLocation> info) {
        ResourceLocation fit = SvRaidTiers.check(info.getReturnValue(), random, level, tiers, types, features, adventure);
        if (fit != info.getReturnValue()) info.setReturnValue(fit);
    }
}
