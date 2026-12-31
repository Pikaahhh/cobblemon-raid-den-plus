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
import com.necro.raid.dens.common.raids.helpers.*;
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

import java.util.*;

public final class SvRaidAccess {
    private static final Map<RaidInstance, Boolean> IN_OUR_DEN = new WeakHashMap<>();
    private static final ThreadLocal<RaidBoss> BUILDING_FOR = new ThreadLocal<>();
    private static boolean buildingMega;

    // Mega raids and raids in Raid Dens' own dens aren't in here
    public static Collection<RaidInstance> getRaids() {
        return List.copyOf(RaidHelper.ACTIVE_RAIDS.values()).stream()
                .filter(session -> session.getActive() != null && !StandardDens.isStandard(session) && !MegaRaids.isMegaRaid(session))
                .map(RaidSession::getActive).toList();
    }

    static boolean isRaidBoss(Entity pokemon) {
        return List.copyOf(RaidHelper.ACTIVE_RAIDS.values()).stream().map(RaidSession::getActive)
                .anyMatch(raid -> raid != null && raid.getBossEntity() == pokemon);
    }

    public static boolean isActive(RaidInstance raid) {
        RaidSession session = raid.session();
        return RaidHelper.ACTIVE_RAIDS.get(session.getRaid()) == session && session.getActive() == raid && !isFinished(raid);
    }

    public static @Nullable RaidInstance getRaid(@Nullable UUID id) {
        RaidSession session = id == null ? null : RaidHelper.ACTIVE_RAIDS.get(id);
        if (session == null || StandardDens.isStandard(session) || MegaRaids.isMegaRaid(session)) return null;
        return session.getActive();
    }

    public static @Nullable RaidInstance getRaidOf(Player player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        if (participant == null) return null;
        return getRaid(participant.raid());
    }

    public static String getShortId(RaidInstance raid) {
        return raid.session().getRaid().toString().substring(0, 8);
    }

    public static List<ServerPlayer> getPlayers(RaidInstance raid) {
        return raid.session().activePlayers().stream().filter(player -> !player.hasDisconnected()).toList();
    }

    public static List<PokemonBattle> getBattles(RaidInstance raid) { return List.copyOf(raid.getBattles()); }
    public static @Nullable PokemonEntity getBoss(RaidInstance raid) { return raid.getBossEntity(); }

    public static float getHealthShare(RaidInstance raid) {
        float maxHealth = raid.getMaxHealth();
        if (maxHealth <= 0) return 0;
        return raid.getCurrentHealth() / maxHealth;
    }

    public static float getHealth(RaidInstance raid) { return raid.getCurrentHealth(); }
    public static float getMaxHealth(RaidInstance raid) { return raid.getMaxHealth(); }

    public static int getStars(RaidInstance raid) {
        RaidBoss boss = raid.boss();
        if (boss == null) return 0;
        return boss.getTier().ordinal() + 1;
    }

    public static boolean isFinished(RaidInstance raid) { return raid.isFinished(); }

    public static boolean isInOurDen(RaidInstance raid) {
        if (IN_OUR_DEN.containsKey(raid)) return IN_OUR_DEN.get(raid);
        PokemonEntity boss = raid.getBossEntity();
        if (boss == null || StandardDens.isStandard(raid)) return false;
        IN_OUR_DEN.put(raid, SvRaidDens.isInOurDen(boss.level(), boss.position()));
        return IN_OUR_DEN.get(raid);
    }

    public static boolean isInOurDen(RaidSession session) {
        RaidRegion region = RaidRegionHelper.getRegion(session.getRaid());
        return region != null && !StandardDens.isStandard(session)
                && (SvRaidDens.isOurDen(region.structure()) || OtherDens.isInOtherDen(session));
    }

    public static int getTime(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getTime();
    }

    public static int getMaxTime(RaidInstance raid) {
        return ((RaidInstanceAccessor) raid).raid_den_plus$getMaxTime();
    }

    public static void setTime(RaidInstance raid, int ticks) {
        ((RaidInstanceAccessor) raid).raid_den_plus$setTime(ticks);
    }

    public static void initTimer(RaidInstance raid, int seconds) { raid.initTimer(seconds); }
    public static void stopRaid(RaidInstance raid, boolean success) { raid.stopInstance(success); }

    public static boolean hasCleared(Player player, BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && RaidHelper.hasClearedRaid(raidCrystal.getUuid(), player);
    }

    public static void scaleHealth(RaidInstance raid, float multiplier) {
        RaidInstanceAccessor fields = (RaidInstanceAccessor) raid;
        fields.raid_den_plus$setMaxHealth(Math.max(1, Math.round(raid.getMaxHealth() * multiplier)));
        fields.raid_den_plus$setCurrentHealth(Math.max(1, Math.round(raid.getCurrentHealth() * multiplier)));
    }

    // Raid Dens puts the battle together right after this and that's when getOwnParty and pickRaidTeam need it
    public static void setBuildingFor(@Nullable PokemonEntity boss, @Nullable RaidBoss raidBoss) {
        buildingMega = boss != null && raidBoss != null && MegaRaids.hasNormalBattles(boss);
        if (buildingMega || boss != null && raidBoss != null && SvRaidDens.isInOurDen(boss.level(), boss.position())) {
            BUILDING_FOR.set(raidBoss);
        } else {
            BUILDING_FOR.remove();
        }
    }

    public static @Nullable PlayerPartyStore getOwnParty(ServerPlayer player) {
        if (BUILDING_FOR.get() == null) return null;
        return PlayerExtensionsKt.party(player);
    }

    public static List<BattlePokemon> pickRaidTeam(List<BattlePokemon> team) {
        RaidBoss boss = BUILDING_FOR.get();
        if (boss == null) return team;
        List<BattlePokemon> allowed = team.stream().filter(battlePokemon -> {
            Pokemon pokemon = battlePokemon.getEffectedPokemon();
            return !pokemon.isFainted() && (battlePokemon == team.getFirst() || !LevelCap.isAboveCap(battlePokemon.getOriginalPokemon()))
                    && !RaidUtils.isPokemonBlacklisted(pokemon) && !RaidUtils.isAbilityBlacklisted(pokemon.getAbility())
                    && !RaidUtils.isHeldItemBlacklisted(pokemon.heldItem());
        }).toList();
        if (allowed.isEmpty()) return allowed;
        return allowed.subList(0, buildingMega ? 1 : Mth.clamp(allowed.size(), 1, boss.getRaidPartySize()));
    }

    public static void returnHome(ServerPlayer player) {
        if (!SvRaidReturn.sendHome(player, "Home after the raid")) ((IRaidTeleporter) player).crd_returnHome();
    }

    static void onRejoin(ServerPlayer player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        if (participant != null && !StandardDens.isStandard(RaidHelper.ACTIVE_RAIDS.get(participant.raid()))) removeFromRaid(player);
    }

    public static void removeFromRaid(ServerPlayer player) {
        try {
            if (player.level().dimension().location().getNamespace().equals("cobblemonraiddens")
                    && !SvRaidReturn.sendHome(player, "taken out of a raid")) {
                ((IRaidTeleporter) player).crd_returnHome();
            }
            RaidJoinHelper.removeParticipant(player);
            RaidUtils.leaveRaid(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't take {} out of their raid", player.getName().getString(), e);
        }
    }

    static boolean isHost(RaidInstance raid, ServerPlayer player) {
        return player.getUUID().equals(raid.session().getHost());
    }
}
