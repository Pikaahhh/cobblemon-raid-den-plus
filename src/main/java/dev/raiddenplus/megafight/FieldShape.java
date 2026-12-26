package dev.raiddenplus.megafight;

/** The shapes of the acts of ActsArea, shared by the server and the client. */
final class FieldShape {
    private FieldShape() {
    }

    static final int ROCKS = 1;
    private static final double OUT = 0.45;
    static final double ROCK = 2.6;
    static final double ROCK_HIGH = 5;
    static final double DRY = 7.5;
    static final double WIDENS = 0.08;

    static double rockTurn(int i, double turn) {
        return turn + 2 * Math.PI * i / ROCKS;
    }

    static double rockOut(int i, double arena) {
        return arena * OUT;
    }

    static double dryHalf(double behind) {
        return ROCK + Math.max(0, behind) * WIDENS;
    }

    static boolean dry(double x, double z, double arena, double turn, double near) {
        for (int i = 0; i < ROCKS; i++) {
            double a = rockTurn(i, turn);
            double c = Math.cos(a);
            double s = Math.sin(a);
            double behind = x * c + z * s - rockOut(i, arena);
            if (behind >= -ROCK && behind <= ROCK + DRY + near && Math.abs(x * s - z * c) <= dryHalf(behind) + near) return true;
        }
        return false;
    }

    static double water(double ticks) {
        return 2 + ticks * MuddyWaterAct.FLOWS;
    }

    static double free(double arena) {
        return arena * Math.sqrt(0.2);
    }

    static double field(double arena) {
        return arena * 0.6;
    }

    static double storm(double arena) {
        return arena * 0.3;
    }

    static final double[] SLAMS = {5.5, 8.5};
    static final int[] SLAM_WARNS = {32, 38};

    static boolean hoop(double x, double y, double z, double dx, double dz, double half) {
        return Math.abs(x * dx + z * dz) <= FireSpinAct.HOOP * 0.8 + half && Math.abs(x * dz - z * dx) <= FireSpinAct.THICK + half
                && y < 2 * FireSpinAct.HOOP;
    }
}
