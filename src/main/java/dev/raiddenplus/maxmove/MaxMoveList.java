package dev.raiddenplus.maxmove;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The Max Moves with their own effects. */
public final class MaxMoveList {
    private static final Map<String, MaxMoveFx.Move> MOVES = new LinkedHashMap<>();

    static {
        for (MaxMoveFx.Move m : new MaxMoveFx.Move[]{new MoveFlare(), new MoveStrike(), new MoveGuard(), new MoveGeyser(),
                new MoveLightning(), new MoveKnuckle(), new MoveHailstorm(), new MoveOoze(), new MoveAirstream(), new MoveFlutterby(),
                new MoveOvergrowth(), new MoveQuake(), new MoveRockfall(), new MoveSteelspike(), new MovePhantasm(), new MoveStarfall(),
                new MoveWyrmwind(), new MoveMindstorm(), new MoveDarkness()}) {
            MOVES.put(m.id, m);
        }
    }

    private MaxMoveList() {
    }

    public static MaxMoveFx.Move of(String id) {
        return id == null ? null : MOVES.get(id);
    }

    public static Iterable<MaxMoveFx.Move> all() {
        return MOVES.values();
    }

    public static Set<String> ids() {
        return MOVES.keySet();
    }
}
