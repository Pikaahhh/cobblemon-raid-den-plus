package dev.raiddenplus.megafight;

import java.util.Set;

final class RollingWave {
    static final Set<String> MOVES = Set.of("sludgewave");
    static final double MIDDLE_AHEAD = 0.16;
    static final double SIDES_BEHIND = 0.3;
    static final double THICKNESS = 1;
    private static final double SPEED = 4;

    private RollingWave() {}

    static double getDistance(double seconds) { return Math.max(0, seconds) * SPEED; }
    static double getSeconds(double blocks) { return Math.max(0, blocks) / SPEED; }
}
