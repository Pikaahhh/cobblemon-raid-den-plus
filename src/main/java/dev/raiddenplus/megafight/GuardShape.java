package dev.raiddenplus.megafight;

/** The shapes of the acts of ActsGuard, shared by the server and the client. */
final class GuardShape {
    private GuardShape() {
    }

    static double blast(double full) {
        return CounterAct.SMALL + (CounterAct.LARGE - CounterAct.SMALL) * Math.pow(full, 0.75);
    }

    static double shield(double half, double high) {
        return Math.max(5.25, Math.min(6.7, Math.max(high * 0.8, half + 1.2) + 2.5));
    }

    static double shieldUp(double wide, double high) {
        return Math.max(high / 2, wide * 0.62);
    }

    static boolean inWave(double x, double y, double z, double dirX, double dirZ, double out) {
        double far = Math.hypot(x, z);
        return y < ProtectAct.WAVE_HIGH && Math.abs(far - out) <= ProtectAct.WAVE_HALF + 0.3 && far > 0.01
                && (x * dirX + z * dirZ) / far >= Math.cos(Math.toRadians(ProtectAct.WAVE_SIDE));
    }

    static int quakeWarns(double arena, int time) {
        return (int) Math.ceil(arena / QuakeAct.RUNS) + (time == 0 ? 14 : time == 1 ? 10 : 7);
    }

    static double rockTurn(int i) {
        return 2 * Math.PI * i / TombAct.ROCKS;
    }

    static double rockHigh(int i) {
        return i % 5 == 2 ? TombAct.HIGH + 0.8 : TombAct.HIGH;
    }

    static boolean seeded(double off, double half) {
        return off <= SeedAct.WIDE + half * 0.5;
    }

    static double burnt(double arena) {
        return arena - FireAct.EDGE;
    }
}
