package dev.raiddenplus.megafight;

// Shared so the server and the client agree on the sizes
final class GuardShape {
    private GuardShape() {}

    static double getBlastRadius(double charge) {
        return CounterAct.MIN_RADIUS + (CounterAct.MAX_RADIUS - CounterAct.MIN_RADIUS) * Math.pow(charge, 0.75);
    }

    static double getShieldRadius(double halfWidth, double height) {
        return Math.clamp(Math.max(height * 0.8, halfWidth + 1.2) + 2.5, 5.25, 6.7);
    }

    static double getShieldCentreHeight(double radius, double height) {
        return Math.max(height / 2, radius * 0.62);
    }

    static boolean isInWave(double x, double y, double z, double dirX, double dirZ, double waveDistance) {
        double distance = Math.hypot(x, z);
        return y < ProtectAct.WAVE_HEIGHT && Math.abs(distance - waveDistance) <= ProtectAct.WAVE_HALF_THICKNESS + 0.3 && distance > 0.01
                && (x * dirX + z * dirZ) / distance >= Math.cos(Math.toRadians(ProtectAct.WAVE_HALF_ANGLE));
    }

    static int getQuakeWarningTicks(double arenaRadius, int quakeIndex) {
        int warningTicks = 7;
        if (quakeIndex == 0) warningTicks = 14;
        else if (quakeIndex == 1) warningTicks = 10;
        return (int) Math.ceil(arenaRadius / QuakeAct.WARNING_SPEED) + warningTicks;
    }

    static double getRockAngle(int i) { return 2 * Math.PI * i / RockTombAct.ROCK_COUNT; }

    static double getRockHeight(int i) {
        if (i % 5 == 2) return RockTombAct.ROCK_HEIGHT + 0.8;
        return RockTombAct.ROCK_HEIGHT;
    }

    static boolean isInSeeds(double distance, double halfWidth) {
        return distance <= SeedAct.RADIUS + halfWidth * 0.5;
    }

    static double getMaxFireRadius(double arenaRadius) { return arenaRadius - OverheatAct.SAFE_EDGE_WIDTH; }
}
