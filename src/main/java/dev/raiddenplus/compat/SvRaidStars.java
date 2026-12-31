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

public final class SvRaidStars {
    public static final String GMAX_PREFIX = "gmax_";
    private static volatile @Nullable MinecraftServer server;

    static void init() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> server = null);
    }

    private static boolean isAllowed(@Nullable MinecraftServer currentServer, int stars) {
        return stars <= 5 || stars == 6 && RaidRules.sixStarRaids(currentServer) || stars == 7 && RaidRules.sevenStarRaids(currentServer);
    }

    public static boolean isOffered(int stars) {
        return isAllowed(server, stars) && (stars != 7 || SvRaidTiers.hasSevenStarBosses());
    }

    public static boolean canOpen(ServerPlayer player, int stars) {
        return isAllowed(player.getServer(), stars);
    }

    public static RaidTier rollTier(RandomSource random) { return rollTier(random, 7); }

    public static RaidTier rollTier(RandomSource random, int maxStars) {
        RaidTier[] tiers = RaidTier.values();
        double[] weights = new double[tiers.length];
        double total = 0;
        MinecraftServer currentServer = server;
        for (int i = 0; currentServer != null && i < Math.min(maxStars, tiers.length); i++) {
            if (isOffered(i + 1)) total += weights[i] = tiers[i].getWeight(currentServer.overworld());
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < tiers.length; i++) {
            if (weights[i] > 0 && (roll -= weights[i]) < 0) return tiers[i];
        }
        return tiers[0];
    }

    public static boolean canKeepBoss(int stars, @Nullable ResourceLocation boss) {
        return stars != 7 || boss == null || MegaDens.isMega(boss) || SvRaidTiers.suitsSevenStars(boss);
    }

    public static boolean isStellar(int stars, boolean isMax) { return !isMax && stars == 6; }

    static @Nullable String getCrystalType(int stars, @Nullable ResourceLocation boss) {
        RaidType type = stars == 7 ? SvRaidTiers.getSevenStarCrystal(boss) : null;
        if (type == null) return null;
        return type.name().toLowerCase(Locale.ROOT);
    }

    public static String getShownTera(String type, int stars, boolean isMax) {
        return isStellar(stars, isMax) ? MaxRaids.STELLAR : type;
    }

    public static boolean isGmax(@Nullable ResourceLocation boss) {
        return boss != null && boss.getNamespace().equals(RaidDenPlus.NAMESPACE) && boss.getPath().startsWith("t6/" + GMAX_PREFIX);
    }
}
