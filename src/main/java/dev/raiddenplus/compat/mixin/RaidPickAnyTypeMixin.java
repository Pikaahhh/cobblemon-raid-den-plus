package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.SvRaidTiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Drops the type filter from Raid Dens' boss pick, since our own bosses only carry a placeholder type and each raid's Tera type is
 * its crystal's own random roll (SvRaidTypes). Other mods' bosses are still held to the types asked for: SvRaidTiers.check re-rolls
 * one that doesn't match (RaidTierPickMixin). Adventure bosses are left out of the pick (SvRaidTiers.noAdventure).
 */
@Mixin(value = RaidRegistry.class, remap = false)
public abstract class RaidPickAnyTypeMixin {
    // The selector isn't remapped, so it is written with both Mojang names (dev) and intermediary names (production: class_5819
    // RandomSource, class_1937 Level, class_2960 ResourceLocation). Only one matches in each environment.
    @ModifyVariable(method = {"getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/class_2960;"},
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private List<RaidType> raid_den_plus$anyType(List<RaidType> types) {
        return SvRaidTiers.anyType(types);
    }

    @ModifyVariable(method = {"getRandomRaidBoss(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/Level;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/resources/ResourceLocation;",
            "getRandomRaidBoss(Lnet/minecraft/class_5819;Lnet/minecraft/class_1937;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/lang/Boolean;)Lnet/minecraft/class_2960;"},
            at = @At("HEAD"), argsOnly = true)
    private Boolean raid_den_plus$noAdventure(Boolean adventure) {
        return SvRaidTiers.noAdventure(adventure);
    }
}
