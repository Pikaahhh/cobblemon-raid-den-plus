package dev.raiddenplus.maxmove;

import dev.raiddenplus.maxmove.MaxMoveFx.Move;

import java.util.*;

public final class MaxMoveList {
    static final Map<String, Move> MOVES = byId(new MoveFlare(), new MoveStrike(), new MoveGuard(), new MoveGeyser(), new MoveLightning(),
            new MoveKnuckle(), new MoveHailstorm(), new MoveOoze(), new MoveAirstream(), new MoveFlutterby(), new MoveOvergrowth(),
            new MoveQuake(), new MoveRockfall(), new MoveSteelspike(), new MovePhantasm(), new MoveStarfall(), new MoveWyrmwind(),
            new MoveMindstorm(), new MoveDarkness());
    private static final Map<String, Move> OLD_MOVES = byId(new OldFlare(), new OldStrike(), new OldGuard(), new OldGeyser(),
            new OldLightning(), new OldKnuckle(), new OldHailstorm(), new OldOoze(), new OldAirstream(), new OldFlutterby(),
            new OldOvergrowth(), new OldQuake(), new OldRockfall(), new OldSteelspike(), new OldPhantasm(), new OldStarfall(),
            new OldWyrmwind(), new OldMindstorm(), new OldDarkness());

    private MaxMoveList() {}

    private static Map<String, Move> byId(Move... moves) {
        Map<String, Move> movesById = new LinkedHashMap<>();
        for (Move move : moves) movesById.put(move.id, move);
        return movesById;
    }

    public static Move findMove(String id) { return findMove(id, false); }
    static Move findMove(String id, boolean isOld) { return (isOld ? OLD_MOVES : MOVES).get(id); }
}
