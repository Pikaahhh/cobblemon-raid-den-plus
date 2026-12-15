package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidInstanceAccessor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Cobblemon Raid Dens' raid state for the raid HUD, timer and cleared crystals (SvRaidHud, SvRaidTimer) and the Max raids. Raid Dens
 * keeps a RaidSession per raid (its players, host and lives, under the crystal's UUID in RaidHelper.ACTIVE_RAIDS) and, once the boss
 * is out, a RaidInstance for the boss fight itself (its battles, shared HP and timer). A raid here is that RaidInstance; a session
 * whose boss isn't out yet has none.
 */
public final class SvRaidAccess {
    private static final Map<RaidInstance, Boolean> OURS = new WeakHashMap<>();
    /** The boss a battle is being built for in one of our dens (RaidPartyMixin), null otherwise. */
    private static final ThreadLocal<RaidBoss> BUILDING = new ThreadLocal<>();

    private SvRaidAccess() {
    }

    /** Every active raid with its boss out. */
    public static Collection<RaidInstance> raids() {
        List<RaidInstance> out = new ArrayList<>();
        for (RaidSession session : List.copyOf(RaidHelper.ACTIVE_RAIDS.values())) {
            RaidInstance raid = session.getActive();
            if (raid != null) out.add(raid);
        }
        return out;
    }

    public static boolean active(RaidInstance raid) {
        RaidSession session = raid.session();
        return RaidHelper.ACTIVE_RAIDS.get(session.getRaid()) == session && session.getActive() == raid && !finished(raid);
    }

    /** The raid with this id (its crystal's UUID), or null when there is none or its boss isn't out yet. */
    public static @Nullable RaidInstance raid(@Nullable UUID id) {
        RaidSession session = id == null ? null : RaidHelper.ACTIVE_RAIDS.get(id);
        return session == null ? null : session.getActive();
    }

    /** The raid this player is taking part in, or null. */
    public static @Nullable RaidInstance raidOf(Player player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        return participant == null ? null : raid(participant.raid());
    }

    /** A short id for logs: the first 8 characters of its crystal's UUID (the ACTIVE_RAIDS key). */
    public static String id(RaidInstance raid) {
        return raid.session().getRaid().toString().substring(0, 8);
    }

    /** The raid's players, leaving out anyone who logged out (Raid Dens keeps them in the list). */
    public static List<ServerPlayer> players(RaidInstance raid) {
        return raid.session().activePlayers().stream().filter(player -> !player.hasDisconnected()).toList();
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
        RaidBoss boss = raid.boss();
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

    /** Whether a raid session is in one of our dens, judged by the den Raid Dens placed for it. Works before its boss is out. */
    public static boolean ours(RaidSession session) {
        RaidRegion region = RaidRegionHelper.getRegion(session.getRaid());
        return region != null && SvRaidDens.ours(region.structure());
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

    /** Ends the boss fight as won or lost. Raid Dens closes the session on its next tick. */
    public static void stopRaid(RaidInstance raid, boolean success) {
        raid.stopInstance(success);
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

    /** Called from RaidPartyMixin around Raid Dens' RaidBuilder.build: notes whether this battle is against a boss in our dens. */
    public static void building(@Nullable PokemonEntity boss, @Nullable RaidBoss raidBoss) {
        if (boss != null && raidBoss != null && SvRaidDens.isOurs(boss.level(), boss.position())) BUILDING.set(raidBoss);
        else BUILDING.remove();
    }

    /** RaidPartyMixin: the player's own party, used in our dens in place of Raid Dens' raid party; null to leave Raid Dens' choice. */
    public static @Nullable PlayerPartyStore ownParty(ServerPlayer player) {
        return BUILDING.get() == null ? null : PlayerExtensionsKt.party(player);
    }

    /**
     * RaidPartyMixin: the battle team in our dens, from the whole party with the lead first: Pokémon able to battle that aren't on
     * Raid Dens' blacklists, up to the boss's raid_party_size. Anywhere else Raid Dens' own team is kept.
     */
    public static List<BattlePokemon> raidTeam(List<BattlePokemon> team) {
        RaidBoss boss = BUILDING.get();
        if (boss == null) return team;
        List<BattlePokemon> fit = team.stream().filter(each -> {
            Pokemon pokemon = each.getEffectedPokemon();
            return !pokemon.isFainted() && !RaidUtils.isPokemonBlacklisted(pokemon) && !RaidUtils.isAbilityBlacklisted(pokemon.getAbility())
                    && !RaidUtils.isHeldItemBlacklisted(pokemon.heldItem());
        }).toList();
        return fit.isEmpty() ? fit : fit.subList(0, Mth.clamp(fit.size(), 1, boss.getRaidPartySize()));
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
        return player.getUUID().equals(raid.session().getHost());
    }
}
