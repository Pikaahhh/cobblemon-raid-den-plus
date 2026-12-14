package dev.raiddenplus.battleanim;

/**
 * The six-part body rig that the battle stance, throws, recalls and gestures are keyed on (BattleMotions), in plain Java. Each part
 * holds x, y, z (model px: y down, -z forward, +x to the left) and xRot, yRot, zRot (radians, in ModelPart's z-y-x order).
 */
public final class Motion {
    public static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;
    public static final int X = 0, Y = 1, Z = 2, XR = 3, YR = 4, ZR = 5;
    static final double DEG = Math.PI / 180;

    /** The six parts. */
    public static final class Rig {
        public final float[][] part = new float[6][6];

        /** A standing model at rest (PlayerModel's pivots; slim arms sit half a px lower). */
        public static Rig rest(boolean slim) {
            Rig r = new Rig();
            r.part[RIGHT_ARM][X] = -5;
            r.part[RIGHT_ARM][Y] = slim ? 2.5f : 2;
            r.part[LEFT_ARM][X] = 5;
            r.part[LEFT_ARM][Y] = slim ? 2.5f : 2;
            r.part[RIGHT_LEG][X] = -1.9f;
            r.part[RIGHT_LEG][Y] = 12;
            r.part[LEFT_LEG][X] = 1.9f;
            r.part[LEFT_LEG][Y] = 12;
            return r;
        }
    }

    /** A pose as a handful of numbers (degrees and model px) before build puts it on the parts. */
    public static final class Pose {
        public double hipX, hipY, hipZ, upY, lean, twist, side, headX, headY, headZ, headLean = 0.4;
        public final double[] ra = new double[3], la = new double[3], rl = new double[3], ll = new double[3];
        public double raFwd, rlUp, plant;
        public final double[] plantR = new double[3], plantL = new double[3];
    }

    private Motion() {
    }

    // ------------------------------------------------------------------ onto the parts
    public static void build(Rig r, Pose q) {
        float[][] p = r.part;
        double[] hip = {q.hipX, 12 + q.hipY, q.hipZ};
        double lean = q.lean * DEG, twist = q.twist * DEG, side = q.side * DEG;
        double[] neck = add(hip, rotZYX(new double[]{0, -12, 0}, lean, twist, side));
        neck[1] += q.upY;
        set(p[BODY], neck, lean, twist, side);
        double hx = p[HEAD][XR], hy = p[HEAD][YR];   // keep vanilla's head look
        set(p[HEAD], neck, hx + (q.headX + q.lean * q.headLean) * DEG, hy + q.headY * DEG, (q.headZ + q.side * 0.5) * DEG);
        int[] arms = {RIGHT_ARM, LEFT_ARM};
        double[][] rel = {q.ra, q.la}, plant = {q.plantR, q.plantL};
        for (int k = 0; k < 2; k++) {
            float[] a = p[arms[k]];
            double[] pivot = add(hip, rotZYX(new double[]{a[X], a[Y] - 12, k == 0 ? -q.raFwd : 0}, lean, twist, side));
            pivot[1] += q.upY;
            double ax = rel[k][0] * DEG + lean, ay = rel[k][1] * DEG + twist, az = rel[k][2] * DEG + side;
            if (q.plant > 0) {
                // aim the arm's middle (a px out from the pivot) at the armrest
                double[] t = plant[k];
                double dx = t[0] + (k == 0 ? 1 : -1) - pivot[0], dy = t[1] - pivot[1], dz = t[2] - pivot[2];
                double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double ix = Math.asin(Math.max(-1, Math.min(1, dz / n))), iz = Math.atan2(-dx, dy);
                double w = Math.min(1, q.plant);
                ax += (ix - ax) * w;
                ay += (0 - ay) * w;
                az += (iz - az) * w;
            }
            set(a, pivot, ax, ay, az);
        }
        int[] legs = {RIGHT_LEG, LEFT_LEG};
        double[][] lr = {q.rl, q.ll};
        for (int k = 0; k < 2; k++) {
            float[] l = p[legs[k]];
            set(l, new double[]{l[X] + q.hipX, 12 + q.hipY - (k == 0 ? q.rlUp : 0), q.hipZ}, lr[k][0] * DEG, lr[k][1] * DEG, lr[k][2] * DEG);
        }
    }

    private static void set(float[] part, double[] at, double x, double y, double z) {
        part[X] = (float) at[0];
        part[Y] = (float) at[1];
        part[Z] = (float) at[2];
        part[XR] = (float) x;
        part[YR] = (float) y;
        part[ZR] = (float) z;
    }

    /** v turned as a ModelPart turns its children: x, then y, then z. */
    static double[] rotZYX(double[] v, double x, double y, double z) {
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        double a0 = v[0], a1 = v[1] * cx - v[2] * sx, a2 = v[1] * sx + v[2] * cx;
        double b0 = a0 * cy + a2 * sy, b1 = a1, b2 = -a0 * sy + a2 * cy;
        return new double[]{b0 * cz - b1 * sz, b0 * sz + b1 * cz, b2};
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    // ------------------------------------------------------------------ curves
    /**
     * A monotone cubic through (time, value) pairs, held flat outside them. Slopes are Fritsch-Butland and zero at the ends and at
     * every turning key, so an overshoot key is a held peak and nothing swings past a key. Times that don't increase are pushed on by
     * 0.03 s.
     */
    public static double curve(double x, double... tv) {
        int n = tv.length / 2;
        double[] t = new double[n], v = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = i > 0 ? Math.max(tv[2 * i], t[i - 1] + 0.03) : tv[0];
            v[i] = tv[2 * i + 1];
        }
        if (x <= t[0]) return v[0];
        if (x >= t[n - 1]) return v[n - 1];
        int i = 0;
        while (x > t[i + 1]) i++;
        double h = t[i + 1] - t[i];
        double m0 = slope(t, v, i), m1 = slope(t, v, i + 1);
        double s = (x - t[i]) / h, s2 = s * s, s3 = s2 * s;
        return (2 * s3 - 3 * s2 + 1) * v[i] + (s3 - 2 * s2 + s) * h * m0 + (-2 * s3 + 3 * s2) * v[i + 1] + (s3 - s2) * h * m1;
    }

    private static double slope(double[] t, double[] v, int k) {
        if (k == 0 || k == t.length - 1) return 0;
        double h0 = t[k] - t[k - 1], h1 = t[k + 1] - t[k];
        double d0 = (v[k] - v[k - 1]) / h0, d1 = (v[k + 1] - v[k]) / h1;
        if (d0 * d1 <= 0) return 0;
        return 3 * (h0 + h1) / ((2 * h1 + h0) / d0 + (h1 + 2 * h0) / d1);
    }

    public static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }
}