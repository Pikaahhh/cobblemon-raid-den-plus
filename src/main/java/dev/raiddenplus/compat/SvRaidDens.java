package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SvRaidDens {
    private static final List<String> DEFAULT_DENS = List.of("#cobblemonraiddens:default");
    private static final String DEN_PREFIX = "raid_den/sv_";
    private static final String GEM_BLOCK_SUFFIX = "_gem_block";

    public static boolean isInOurDen(Level level, Vec3 pos) {
        return !StandardDens.isInStandardDen(level, pos)
                && (OtherDens.getKindAt(level, pos) != null || readDenType(level, getDenCentre(pos)) != null);
    }

    // Raid Dens keeps its raids 2000 blocks apart
    static BlockPos getDenCentre(Vec3 pos) {
        return new BlockPos((int) Math.round(pos.x / 2000) * 2000, 0, (int) Math.round(pos.z / 2000) * 2000);
    }

    // Each of our dens has a block hidden under the floor that says which one it is
    static BlockState getMarker(Level level, BlockPos centre) {
        return level.getBlockState(centre.offset(0, -3, -15));
    }

    static @Nullable String readDenType(Level level, BlockPos centre) {
        BlockState marker = getMarker(level, centre);
        if (marker.is(Blocks.AMETHYST_BLOCK)) return MaxRaids.STELLAR;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(marker.getBlock());
        if (!id.getNamespace().equals("cobblemon") || !id.getPath().endsWith(GEM_BLOCK_SUFFIX)) return null;
        return id.getPath().substring(0, id.getPath().length() - GEM_BLOCK_SUFFIX.length());
    }

    public static @Nullable ResourceLocation getDefaultDen(RaidBoss boss) {
        if (MegaDens.isMega(boss)) return validOrNull(MegaDens.getArena(boss));
        String denType = getDenType(boss);
        if (denType == null) return null;
        if (DEFAULT_DENS.equals(boss.getDens())) return validOrNull(RaidDenPlus.id(DEN_PREFIX + denType));
        List<ResourceLocation> ownArenas = MegaDens.getOwnArenas(boss);
        if (ownArenas.isEmpty()) return null;
        return ownArenas.getFirst();
    }

    private static @Nullable ResourceLocation validOrNull(@Nullable ResourceLocation den) {
        if (den == null || CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(den)) return null;
        return den;
    }

    static @Nullable String getDenType(RaidBoss boss) {
        if (MegaDens.isMega(boss) || StandardDens.isStandard(boss)) return null;
        // raid_feature is the only way to tell it's one of ours here
        if (!DEFAULT_DENS.equals(boss.getDens())) {
            if ("dynamax".equalsIgnoreCase(boss.getFeature())) return MaxRaids.STELLAR;
            if (!"tera".equalsIgnoreCase(boss.getFeature())) return null;
        }
        RaidType type = SvRaidTypes.getCrystalType();
        if (type == null) type = boss.getType();
        if (type == null) return null;
        return type.name().toLowerCase(Locale.ROOT);
    }

    public static @Nullable ResourceLocation pickDen(RaidBoss boss, RandomSource random) {
        ResourceLocation den = getDefaultDen(boss);
        if (den == null) return null;
        List<ResourceLocation> choices = MegaDens.getOwnArenas(boss);
        if (choices.isEmpty()) {
            String denType = getDenType(boss);
            String pool;
            if (denType == null) pool = den.getPath().substring(den.getPath().lastIndexOf('/') + 1);
            else if (denType.equals(MaxRaids.STELLAR)) pool = "max";
            else pool = "tera_" + denType;
            choices = new ArrayList<>(CustomRaidRegistries.RAID_DEN_REGISTRY.getStructures(RaidDenPlus.id(pool)));
            choices.removeIf(CustomRaidRegistries.RAID_DEN_REGISTRY::isNotValidStructure);
        }
        if (choices.isEmpty()) return den;
        return choices.get(random.nextInt(choices.size()));
    }

    public static String getFeature(@Nullable String feature) {
        if (feature == null || feature.equalsIgnoreCase("dynamax") || feature.equalsIgnoreCase("tera")) return "default";
        return feature;
    }

    public static boolean isOurDen(@Nullable ResourceLocation den) {
        return den != null && den.getNamespace().equals(RaidDenPlus.NAMESPACE) && den.getPath().startsWith(DEN_PREFIX);
    }
}
