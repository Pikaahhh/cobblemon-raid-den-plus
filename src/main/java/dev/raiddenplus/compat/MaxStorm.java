package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

// The storm ends the raid after 10 turns or 4 faints, like in Sword and Shield
final class MaxStorm {
    private static final int MAX_TURNS = 10;
    private static final int MAX_FAINTS = 4;
    private static final int FULL_TIMER_TICKS = 2000;
    private static final int SYNC_TICKS = 4;
    private static final int STAND_IN_COOLDOWN = 20;
    private static final float[] STORM_STAGES = {0.3f, 0.6f, 0.8f};

    private static final class StormState {
        int turnsPassed;
        int faints;
        int stormStage;
        int standInTurns;
        long lastStandInAt = -1000;
        final Map<UUID, Fight> fights = new HashMap<>();
        final Set<PokemonBattle> countedBattles = Collections.newSetFromMap(new WeakHashMap<>());
    }

    private static final class Fight {
        PokemonBattle battle;
        int turn;
        int turnsBefore;
    }

    private static final Map<RaidInstance, StormState> RAIDS = new WeakHashMap<>();
    private static final SvRaidShield.Shown SHOWN_STATES = new SvRaidShield.Shown();
    private static boolean neverEnds;
    private static long currentTick;

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MaxRaids.restoreDenSizes());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RAIDS.clear();
            SHOWN_STATES.lastStates.clear();
            neverEnds = false;
        });
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("raidstorm")
                .then(Commands.literal("hold").executes(context -> setNeverEnds(true)))
                .then(Commands.literal("free").executes(context -> setNeverEnds(false)))));
    }

    private static int setNeverEnds(boolean enabled) {
        neverEnds = enabled;
        return 1;
    }

    private static StormState getState(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, key -> new StormState());
    }

    static void onBattleAdded(RaidInstance raid) {
        if (SvRaidAccess.getMaxTime(raid) > 0) return;
        SvRaidAccess.initTimer(raid, FULL_TIMER_TICKS / 20);
        SvRaidAccess.scaleHealth(raid, MaxRaids.HEALTH_MULTIPLIER);
    }

    private static void tick(MinecraftServer server) {
        currentTick++;
        Set<UUID> playersInRaids = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            try {
                if (!MaxRaids.isMax(raid) || !SvRaidAccess.isActive(raid) || SvRaidTimer.isOutOfTime(raid)
                        || SvRaidAccess.getMaxTime(raid) <= 0) {
                    continue;
                }
                countTurns(raid);
                float stormProgress = getStormProgress(getState(raid));
                // Raid Dens ends the raid once this gets to 0
                SvRaidAccess.setTime(raid, stormProgress >= 1 ? 0 : Math.max(20, Math.round(FULL_TIMER_TICKS * (1 - stormProgress))));
                PokemonEntity boss = SvRaidAccess.getBoss(raid);
                for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                    playersInRaids.add(player.getUUID());
                    if (currentTick % SYNC_TICKS == 0) {
                        SHOWN_STATES.sendIfChanged(player, new SvRaidShield.State(0, 0, 1, false, boss == null ? -1 : boss.getId()));
                    }
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Max raid tick failed", e);
            }
        }
        SHOWN_STATES.hideFromOthers(server, playersInRaids);
    }

    private static float getStormProgress(StormState state) {
        return Math.min(neverEnds ? 0.95f : 1, Math.max(state.turnsPassed / (float) MAX_TURNS, state.faints / (float) MAX_FAINTS));
    }

    static void countTurns(RaidInstance raid) {
        StormState state = getState(raid);
        boolean sharing = RaidTurns.isSharing(raid);
        for (Fight fight : state.fights.values()) {
            if (!fight.battle.getEnded() || !state.countedBattles.add(fight.battle) || sharing) continue;
            fight.turn = Math.max(fight.turn, fight.battle.getTurn());
            state.turnsPassed = Math.max(state.turnsPassed, fight.turnsBefore + fight.turn);
        }

        List<PokemonBattle> battles = DuelBattles.getLiveBattles(raid);
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
            PokemonBattle currentBattle = null;
            for (PokemonBattle battle : battles) if (battle.getActor(player) != null) currentBattle = battle;
            if (currentBattle == null) continue;
            Fight fight = state.fights.computeIfAbsent(player.getUUID(), key -> new Fight());
            int turn = Math.max(0, currentBattle.getTurn() - 1);
            if (sharing) fight.turnsBefore = state.turnsPassed - turn;
            else if (fight.battle != currentBattle) fight.turnsBefore += fight.turn;
            fight.battle = currentBattle;
            fight.turn = turn;
            state.turnsPassed = Math.max(state.turnsPassed, fight.turnsBefore + turn);
        }
        growStorm(raid, state);
    }

    static int getTurnsPassed(RaidInstance raid) { return getState(raid).turnsPassed; }
    static void onRoundEnd(RaidInstance raid) { getState(raid).turnsPassed++; }

    static int getRaidTurn(RaidInstance raid, PokemonBattle battle, int battleTurn) {
        StormState state = getState(raid);
        if (RaidTurns.isSharing(raid)) return state.turnsPassed + (RaidTurns.isPlaying(raid) && !RaidTurns.isShared(battle) ? 2 : 1);
        return battleTurn + state.fights.values().stream().filter(fight -> fight.battle == battle).findFirst()
                .map(fight -> fight.turnsBefore).orElse(state.turnsPassed);
    }

    static int getTurnsWaited(RaidInstance raid) {
        return getState(raid).turnsPassed + getState(raid).standInTurns;
    }

    static int getReviveTurn(RaidInstance raid) {
        return getTurnsWaited(raid) + (RaidTurns.isSharing(raid) && !RaidTurns.isPlaying(raid) ? 1 : 2);
    }

    static void addStandInTurn(RaidInstance raid, String reason) {
        StormState state = getState(raid);
        if (currentTick - state.lastStandInAt < STAND_IN_COOLDOWN) return;
        state.lastStandInAt = currentTick;
        state.standInTurns++;
    }

    static void addFaint(RaidInstance raid) {
        getState(raid).faints++;
        growStorm(raid, getState(raid));
    }

    private static void growStorm(RaidInstance raid, StormState state) {
        if (!MaxRaids.isMax(raid)) return;
        int stage = 0;
        for (float threshold : STORM_STAGES) if (getStormProgress(state) >= threshold) stage++;
        if (stage <= state.stormStage || getStormProgress(state) >= 1) return;
        state.stormStage = stage;
        SvRaidShield.announce(raid, Component.translatable("raid_den_plus.max_raid.storm_" + stage));
    }
}
