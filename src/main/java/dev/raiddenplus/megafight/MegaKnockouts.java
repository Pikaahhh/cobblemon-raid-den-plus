package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.DuelBattles;
import io.netty.buffer.ByteBuf;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The knock-out stages of a Mega raid's regular battle, at 3, 6, 9 and 10. */
final class MegaKnockouts {
    static final int FIRST = 3;
    static final int SECOND = 6;
    static final int THIRD = 9;
    static final int LAST = 10;
    private static final String KEY = "raid_den_plus.megafight.knockouts_";
    private static final int REST = 100;
    private static final int OVERTIME = 100;
    private static final int[] LENGTH = {62, 66, 84};
    private static final int[] CRY = {34, 8, 6};
    private static final int[] RAISE = {40, 24, 4};
    private static final int BURST = (int) (KnockoutScene.BURST * 20);
    private static final int AGAIN = (int) (KnockoutScene.AGAIN * 20);
    private static final int MOVE = 26;
    private static final int FALLEN = 110;
    private static final int SEEN = 24;

    record Stage(int boss, int stage) implements CustomPacketPayload {
        static final Type<Stage> TYPE = new Type<>(RaidDenPlus.id("mega_duel_knockouts"));
        static final StreamCodec<ByteBuf, Stage> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Stage::boss, ByteBufCodecs.VAR_INT,
                Stage::stage, Stage::new);

        @Override
        public Type<Stage> type() {
            return TYPE;
        }
    }

    private final MegaFight fight;
    private final RaidInstance raid;
    private final DuelBattles.Hold hold;
    private final Deque<Integer> due = new ArrayDeque<>();
    private int count;
    private int stage, ticks, waited;
    private @Nullable PokemonBattle shows;
    private int hits, fallen, fought;
    private @Nullable String move;

    MegaKnockouts(MegaFight fight, RaidInstance raid) {
        this.fight = fight;
        this.raid = raid;
        hold = new DuelBattles.Hold(raid, () -> fight.over || stage == 0 && due.isEmpty());
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Stage.TYPE, Stage.CODEC);
        CobblemonEvents.BATTLE_FAINTED.subscribe(Priority.NORMAL, event -> {
            BattlePokemon fainted = event.getKilled();
            if (fainted.getActor() instanceof PlayerBattleActor trainer
                    && MegaFights.BY_PLAYER.get(trainer.getUuid()) instanceof MegaFight fight && fight.duel != null) {
                fight.duel.knockouts.fainted(event.getBattle(), fainted);
            }
            return Unit.INSTANCE;
        });
    }

    private void fainted(PokemonBattle battle, BattlePokemon who) {
        if (fight.over || stage == LAST || !DuelBattles.live(raid).contains(battle)) return;
        count++;
        RaidDenPlus.LOGGER.debug("Mega raid knock-out {}: {}", count, who.getEffectedPokemon().getSpecies().getName());
        if (!isStage(count)) return;
        due.add(count);
    }

    private static boolean isStage(int count) {
        return count == FIRST || count == SECOND || count == THIRD || count == LAST;
    }

    private void set(int to) {
        count = to;
        if (stage == 0 && isStage(to)) due.add(to);
    }

    void tick() {
        if (stage > 0) {
            ticks++;
            if (stage == LAST) {
                last();
            } else {
                raises();
            }
            return;
        }
        if (due.isEmpty()) return;
        if (DuelBattles.beaten(raid)) {
            due.clear();
            hold.clear();
            return;
        }
        if (out().isEmpty() || fight.duel.sending() || !hold.quiet() && waited++ < REST) return;
        waited = 0;
        begin(due.poll());
    }

    boolean ending() {
        return stage == LAST;
    }

    private void begin(int which) {
        stage = which;
        ticks = 0;
        shows = null;
        hold.all();
        PokemonEntity boss = fight.boss.entity;
        RaidDenPlus.LOGGER.debug("Mega raid: {} knock-outs, stage {}", count, which);
        Stage told = new Stage(boss.getId(), which);
        for (ServerPlayer p : PlayerLookup.tracking(boss)) {
            if (ServerPlayNetworking.canSend(p, Stage.TYPE)) ServerPlayNetworking.send(p, told);
        }
        sound(MegaFightSounds.BOSS_BIG_CHARGE);
        if (which == LAST) {
            move = MegaFinisher.of(fight);
            DuelBattles.say(raid, Component.translatable(KEY + which, fight.bossName, Component.translatable("cobblemon.move." + move)));
            boss.cry();
            DuelBattles.look(raid, boss, MOVE / 20f + 0.2f);
        } else {
            DuelBattles.say(raid, Component.translatable(KEY + which, fight.bossName));
            DuelBattles.look(raid, boss, LENGTH[which / 3 - 1] / 20f + 0.3f);
        }
    }

    private void raises() {
        int which = stage / 3 - 1;
        if (ticks == CRY[which]) fight.boss.entity.cry();
        if (stage != FIRST && ticks == BURST) sound(MegaFightSounds.BOSS_HEAT_UP);
        if (stage == THIRD && ticks == AGAIN) sound(MegaFightSounds.BOSS_ROAR);
        if (ticks == RAISE[which]) {
            List<PokemonBattle> all = DuelBattles.live(raid);
            shows = all.stream().filter(hold::holds).findFirst().orElse(null);
            if (shows != null) {
                hold.through(shows, () -> DuelBattles.raise(raid, shows, stats(), stage == FIRST ? 1 : 2));
            }
        }
        if (ticks < LENGTH[which] || shows != null && !shows.getEnded() && !hold.holds(shows) && ticks < LENGTH[which] + OVERTIME) return;
        if (shows != null) DuelBattles.even(raid, shows);
        stage = 0;
        if (due.isEmpty()) hold.clear();
    }

    private void sound(SoundEvent which) {
        MegaFightSounds.play(fight.level, fight.boss.centre(), which, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    private List<Stat> stats() {
        Pokemon boss = fight.boss.entity.getPokemon();
        return switch (stage) {
            case FIRST -> List.of(boss.getAttack() >= boss.getSpecialAttack() ? Stats.ATTACK : Stats.SPECIAL_ATTACK);
            case SECOND -> List.of(boss.getDefence() >= boss.getSpecialDefence() ? Stats.DEFENCE : Stats.SPECIAL_DEFENCE);
            default -> List.of(Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED);
        };
    }

    private void last() {
        PokemonEntity boss = fight.boss.entity;
        if (ticks == MOVE) {
            List<PokemonEntity> on = out();
            double hit = MegaFinisher.HIT;
            try {
                hit = MegaFinisher.plays(boss, move, on);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show a Mega raid boss's last move", e);
            }
            hits = MOVE + (int) Math.round(hit * 20);
            fallen = 0;
            DuelBattles.film(raid, boss, on, move, (float) hit + 1.5f);
        }
        if (ticks <= MOVE || ticks < hits) return;
        if (ticks == hits) {
            sound(MegaFightSounds.BOSS_BIG_RELEASE);
            hold.all();
            fought = DuelBattles.live(raid).size();
            for (PokemonBattle battle : DuelBattles.live(raid)) {
                hold.through(battle, () -> DuelBattles.fell(battle));
            }
            return;
        }
        if (fallen == 0 && (DuelBattles.live(raid).stream().allMatch(hold::holds) || ticks > hits + FALLEN)) fallen = ticks;
        boolean gone = DuelBattles.live(raid).size() < fought;
        if (gone || fallen > 0 && ticks >= fallen + SEEN)
            fight.end(Component.translatable("raid_den_plus.megafight.lost", fight.bossName), false);
    }

    private List<PokemonEntity> out() {
        List<PokemonEntity> out = new ArrayList<>();
        for (PokemonBattle battle : DuelBattles.live(raid)) {
            for (var slot : battle.getSide1().getActivePokemon()) {
                BattlePokemon mon = slot.getBattlePokemon();
                if (mon != null && mon.getHealth() > 0 && mon.getEntity() != null) out.add(mon.getEntity());
            }
        }
        return out;
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("knockouts").then(Commands.argument("count", IntegerArgumentType.integer(0, LAST)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            MegaFight fight = MegaFights.BY_PLAYER.get(p.getUUID());
            if (fight == null || fight.duel == null || fight.over || BattleRegistry.getBattleByParticipatingPlayer(p) == null) {
                c.getSource().sendFailure(Component.literal("[megafight] you're not in a Mega raid's regular battle"));
                return 0;
            }
            int count = IntegerArgumentType.getInteger(c, "count");
            fight.duel.knockouts.set(count);
            c.getSource().sendSuccess(() -> Component.literal("[megafight] " + count + " knock-outs"), false);
            return 1;
        }));
    }
}
