package dev.raiddenplus.megafight;

// Shared so the server and the client agree on where everything is
final class FieldShape {
    static final int ROCK_COUNT = 1;
    static final double ROCK_RADIUS = 2.6;
    static final double ROCK_HEIGHT = 5;
    static final double DRY_LENGTH = 7.5;
    static final double[] SLAM_RADII = {5.5, 8.5};
    static final int[] SLAM_WARNING_TICKS = {32, 38};

    private FieldShape() {}

    static double rockAngle(int i, double firstRockAngle) {
        return firstRockAngle + 2 * Math.PI * i / ROCK_COUNT;
    }

    static double rockDistance(int i, double arenaRadius) { return arenaRadius * 0.45; }
    static double dryHalfWidth(double behind) { return ROCK_RADIUS + Math.max(0, behind) * 0.08; }

    static boolean isDry(double x, double z, double arenaRadius, double firstRockAngle, double extraRoom) {
        for (int i = 0; i < ROCK_COUNT; i++) {
            double cos = Math.cos(rockAngle(i, firstRockAngle));
            double sin = Math.sin(rockAngle(i, firstRockAngle));
            double behind = x * cos + z * sin - rockDistance(i, arenaRadius);
            if (behind >= -ROCK_RADIUS && behind <= ROCK_RADIUS + DRY_LENGTH + extraRoom
                    && Math.abs(x * sin - z * cos) <= dryHalfWidth(behind) + extraRoom) {
                return true;
            }
        }
        return false;
    }

    static double floodRadius(double ticks) { return 2 + ticks * MuddyWaterAct.WATER_SPEED; }
    static double safeRadius(double arenaRadius) { return arenaRadius * Math.sqrt(0.2); }
    static double electricRadius(double arenaRadius) { return arenaRadius * 0.6; }
    static double leafStormRadius(double arenaRadius) { return arenaRadius * 0.3; }

    static boolean isInsideHoop(double x, double y, double z, double dx, double dz, double halfWidth) {
        return Math.abs(x * dx + z * dz) <= FireSpinAct.HOOP_RADIUS * 0.8 + halfWidth
                && Math.abs(x * dz - z * dx) <= FireSpinAct.HOOP_THICKNESS + halfWidth && y < 2 * FireSpinAct.HOOP_RADIUS;
    }
}
