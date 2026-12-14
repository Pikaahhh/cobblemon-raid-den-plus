package dev.raiddenplus.maxmove;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Max Moves with their own effects, keyed by Showdown move id as in Mega Showdown's moves.js: the 18 typed ones and Max Guard.
 * G-Max Moves and every other move keep Cobblemon's own effect.
 */
public final class MaxMoveList {
    private static final Map<String, MaxMoveFx.Move> MOVES = new LinkedHashMap<>();

    static {
        for (MaxMoveFx.Move m : new MaxMoveFx.Move[]{new MoveFlare(), new MoveStrike(), new MoveGuard(), new MoveGeyser(), new MoveLightning(), new MoveKnuckle(),
                new MoveHailstorm(), new MoveOoze(), new MoveAirstream(),
                new MoveFlutterby(), new MoveOvergrowth(), new MoveQuake(), new MoveRockfall(), new MoveSteelspike(),
                new MovePhantasm(), new MoveStarfall(), new MoveWyrmwind(), new MoveMindstorm(), new MoveDarkness()}) MOVES.put(m.id, m);
    }

    private MaxMoveList() {
    }

    /** The move for a Showdown id ("maxflare"), or null. */
    public static MaxMoveFx.Move of(String id) {
        return id == null ? null : MOVES.get(id);
    }

    public static Iterable<MaxMoveFx.Move> all() {
        return MOVES.values();
    }

    public static java.util.Set<String> ids() {
        return MOVES.keySet();
    }
}
