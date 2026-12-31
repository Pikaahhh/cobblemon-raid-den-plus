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

import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class MaxPace {
    public static final int GAP_TICKS = 30;
    private static final int SHRINK_TICKS = DynamaxShrink.SHRINK_TICKS + 20;

    private record MoveWait(CompletableFuture<Unit> future, long endTick) {}
    private record Shrink(PokemonBattle battle, BattlePokemon pokemon) {}
    private record Move(int turn, @Nullable String user) {}

    private static final class TurnEnd {
        final String key;
        final Queue<Shrink> shrinks = new ArrayDeque<>();
        final CompletableFuture<Unit> future = new CompletableFuture<>();
        final Set<PokemonBattle> battles = new LinkedHashSet<>();
        long nextTick;
        boolean hasStarted;

        TurnEnd(String key, long nextTick) {
            this.key = key;
            this.nextTick = nextTick;
        }

        void takeShrinks(PokemonBattle battle) {
            List<Shrink> waiting = WAITING_SHRINKS.remove(battle);
            if (waiting != null) shrinks.addAll(waiting);
        }
    }

    private static final List<MoveWait> MOVE_WAITS = new ArrayList<>();
    private static final Map<String, TurnEnd> TURN_ENDS = new LinkedHashMap<>();
    private static final Set<String> FINISHED_TURN_ENDS = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 256;
        }
    });

    private static final Map<PokemonBattle, Move> LAST_MOVES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PokemonBattle, List<Shrink>> WAITING_SHRINKS = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean isShrinking;
    private static long currentTick;

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            MOVE_WAITS.forEach(wait -> wait.future.complete(Unit.INSTANCE));
            TURN_ENDS.values().forEach(turnEnd -> turnEnd.future.complete(Unit.INSTANCE));
            MOVE_WAITS.clear();
            TURN_ENDS.clear();
            WAITING_SHRINKS.clear();
            LAST_MOVES.clear();
        });
    }

    public static void onMoveRead(MoveInstruction move, PokemonBattle battle) {
        try {
            if (MaxRaids.getMaxRaid(battle) == null || RaidTurns.isShared(battle)) return;
            String user = move.getMessage().argumentAt(0);
            Move lastMove = LAST_MOVES.put(battle, new Move(battle.getTurn(), user));
            if (lastMove == null || lastMove.turn != battle.getTurn() || user != null && user.equals(lastMove.user)) return;
            battle.dispatchFuture(() -> {
                MoveWait wait = new MoveWait(new CompletableFuture<>(), currentTick + GAP_TICKS);
                MOVE_WAITS.add(wait);
                return wait.future;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the wait before a Max raid move", e);
        }
    }

    public static boolean deferShrink(PokemonBattle battle, BattlePokemon pokemon) {
        if (isShrinking || battle == null || pokemon == null || battle.getEnded() || MaxRaids.getMaxRaid(battle) == null) return false;
        WAITING_SHRINKS.computeIfAbsent(battle, key -> new ArrayList<>()).add(new Shrink(battle, pokemon));
        return true;
    }

    public static void onTurnRead(PokemonBattle battle) {
        try {
            if (battle.getTurn() < 1) return;
            RaidInstance raid = MaxRaids.getMaxRaid(battle);
            if (raid == null && !WAITING_SHRINKS.containsKey(battle)) return;
            boolean isShared = raid != null && RaidTurns.isShared(battle);
            String key;
            if (isShared) key = "raid " + System.identityHashCode(raid) + " round " + RaidTurns.getRoundsPlayed(raid);
            else key = "battle " + battle.getBattleId() + " turn " + battle.getTurn();
            battle.dispatchFuture(() -> joinTurnEnd(key, battle, isShared));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't queue the end of a battle turn", e);
        }
    }

    // The whole raid shares one end of turn to keep anyone from getting ahead
    private static CompletableFuture<Unit> joinTurnEnd(String key, PokemonBattle battle, boolean isShared) {
        boolean isLate = FINISHED_TURN_ENDS.contains(key);
        if (isLate && !WAITING_SHRINKS.containsKey(battle)) return CompletableFuture.completedFuture(Unit.INSTANCE);
        TurnEnd turnEnd = TURN_ENDS.computeIfAbsent(isLate ? key + " (late)" : key,
                endKey -> new TurnEnd(endKey, currentTick + (isShared && !isLate ? 0 : GAP_TICKS)));
        if (turnEnd.battles.add(battle) && turnEnd.hasStarted || isLate) turnEnd.takeShrinks(battle);
        return turnEnd.future;
    }

    private static void tick() {
        currentTick++;
        for (MoveWait wait : List.copyOf(MOVE_WAITS)) {
            if (currentTick < wait.endTick) continue;
            MOVE_WAITS.remove(wait);
            wait.future.complete(Unit.INSTANCE);
        }

        WAITING_SHRINKS.keySet().removeIf(PokemonBattle::getEnded);
        for (TurnEnd turnEnd : List.copyOf(TURN_ENDS.values())) {
            try {
                if (!turnEnd.hasStarted) {
                    turnEnd.hasStarted = true;
                    turnEnd.battles.forEach(turnEnd::takeShrinks);
                    if (turnEnd.shrinks.isEmpty()) turnEnd.nextTick = currentTick;
                }
                if (currentTick < turnEnd.nextTick) continue;
                if (turnEnd.shrinks.isEmpty() || turnEnd.battles.stream().allMatch(PokemonBattle::getEnded)) {
                    finishTurnEnd(turnEnd);
                    continue;
                }
                int shrinkTicks = playShrink(turnEnd.shrinks.remove());
                turnEnd.nextTick = currentTick + shrinkTicks + (turnEnd.shrinks.isEmpty() ? 0 : GAP_TICKS);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Turn end {} failed; carrying on to the next turn", turnEnd.key, e);
                finishTurnEnd(turnEnd);
            }
        }
    }

    private static int playShrink(Shrink shrink) {
        Pokemon pokemon = shrink.pokemon.getEffectedPokemon();
        RaidCam.onDynamaxEnd(shrink.battle, pokemon.getEntity());
        isShrinking = true;
        try {
            CobbleEventsInvoker.raid_den_plus$dynamaxEnded(shrink.battle, shrink.pokemon);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega Showdown's Dynamax end failed for {}", pokemon.getSpecies().getName(), e);
        } finally {
            isShrinking = false;
        }
        if (pokemon.getEntity() != null && !pokemon.getEntity().isRemoved()) return SHRINK_TICKS;
        float originalScale = pokemon.getPersistentData().getFloat("orignal_size"); // Mega Showdown spells it like this
        if (originalScale > 0) pokemon.setScaleModifier(originalScale);
        return 0;
    }

    private static void finishTurnEnd(TurnEnd turnEnd) {
        TURN_ENDS.remove(turnEnd.key);
        FINISHED_TURN_ENDS.add(turnEnd.key);
        turnEnd.future.complete(Unit.INSTANCE);
    }
}
