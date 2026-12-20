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

/**
 * A helper trainer's own battle against the raid boss: a real Cobblemon battle with no player in it. SvRaidHelpers starts
 * one each time a helper's Pokémon is sent out, and it ends when that Pokémon faints or the raid does.
 * <p>It starts the way Raid Dens starts a raider's battle and counts as one of the raid's, so stat stages, status,
 * weather, Cheers, the Tera shield and the boss's actions are shared with it. It isn't in Raid Dens' list of players, so
 * lives, rewards and HP scaling aren't affected. Raid Dens never sends the turns of a battle with no player, so go does
 * that here. In a Max raid the shared round decides when (RaidTurns).
 * <p>The battle shows Showdown's real damage. Only what comes off the raid's shared HP is scaled (shared, from
 * mixin.RaidShieldMixin), so a helper is worth about RATE_HIT a turn at each star whatever Pokémon it brings. Turns that
 * fall short or go over are evened out by the helpers' next hits (Bank). None of it counts as a player's damage.
 */
final class SvRaidHelperBattle {
    /** In ticks: how long a helper thinks before each move in a battle of its own. */
    static final int THINK_MIN = 30, THINK_MAX = 80;
    /**
     * By star (1 to 7): the share of the boss's own max HP a helper is worth, per turn in a Max raid and per RATE_TICKS in
     * a Tera raid. A raid boss has 5 to 30 times its own HP (Raid Dens' multiplier). Helpers only assist at low stars, and
     * do more from 5 stars, where the shield would leave a lone player out of time.
     */
    static final double[] RATE_HIT = {0.14, 0.14, 0.17, 0.22, 0.35, 0.42, 0.45};
    static final int[] RATE_TICKS = {360, 360, 320, 280, 240, 240, 240};
    /**
     * By star: the share of the boss's max HP a typical helper's unscaled turn takes. Measured with SvRaidHelperSim so that
     * the average scaled turn is worth RATE_HIT.
     */
    static final double[] AVERAGE_TERA = {0.30, 0.42, 0.60, 0.23, 0.21, 0.13, 0.12}, AVERAGE_MAX = {0.41, 0.38, 0.53, 0.32, 0.18, 0.18, 0.21};
    /** By star: makes up for the time a Tera raid helper spends knocked out. */
    static final double[] DOWNTIME = {1.07, 1.10, 1.13, 1.19, 1.29, 1.45, 1.47};
    /**
     * How much of a helper's scale comes from its star's average instead of its own strength, how far that strength may be
     * from the average, and the most one turn counts for, in turns' worth.
     */
    static final double TYPICAL = 0.2, STRENGTH_SPAN = 6, MOST = 2.5;
    /** The extra worth of a good match-up: strength over the star's average to the power GOOD, up to GOOD_MOST. */
    static final double GOOD = 0.08, GOOD_MOST = 1.12;
    /** How much of the helpers' surplus or shortfall the next hit makes up, and the limits on that. */
    static final double MAKE_UP = 0.8, MAKE_UP_LEAST = 0.25, MAKE_UP_MOST = 2.5;
    /**
     * In ticks: the assumed length of a Tera raid turn before one has been timed, its limits, and the weight of each new
     * timing.
     */
    private static final double TURN_TICKS = 190, TURN_LEAST = 100, TURN_MOST = 480, TURN_WEIGHT = 0.35;
    /** In ticks: how long one thing may play before the battle counts as stuck. */
    private static final int STUCK = 800;
    /** In ticks: how long a battle may sit idle without asking for a new turn before it is restarted. */
    static final int SILENT = 300;
    /** In ticks: how long the boss may leave its choice open in a Tera raid before it is asked again. */
    private static final int ASK_AGAIN = 100;
    /**
     * In ticks: the gap between two helpers' turns. Showdown takes about 30 ms for a turn on the server thread, so two
     * never share a tick.
     */
    private static final int APART = 3;
    private static long nextGo;
    private static final Map<PokemonBattle, SvRaidHelperBattle> ON = new HashMap<>();
    private static final Random RANDOM = new Random();
    /** Extra listener for each helper turn (dev command), or null. */
    static @Nullable Consumer<String> listener;
    /** Damage dealt by helpers since the server started, by raid kind and star (dev command). */
    static final Map<String, Tally> TALLIES = new HashMap<>();
    /** Every helper battle started, to check that none outlives its raid (dev command). */
    private static final Set<UUID> STARTED = new HashSet<>();

    /** What helpers did at one star. Damage is in shares of the boss's own max HP, as shown and as taken off the raid. */
    static final class Tally {
        int battles, turns, faints;
        double seconds, shown, shared;
    }

    /** What a raid's helpers should have taken off it so far and what they did, in shares of the boss's own max HP. */
    static final class Bank {
        final String kind;
        int turns;
        double meant, dealt;

        Bank(String kind) {
            this.kind = kind;
        }
    }

    private static final Map<RaidInstance, Bank> BANKS = new WeakHashMap<>();
    /** The last raids' banks, for the dev command. */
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
    /** Ticks something has been playing, and ticks of nothing playing with no turn asked for. */
    private int busy, silent;
    /** Set while go clears the requests it has just answered (keeps). */
    private boolean answering;
    /** Whether this turn has been sent. */
    private boolean went;
    private int played;
    private long answerAt = -1, askedAt = -1;
    private double turnTicks = TURN_TICKS;
    /** The share of the boss's max HP its best move should take, or -1 before its first turn. */
    private double strength = -1;
    /** The boss's types when strength was worked out. */
    private @Nullable String bossTypes;
    private int turn, hpBefore;
    private double shown, shared;
    /** The multiplier that evens out this turn's damage (Bank), or -1 before its first hit. */
    private double makeUp = -1;
    private final StringBuilder told = new StringBuilder();

    private SvRaidHelperBattle(RaidInstance raid, PokemonBattle battle, SvRaidHelperActor side, AIBattleActor boss, PokemonEntity mon, String name) {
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

    /** The helper battle behind this battle, or null if it isn't a helper's. */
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

    /**
     * Whether a request about to be cleared must stay (mixin.RaidHelperRequestMixin). Raid Dens clears the requests of
     * battles with no player every 200 ticks. If that happens while the last turn is still playing, neither side is ever
     * asked again and the battle stops for good.
     */
    static boolean keeps(BattleActor actor) {
        if (ON.isEmpty()) return false;
        try {
            SvRaidHelperBattle fight = of(actor.getBattle());
            return fight != null && !fight.over && !fight.answering;
        } catch (RuntimeException e) {
            return false;   // not in a battle yet
        }
    }

    static int running() {
        return ON.size();
    }

    /** How many helper battles are over but still in Cobblemon's registry. Anything but 0 is a leak. */
    static long leftOver() {
        Set<UUID> on = new HashSet<>();
        for (PokemonBattle each : ON.keySet()) on.add(each.getBattleId());
        return STARTED.stream().filter(id -> !on.contains(id) && BattleRegistry.getBattle(id) != null).count();
    }

    // ------------------------------------------------------------------ start and end

    /** Starts a battle for a helper's Pokémon, or returns null when Cobblemon won't start one. */
    static @Nullable SvRaidHelperBattle start(RaidInstance raid, UUID id, String name, HelperNpc npc, PokemonEntity mon) {
        PokemonEntity bossEntity = SvRaidAccess.boss(raid);
        RaidBoss raidBoss = raid.boss();
        if (bossEntity == null || raidBoss == null || raid.isFinished()) return null;
        Pokemon pokemon = mon.getPokemon();
        SvRaidHelperActor side = new SvRaidHelperActor(id, npc, name, new BattlePokemon(pokemon, pokemon, entity -> Unit.INSTANCE));
        PokemonBattleActor boss = BattleParticipant.wild(bossEntity, Cobblemon.INSTANCE.getConfig().getDefaultFleeDistance() * 5f,
                CustomRaidRegistries.AI_REGISTRY.get(raidBoss.getRaidAI()).get()).toActor();
        Pokemon shape = ((ITransformer) bossEntity).crd_getTransformTarget();
        if (shape != null) ((ITransformer) boss).crd_setTransformTarget(shape);
        BattleFormat format = raidBoss.getBattleFormat().format();
        int actors = format.getBattleType().getActorsPerSide();
        BattleStartResult result = BattleRegistry.startBattle(format, AsymmetricBattleBuilder.createSide(actors, side), AsymmetricBattleBuilder.createSide(actors, boss), true);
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
            if (fight.max) MaxRaids.battleAdded(raid, battle);
            else SvRaidTera.battleAdded(raid, battle);
            mon.setBattleId(battle.getBattleId());   // puts it in its battle stance
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle couldn't join the raid", name, e);
            fight.stop("it couldn't join the raid");
            return null;
        }
        fight.tally.battles++;
        RaidDenPlus.LOGGER.debug("{}'s {} Lv. {} battles the boss (battle {}, {} in the raid; damage to the raid x{})", name, pokemon.getSpecies().getName(), pokemon.getLevel(),
                battle.getBattleId().toString().substring(0, 8), raid.getBattles().size(), String.format(Locale.ROOT, "%.2f", fight.scale()));
        return fight;
    }

    /** Stops the battle without a winner, if it is still going. */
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

    /** Removes the battle from the raid, however it ended. */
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

    /** The number of turns played. */
    int played() {
        return played;
    }

    // ------------------------------------------------------------------ turns

    /** Ticks the battle. While fighting is false (no raider battling or waiting to revive) the helper holds its move. */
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
            // in a shared round a helper may have nothing to do while the others play, and RaidTurns watches those
            if (silent > SILENT && !RaidTurns.shared(battle)) {
                RaidDenPlus.LOGGER.warn("{}'s raid battle hasn't asked for a move {} s after turn {}, restarting it", name, SILENT / 20, turn);
                stop("no new turn came");
            }
            return;
        }
        silent = 0;
        if (askedAt < 0) newTurn(now);
        if (!fighting || SvRaidAccess.health(raid) <= 0 || SvRaidTimer.outOfTime(raid) || SvRaidAccess.finished(raid)) return;
        if (RaidTurns.shared(battle)) {
            side.decide();   // the shared round shouldn't wait for helpers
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

    /** Called once the last turn has played and the next is asked for. */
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

    /** Puts back a request that was cleared before its choice was sent (keeps). */
    void mend() {
        side.mend();
        if (boss.getRequest() != null) bossAsked = boss.getRequest();
        else if (bossAsked != null && (boss.getMustChoose() || !boss.getResponses().isEmpty())) boss.setRequest(bossAsked);
    }

    /**
     * Sends the helper's move and the boss's once both are ready, as PokemonBattle.checkForInputDispatch does. Raid Dens
     * cancels that method in a battle with no player in it.
     */
    void go() {
        if (over()) return;
        mend();
        if (boss.getMustChoose()) return;
        side.answer();
        askedAt = -1;
        for (BattleActor each : battle.getActors()) if (each.getMustChoose()) return;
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

    // ------------------------------------------------------------------ damage

    /** What this helper's turn should take off the raid on average, as a share of the boss's own max HP. */
    private double worth() {
        double good = strength < 0 ? 1 : Mth.clamp(Math.pow(Math.max(strength, 1e-3) / average(), GOOD), 1 / GOOD_MOST, GOOD_MOST);
        return good * (max ? RATE_HIT[star] : RATE_HIT[star] * turnTicks / RATE_TICKS[star] * DOWNTIME[star]);
    }

    private double average() {
        return (max ? AVERAGE_MAX : AVERAGE_TERA)[star];
    }

    /** The multiplier for this helper's damage to the raid's HP. */
    private double scale() {
        return scale(worth(), average(), strength);
    }

    /** The multiplier that makes a helper of this strength worth this much a turn, given its star's average. */
    static double scale(double worth, double average, double strength) {
        return worth / (strength < 0 ? average
                : Math.pow(average, TYPICAL) * Math.pow(Mth.clamp(strength, average / STRENGTH_SPAN, average * STRENGTH_SPAN), 1 - TYPICAL));
    }

    /** Adds this turn to what the helpers should have taken, and works out how much of their surplus or shortfall it makes up. */
    private void settle() {
        if (makeUp >= 0) return;
        double worth = worth();
        makeUp = Mth.clamp(1 + MAKE_UP * (bank.meant - bank.dealt) / worth, MAKE_UP_LEAST, MAKE_UP_MOST);
        bank.meant += worth;
        bank.turns++;
    }

    /** The damage a hit does to the raid's shared HP (mixin.RaidShieldMixin). Only a helper's is changed. */
    static float shared(RaidInstance raid, @Nullable PokemonBattle battle, float damage) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || damage <= 0 || damage >= raid.getMaxHealth()) return damage;   // the full HP is SvRaidWin finishing the raid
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

    /** The boss's own max HP, without Raid Dens' multiplier. */
    private static double bossHealth(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        return boss == null ? 1 : Math.max(1, boss.getPokemon().getMaxHealth());
    }

    // ------------------------------------------------------------------ what the raiders see

    /**
     * Passes a helper's move on to the raid the way Raid Dens' MoveInstructionMixin does for a player's
     * (mixin.RaidMoveUsedMixin).
     */
    static void moveUsed(MoveInstruction move, PokemonBattle battle) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || fight.over) return;
        try {
            fight.note(move);
            BattlePokemon user = move.getUserPokemon();
            if (user == null || user.getActor() != fight.side) return;
            RaidInstance raid = fight.raid;
            battle.dispatchGo(() -> {
                String pokemon = text(user.getEffectedPokemon().getDisplayName(false)), used = text(move.getMove().getDisplayName());
                for (ServerPlayer player : SvRaidAccess.players(raid)) RaidDenNetworkMessages.RAID_LOG.accept(player, pokemon, used);
                if (!raid.isFinished() && raid.canSync()) support(raid, battle, user, move.getMove().getName());
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't pass on {}'s move", fight.name, e);
        }
    }

    /** Gives the raid's other Pokémon a support move's boosts, healing and cures, as Raid Dens does. */
    private static void support(RaidInstance raid, PokemonBattle battle, BattlePokemon user, String move) {
        RaidSupport support = CustomRaidRegistries.RAID_SUPPORT_REGISTRY.get(move);
        if (support != null) {
            support.boosts().forEach((stat, stages) -> raid.broadcastToOthers(new ShowdownEvents.SupportBoostShowdownEvent(move, stat, stages), battle));
            if (support.heal() > 0) raid.broadcastToOthers(new ShowdownEvents.SupportHealShowdownEvent(support.heal()), battle);
            if (support.cure()) raid.broadcastToOthers(new ShowdownEvents.SupportCureShowdownEvent(), battle);
            if (support.sendUpdate()) CustomRaidRegistries.RAID_SUPPORT_REGISTRY.addToQueue(user.getUuid());
        } else if (move.equals("dragoncheer")) {
            raid.broadcastToOthers(new ShowdownEvents.DragonCheerShowdownEvent(), battle);
            CustomRaidRegistries.RAID_SUPPORT_REGISTRY.addToQueue(user.getUuid());
        }
        battle.dispatch(() -> {
            CustomRaidRegistries.RAID_SUPPORT_REGISTRY.removeFromQueue(user.getUuid());
            return DispatchResultKt.getGO();
        });
    }

    /** A name as Raid Dens' log packet carries it: a translation key or plain text. */
    private static String text(Component name) {
        ComponentContents contents = name.getContents();
        return contents instanceof TranslatableContents t ? t.getKey() : contents instanceof PlainTextContents p ? p.text() : name.getString();
    }

    /**
     * The line for a helper's lost battle, "Mark is out of usable Pokémon!" instead of the boss winning. Null for any other
     * line.
     */
    static @Nullable Component lost(PokemonBattle battle, Component line) {
        SvRaidHelperBattle fight = of(battle);
        if (fight == null || !(line.getContents() instanceof TranslatableContents t) || !t.getKey().equals("cobblemon.battle.win")) return null;
        return Component.translatable("cobblemon.battle.lose", fight.side.getName()).withStyle(ChatFormatting.RED);
    }

    // ------------------------------------------------------------------ the log

    private void note(MoveInstruction move) {
        Set<String> results = new LinkedHashSet<>();
        for (InterpreterInstruction each : move.getInstructionSet().findInstructionsCausedBy(move)) {
            String what = each.getClass().getSimpleName().replace("Instruction", "");
            if (!what.isEmpty() && !what.endsWith("Damage") && !what.equals("Ignored")) results.add(what);
        }
        BattlePokemon user = move.getUserPokemon();
        if (user != null && user.getActor() == side) side.seen(move.getMove().getName(), results.contains("Immune"), results.contains("Fail"));
        if (!told.isEmpty()) told.append("; ");
        told.append(user != null && user.getActor() == side ? "used " : "the boss used ").append(move.getMove().getName());
        if (!results.isEmpty()) told.append(" (").append(String.join(", ", results)).append(')');
    }

    /** Counts and logs the turn that has just played. done is false when the battle's end cut it short. */
    private void tell(boolean done) {
        Pokemon pokemon = mon.getPokemon();
        int hp = pokemon.getCurrentHealth();
        if (went && (done || !told.isEmpty())) {
            settle();
            played++;
            tally.turns++;
            if (told.isEmpty()) told.append("did nothing");
            double own = bossHealth(raid);
            String line = String.format(Locale.ROOT, "%s's %s, turn %d: %s. Dealt %.0f (%.0f%% of the boss's own HP), %.0f off the raid (x%.2f, x%.2f to even out). HP %d -> %d of %d%s",
                    name, pokemon.getSpecies().getName(), turn, told, shown, 100 * shown / own, shared, scale(), makeUp, hpBefore, hp, pokemon.getMaxHealth(),
                    pokemon.getStatus() == null ? "" : ", " + pokemon.getStatus().getStatus().getShowdownName());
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
