package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.DuelBattles;
import io.netty.buffer.ByteBuf;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class MegaKnockouts {
    static final int FIRST = 3;
    static final int SECOND = 6;
    static final int THIRD = 9;
    static final int LAST = 10;

    private static final List<Integer> STAGES = List.of(FIRST, SECOND, THIRD, LAST);
    private static final String MESSAGE_KEY = "raid_den_plus.megafight.knockouts_";
    private static final int MAX_WAIT_TICKS = 100;

    private static final int MAX_BOOST_OVERTIME = 100;
    private static final int FINISHER_TICK = 26;
    private static final int MAX_FAINT_TICKS = 110;
    private static final int FAINT_SEEN_TICKS = 24;

    private static final int[] SCENE_LENGTHS = {62, 66, 84};
    private static final int[] CRY_TICKS = {34, 8, 6};
    private static final int[] STAT_BOOST_TICKS = {40, 24, 4};
    private static final int BURST_TICK = (int) (KnockoutScene.FIRST_BURST_TIME * 20);
    private static final int SECOND_ROAR_TICK = (int) (KnockoutScene.SECOND_BURST_TIME * 20);

    record KnockoutPacket(int boss, int stage) implements CustomPacketPayload {
        static final Type<KnockoutPacket> TYPE = new Type<>(RaidDenPlus.id("mega_duel_knockouts"));
        static final StreamCodec<ByteBuf, KnockoutPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, KnockoutPacket::boss,
                ByteBufCodecs.VAR_INT, KnockoutPacket::stage,
                KnockoutPacket::new);

        @Override public Type<KnockoutPacket> type() { return TYPE; }
    }

    private final MegaFight fight;
    private final RaidInstance raid;
    private final DuelBattles.BattlePause hold;
    private final Deque<Integer> pendingStages = new ArrayDeque<>();

    private int count;
    private int stage;
    private int ticks;
    private int waitedTicks;
    private int hitTick;
    private int faintedTick;
    private int battlesAtHit;
    private @Nullable PokemonBattle boostedBattle;
    private @Nullable String finisher;

    MegaKnockouts(MegaFight fight, RaidInstance raid) {
        this.fight = fight;
        this.raid = raid;
        hold = new DuelBattles.BattlePause(raid, () -> fight.isOver || stage == 0 && pendingStages.isEmpty());
    }

    static void register() {
        Packets.registerToClient(KnockoutPacket.TYPE, KnockoutPacket.CODEC);
        CobblemonEvents.BATTLE_FAINTED.subscribe(Priority.NORMAL, event -> {
            if (event.getKilled().getActor() instanceof PlayerBattleActor trainer
                    && MegaFights.BY_PLAYER.get(trainer.getUuid()) instanceof MegaFight fight && fight.duel != null) {
                fight.duel.knockouts.onFainted(event.getBattle());
            }
            return Unit.INSTANCE;
        });
    }

    private void onFainted(PokemonBattle battle) {
        if (fight.isOver || stage == LAST || !DuelBattles.getLiveBattles(raid).contains(battle)) return;
        if (STAGES.contains(++count)) pendingStages.add(count);
    }

    private void setCount(int newCount) {
        count = newCount;
        if (stage == 0 && STAGES.contains(newCount)) pendingStages.add(newCount);
    }

    void tick() {
        if (stage > 0) {
            ticks++;
            if (stage == LAST) tickFinisher();
            else tickBoost();
            return;
        }
        if (pendingStages.isEmpty()) return;
        if (DuelBattles.isBossBeaten(raid)) {
            pendingStages.clear();
            hold.releaseAll();
            return;
        }
        if (getActivePokemon().isEmpty() || fight.duel.isSendingOut() || !hold.areOthersIdle() && waitedTicks++ < MAX_WAIT_TICKS) return;
        waitedTicks = 0;
        startStage(pendingStages.poll());
    }

    boolean isEnding() { return stage == LAST; }

    private void startStage(int newStage) {
        stage = newStage;
        ticks = 0;
        boostedBattle = null;
        hold.pauseAll();
        PokemonEntity boss = fight.boss.entity;
        KnockoutPacket packet = new KnockoutPacket(boss.getId(), newStage);
        for (ServerPlayer player : PlayerLookup.tracking(boss)) Packets.send(player, packet);
        playSound(MegaFightSounds.BOSS_BIG_CHARGE);
        if (newStage == LAST) {
            finisher = MegaFinisher.pickMove(fight);
            DuelBattles.tellRaid(raid, Component.translatable(MESSAGE_KEY + newStage, fight.bossName,
                    Component.translatable("cobblemon.move." + finisher)));
            boss.cry();
            DuelBattles.lookAtBoss(raid, boss, FINISHER_TICK / 20f + 0.2f);
        } else {
            DuelBattles.tellRaid(raid, Component.translatable(MESSAGE_KEY + newStage, fight.bossName));
            DuelBattles.lookAtBoss(raid, boss, SCENE_LENGTHS[newStage / 3 - 1] / 20f + 0.3f);
        }
    }

    private void tickBoost() {
        int stageIndex = stage / 3 - 1;
        if (ticks == CRY_TICKS[stageIndex]) fight.boss.entity.cry();
        if (stage != FIRST && ticks == BURST_TICK) playSound(MegaFightSounds.BOSS_HEAT_UP);
        if (stage == THIRD && ticks == SECOND_ROAR_TICK) playSound(MegaFightSounds.BOSS_ROAR);
        if (ticks == STAT_BOOST_TICKS[stageIndex]) {
            boostedBattle = DuelBattles.getLiveBattles(raid).stream().filter(hold::isPaused).findFirst().orElse(null);
            if (boostedBattle != null) {
                hold.playThenPause(boostedBattle, () -> DuelBattles.raiseBossStats(raid, boostedBattle, getBoostedStats(),
                        stage == FIRST ? 1 : 2));
            }
        }

        if (ticks < SCENE_LENGTHS[stageIndex] || boostedBattle != null && !boostedBattle.getEnded() && !hold.isPaused(boostedBattle)
                && ticks < SCENE_LENGTHS[stageIndex] + MAX_BOOST_OVERTIME) {
            return;
        }
        if (boostedBattle != null) DuelBattles.matchBossStats(raid, boostedBattle);
        stage = 0;
        if (pendingStages.isEmpty()) hold.releaseAll();
    }

    private void playSound(SoundEvent sound) {
        MegaFightSounds.play(fight.level, fight.boss.centre(), sound, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    private List<Stat> getBoostedStats() {
        Pokemon boss = fight.boss.entity.getPokemon();
        return switch (stage) {
            case FIRST -> List.of(boss.getAttack() >= boss.getSpecialAttack() ? Stats.ATTACK : Stats.SPECIAL_ATTACK);
            case SECOND -> List.of(boss.getDefence() >= boss.getSpecialDefence() ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE);
            default -> List.of(Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED);
        };
    }

    private void tickFinisher() {
        PokemonEntity boss = fight.boss.entity;
        if (ticks == FINISHER_TICK) {
            List<PokemonEntity> targets = getActivePokemon();
            double hitSeconds = MegaFinisher.HIT_SECONDS;
            try {
                hitSeconds = MegaFinisher.playMove(boss, finisher, targets);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show a Mega raid boss's last move", e);
            }
            hitTick = FINISHER_TICK + (int) Math.round(hitSeconds * 20);
            faintedTick = 0;
            DuelBattles.filmMove(raid, boss, targets, finisher, (float) hitSeconds + 1.5f);
        }

        if (ticks <= FINISHER_TICK || ticks < hitTick) return;

        if (ticks == hitTick) {
            playSound(MegaFightSounds.BOSS_BIG_RELEASE);
            hold.pauseAll();
            battlesAtHit = DuelBattles.getLiveBattles(raid).size();
            for (PokemonBattle battle : DuelBattles.getLiveBattles(raid)) {
                hold.playThenPause(battle, () -> DuelBattles.faintActivePokemon(battle));
            }
            return;
        }

        if (faintedTick == 0 && (DuelBattles.getLiveBattles(raid).stream().allMatch(hold::isPaused) || ticks > hitTick + MAX_FAINT_TICKS)) {
            faintedTick = ticks;
        }
        if (DuelBattles.getLiveBattles(raid).size() < battlesAtHit || faintedTick > 0 && ticks >= faintedTick + FAINT_SEEN_TICKS) {
            fight.end(Component.translatable("raid_den_plus.megafight.lost", fight.bossName), false);
        }
    }

    private List<PokemonEntity> getActivePokemon() {
        return DuelBattles.getLiveBattles(raid).stream().flatMap(battle -> battle.getSide1().getActivePokemon().stream())
                .map(ActiveBattlePokemon::getBattlePokemon)
                .filter(pokemon -> pokemon != null && pokemon.getHealth() > 0 && pokemon.getEntity() != null)
                .map(BattlePokemon::getEntity).toList();
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("knockouts").then(Commands.argument("count", IntegerArgumentType.integer(0, LAST)).executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            MegaFight fight = MegaFights.BY_PLAYER.get(player.getUUID());
            if (fight == null || fight.duel == null || fight.isOver || BattleRegistry.getBattleByParticipatingPlayer(player) == null) {
                context.getSource().sendFailure(Component.literal("[megafight] you're not in a Mega raid's regular battle"));
                return 0;
            }
            int count = IntegerArgumentType.getInteger(context, "count");
            fight.duel.knockouts.setCount(count);
            context.getSource().sendSuccess(() -> Component.literal("[megafight] " + count + " knock-outs"), false);
            return 1;
        }));
    }
}
