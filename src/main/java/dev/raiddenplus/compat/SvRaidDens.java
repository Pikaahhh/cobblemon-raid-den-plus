package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Scarlet/Violet Tera Raid dens. In the games every raid is fought in the same crystal dome, coloured by the boss's Tera type, so
 * there is one den per Raid Dens RaidType: data/raid_den_plus/structure/raid_den/sv_&lt;type&gt;.nbt.
 * <p>
 * A boss still on Raid Dens' default den list ("#cobblemonraiddens:default", which every built-in boss uses) is sent to the den of
 * its type; a boss given its own dens by a datapack keeps them. Raid Dens' den registry (isNotValidStructure) also confirms the den has
 * loaded; if it hasn't, Raid Dens' own choice stands.
 */
public final class SvRaidDens {
    private static final List<String> DEFAULT = List.of("#cobblemonraiddens:default");

    private SvRaidDens() {}

    /**
     * Whether this spot is in one of our dens. Raid Dens' regions sit on a 2000-block grid at y 0, and ours have a marker block at
     * the grid point + (0, -3, -15): a Cobblemon gem block, or amethyst for Stellar. SvRaidDensClient reads it the same way.
     */
    public static boolean isOurs(Level level, Vec3 at) {
        BlockPos c = new BlockPos((int) Math.round(at.x / 2000) * 2000, 0, (int) Math.round(at.z / 2000) * 2000);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(c.offset(0, -3, -15)).getBlock());
        return id.getPath().equals("amethyst_block") && id.getNamespace().equals("minecraft")
                || id.getNamespace().equals("cobblemon") && id.getPath().endsWith("_gem_block");
    }

    /** The Scarlet/Violet den for this boss, or null to leave Raid Dens' choice alone. */
    public static @Nullable ResourceLocation denFor(RaidBoss boss) {
        if (!DEFAULT.equals(boss.getDens())) return null;
        RaidType type = SvRaidTypes.den();
        if (type == null) type = boss.getType();
        if (type == null) return null;
        ResourceLocation id = RaidDenPlus.id("raid_den/sv_" + type.name().toLowerCase(Locale.ROOT));
        return CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(id) ? null : id;
    }

    /**
     * The raid_feature a boss fought in our dens goes by: the den makes it Tera or Max (SvRaidTera, MaxRaids), so a boss file's
     * dynamax or tera counts as default. Another pack's dynamax or tera boss is only ever given a den of that kind
     * (SvRaidCycle.fitDen), so it still fights as its file says. Any other feature (mega, shadow) is kept.
     */
    public static String feature(@Nullable String feature) {
        return feature == null || feature.equalsIgnoreCase("dynamax") || feature.equalsIgnoreCase("tera") ? "default" : feature;
    }

    /** Whether this den (a raid region's structure) is one of ours. */
    public static boolean ours(@Nullable ResourceLocation den) {
        return den != null && den.getNamespace().equals(RaidDenPlus.NAMESPACE) && den.getPath().startsWith("raid_den/sv_");
    }
}
