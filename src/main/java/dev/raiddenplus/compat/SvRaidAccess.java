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
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Reads Raid Dens' raid state for the rest of the mod. */
public final class SvRaidAccess {
    private static final Map<RaidInstance, Boolean> OURS = new WeakHashMap<>();
    private static final ThreadLocal<RaidBoss> BUILDING = new ThreadLocal<>();
    private static boolean mega;

    private SvRaidAccess() {
    }

    public static Collection<RaidInstance> raids() {
        List<RaidInstance> out = new ArrayList<>();
        for (RaidSession session : List.copyOf(RaidHelper.ACTIVE_RAIDS.values())) {
            RaidInstance raid = session.getActive();
            if (raid != null && !StandardDens.is(session) && !MegaRaids.is(session)) out.add(raid);
        }
        return out;
    }

    static boolean isBoss(Entity pokemon) {
        for (RaidSession session : List.copyOf(RaidHelper.ACTIVE_RAIDS.values())) {
            RaidInstance raid = session.getActive();
            if (raid != null && raid.getBossEntity() == pokemon) return true;
        }
        return false;
    }

    public static boolean active(RaidInstance raid) {
        RaidSession session = raid.session();
        return RaidHelper.ACTIVE_RAIDS.get(session.getRaid()) == session && session.getActive() == raid && !finished(raid);
    }

    public static @Nullable RaidInstance raid(@Nullable UUID id) {
        RaidSession session = id == null ? null : RaidHelper.ACTIVE_RAIDS.get(id);
        return session == null || StandardDens.is(session) || MegaRaids.is(session) ? null : session.getActive();
    }

    public static @Nullable RaidInstance raidOf(Player player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        return participant == null ? null : raid(participant.raid());
    }

    public static String id(RaidInstance raid) {
        return raid.session().getRaid().toString().substring(0, 8);
    }

    public static List<ServerPlayer> players(RaidInstance raid) {
        return raid.session().activePlayers().stream().filter(player -> !player.hasDisconnected()).toList();
    }

    public static List<PokemonBattle> battles(RaidInstance raid) {
        return List.copyOf(raid.getBattles());
    }

    public static @Nullable PokemonEntity boss(RaidInstance raid) {
        return raid.getBossEntity();
    }

    public static float hp(RaidInstance raid) {
        float max = raid.getMaxHealth();
        return max <= 0 ? 0 : raid.getCurrentHealth() / max;
    }

    public static float health(RaidInstance raid) {
        return raid.getCurrentHealth();
    }

    public static float maxHealth(RaidInstance raid) {
        return raid.getMaxHealth();
    }

    public static int stars(RaidInstance raid) {
        RaidBoss boss = raid.boss();
        return boss == null ? 0 : boss.getTier().ordinal() + 1;
    }

    public static boolean finished(RaidInstance raid) {
        return raid.isFinished();
    }

    public static boolean ours(RaidInstance raid) {
        Boolean known = OURS.get(raid);
        if (known != null) return known;
        if (StandardDens.is(raid)) return false;
        PokemonEntity boss = raid.getBossEntity();
        if (boss == null) return false;
        boolean is = SvRaidDens.isOurs(boss.level(), boss.position());
        OURS.put(raid, is);
        return is;
    }

    public static boolean ours(RaidSession session) {
        RaidRegion region = RaidRegionHelper.getRegion(session.getRaid());
        return region != null && !StandardDens.is(session) && (SvRaidDens.ours(region.structure()) || OtherDens.is(session));
    }

    public static int time(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getTime();
    }

    public static int maxTime(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getMaxTime();
    }

    public static void setTime(RaidInstance raid, int ticks) {
        ((RaidInstanceAccessor) raid).raid_den_plus$setTime(ticks);
    }

    public static void initTimer(RaidInstance raid, int seconds) {
        raid.initTimer(seconds);
    }

    public static void stopRaid(RaidInstance raid, boolean success) {
        raid.stopInstance(success);
    }

    public static boolean cleared(Player player, BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && RaidHelper.hasClearedRaid(raidCrystal.getUuid(), player);
    }

    public static void scaleHealth(RaidInstance raid, float k) {
        RaidInstanceAccessor fields = (RaidInstanceAccessor) raid;
        fields.raid_den_plus$setMaxHealth(Math.max(1, Math.round(raid.getMaxHealth() * k)));
        fields.raid_den_plus$setCurrentHealth(Math.max(1, Math.round(raid.getCurrentHealth() * k)));
    }

    public static void building(@Nullable PokemonEntity boss, @Nullable RaidBoss raidBoss) {
        mega = boss != null && raidBoss != null && MegaRaids.regular(boss);
        if (mega || boss != null && raidBoss != null && SvRaidDens.isOurs(boss.level(), boss.position())) {
            BUILDING.set(raidBoss);
        } else {
            BUILDING.remove();
        }
    }

    public static @Nullable PlayerPartyStore ownParty(ServerPlayer player) {
        return BUILDING.get() == null ? null : PlayerExtensionsKt.party(player);
    }

    public static List<BattlePokemon> raidTeam(List<BattlePokemon> team) {
        RaidBoss boss = BUILDING.get();
        if (boss == null) return team;
        List<BattlePokemon> fit = team.stream().filter(each -> {
            Pokemon pokemon = each.getEffectedPokemon();
            return !pokemon.isFainted() && (each == team.getFirst() || !LevelCap.above(each.getOriginalPokemon()))
                    && !RaidUtils.isPokemonBlacklisted(pokemon) && !RaidUtils.isAbilityBlacklisted(pokemon.getAbility())
                    && !RaidUtils.isHeldItemBlacklisted(pokemon.heldItem());
        }).toList();
        return fit.isEmpty() ? fit : fit.subList(0, mega ? 1 : Mth.clamp(fit.size(), 1, boss.getRaidPartySize()));
    }

    public static void returnHome(ServerPlayer player) {
        if (!SvRaidReturn.home(player, "Home after the raid")) ((IRaidTeleporter) player).crd_returnHome();
    }

    static void rejoined(ServerPlayer player) {
        RaidJoinHelper.Participant in = RaidJoinHelper.getParticipant(player);
        if (in != null && !StandardDens.is(RaidHelper.ACTIVE_RAIDS.get(in.raid()))) takeOut(player);
    }

    public static void takeOut(ServerPlayer player) {
        try {
            if (player.level().dimension().location().getNamespace().equals("cobblemonraiddens")
                    && !SvRaidReturn.home(player, "taken out of a raid"))
                ((IRaidTeleporter) player).crd_returnHome();
            RaidJoinHelper.removeParticipant(player);
            RaidUtils.leaveRaid(player);
            RaidDenPlus.LOGGER.debug("{} was still counted in a raid: taken out of it", player.getName().getString());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't take {} out of their raid", player.getName().getString(), e);
        }
    }

    static boolean hosted(RaidInstance raid, ServerPlayer player) {
        return player.getUUID().equals(raid.session().getHost());
    }
}
