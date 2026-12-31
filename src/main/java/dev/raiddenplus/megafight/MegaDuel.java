package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidBattle;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class MegaDuel {
    private static final double TRAINER_DISTANCE = 14;
    private static final int NO_BATTLE_TICKS = 30;
    private static final int START_TIMEOUT_TICKS = 900;
    private static final int ALLY_SYNC_TICKS = 5;
    private static final int WATCH_TICKS = 70;
    private static final float MAX_TURN_PER_TICK = 12;
    private static final int SEND_OUT_TICKS = 95;

    record DuelStatePacket(int bossId, int playerCount, boolean won) implements CustomPacketPayload {
        static final Type<DuelStatePacket> TYPE = new Type<>(RaidDenPlus.id("mega_duel"));
        static final StreamCodec<RegistryFriendlyByteBuf, DuelStatePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, DuelStatePacket::bossId,
                ByteBufCodecs.VAR_INT, DuelStatePacket::playerCount,
                ByteBufCodecs.BOOL, DuelStatePacket::won,
                DuelStatePacket::new);

        @Override public Type<DuelStatePacket> type() { return TYPE; }
    }

    record BossBarPacket(Component name, float hp, String status, Map<String, Integer> statStages) implements CustomPacketPayload {
        static final Type<BossBarPacket> TYPE = new Type<>(RaidDenPlus.id("mega_duel_bar"));
        static final StreamCodec<RegistryFriendlyByteBuf, BossBarPacket> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, BossBarPacket::name,
                ByteBufCodecs.FLOAT, BossBarPacket::hp,
                ByteBufCodecs.STRING_UTF8, BossBarPacket::status,
                ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), BossBarPacket::statStages,
                BossBarPacket::new);

        @Override public Type<BossBarPacket> type() { return TYPE; }
    }

    private final Map<UUID, BossBarPacket> lastSentBars = new HashMap<>();
    private final MegaFight fight;
    final RaidInstance raid;
    final MegaKnockouts knockouts;
    private final Map<UUID, Integer> ticksWithoutBattle = new HashMap<>();

    private int ticks;
    private int watchUntil;

    private final Set<UUID> downedPlayers = new HashSet<>();

    private int lastRevivedAt = -SEND_OUT_TICKS;
    private boolean closed;
    private Vec3 bossPos;
    private @Nullable Entity watchedEntity;

    MegaDuel(MegaFight fight, RaidInstance raid) {
        this.fight = fight;
        this.raid = raid;
        knockouts = new MegaKnockouts(fight, raid);
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(DuelStatePacket.TYPE, DuelStatePacket.CODEC);
        PayloadTypeRegistry.playS2C().register(BossBarPacket.TYPE, BossBarPacket.CODEC);
        MegaKnockouts.register();
    }

    void start(List<ServerPlayer> players) {
        PokemonEntity boss = fight.boss.entity;
        boss.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), false);
        if (players.size() > 1) SvRaidAccess.scaleHealth(raid, (float) BossMaker.getGroupHpTimes(players.size()));
        bossPos = boss.position();
        Vec3 trainerSpot = bossPos.subtract(Vec3.directionFromRotation(0, MegaArena.YAW).scale(TRAINER_DISTANCE));
        int order = 0;
        for (ServerPlayer player : players) {
            BattleHeal.healParty(player);
            send(player, new DuelStatePacket(boss.getId(), players.size(), false));
            SvRaidIntro.beginDuel(player, boss, trainerSpot, order++, raid.session().getRaid());
        }
    }

    void tick() {
        ticks++;
        holdBoss(fight.boss.entity);
        List<Fighter> fighters = new ArrayList<>(fight.fighters.values());
        for (Fighter fighter : fighters) {
            ServerPlayer player = fight.getPlayer(fighter);
            if (player == null || player.isDeadOrDying() || !MegaRaids.isInArena(player)) {
                if (player != null) {
                    leaveBattle(player);
                    SvRaidAllies.hideFrom(player);
                }
                fight.trainers.removeFighter(fighter, player);
                continue;
            }
            if (fighter.outOfFight) continue;
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            boolean isDown = battle == null && SvRaidTimer.isReviving(player);
            if (isDown) downedPlayers.add(fighter.id);
            else if (battle != null && downedPlayers.remove(fighter.id)) lastRevivedAt = ticks;
            PokemonBattle shownBattle = battle;
            if (isDown) shownBattle = DuelBattles.getLiveBattles(raid).stream().findFirst().orElse(null);
            if (shownBattle != null) sendBar(player, shownBattle);
            if (ticks % ALLY_SYNC_TICKS == 0) SvRaidAllies.sync(player, raid);
            if (battle != null || isDown) {
                ticksWithoutBattle.put(fighter.id, 0);
            } else if (raid.getCurrentHealth() > 0) {
                boolean hasFought = ticksWithoutBattle.containsKey(fighter.id);
                if (hasFought ? ticksWithoutBattle.merge(fighter.id, 1, Integer::sum) > NO_BATTLE_TICKS : ticks > START_TIMEOUT_TICKS) {
                    fighter.outOfFight = true;
                }
            }
        }

        if (fight.fighters.isEmpty()) fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        else if (fight.fighters.values().stream().allMatch(fighter -> fighter.outOfFight)) {
            fight.end(Component.translatable("raid_den_plus.megafight.lost", fight.bossName), false);
        }
        if (fight.isOver) return;
        DuelBattles.countTurns(raid);
        knockouts.tick();
    }

    boolean isSendingOut() { return ticks - lastRevivedAt < SEND_OUT_TICKS; }

    private void holdBoss(PokemonEntity boss) {
        if (bossPos == null || boss.isRemoved() || raid.getCurrentHealth() <= 0) return;
        boss.getNavigation().stop();
        if (boss.position().distanceToSqr(bossPos) > 0.01) boss.moveTo(bossPos.x, bossPos.y, bossPos.z, boss.getYRot(), 0);
        if (watchedEntity != null && (watchedEntity.isRemoved() || ticks > watchUntil)) watchedEntity = null;
        float targetYaw;
        if (watchedEntity == null) targetYaw = MegaArena.YAW + 180;
        else targetYaw = SvRaidIntro.getYawTowards(bossPos, watchedEntity.position());
        float yaw = boss.yBodyRot + Mth.clamp(Mth.wrapDegrees(targetYaw - boss.yBodyRot), -MAX_TURN_PER_TICK, MAX_TURN_PER_TICK);
        boss.setYRot(yaw);
        boss.setYHeadRot(yaw);
        boss.setYBodyRot(yaw);
    }

    void onMoveUsed(@Nullable Entity user, @Nullable Entity target) {
        Entity other = user == fight.boss.entity ? target : user;
        if (other == null || other == fight.boss.entity) return;
        watchedEntity = other;
        watchUntil = ticks + WATCH_TICKS;
    }

    void runAway(ServerPlayer player) {
        Fighter fighter = fight.fighters.get(player.getUUID());
        if (fighter == null) return;
        if (fight.fighters.size() == 1) {
            fight.end(Component.translatable("raid_den_plus.megafight.left"), false);
            return;
        }
        send(player, new DuelStatePacket(-1, 0, false));
        SvRaidAllies.hideFrom(player);
        SvRaidIntro.releasePlayer(player);
        leaveBattle(player);
        SvRaidAccess.removeFromRaid(player);
        fight.trainers.removeFighter(fighter, player);
    }

    private void sendBar(ServerPlayer player, PokemonBattle battle) {
        BattlePokemon foe = SvRaidHud.getBossPokemon(battle);
        if (foe == null || !ServerPlayNetworking.canSend(player, BossBarPacket.TYPE)) return;
        var status = foe.getEffectedPokemon().getStatus();
        BossBarPacket bar = new BossBarPacket(fight.bossTitle,
                Math.clamp(raid.getCurrentHealth() / Math.max(1f, raid.getMaxHealth()), 0f, 1f), status == null ? ""
                : status.getStatus().getShowdownName(), DuelBattles.getBossStatStages(raid));
        if (!bar.equals(lastSentBars.put(player.getUUID(), bar))) ServerPlayNetworking.send(player, bar);
    }

    void onStartFailed(ServerPlayer player) {
        Fighter fighter = fight.fighters.get(player.getUUID());
        if (fighter == null) return;
        player.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
        fighter.outOfFight = true;
    }

    void onBossBeaten() {
        if (fight.isOver) return;
        List<ServerPlayer> players = new ArrayList<>();
        for (Fighter fighter : fight.fighters.values()) if (fight.getPlayer(fighter) != null) players.add(fight.getPlayer(fighter));
        close(players, true);
        fight.boss.hp = 0;
        fight.boss.entity.getPokemon().heal();
        fight.win();
    }

    void close(List<ServerPlayer> players, boolean won) {
        if (closed) return;
        closed = true;
        for (ServerPlayer player : players) {
            send(player, new DuelStatePacket(-1, 0, won));
            SvRaidAllies.hideFrom(player);
            SvRaidIntro.releasePlayer(player);
            leaveBattle(player);
        }
    }

    private void leaveBattle(ServerPlayer player) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (battle != null) {
            raid.getBattles().remove(battle);
            ((IRaidBattle) battle).crd_setRaidSession(null);
            if (!battle.getEnded()) battle.stop();
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getEntity() != null) pokemon.recall();
        }
    }

    private static void send(ServerPlayer player, DuelStatePacket payload) {
        if (ServerPlayNetworking.canSend(player, DuelStatePacket.TYPE)) ServerPlayNetworking.send(player, payload);
    }
}
