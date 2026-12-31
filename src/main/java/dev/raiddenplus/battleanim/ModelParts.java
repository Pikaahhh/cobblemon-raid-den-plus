package dev.raiddenplus.battleanim;

public final class ModelParts {
    public static final int HEAD = 0;
    public static final int BODY = 1;
    public static final int RIGHT_ARM = 2;
    public static final int LEFT_ARM = 3;
    public static final int RIGHT_LEG = 4;
    public static final int LEFT_LEG = 5;

    public static final int X = 0;
    public static final int Y = 1;
    public static final int Z = 2;
    public static final int X_ROT = 3;
    public static final int Y_ROT = 4;
    public static final int Z_ROT = 5;

    public static final class Rig {
        public final float[][] parts = new float[6][6];

        public static Rig createResting(boolean slim) {
            Rig rig = new Rig();
            float shoulder = slim ? 2.5f : 2;
            rig.parts[RIGHT_ARM] = new float[]{-5, shoulder, 0, 0, 0, 0};
            rig.parts[LEFT_ARM] = new float[]{5, shoulder, 0, 0, 0, 0};
            rig.parts[RIGHT_LEG] = new float[]{-1.9f, 12, 0, 0, 0, 0};
            rig.parts[LEFT_LEG] = new float[]{1.9f, 12, 0, 0, 0, 0};
            return rig;
        }

        Rig copy() {
            Rig rig = new Rig();
            for (int i = 0; i < 6; i++) rig.parts[i] = parts[i].clone();
            return rig;
        }
    }

    // Moves smoothly between keys, which go time, value, time, value
    public static double curve(double time, double... keys) {
        int last = keys.length - 2;
        for (int k = 2; k <= last; k += 2) keys[k] = Math.max(keys[k], keys[k - 2] + 0.03);
        if (time <= keys[0]) return keys[1];
        if (time >= keys[last]) return keys[last + 1];
        int k = 0;
        while (time > keys[k + 2]) k += 2;
        double h = keys[k + 2] - keys[k];
        double s = (time - keys[k]) / h;
        double s2 = s * s;
        double s3 = s2 * s;
        return (2 * s3 - 3 * s2 + 1) * keys[k + 1] + (s3 - 2 * s2 + s) * h * getSlope(keys, k) + (-2 * s3 + 3 * s2) * keys[k + 3]
                + (s3 - s2) * h * getSlope(keys, k + 2);
    }

    private static double getSlope(double[] keys, int k) {
        if (k == 0 || k == keys.length - 2) return 0;
        double h0 = keys[k] - keys[k - 2];
        double h1 = keys[k + 2] - keys[k];
        double d0 = (keys[k + 1] - keys[k - 1]) / h0;
        double d1 = (keys[k + 3] - keys[k + 1]) / h1;
        if (d0 * d1 <= 0) return 0;
        return 3 * (h0 + h1) / ((2 * h1 + h0) / d0 + (h1 + 2 * h0) / d1);
    }

    public static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    public static double mix(double a, double b, double weight) { return a + (b - a) * weight; }
}
