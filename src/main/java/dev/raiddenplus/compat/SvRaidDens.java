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
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Scarlet/Violet Tera Raid dens. */
public final class SvRaidDens {
    private static final List<String> DEFAULT = List.of("#cobblemonraiddens:default");

    private static final String DEN = "raid_den/sv_";

    private SvRaidDens() {
    }

    public static boolean isOurs(Level level, Vec3 at) {
        if (StandardDens.at(level, at)) return false;
        if (OtherDens.at(level, at) != null) return true;
        BlockPos c = new BlockPos((int) Math.round(at.x / 2000) * 2000, 0, (int) Math.round(at.z / 2000) * 2000);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(c.offset(0, -3, -15)).getBlock());
        return id.getPath().equals("amethyst_block") && id.getNamespace().equals("minecraft")
                || id.getNamespace().equals("cobblemon") && id.getPath().endsWith("_gem_block");
    }

    public static @Nullable ResourceLocation denFor(RaidBoss boss) {
        if (MegaDens.is(boss)) {
            ResourceLocation arena = MegaDens.den(boss);
            return arena == null || CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(arena) ? null : arena;
        }
        String kind = kind(boss);
        if (kind == null) return null;
        if (!DEFAULT.equals(boss.getDens())) {
            List<ResourceLocation> own = MegaDens.own(boss);
            return own.isEmpty() ? null : own.getFirst();
        }
        ResourceLocation id = RaidDenPlus.id(DEN + kind);
        return CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(id) ? null : id;
    }

    static @Nullable String kind(RaidBoss boss) {
        if (MegaDens.is(boss) || StandardDens.is(boss)) return null;
        String feature = boss.getFeature();
        if (!DEFAULT.equals(boss.getDens())) {
            if ("dynamax".equalsIgnoreCase(feature)) return MaxRaids.STELLAR;
            if (!"tera".equalsIgnoreCase(feature)) return null;
        }
        RaidType type = SvRaidTypes.den();
        if (type == null) type = boss.getType();
        return type == null ? null : type.name().toLowerCase(Locale.ROOT);
    }

    public static @Nullable ResourceLocation pick(RaidBoss boss, RandomSource random) {
        ResourceLocation den = denFor(boss);
        if (den == null) return null;
        List<ResourceLocation> from = MegaDens.own(boss);
        if (from.isEmpty()) {
            String kind = kind(boss);
            String pool = kind == null ? den.getPath().substring(den.getPath().lastIndexOf('/') + 1)
                    : kind.equals(MaxRaids.STELLAR) ? "max" : "tera_" + kind;
            from = new ArrayList<>(CustomRaidRegistries.RAID_DEN_REGISTRY.getStructures(RaidDenPlus.id(pool)));
            from.removeIf(CustomRaidRegistries.RAID_DEN_REGISTRY::isNotValidStructure);
        }
        return from.isEmpty() ? den : from.get(random.nextInt(from.size()));
    }

    public static String feature(@Nullable String feature) {
        return feature == null || feature.equalsIgnoreCase("dynamax") || feature.equalsIgnoreCase("tera") ? "default" : feature;
    }

    public static boolean ours(@Nullable ResourceLocation den) {
        return den != null && den.getNamespace().equals(RaidDenPlus.NAMESPACE) && den.getPath().startsWith(DEN);
    }
}
