package dev.raiddenplus.megafight;

final class RollPose {
    static final int TURN = 0;
    static final int AIR = 1;
    static final int CHEST = 2;
    static final int HEAD = 3;
    static final int RIGHT_ARM = 4;
    static final int LEFT_ARM = 5;
    static final int RIGHT_LEG = 6;
    static final int LEFT_LEG = 7;
    static final int ARM_SPREAD = 8;
    // How your body moves in a dodge roll. Seconds, then everything above in that order, all angles except the air (in blocks)
    private static final double[][] ROLL = {{0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05},
            {0.10, 0.42, 0.00, 0.25, -0.35, 0.90, 0.75, -0.95, 0.35, 0.22}, {0.24, 1.02, 0.26, 0.05, -0.75, -2.55, -2.35, 0.10, 0.62, 0.12},
            {0.36, 1.50, 0.44, 0.00, -0.70, -2.95, -2.85, 0.22, 0.42, 0.10},
            {0.48, 2.05, 0.14, 0.15, 0.10, -2.90, -2.95, 0.05, -0.20, 0.14},
            {0.56, 2.70, 0.00, 0.55, 0.95, -2.20, -2.25, -1.30, -1.50, 0.25},
            {0.68, 4.00, 0.00, 0.75, 1.05, -1.25, -1.20, -2.15, -2.05, 0.30},
            {0.80, 5.30, 0.00, 0.65, 0.65, -1.05, -1.10, -1.95, -1.55, 0.25},
            {0.90, 6.10, 0.00, 0.35, 0.05, -0.55, -0.35, -1.15, 0.25, 0.18},
            {1.00, 6.2832, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05}};
    private static final double[][] KNOCKED_DOWN = {{0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05},
            {0.12, 0.00, 0.00, -0.22, 0.40, -0.70, -0.95, 0.06, -0.38, 0.30},
            {0.28, 0.00, 0.00, -0.42, 0.62, -1.25, -1.05, -0.72, -1.02, 0.55},
            {0.44, 0.00, 0.00, -0.50, 0.95, 0.10, -0.15, -1.92, -1.74, 0.50},
            {0.58, 0.00, 0.00, -0.74, 0.60, 0.72, 0.64, -1.66, -1.58, 0.30},
            {0.80, 0.00, 0.00, -0.55, 0.92, 0.50, 0.46, -1.57, -1.49, 0.24},
            {1.15, 0.00, 0.00, -0.60, 1.05, 0.52, 0.48, -1.57, -1.50, 0.24}};
    private static final double[][] GET_UP = {{0.00, 0.00, 0.00, -0.60, 1.05, 0.52, 0.48, -1.57, -1.50, 0.24},
            {0.14, 0.00, 0.00, -0.74, 0.86, 0.74, 0.68, -1.60, -1.36, 0.30},
            {0.32, 0.00, 0.00, 0.02, 0.42, -0.45, 0.42, -1.66, -0.86, 0.34},
            {0.50, 0.00, 0.00, 0.44, 0.02, -0.92, -0.34, -1.20, 0.18, 0.24},
            {0.68, 0.00, 0.00, 0.20, 0.08, -0.34, -0.12, -0.50, 0.20, 0.13}, {0.85, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05}};
    static final double GET_UP_SECONDS = GET_UP[GET_UP.length - 1][0];
    private static final double PIXEL_SIZE = 0.9375 / 16;
    private static final double HIP_HEIGHT = 12;
    // The parts of your body, in pixels. The point each one turns around, then two opposite corners
    private static final double[][] BODY_PARTS = {{0, 0, 0, -4, -8, -4, 4, 0, 4}, {0, 0, 0, -4, 0, -2, 4, 12, 2},
            {-5, 2, 0, -3, -2, -2, 1, 10, 2}, {5, 2, 0, -1, -2, -2, 3, 10, 2}, {-1.9, 12, 0, -2, 0, -2, 2, 12, 2},
            {1.9, 12, 0, -2, 0, -2, 2, 12, 2}};

    private RollPose() {}

    static double[] getRoll(double seconds) { return getPoseAt(ROLL, seconds); }

    static double[] getGettingUp(double seconds) {
        return getPoseAt(GET_UP, Math.min(seconds, GET_UP_SECONDS));
    }

    static double[] getKnockedDown(double seconds) {
        double[] pose = getPoseAt(KNOCKED_DOWN, seconds);
        double secondsLying = seconds - KNOCKED_DOWN[KNOCKED_DOWN.length - 1][0];
        double breath = Math.clamp(secondsLying / 0.6, 0, 1) * Math.sin(2 * Math.PI * 0.65 * secondsLying);
        pose[CHEST] += 0.04 * breath;
        pose[HEAD] += 0.04 * 1.6 * breath;
        return pose;
    }

    private static double[] getPoseAt(double[][] keys, double seconds) {
        int i = 0;
        int lastKey = keys.length - 1;
        while (i < lastKey - 1 && seconds >= keys[i + 1][0]) i++;
        double[] a = keys[i];
        double[] b = keys[i + 1];
        double[] before = keys[Math.max(0, i - 1)];
        double[] after = keys[Math.min(lastKey, i + 2)];
        double[] pose = new double[ARM_SPREAD + 1];
        double duration = b[0] - a[0];
        double progress = Math.clamp((seconds - a[0]) / duration, 0, 1);
        double progress2 = progress * progress;
        double progress3 = progress2 * progress;
        for (int k = 0; k < pose.length; k++) {
            double startSlope = getSlope(before, a, b, k + 1) * duration;
            double endSlope = getSlope(a, b, after, k + 1) * duration;
            pose[k] = (2 * progress3 - 3 * progress2 + 1) * a[k + 1] + (progress3 - 2 * progress2 + progress) * startSlope
                    + (3 * progress2 - 2 * progress3) * b[k + 1] + (progress3 - progress2) * endSlope;
        }
        pose[AIR] = Math.max(0, pose[AIR]);
        return pose;
    }

    private static double getSlope(double[] a, double[] b, double[] c, int k) {
        if (a == b || b == c) return 0;
        double slopeIn = (b[k] - a[k]) / (b[0] - a[0]);
        double slopeOut = (c[k] - b[k]) / (c[0] - b[0]);
        if (slopeIn * slopeOut <= 0) return 0;
        return 2 * slopeIn * slopeOut / (slopeIn + slopeOut);
    }

    static double getHipY(double[] pose) { return HIP_HEIGHT * Math.cos(pose[CHEST]); }
    static double getHipZ(double[] pose) { return HIP_HEIGHT * Math.sin(pose[CHEST]); }

    static double getLift(double[] pose) {
        double[] x = {pose[HEAD] + pose[CHEST], pose[CHEST], pose[RIGHT_ARM], pose[LEFT_ARM], pose[RIGHT_LEG], pose[LEFT_LEG]};
        double[] z = {0, 0, pose[ARM_SPREAD], -pose[ARM_SPREAD], 0, 0};
        double lowest = 0;
        for (int i = 0; i < 6; i++) {
            double[] part = BODY_PARTS[i];
            for (int corner = 0; corner < 8; corner++) {
                double cx = part[(corner & 1) == 0 ? 3 : 6];
                double cy = part[(corner & 2) == 0 ? 4 : 7];
                double cz = part[(corner & 4) == 0 ? 5 : 8];
                double y = cx * Math.sin(z[i]) + (cy * Math.cos(x[i]) - cz * Math.sin(x[i])) * Math.cos(z[i])
                        + (i > 3 ? getHipY(pose) : part[1]);
                double forward = -(cy * Math.sin(x[i]) + cz * Math.cos(x[i]) + (i > 3 ? getHipZ(pose) : part[2])) * PIXEL_SIZE;
                lowest = Math.min(lowest, (HIP_HEIGHT - y) * PIXEL_SIZE * Math.cos(pose[TURN]) - forward * Math.sin(pose[TURN]));
            }
        }
        return pose[AIR] - lowest;
    }

    static double getPivotHeight() { return HIP_HEIGHT * PIXEL_SIZE; }
    static double getSpeedMultiplier(double seconds) {
        if (seconds < 0.45) return 1.32;
        return seconds < 0.8 ? 0.92 : 0.434;
    }
}
