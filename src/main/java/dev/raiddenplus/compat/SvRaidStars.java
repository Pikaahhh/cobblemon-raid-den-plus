package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.raid.RaidTier;
import dev.raiddenplus.config.RaidsConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which star levels are available. Dens are never 7 stars, and 6 stars only while the sixStarOpen config option is on (the
 * default): RaidTierWeightMixin re-rolls the pick, SvRaidCycle changes dens that already are, and SvRaidLobby won't open or join a
 * 6 star raid.
 */
public final class SvRaidStars {
    private static volatile @Nullable MinecraftServer server;

    private SvRaidStars() {
    }

    static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(started -> server = started);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
    }

    /** Whether dens may be this many stars now. */
    public static boolean offered(int stars) {
        MinecraftServer at = server;
        return stars <= 5 || stars == 6 && at != null && RaidsConfig.sixStarOpen();
    }

    /** Picks an available star using Raid Dens' own RaidTier weights, to replace this one. Falls back to 1 star. */
    public static RaidTier again(RandomSource random) {
        RaidTier[] all = RaidTier.values();
        double[] weights = new double[all.length];
        double total = 0;
        MinecraftServer at = server;
        for (int i = 0; at != null && i < all.length; i++) total += weights[i] = offered(i + 1) ? all[i].getWeight(at.overworld()) : 0;
        double roll = random.nextDouble() * total;
        for (int i = 0; i < all.length; i++) if (weights[i] > 0 && (roll -= weights[i]) < 0) return all[i];
        return all[0];
    }

    /** Whether this player may battle a raid of this many stars. */
    static boolean open(ServerPlayer player, int stars) {
        return stars <= 5 || stars == 6 && RaidsConfig.sixStarOpen();
    }
}
