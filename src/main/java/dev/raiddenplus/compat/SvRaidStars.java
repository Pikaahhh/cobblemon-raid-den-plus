package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidRules;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Decides which star levels are available. 6 stars only while the sixStarRaids gamerule is on (the default), and 7 stars only
 * while the sevenStarRaids gamerule is on (it's off by default) and some 7 star boss fits: one of our legendaries Cobblemon has implemented, or another
 * pack's (SvRaidTiers.sevens). Where a star isn't available RaidTierWeightMixin re-rolls the pick, SvRaidCycle changes dens that
 * already are, and SvRaidLobby won't open or join the raid.
 * <p>
 * What a 6 star raid is:
 * <ul>
 * <li>A Max den's boss is one of the G-Max bosses (gmax): Raid Dens ids raid_den_plus:t6/gmax_&lt;species&gt;, Sword's own Gigantamax
 *     den Pokémon and their moves, with the Gigantamax Factor, or another pack's 6 star Dynamax boss. Any other boss is swapped for
 *     one as soon as the den is known to be Max (SvRaidCycle.fitSix), and a G-Max boss in a Tera den the other way.</li>
 * <li>A Tera den's boss is always Tera Stellar (stellarTera; SvRaidTypes.fromCrystal), from the rest of the 6 star pool: fully evolved
 *     with a base stat total of 500 or more, or a Paradox (SvRaidTiers). Its crystal keeps a type of its own for its colour and its den,
 *     since Stellar on a crystal means a Max den; everything that shows the raid's Tera type shows Stellar (shownTera).</li>
 * </ul>
 * A 7 star raid's boss is a legendary or mythical Pokémon (SvRaidTiers.check), ours or another pack's, each only in its own kind of
 * den. In a Tera den it has its boss file's Tera type (its tera_type, or else its raid_type; SvRaidTypes.fromCrystal), which its
 * crystal shows too (crystalType), and in a Max den it is Dynamaxed like any other Max boss.
 */
public final class SvRaidStars {
    /** The G-Max bosses' ids: t6/gmax_&lt;species&gt;. */
    public static final String GMAX = "gmax_";
    private static volatile @Nullable MinecraftServer server;

    private SvRaidStars() {
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> server = null);
    }

    /** Whether dens may be this many stars now. */
    public static boolean offered(int stars) {
        MinecraftServer at = server;
        return stars <= 5 || stars == 6 && RaidRules.sixStarRaids(at)
                || stars == 7 && RaidRules.sevenStarRaids(at) && SvRaidTiers.sevens();
    }

    /** Picks an available star using Raid Dens' own RaidTier weights, to replace this one. Falls back to 1 star. */
    public static RaidTier again(RandomSource random) {
        return again(random, 7);
    }

    /** As again, but no more than this many stars (SvRaidTiers.check, when no 7 star boss fits). */
    public static RaidTier again(RandomSource random, int most) {
        RaidTier[] all = RaidTier.values();
        double[] weights = new double[all.length];
        double total = 0;
        MinecraftServer at = server;
        for (int i = 0; at != null && i < all.length; i++) total += weights[i] = i < most && offered(i + 1) ? all[i].getWeight(at.overworld()) : 0;
        double roll = random.nextDouble() * total;
        for (int i = 0; i < all.length; i++) if (weights[i] > 0 && (roll -= weights[i]) < 0) return all[i];
        return all[0];
    }

    /** Whether a den of these stars may keep this boss: a 7 star den only one that fits 7 stars (SvRaidTiers.check), so never one
     *  of our legendaries that isn't implemented. */
    public static boolean keeps(int stars, @Nullable ResourceLocation boss) {
        return stars != 7 || boss == null || SvRaidTiers.fitsSeven(boss);
    }

    /** Whether this player may battle a raid of this many stars. */
    public static boolean open(ServerPlayer player, int stars) {
        return stars <= 5 || stars == 6 && RaidRules.sixStarRaids(player.getServer()) || stars == 7 && RaidRules.sevenStarRaids(player.getServer());
    }

    /** Whether a raid of these stars in a Tera den (not max) is Tera Stellar: 6 stars. A 7 star one has its boss's own Tera type. */
    public static boolean stellarTera(int stars, boolean max) {
        return !max && stars == 6;
    }

    /**
     * The type a Tera den's crystal takes for this boss (a raid_type name, "fire"), or null for a random one: a 7 star boss's own Tera
     * type (SvRaidTiers.sevenCrystal), so the den, the map and the lobby show it. A Tera Stellar boss's crystal (Stellar on a crystal
     * would mean a Max den) takes its raid_type instead.
     */
    static @Nullable String crystalType(int stars, @Nullable ResourceLocation boss) {
        RaidType type = stars == 7 ? SvRaidTiers.sevenCrystal(boss) : null;
        return type == null ? null : type.name().toLowerCase(Locale.ROOT);
    }

    /** The Tera type a den or lobby shows (Raid Dens' raid_type name, "fire"; a Max den's "stellar"): Stellar for a 6 star Tera den,
     *  whose crystal's own type is only its colour. */
    public static String shownTera(String type, int stars, boolean max) {
        return stellarTera(stars, max) ? MaxRaids.STELLAR : type;
    }

    /** Whether Raid Dens' id is one of the G-Max bosses. */
    public static boolean gmax(@Nullable ResourceLocation boss) {
        return boss != null && boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && boss.getPath().startsWith("t6/" + GMAX);
    }
}
