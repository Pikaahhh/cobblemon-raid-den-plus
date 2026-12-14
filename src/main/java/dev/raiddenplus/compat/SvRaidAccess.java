package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidInstanceAccessor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Cobblemon Raid Dens' raid state (its RaidInstance) for the raid HUD, timer and cleared crystals (SvRaidHud, SvRaidTimer) and the Max
 * raids.
 */
public final class SvRaidAccess {
    private static final Map<RaidInstance, Boolean> OURS = new WeakHashMap<>();

    private SvRaidAccess() {
    }

    /** Every active raid. */
    public static Collection<RaidInstance> raids() {
        return List.copyOf(RaidHelper.ACTIVE_RAIDS.values());
    }

    public static boolean active(RaidInstance raid) {
        return RaidHelper.ACTIVE_RAIDS.containsValue(raid) && !finished(raid);
    }

    /** The raid this player is taking part in, or null. */
    public static @Nullable RaidInstance raidOf(Player player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        return participant == null ? null : RaidHelper.ACTIVE_RAIDS.get(participant.raid());
    }

    /** A short id for logs: the first 8 characters of its crystal's UUID (the ACTIVE_RAIDS key), or its identity hash if not found. */
    public static String id(RaidInstance raid) {
        for (Map.Entry<UUID, RaidInstance> e : RaidHelper.ACTIVE_RAIDS.entrySet()) {
            if (e.getValue() == raid) return e.getKey().toString().substring(0, 8);
        }
        return Integer.toHexString(System.identityHashCode(raid));
    }

    /** The raid's players, leaving out anyone who logged out (Raid Dens keeps them in the list). */
    public static List<ServerPlayer> players(RaidInstance raid) {
        return raid.getPlayers().stream().filter(player -> !player.hasDisconnected()).toList();
    }

    public static List<PokemonBattle> battles(RaidInstance raid) {
        return List.copyOf(raid.getBattles());
    }

    public static @Nullable PokemonEntity boss(RaidInstance raid) {
        return raid.getBossEntity();
    }

    /** The raid's shared HP as a fraction of its max. */
    public static float hp(RaidInstance raid) {
        float max = raid.getMaxHealth();
        return max <= 0 ? 0 : raid.getCurrentHealth() / max;
    }

    /** The raid's shared HP in hit points. */
    public static float health(RaidInstance raid) {
        return raid.getCurrentHealth();
    }

    /** The raid's maximum shared HP in hit points. */
    public static float maxHealth(RaidInstance raid) {
        return raid.getMaxHealth();
    }

    /** The raid's stars (1 to 7), 0 when its boss is unknown. */
    public static int stars(RaidInstance raid) {
        RaidBoss boss = raid.getRaidBoss();
        return boss == null ? 0 : boss.getTier().ordinal() + 1;
    }

    public static boolean finished(RaidInstance raid) {
        return raid.isFinished();
    }

    /** Whether the raid is in one of our Scarlet/Violet dens, judged by where its boss stands. Cached per raid. */
    public static boolean ours(RaidInstance raid) {
        Boolean known = OURS.get(raid);
        if (known != null) return known;
        PokemonEntity boss = raid.getBossEntity();
        if (boss == null) return false;
        boolean is = SvRaidDens.isOurs(boss.level(), boss.position());
        OURS.put(raid, is);
        return is;
    }

    /** The raid timer's ticks left, or 0 when it has none. */
    public static int time(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getTime();
    }

    /** The raid timer's full length in ticks, or 0 when it has none. */
    public static int maxTime(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getMaxTime();
    }

    public static void setTime(RaidInstance raid, int ticks) {
        ((RaidInstanceAccessor) raid).raid_den_plus$setTime(ticks);
    }

    /** Starts Raid Dens' own timer, in seconds. Does nothing if it already has one. */
    public static void initTimer(RaidInstance raid, int seconds) {
        raid.initTimer(seconds);
    }

    public static void stopRaid(RaidInstance raid, boolean success) {
        raid.stopRaid(success);
    }

    /** Whether this player has cleared this crystal's raid. Raid Dens keeps this until the crystal's next boss. */
    public static boolean cleared(Player player, BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && RaidHelper.hasClearedRaid(raidCrystal.getUuid(), player);
    }

    /** Multiplies the raid's shared HP and maximum HP by k (MaxStorm). */
    static void scaleHealth(RaidInstance raid, float k) {
        RaidInstanceAccessor fields = (RaidInstanceAccessor) raid;
        fields.raid_den_plus$setMaxHealth(Math.max(1, Math.round(raid.getMaxHealth() * k)));
        fields.raid_den_plus$setCurrentHealth(Math.max(1, Math.round(raid.getCurrentHealth() * k)));
    }

    /** Sends the player back to where they stood before entering the den, made safe by SvRaidReturn. */
    public static void returnHome(ServerPlayer player) {
        if (!SvRaidReturn.home(player, "Home after the raid")) ((IRaidTeleporter) player).crd_returnHome();
    }

    /**
     * A player who dropped out of a raid has logged back in. Raid Dens still counts them as in it (its raid box stays up and they
     * can't join another), so they are removed from it and sent home.
     */
    static void rejoined(ServerPlayer player) {
        if (RaidJoinHelper.getParticipant(player) == null) return;
        try {
            if (player.level().dimension().location().getNamespace().equals("cobblemonraiddens")
                    && !SvRaidReturn.home(player, "back in a raid they dropped out of")) ((IRaidTeleporter) player).crd_returnHome();
            RaidJoinHelper.removeParticipant(player);
            RaidUtils.leaveRaid(player);   // they're out of every raid by now; this only tells the client to hide the box
            RaidDenPlus.LOGGER.debug("{} was still in the raid they dropped out of: taken out of it", player.getName().getString());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't remove {} from the raid they dropped out of", player.getName().getString(), e);
        }
    }

    /** Whether this player hosts the raid. */
    static boolean hosted(RaidInstance raid, ServerPlayer player) {
        return player.getUUID().equals(raid.getHost());
    }
}
