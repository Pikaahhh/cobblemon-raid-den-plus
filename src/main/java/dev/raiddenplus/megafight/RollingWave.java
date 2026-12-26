package dev.raiddenplus.megafight;

import java.util.Set;

/** How a slow wave rolls along its line. */
final class RollingWave {
    static final Set<String> MOVES = Set.of("sludgewave");
    static final double SPEED = 4;
    static final double AHEAD = 0.16;
    static final double TRAILS = 0.3;
    static final double THICK = 1;

    private RollingWave() {
    }

    static double on(double seconds) {
        return Math.max(0, seconds) * SPEED;
    }

    static double time(double blocks) {
        return Math.max(0, blocks) / SPEED;
    }
}
