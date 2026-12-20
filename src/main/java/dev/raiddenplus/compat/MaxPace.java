package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxShrink;
import dev.raiddenplus.compat.mixin.CobbleEventsInvoker;
import kotlin.Unit;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Paces Max raid battles, and holds back Dynamax shrinks until the end of the turn.
 * <p>Each action waits for the one before it to play out, then GAP_TICKS more. In a lone raider's battle the wait is queued
 * as Showdown's lines are read (moveRead). In a shared round RaidTurns does the waiting.
 * <p>Mega Showdown shrinks a Pokémon as soon as Showdown's "-end ... Dynamax" line is read, which would be during its last
 * Max Move. mixin.MsdDynamaxEndMixin holds that back (deferShrink), and the end of the turn plays each shrink with the raid
 * camera on it before the next menu appears (turnRead). If the battle ends instead, Mega Showdown's own revert does the
 * shrinking.
 */
public final class MaxPace {
    /** Ticks between one action's end and the next one's start. */
    public static final int GAP_TICKS = 30;
    /** Mega Showdown's shrink (arena.DynamaxShrink.TICKS in our dens), then its shine and the Pokémon put back in front of its
     *  trainer (arena.DynamaxBehind), the menu after that. */
    static final int SHRINK_TICKS = DynamaxShrink.TICKS + 20;

    private record Wait(CompletableFuture<Unit> done, long until) {
    }

    private record Shrink(PokemonBattle battle, BattlePokemon pokemon) {
    }

    /** A battle's turn and the pnx of the last mover read in it. */
    private record Moves(int turn, @Nullable String user) {
    }

    /** The shrinks at the end of a turn, played in order. at is the tick the next may start. */
    private static final class End {
        final String key;
        final List<Shrink> steps = new ArrayList<>();
        final CompletableFuture<Unit> done = new CompletableFuture<>();
        final List<PokemonBattle> battles = new ArrayList<>();
        int index;
        long at;
        boolean started;

        End(String key) {
            this.key = key;
        }
    }

    private static final List<Wait> WAITS = new ArrayList<>();
    private static final Map<String, End> ENDS = new LinkedHashMap<>();
    private static final Set<String> ENDED = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 256;
        }
    });
    private static final Map<PokemonBattle, Moves> MOVES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PokemonBattle, List<Shrink>> SHRINKS = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean releasing;
    private static long now;

    private MaxPace() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            for (Wait w : WAITS) w.done().complete(Unit.INSTANCE);
            for (End e : ENDS.values()) e.done.complete(Unit.INSTANCE);
            WAITS.clear();
            ENDS.clear();
            SHRINKS.clear();
            MOVES.clear();
        });
    }

    /** Called by mixin.RaidMoveUsedMixin when a move is read from Showdown, before Cobblemon queues its dispatches. In a lone Max
     *  raider's battle, every move after the turn's first gets a GAP_TICKS wait queued ahead of it. */
    public static void moveRead(MoveInstruction move, PokemonBattle battle) {
        try {
            if (MaxRaids.raidOf(battle) == null || RaidTurns.shared(battle)) return;
            String user = move.getMessage().argumentAt(0);
            int turn = battle.getTurn();
            Moves had = MOVES.get(battle);
            boolean first = had == null || had.turn() != turn;
            boolean same = !first && user != null && user.equals(had.user());
            MOVES.put(battle, new Moves(turn, user));
            if (first || same) return;
            String what = move.getMessage().argumentAt(1);
            battle.dispatchFuture(() -> {
                CompletableFuture<Unit> done = new CompletableFuture<>();
                WAITS.add(new Wait(done, now + GAP_TICKS));
                RaidDenPlus.LOGGER.debug("Battle {} turn {}: waiting {} s before {} by {}",
                        battle.getBattleId().toString().substring(0, 8), turn, GAP_TICKS / 20f, what, user);
                return done;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the wait before a Max raid move", e);
        }
    }

    /** Called by mixin.MsdDynamaxEndMixin when Mega Showdown is about to shrink a Pokémon whose Dynamax ended. Returns true to hold it
     *  for the turn's end, which only happens in a Max raid. */
    public static boolean deferShrink(PokemonBattle battle, BattlePokemon pokemon) {
        if (releasing || battle == null || pokemon == null || battle.getEnded() || MaxRaids.raidOf(battle) == null) return false;
        SHRINKS.computeIfAbsent(battle, b -> new ArrayList<>()).add(new Shrink(battle, pokemon));
        RaidDenPlus.LOGGER.debug("Battle {} turn {}: holding {}'s Dynamax shrink for the turn's end", battle.getBattleId().toString().substring(0, 8),
                battle.getTurn(), pokemon.getName().getString());
        return true;
    }

    /** Called by mixin.MaxPaceTurnMixin when Showdown's "|turn|" line is read, before Cobblemon queues the next choices. Queues the
     *  turn's end for a Max raid battle, or for a battle that still has a Dynamax end held. */
    public static void turnRead(PokemonBattle battle) {
        try {
            if (battle.getTurn() < 1) return;
            RaidInstance raid = MaxRaids.raidOf(battle);
            boolean shrinks = SHRINKS.containsKey(battle) && !SHRINKS.get(battle).isEmpty();
            if (raid == null && !shrinks) return;
            boolean shared = raid != null && RaidTurns.shared(battle);
            String key = shared ? "raid " + System.identityHashCode(raid) + " round " + RaidTurns.rounds(raid)
                    : "battle " + battle.getBattleId() + " turn " + battle.getTurn();
            int turn = battle.getTurn();
            battle.dispatchFuture(() -> join(key, battle, shared, turn));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the end of a battle turn", e);
        }
    }

    private static CompletableFuture<Unit> join(String key, PokemonBattle battle, boolean shared, int turn) {
        if (ENDED.contains(key)) {
            // the shared round's end has already played and this battle arrived late: just play its own held shrinks
            List<Shrink> mine = SHRINKS.remove(battle);
            if (mine == null || mine.isEmpty()) return CompletableFuture.completedFuture(Unit.INSTANCE);
            End e = new End(key + " (late)");
            e.steps.addAll(mine);
            e.battles.add(battle);
            e.at = now + GAP_TICKS;
            ENDS.put(e.key, e);
            return e.done;
        }
        End e = ENDS.get(key);
        if (e == null) {
            e = new End(key);
            ENDS.put(key, e);
            e.at = now + (shared ? 0 : GAP_TICKS);
        }
        if (!e.battles.contains(battle)) {
            e.battles.add(battle);
            // a battle arriving after the end has begun adds its held shrinks to the steps
            List<Shrink> mine = e.started ? SHRINKS.remove(battle) : null;
            if (mine != null) e.steps.addAll(mine);
        }
        RaidDenPlus.LOGGER.debug("Battle {} turn {}: next turn waits for the turn's end ({})",
                battle.getBattleId().toString().substring(0, 8), turn, key);
        return e.done;
    }

    private static void start(End e) {
        e.started = true;
        for (PokemonBattle b : e.battles) {
            List<Shrink> mine = SHRINKS.remove(b);
            if (mine != null) e.steps.addAll(mine);
        }
        if (e.steps.isEmpty()) e.at = now;   // nothing to play, so no gap before the menu
        RaidDenPlus.LOGGER.debug("{}: turn end with {} shrink(s){}", e.key, e.steps.size(), e.steps.isEmpty() ? "" : ", " + GAP_TICKS / 20f + " s apart");
    }

    private static void tick() {
        now++;
        if (!WAITS.isEmpty()) {
            for (Wait w : new ArrayList<>(WAITS)) {
                if (now < w.until()) continue;
                WAITS.remove(w);
                w.done().complete(Unit.INSTANCE);
            }
        }
        if (!SHRINKS.isEmpty()) {
            synchronized (SHRINKS) {
                SHRINKS.entrySet().removeIf(en -> {
                    if (!en.getKey().getEnded()) return false;
                    RaidDenPlus.LOGGER.debug("Battle {} ended with {} shrink(s) held; Mega Showdown's battle-end revert handles them",
                            en.getKey().getBattleId().toString().substring(0, 8), en.getValue().size());
                    return true;
                });
            }
        }
        if (ENDS.isEmpty()) return;
        for (End e : new ArrayList<>(ENDS.values())) {
            try {
                if (!e.started) start(e);
                if (now < e.at) continue;
                boolean over = e.battles.stream().allMatch(PokemonBattle::getEnded);
                if (e.index >= e.steps.size() || over) {
                    finish(e, over ? "its battles are over" : "done");
                    continue;
                }
                int took = run(e, e.steps.get(e.index++));
                e.at = now + took + (e.index < e.steps.size() ? GAP_TICKS : 0);
            } catch (RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Turn end {} failed; carrying on to the next turn", e.key, ex);
                finish(e, "an error");
            }
        }
    }

    /** Plays one shrink and returns how many ticks it takes. */
    private static int run(End e, Shrink s) {
        Pokemon pokemon = s.pokemon().getEffectedPokemon();
        RaidCam.shrink(s.battle(), pokemon.getEntity());
        releasing = true;
        try {
            CobbleEventsInvoker.raid_den_plus$dynamaxEnded(s.battle(), s.pokemon());
        } catch (RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Mega Showdown's Dynamax end failed for {}", pokemon.getSpecies().getName(), ex);
        } finally {
            releasing = false;
        }
        boolean out = pokemon.getEntity() != null && !pokemon.getEntity().isRemoved();
        if (!out) {
            float own = pokemon.getPersistentData().getFloat("orignal_size");
            if (own > 0) pokemon.setScaleModifier(own);
        }
        RaidDenPlus.LOGGER.debug("{}: step {} of {}: {} shrinks back ({})", e.key, e.index, e.steps.size(),
                pokemon.getSpecies().getName(), out ? SHRINK_TICKS / 20f + " s" : "not out, size restored at once");
        return out ? SHRINK_TICKS : 0;
    }

    private static void finish(End e, String why) {
        ENDS.remove(e.key);
        ENDED.add(e.key);
        e.done.complete(Unit.INSTANCE);
        RaidDenPlus.LOGGER.debug("{}: turn end finished ({})", e.key, why);
    }
}
