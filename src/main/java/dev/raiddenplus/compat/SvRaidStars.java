package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Decides which star levels are available. */
public final class SvRaidStars {
    public static final String GMAX = "gmax_";
    private static volatile @Nullable MinecraftServer server;

    private SvRaidStars() {
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> server = null);
    }

    public static boolean offered(int stars) {
        MinecraftServer at = server;
        return stars <= 5 || stars == 6 && RaidRules.sixStarRaids(at) || stars == 7 && RaidRules.sevenStarRaids(at) && SvRaidTiers.sevens();
    }

    public static RaidTier again(RandomSource random) {
        return again(random, 7);
    }

    public static RaidTier again(RandomSource random, int most) {
        RaidTier[] all = RaidTier.values();
        double[] weights = new double[all.length];
        double total = 0;
        MinecraftServer at = server;
        for (int i = 0; at != null && i < all.length; i++) {
            total += weights[i] = i < most && offered(i + 1) ? all[i].getWeight(at.overworld()) : 0;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < all.length; i++) {
            if (weights[i] > 0 && (roll -= weights[i]) < 0) return all[i];
        }
        return all[0];
    }

    public static boolean keeps(int stars, @Nullable ResourceLocation boss) {
        return stars != 7 || boss == null || MegaDens.is(boss) || SvRaidTiers.fitsSeven(boss);
    }

    public static boolean open(ServerPlayer player, int stars) {
        return stars <= 5 || stars == 6 && RaidRules.sixStarRaids(player.getServer())
                || stars == 7 && RaidRules.sevenStarRaids(player.getServer());
    }

    public static boolean stellarTera(int stars, boolean max) {
        return !max && stars == 6;
    }

    static @Nullable String crystalType(int stars, @Nullable ResourceLocation boss) {
        RaidType type = stars == 7 ? SvRaidTiers.sevenCrystal(boss) : null;
        return type == null ? null : type.name().toLowerCase(Locale.ROOT);
    }

    public static String shownTera(String type, int stars, boolean max) {
        return stellarTera(stars, max) ? MaxRaids.STELLAR : type;
    }

    public static boolean gmax(@Nullable ResourceLocation boss) {
        return boss != null && boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && boss.getPath().startsWith("t6/" + GMAX);
    }
}
