package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.exception.IllegalActionChoiceException;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaRaids;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class BossChoices {
    static boolean preferPlayers;

    private BossChoices() {}

    // Everyone has their own battle and this picks whose one the boss attacks in. Moves that hit everyone still do
    static boolean chooseBossMoves(RaidTurns.SharedRaid shared, List<RaidTurns.Seat> seats) {
        if (!RaidTurns.isEveryoneReady(seats)) return false;

        Map<RaidTurns.Seat, ShowdownActionResponse> plans = new HashMap<>();
        for (RaidTurns.Seat seat : seats) plans.put(seat, planBossMove(seat));
        List<RaidTurns.Seat> movers = seats.stream().filter(seat -> plans.get(seat) instanceof MoveActionResponse).toList();
        List<RaidTurns.Seat> playerSeats = movers.stream().filter(seat -> preferPlayers && seat.helper() == null).toList();
        RaidTurns.Seat target;
        if (movers.isEmpty()) target = null;
        else target = pickRandom(playerSeats.isEmpty() ? movers : playerSeats);
        shared.helpersOnly = seats.stream().allMatch(seat -> seat.helper() != null);
        if (target != null && plans.get(target) instanceof MoveActionResponse move && seats.size() > 1
                && RaidShowdown.getMoveTarget(move.getMoveName()).startsWith("allAdjacent")) {
            Map<RaidTurns.Seat, ShowdownActionResponse> spreadMoves = new HashMap<>();
            for (RaidTurns.Seat seat : seats) {
                if (seat == target) spreadMoves.put(seat, move);
                else if (getUsableMoves(seat).stream().anyMatch(option -> option.getId().equals(move.getMoveName()))) {
                    spreadMoves.put(seat, new MoveActionResponse(move.getMoveName(), null, null));
                }
            }
            RaidShowdown.moveBossTogether(shared.poolId, spreadMoves.size() > 1);
            for (RaidTurns.Seat seat : seats) submitChoice(seat, spreadMoves.getOrDefault(seat, PassActionResponse.INSTANCE));
        } else {
            List<RaidTurns.Seat> others = movers.stream().filter(seat -> seat != target).toList();
            // Megas move twice if there's 3 or more raiders
            RaidTurns.Seat secondTarget = null;
            if (others.size() > 1 && MegaRaids.hasNormalBattles(shared.raid)) secondTarget = pickRandom(others);
            for (RaidTurns.Seat seat : seats) {
                submitChoice(seat, seat == target || seat == secondTarget ? plans.get(seat) : PassActionResponse.INSTANCE);
            }
        }
        return true;
    }

    private static RaidTurns.Seat pickRandom(List<RaidTurns.Seat> seats) {
        return seats.get(ThreadLocalRandom.current().nextInt(seats.size()));
    }

    private static ShowdownActionResponse planBossMove(RaidTurns.Seat seat) {
        ShowdownActionRequest request = seat.boss().getRequest();
        if (request == null) return PassActionResponse.INSTANCE;
        ShowdownActionResponse chosen = askAi(seat.boss(), request,
                "The raid AI failed to choose in {}'s battle, using the boss's first usable move", seat.name());
        List<InBattleMove> moves = getUsableMoves(seat);
        if (!(chosen instanceof MoveActionResponse) && !moves.isEmpty()) {
            return new MoveActionResponse(moves.getFirst().getId(), findTarget(seat), null);
        }
        if (chosen != null) return chosen;
        return PassActionResponse.INSTANCE;
    }

    static @Nullable ShowdownActionResponse askAi(AIBattleActor actor, ShowdownActionRequest request, String problem, String raiderName) {
        try {
            List<ShowdownActionResponse> responses = request.iterate(actor.getActivePokemon(),
                    (active, moveset, forceSwitch) -> actor.getBattleAI().choose(active, actor.getBattle(), actor.getSide(), moveset,
                    forceSwitch));
            if (responses.isEmpty()) return null;
            return responses.getFirst();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn(problem, raiderName, e);
            return null;
        }
    }

    private static @Nullable String findTarget(RaidTurns.Seat seat) {
        List<ActiveBattlePokemon> foes = seat.boss().getSide().getOppositeSide().getActivePokemon();
        for (ActiveBattlePokemon foe : foes) {
            if (foe.getBattlePokemon() != null && foe.getBattlePokemon().getHealth() > 0) return foe.getPNX();
        }
        if (foes.isEmpty()) return null;
        return foes.getFirst().getPNX();
    }

    private static List<InBattleMove> getUsableMoves(RaidTurns.Seat seat) {
        ShowdownActionRequest request = seat.boss().getRequest();
        if (request == null || request.getActive() == null || request.getActive().isEmpty()) return List.of();
        ShowdownMoveset moveset = request.getActive().getFirst();
        if (moveset == null) return List.of();
        return moveset.getMoves().stream().filter(InBattleMove::canBeUsed).toList();
    }

    private static void submitChoice(RaidTurns.Seat seat, ShowdownActionResponse response) {
        RaidTurns.HELD_BOSSES.remove(seat.boss());
        try {
            seat.boss().setActionResponses(List.of(response));
        } catch (IllegalActionChoiceException e) {
            RaidDenPlus.LOGGER.warn("Showdown would refuse {} in {}'s battle, passing instead", response, seat.name());
            seat.boss().setActionResponses(List.of(PassActionResponse.INSTANCE));
        }
        if (seat.helper() != null) seat.helper().sendResponses();
    }
}
