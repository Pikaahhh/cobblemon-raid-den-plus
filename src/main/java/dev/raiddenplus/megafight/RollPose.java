package dev.raiddenplus.megafight;

/** The dodge roll's animation. */
final class RollPose {
    static final int TURN = 0;
    static final int AIR = 1;
    static final int CHEST = 2;
    static final int HEAD = 3;
    static final int ARM_R = 4;
    static final int ARM_L = 5;
    static final int LEG_R = 6;
    static final int LEG_L = 7;
    static final int SPREAD = 8;
    static final int N = 9;
    private static final double[][] KEYS = {{0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05},
            {0.10, 0.42, 0.00, 0.25, -0.35, 0.90, 0.75, -0.95, 0.35, 0.22}, {0.24, 1.02, 0.26, 0.05, -0.75, -2.55, -2.35, 0.10, 0.62, 0.12},
            {0.36, 1.50, 0.44, 0.00, -0.70, -2.95, -2.85, 0.22, 0.42, 0.10},
            {0.48, 2.05, 0.14, 0.15, 0.10, -2.90, -2.95, 0.05, -0.20, 0.14},
            {0.56, 2.70, 0.00, 0.55, 0.95, -2.20, -2.25, -1.30, -1.50, 0.25},
            {0.68, 4.00, 0.00, 0.75, 1.05, -1.25, -1.20, -2.15, -2.05, 0.30},
            {0.80, 5.30, 0.00, 0.65, 0.65, -1.05, -1.10, -1.95, -1.55, 0.25},
            {0.90, 6.10, 0.00, 0.35, 0.05, -0.55, -0.35, -1.15, 0.25, 0.18},
            {1.00, 6.2832, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05}};
    private static final double[][] DOWN = {{0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05},
            {0.12, 0.00, 0.00, -0.22, 0.40, -0.70, -0.95, 0.06, -0.38, 0.30},
            {0.28, 0.00, 0.00, -0.42, 0.62, -1.25, -1.05, -0.72, -1.02, 0.55},
            {0.44, 0.00, 0.00, -0.50, 0.95, 0.10, -0.15, -1.92, -1.74, 0.50},
            {0.58, 0.00, 0.00, -0.74, 0.60, 0.72, 0.64, -1.66, -1.58, 0.30},
            {0.80, 0.00, 0.00, -0.55, 0.92, 0.50, 0.46, -1.57, -1.49, 0.24},
            {1.15, 0.00, 0.00, -0.60, 1.05, 0.52, 0.48, -1.57, -1.50, 0.24}};
    private static final double[][] UP = {{0.00, 0.00, 0.00, -0.60, 1.05, 0.52, 0.48, -1.57, -1.50, 0.24},
            {0.14, 0.00, 0.00, -0.74, 0.86, 0.74, 0.68, -1.60, -1.36, 0.30},
            {0.32, 0.00, 0.00, 0.02, 0.42, -0.45, 0.42, -1.66, -0.86, 0.34},
            {0.50, 0.00, 0.00, 0.44, 0.02, -0.92, -0.34, -1.20, 0.18, 0.24},
            {0.68, 0.00, 0.00, 0.20, 0.08, -0.34, -0.12, -0.50, 0.20, 0.13}, {0.85, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.05}};
    static final double UP_TIME = UP[UP.length - 1][0];
    private static final double HEAVES = 0.04;
    private static final double BREATHS = 0.65;

    private static final double SCALE = 0.9375 / 16;
    private static final double HIP = 12;
    private static final double[][] PARTS = {{0, 0, 0, -4, -8, -4, 4, 0, 4}, {0, 0, 0, -4, 0, -2, 4, 12, 2},
            {-5, 2, 0, -3, -2, -2, 1, 10, 2}, {5, 2, 0, -1, -2, -2, 3, 10, 2}, {-1.9, 12, 0, -2, 0, -2, 2, 12, 2},
            {1.9, 12, 0, -2, 0, -2, 2, 12, 2}};

    private RollPose() {
    }

    static double[] at(double t) {
        return at(KEYS, t);
    }

    static double[] down(double t) {
        double[] p = at(DOWN, t);
        double last = DOWN[DOWN.length - 1][0];
        double in = Math.clamp((t - last) / 0.6, 0, 1);
        double heave = in * Math.sin(2 * Math.PI * BREATHS * (t - last));
        p[CHEST] += HEAVES * heave;
        p[HEAD] += HEAVES * 1.6 * heave;
        return p;
    }

    static double[] up(double t) {
        return at(UP, Math.min(t, UP_TIME));
    }

    private static double[] at(double[][] KEYS, double t) {
        int i = 0;
        while (i < KEYS.length - 2 && t >= KEYS[i + 1][0]) {
            i++;
        }
        double[] a = KEYS[i];
        double[] b = KEYS[i + 1];
        double[] before = KEYS[Math.max(0, i - 1)];
        double[] after = KEYS[Math.min(KEYS.length - 1, i + 2)];
        double[] out = new double[N];
        double span = b[0] - a[0];
        double u = Math.clamp((t - a[0]) / span, 0, 1);
        double u2 = u * u;
        double u3 = u2 * u;
        for (int k = 0; k < N; k++) {
            double from = slope(before, a, b, k) * span;
            double to = slope(a, b, after, k) * span;
            out[k] = (2 * u3 - 3 * u2 + 1) * a[k + 1] + (u3 - 2 * u2 + u) * from + (3 * u2 - 2 * u3) * b[k + 1] + (u3 - u2) * to;
        }
        out[AIR] = Math.max(0, out[AIR]);
        return out;
    }

    private static double slope(double[] a, double[] b, double[] c, int k) {
        if (a == b || b == c) return 0;
        double in = (b[k + 1] - a[k + 1]) / (b[0] - a[0]);
        double out = (c[k + 1] - b[k + 1]) / (c[0] - b[0]);
        return in * out <= 0 ? 0 : 2 * in * out / (in + out);
    }

    static double hipY(double[] p) {
        return HIP * Math.cos(p[CHEST]);
    }

    static double hipZ(double[] p) {
        return HIP * Math.sin(p[CHEST]);
    }

    static double[][][] corners(double[] p) {
        double[] x = {p[HEAD] + p[CHEST], p[CHEST], p[ARM_R], p[ARM_L], p[LEG_R], p[LEG_L]};
        double[] z = {0, 0, p[SPREAD], -p[SPREAD], 0, 0};
        double[][][] out = new double[6][8][];
        for (int i = 0; i < 6; i++) {
            double[] q = PARTS[i];
            double py = i > 3 ? hipY(p) : q[1];
            double pz = i > 3 ? hipZ(p) : q[2];
            for (int c = 0; c < 8; c++) {
                double cx = q[(c & 1) == 0 ? 3 : 6];
                double cy = q[(c & 2) == 0 ? 4 : 7];
                double cz = q[(c & 4) == 0 ? 5 : 8];
                double y1 = cy * Math.cos(x[i]) - cz * Math.sin(x[i]);
                double z1 = cy * Math.sin(x[i]) + cz * Math.cos(x[i]);
                double x2 = cx * Math.cos(z[i]) - y1 * Math.sin(z[i]);
                double y2 = cx * Math.sin(z[i]) + y1 * Math.cos(z[i]);
                double on = -(z1 + pz) * SCALE;
                double up = (HIP - (y2 + py)) * SCALE;
                out[i][c] = new double[]{on * Math.cos(p[TURN]) + up * Math.sin(p[TURN]), up * Math.cos(p[TURN]) - on * Math.sin(p[TURN]),
                        (x2 + q[0]) * SCALE};
            }
        }
        return out;
    }

    static double height(double[] p) {
        double low = 0;
        for (double[][] part : corners(p)) {
            for (double[] c : part) {
                low = Math.min(low, c[1]);
            }
        }
        return p[AIR] - low;
    }

    static double pivot() {
        return HIP * SCALE;
    }

    static double pace(double t) {
        return t < 0.45 ? 1.32 : t < 0.8 ? 0.92 : 0.434;
    }
}
