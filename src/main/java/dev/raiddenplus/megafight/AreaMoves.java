package dev.raiddenplus.megafight;

import java.util.*;

final class AreaMoves {
    static final int TARGET_ALL_AROUND = 4;
    static final int TARGET_ALL_FOES = 5;
    static final int ORIGIN_GROUND_AT_USER = 4;
    static final int ORIGIN_GROUND_AT_TARGET = 5;
    static final int SHAPE_FIELD = 3;
    private static final Set<String> EXTRA_AREA_MOVES = Set.of("eruption", "waterspout", "magnitude", "petalblizzard", "mindblown",
            "sparklingaria", "glaciate", "searingshot", "clangingscales");
    private static final Set<String> NEVER_AREA_MOVES = Set.of("irontail", "shadowsneak", "shedtail", "substitute");

    private AreaMoves() {}

    static boolean isAreaMove(ZaMoves.Move move) {
        String id = move.id.toLowerCase(Locale.ROOT);
        if (NEVER_AREA_MOVES.contains(id)) return false;
        if (EXTRA_AREA_MOVES.contains(id) || move.target == TARGET_ALL_AROUND || move.target == TARGET_ALL_FOES) return true;
        double placedRadius = -1;
        for (ZaMoves.Attack attack : move.attacks) {
            for (ZaMoves.Bullet bullet : attack.bullets()) {
                if (bullet.shape() == SHAPE_FIELD) return true;
                if (bullet.velocity() <= 0) placedRadius = Math.max(placedRadius, bullet.radius());
            }
        }
        return placedRadius >= (move.origin == ORIGIN_GROUND_AT_USER || move.origin == ORIGIN_GROUND_AT_TARGET ? 0 : 2.5);
    }
}
