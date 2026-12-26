package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import com.cobblemon.mod.common.battles.SuccessfulBattleStart;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.dispatch.DispatchResultKt;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.asymmetric.battles.common.api.AsymmetricBattleBuilder;
import com.necro.asymmetric.battles.common.api.BattleParticipant;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.support.RaidSupport;
import com.necro.raid.dens.common.network.RaidDenNetworkMessages;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents;
import com.necro.raid.dens.common.showdown.events.StartRaidShowdownEvent;
import com.necro.raid.dens.common.util.IRaidBattle;
import com.necro.raid.dens.common.util.ITransformer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.helper.HelperNpc;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** A helper trainer's own battle against the raid boss: a real Cobblemon battle with no player in it. */
final class SvRaidHelperBattle {
    static final int THINK_MIN = 30;
    static final int THINK_MAX = 80;
    static final double[] RATE_HIT = {0.14, 0.14, 0.17, 0.22, 0.35, 0.42, 0.45};
    static final int[] RATE_TICKS = {360, 360, 320, 280, 240, 240, 240};
    static final double[] AVERAGE_TERA = {0.30, 0.42, 0.60, 0.23, 0.21, 0.13, 0.12};
    static final double[] AVERAGE_MAX = {0.41, 0.38, 0.53, 0.32, 0.18, 0.18, 0.21};
    static final double[] DOWNTIME = {1.07, 1.10, 1.13, 1.19, 1.29, 1.45, 1.47};
    static final double TYPICAL = 0.2;
    static final double STRENGTH_SPAN = 6;
    static final double MOST = 2.5;
    static final double GOOD = 0.08;
    static final double GOOD_MOST = 1.12;
    static final double MAKE_UP = 0.8;
    static final double MAKE_UP_LEAST = 0.25;
    static final double MAKE_UP_MOST = 2.5;
    private static final double TURN_TICKS = 190;
    private static final double TURN_LEAST = 100;
    private static final double TURN_MOST = 480;
    private static final double TURN_WEIGHT = 0.35;
    private static final int STUCK = 800;
    static final int SILENT = 300;
    private static final int ASK_AGAIN = 100;
    private static final int APART = 3;
    private static long nextGo;
    private static final Map<PokemonBattle, SvRaidHelperBattle> ON = new HashMap<>();
    private static final Random RANDOM = new Random();
    static @Nullable Consumer<String> listener;
    static final Map<String, Tally> TALLIES = new HashMap<>();
    private static final Set<UUID> STARTED = new HashSet<>();

    static final class Tally {
        int battles, turns, faints;
        double seconds, shown, shared;
    }

    static final class Bank {
        final String kind;
        int turns;
        double meant, dealt;

        Bank(String kind) {
            this.kind = kind;
        }
    }

    private static final Map<RaidInstance, Bank> BANKS = new WeakHashMap<>();
    static final Deque<Bank> LAST = new ArrayDeque<>();

    final RaidInstance raid;
    final PokemonBattle battle;
    private final Bank bank;
    final SvRaidHelperActor side;
    private final AIBattleActor boss;
    private final PokemonEntity mon;
    private final String name;
    private final int star;
    private final boolean max;
    private final Tally tally;
    private @Nullable ShowdownActionRequest bossAsked;
    private boolean over;
    private int busy, silent;
    private boolean answering;
    private boolean went;
    private int played;
    private long answerAt = -1;
    private long askedAt = -1;
    private double turnTicks = TURN_TICKS;
    private double strength = -1;
    private @Nullable String bossTypes;
    private int turn, hpBefore;
    private double shown, shared;
    private double makeUp = -1;
    private final StringBuilder told = new StringBuilder();

    private SvRaidHelperBattle(RaidInstance raid, PokemonBattle battle, SvRaidHelperActor side, AIBattleActor boss, PokemonEntity mon,
            String name) {
        this.raid = raid;
        this.battle = battle;
        this.side = side;
        this.boss = boss;
        this.mon = mon;
        this.name = name;
        this.star = Mth.clamp(SvRaidWin.raidStars(raid), 1, 7) - 1;
        this.max = MaxRaids.isMax(raid);
        String kind = (max ? "Max " : "Tera ") + (star + 1);
        this.tally = TALLIES.computeIfAbsent(kind, k -> new Tally());
        this.bank = BANKS.computeIfAbsent(raid, k -> {
            Bank made = new Bank(kind);
            LAST.add(made);
            if (LAST.size() > 12) LAST.poll();
            return made;
        });
        this.hpBefore = mon.getPokemon().getCurrentHealth();
    }

    static @Nullable SvRaidHelperBattle of(@Nullable PokemonBattle battle) {
        return battle == null || ON.isEmpty() ? null : ON.get(battle);
    }

    static void forget() {
        ON.clear();
        TALLIES.clear();
        STARTED.clear();
        BANKS.clear();
        LAST.clear();
        nextGo = 0;
        listener = null;
    }

    static boolean keeps(BattleActor actor) {
        if (ON.isEmpty()) return false;
        try {
            SvRaidHelperBattle fight = of(actor.getBattle());
            return fight != null && !fight.over && !fight.answering;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static int running() {
        return ON.size();
    }

    static long leftOver() {
        Set<UUID> on = new HashSet<>();
        for (PokemonBattle each : ON.keySet()) {
            on.add(each.getBattleId());
        }
        return STARTED.stream().filter(id -> !on.contains(id) && BattleRegistry.getBattle(id) != null).count();
    }

    static @Nullable SvRaidHelperBattle start(RaidInstance raid, UUID id, String name, HelperNpc npc, PokemonEntity mon) {
        PokemonEntity bossEntity = SvRaidAccess.boss(raid);
        RaidBoss raidBoss = raid.boss();
        if (bossEntity == null || raidBoss == null || raid.isFinished()) return null;
        Pokemon pokemon = mon.getPokemon();
        SvRaidHelperActor side = new SvRaidHelperActor(id, npc, name, new BattlePokemon(pokemon, pokemon, entity -> Unit.INSTANCE));
        PokemonBattleActor boss = BattleParticipant
                .wild(bossEntity, Cobblemon.INSTANCE.getConfig().getDefaultFleeDistance() * 5f,
                        CustomRaidRegistries.AI_REGISTRY.get(raidBoss.getRaidAI()).get())
                .toActor();
        Pokemon shape = ((ITransformer) bossEntity).crd_getTransformTarget();
        if (shape != null) ((ITransformer) boss).crd_setTransformTarget(shape);
        BattleFormat format = raidBoss.getBattleFormat().format();
        int actors = format.getBattleType().getActorsPerSide();
        BattleStartResult result = BattleRegistry.startBattle(format, AsymmetricBattleBuilder.createSide(actors, side),
                AsymmetricBattleBuilder.createSide(actors, boss), true);
        if (!(result instanceof SuccessfulBattleStart started)) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle didn't start: {}", name, result);
            return null;
        }
        PokemonBattle battle = started.getBattle();
        SvRaidHelperBattle fight = new SvRaidHelperBattle(raid, battle, side, boss, mon, name);
        ON.put(battle, fight);
        if (DevBuild.on()) STARTED.add(battle.getBattleId());
        battle.getOnEndHandlers().add(ended -> {
            fight.ended();
            return Unit.INSTANCE;
        });
        try {
            ((IRaidBattle) battle).crd_setRaidSession(raid.session());
            raid.getBattles().add(battle);
            raid.sendEvent(new StartRaidShowdownEvent(raid.getBattleState(), false, false), battle);
            raid.sendEvent(new ShowdownEvents.DoNothingShowdownEvent(), battle);
            if (fight.max) {
                MaxRaids.battleAdded(raid, battle);
            } else {
                SvRaidTera.battleAdded(raid, battle);
            }
            mon.setBattleId(battle.getBattleId());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle couldn't join the raid", name, e);
            fight.stop("it couldn't join the raid");
            return null;
        }
        fight.tally.battles++;
        RaidDenPlus.LOGGER.debug("{}'s {} Lv. {} battles the boss (battle {}, {} in the raid; damage to the raid x{})", name,
                pokemon.getSpecies().getName(), pokemon.getLevel(), battle.getBattleId().toString().substring(0, 8),
                raid.getBattles().size(), String.format(Locale.ROOT, "%.2f", fight.scale()));
        return fight;
    }

    void stop(String why) {
        if (over) return;
        RaidDenPlus.LOGGER.debug("{}'s battle stopped: {}", name, why);
        try {
            battle.getDispatches().clear();
            if (!battle.getEnded()) battle.stop();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop {}'s battle cleanly", name, e);
        }
        ended();
    }

    private void ended() {
        if (over) return;
        over = true;
        tell(false);
        ON.remove(battle);
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        UUID id = battle.getBattleId();
        if (!mon.isRemoved() && id.equals(mon.getBattleId())) mon.setBattleId(null);
    }

    boolean over() {
        return over || battle.getEnded();
    }

    int played() {
        return played;
    }

    void tick(long now, boolean fighting) {
        if (over()) return;
        tally.seconds += 1 / 20.0;
        busy = battle.getDispatches().isEmpty() && battle.getDispatchResult().canProceed() ? 0 : busy + 1;
        if (busy > STUCK) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle was stuck for {} s, restarting it", name, STUCK / 20);
            stop("stuck");
            return;
        }
        mend();
        if (!side.asked()) {
            silent = busy == 0 ? silent + 1 : 0;
            if (silent > SILENT && !RaidTurns.shared(battle)) {
                RaidDenPlus.LOGGER.warn("{}'s raid battle hasn't asked for a move {} s after turn {}, restarting it", name, SILENT / 20,
                        turn);
                stop("no new turn came");
            }
            return;
        }
        silent = 0;
        if (askedAt < 0) newTurn(now);
        if (!fighting || SvRaidAccess.health(raid) <= 0 || SvRaidTimer.outOfTime(raid) || SvRaidAccess.finished(raid)) return;
        if (RaidTurns.shared(battle)) {
            side.decide();
            return;
        }
        if (now < answerAt || now < nextGo) return;
        nextGo = now + APART;
        if (boss.getMustChoose() && now >= answerAt + ASK_AGAIN) {
            boss.onChoiceRequested();
            if (boss.getMustChoose()) answerAt = now;
        }
        go();
    }

    private void newTurn(long now) {
        tell(true);
        if (!max && answerAt >= 0) {
            double took = Mth.clamp(now - answerAt + (THINK_MIN + THINK_MAX) / 2.0, TURN_LEAST, TURN_MOST);
            turnTicks += (took - turnTicks) * TURN_WEIGHT;
        }
        askedAt = now;
        answerAt = now + THINK_MIN + RANDOM.nextInt(THINK_MAX - THINK_MIN + 1);
        turn = battle.getTurn();
        String types = RaidShowdown.types(battle.getBattleId().toString());
        if (strength < 0 || !types.equals(bossTypes)) {
            if (bossTypes != null) {
                side.typesChanged();
                RaidDenPlus.LOGGER.debug("{}'s battle: the boss changed type to {} from {}", name, types, bossTypes);
            }
            bossTypes = types;
            strength = side.strength();
        }
    }

    void mend() {
        side.mend();
        if (boss.getRequest() != null) {
            bossAsked = boss.getRequest();
        } else if (bossAsked != null && (boss.getMustChoose() || !boss.getResponses().isEmpty())) {
            boss.setRequest(bossAsked);
        }
    }

    void go() {
        if (over()) return;
        mend();
        if (boss.getMustChoose()) return;
        side.answer();
        askedAt = -1;
        for (BattleActor each : battle.getActors()) {
            if (each.getMustChoose()) return;
        }
        if (!battle.getCaptureActions().isEmpty()) return;
        boolean sent = false;
        for (BattleActor each : battle.getActors()) {
            if (each.getResponses().isEmpty() || each.getRequest() == null) continue;
            each.writeShowdownResponse();
            sent = true;
        }
        answering = true;
        try {
            for (BattleActor each : battle.getActors()) {
                each.getResponses().clear();
                each.setRequest(null);
            }
        } finally {
            answering = false;
        }
        bossAsked = null;
        went = true;
        if (!sent) RaidDenPlus.LOGGER.debug("{}'s turn {} was already sent", name, turn);
    }

    private double worth() {
        double good = strength < 0 ? 1 : Mth.clamp(Math.pow(Math.max(strength, 1e-3) / average(), GOOD), 1 / GOOD_MOST, GOOD_MOST);
        return good * (max ? RATE_HIT[star] : RATE_HIT[star] * turnTicks / RATE_TICKS[star] * DOWNTIME[star]);
    }

    private double average() {
        return (max ? AVERAGE_MAX : AVERAGE_TERA)[star];
    }

    private double scale() {
        return scale(worth(), average(), strength);
    }

    static double scale(double worth, double average, double strength) {
        return worth / (strength < 0 ? average
                : Math.pow(average, TYPICAL)
                        * Math.pow(Mth.clamp(strength, average / STRENGTH_SPAN, average * STRENGTH_SPAN), 1 - TYPICAL));
    }

    private void settle() {
        if (makeUp >= 0) return;
        double worth = worth();
        makeUp = Mth.clamp(1 + MAKE_UP * (bank.meant - bank.dealt) / worth, MAKE_UP_LEAST, MAKE_UP_MOST);
        bank.meant += worth;
        bank.turns++;
    }

    static float shared(RaidInstance raid, @Nullable PokemonBattle battle, float damage) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || damage <= 0 || damage >= raid.getMaxHealth()) return damage;
        double own = bossHealth(raid);
        fight.settle();
        float out = Math.max(1, Math.round(Math.min(damage * fight.scale() * fight.makeUp, MOST * fight.worth() * own - fight.shared)));
        fight.shown += damage;
        fight.shared += out;
        fight.bank.dealt += out / own;
        fight.tally.shown += damage / own;
        fight.tally.shared += out / own;
        return out;
    }

    private static double bossHealth(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        return boss == null ? 1 : Math.max(1, boss.getPokemon().getMaxHealth());
    }

    static void moveUsed(MoveInstruction move, PokemonBattle battle) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || fight.over) return;
        try {
            fight.note(move);
            BattlePokemon user = move.getUserPokemon();
            if (user == null || user.getActor() != fight.side) return;
            RaidInstance raid = fight.raid;
            battle.dispatchGo(() -> {
                String pokemon = text(user.getEffectedPokemon().getDisplayName(false));
                String used = text(move.getMove().getDisplayName());
                for (ServerPlayer player : SvRaidAccess.players(raid)) {
                    RaidDenNetworkMessages.RAID_LOG.accept(player, pokemon, used);
                }
                if (!raid.isFinished() && raid.canSync()) support(raid, battle, user, move.getMove().getName());
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't pass on {}'s move", fight.name, e);
        }
    }

    private static void support(RaidInstance raid, PokemonBattle battle, BattlePokemon user, String move) {
        UUID id = user.getUuid();
        boolean shown;
        if (move.equals("dragoncheer")) {
            raid.broadcastToOthers(new ShowdownEvents.DragonCheerShowdownEvent(), battle);
            shown = true;
        } else {
            RaidSupport given = CustomRaidRegistries.RAID_SUPPORT_REGISTRY.get(move);
            if (given == null) return;
            if (given.cure()) raid.broadcastToOthers(new ShowdownEvents.SupportCureShowdownEvent(), battle);
            if (given.heal() > 0) raid.broadcastToOthers(new ShowdownEvents.SupportHealShowdownEvent(given.heal()), battle);
            given.boosts()
                    .forEach((stat, stages) -> raid.broadcastToOthers(new ShowdownEvents.SupportBoostShowdownEvent(move, stat, stages),
                            battle));
            shown = given.sendUpdate();
        }
        if (!shown) return;
        CustomRaidRegistries.RAID_SUPPORT_REGISTRY.addToQueue(id);
        battle.dispatch(() -> {
            CustomRaidRegistries.RAID_SUPPORT_REGISTRY.removeFromQueue(id);
            return DispatchResultKt.getGO();
        });
    }

    private static String text(Component name) {
        ComponentContents contents = name.getContents();
        return contents instanceof TranslatableContents t ? t.getKey()
                : contents instanceof PlainTextContents p ? p.text() : name.getString();
    }

    static @Nullable Component lost(PokemonBattle battle, Component line) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || !(line.getContents() instanceof TranslatableContents t) || !t.getKey().equals("cobblemon.battle.win"))
            return null;
        return Component.translatable("cobblemon.battle.lose", fight.side.getName()).withStyle(ChatFormatting.RED);
    }

    private void note(MoveInstruction move) {
        Set<String> results = new LinkedHashSet<>();
        for (InterpreterInstruction each : move.getInstructionSet().findInstructionsCausedBy(move)) {
            String what = each.getClass().getSimpleName().replace("Instruction", "");
            if (!what.isEmpty() && !what.endsWith("Damage") && !what.equals("Ignored")) results.add(what);
        }
        BattlePokemon user = move.getUserPokemon();
        if (user != null && user.getActor() == side)
            side.seen(move.getMove().getName(), results.contains("Immune"), results.contains("Fail"));
        if (!told.isEmpty()) told.append("; ");
        told.append(user != null && user.getActor() == side ? "used " : "the boss used ").append(move.getMove().getName());
        if (!results.isEmpty()) told.append(" (").append(String.join(", ", results)).append(')');
    }

    private void tell(boolean done) {
        Pokemon pokemon = mon.getPokemon();
        int hp = pokemon.getCurrentHealth();
        if (went && (done || !told.isEmpty())) {
            settle();
            played++;
            tally.turns++;
            if (told.isEmpty()) told.append("did nothing");
            double own = bossHealth(raid);
            String line = String.format(Locale.ROOT,
                    "%s's %s, turn %d: %s. Dealt %.0f (%.0f%% of the boss's own HP), %.0f off the raid (x%.2f, x%.2f to even out). HP %d -> %d of %d%s",
                    name, pokemon.getSpecies().getName(), turn, told, shown, 100 * shown / own, shared, scale(), makeUp, hpBefore, hp,
                    pokemon.getMaxHealth(), pokemon.getStatus() == null ? "" : ", " + pokemon.getStatus().getStatus().getShowdownName());
            RaidDenPlus.LOGGER.debug("{}", line);
            if (listener != null) listener.accept(line);
            if (hp <= 0 && hpBefore > 0) tally.faints++;
        }
        hpBefore = hp;
        shown = shared = 0;
        told.setLength(0);
        went = false;
        makeUp = -1;
    }
}
