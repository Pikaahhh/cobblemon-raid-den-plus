package dev.raiddenplus.megafight;

import java.util.Locale;
import java.util.Set;

/** Which moves hit an area in a Mega fight. */
final class FxClass {
    static final double AREA_PLACED = 2.5;
    static final int TARGET_ALL_ROUND = 4;
    static final int TARGET_ALL_FOES = 5;
    static final int ORIGIN_GROUND_USER = 4;
    static final int ORIGIN_GROUND_TARGET = 5;
    static final int SHAPE_FIELD = 3;
    static final Set<String> AREA_ALSO = Set.of("eruption", "waterspout", "magnitude", "petalblizzard", "mindblown", "sparklingaria",
            "glaciate", "searingshot", "clangingscales");
    static final Set<String> SINGLE_ALSO = Set.of("irontail", "shadowsneak", "shedtail", "substitute");

    private FxClass() {
    }

    static boolean area(ZaMoves.Move m) {
        String id = m.id().toLowerCase(Locale.ROOT);
        if (SINGLE_ALSO.contains(id)) return false;
        if (AREA_ALSO.contains(id)) return true;
        if (m.target() == TARGET_ALL_ROUND || m.target() == TARGET_ALL_FOES) return true;
        double placed = -1;
        boolean field = false;
        for (ZaMoves.Attack a : m.attacks()) {
            for (ZaMoves.Bullet b : a.bullets()) {
                if (b.shape() == SHAPE_FIELD) field = true;
                if (b.velocity() <= 0) placed = Math.max(placed, b.radius());
            }
        }
        if ((m.origin() == ORIGIN_GROUND_USER || m.origin() == ORIGIN_GROUND_TARGET) && placed >= 0) return true;
        return field || placed >= AREA_PLACED;
    }

    static double widest(ZaMoves.Move m) {
        double r = 0;
        for (ZaMoves.Attack a : m.attacks()) {
            for (ZaMoves.Bullet b : a.bullets()) {
                r = Math.max(r, b.radius());
            }
        }
        return r;
    }
}
