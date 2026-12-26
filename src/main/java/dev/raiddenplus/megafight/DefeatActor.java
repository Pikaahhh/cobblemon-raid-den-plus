package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.BattleMotions;
import dev.raiddenplus.battleanim.Motion;

import static dev.raiddenplus.battleanim.Motion.curve;

/** The trainer's animation as they take the Mega Stone. */
public final class DefeatActor {
    private static final int FROM = DefeatFx.FALL - 45;
    private static final int TO = 300;
    private static final int STEPS = 2;
    private static final int HIP_X = 0;
    private static final int HIP_Z = 1;
    private static final int UP = 2;
    private static final int LEAN = 3;
    private static final int TWIST = 4;
    private static final int SIDE = 5;
    private static final int HEAD = 6;
    private static final int RIGHT = 9;
    private static final int LEFT = 12;
    private static final int WATCH = 15;
    private static final int CAPE = 16;
    private static final int SWING = 17;
    private static final int MANY = 18;
    private static final double[] QUICK = {15, 15, 20, 13, 12, 13, 13, 12, 11, 9, 9, 9, 14, 13, 13, 12};
    private static final double[] DAMP = {0.85, 0.85, 0.65, 0.75, 0.8, 0.8, 0.8, 0.8, 0.75, 0.6, 0.6, 0.6, 0.68, 0.7, 0.68, 0.9};
    private static final double UNDER = 1.9;
    private static final double RIGHT_X = -0.5;
    private static final double RIGHT_Z = 1.3;
    private static final double LEFT_X = 0.5;
    private static final double LEFT_Z = -1.5;
    private static final double TOES = 7;
    private static final double ALONG = 9;
    private static final double OVER = 5;
    private static final double PX = 0.9375 / 16;

    private final float[][] baked = new float[(TO - FROM) * STEPS + 1][MANY];
    private final boolean slim, right;
    private final double[] lands;

    public DefeatActor(boolean slim, boolean right) {
        this.slim = slim;
        this.right = right;
        bake();
        lands = hand(DefeatFx.PALM);
    }

    private static void keys(double g, double[] k) {
        k[HIP_X] = curve(g, 148, -0.3, 172, 0.8, 196, 0.8, 206, -0.1, 228, -0.1, 244, 0.2);
        k[HIP_Z] = curve(g, 146, 0.3, 152, 0.7, 172, -0.8, 196, -0.7, 205, 0.4, 228, 0.3, 244, 0.2);
        k[UP] = curve(g, 129, 0.2, 148, 0.4, 172, 0, 185, 0, 188.5, 0.75, 194, 0.15, 199, 0.5, 206, -0.1, 228, 0, 244, 0.2);
        k[LEAN] = curve(g, 129, -4, 148, -5, 154, -6, 173, 5, 185, 4, 189, 6, 196, 5, 205, -4, 228, -2, 244, 0);
        k[TWIST] = curve(g, 129, -3, 148, -4, 153, -7, 173, 13, 196, 13, 206, 4, 228, 4, 244, 0);
        k[SIDE] = curve(g, 129, -0.5, 150, -1, 173, 2, 196, 2, 206, -1, 228, -0.6, 244, 0);

        k[WATCH] = curve(g, 129, 1, 180, 1, 190, 0.7, 199, 0.7, 208, 0.45, 224, 0.4, 236, 0);
        k[HEAD] = curve(g, 129, 0, 183, 0, 190, 4, 197, 5, 206, 6, 214, -1, 228, 0, 240, 0);
        k[HEAD + 1] = curve(g, 129, 0, 200, 0, 212, 2, 236, 0);
        k[HEAD + 2] = curve(g, 129, -2, 150, -4, 176, -5, 192, -3, 204, 2, 226, 2, 242, 0);

        k[LEFT] = curve(g, 129, 2, 148, 2, 154, 10, 176, -86, 185, -87, 189, -77, 194, -84, 199, -78, 203, -88, 210, -106, 216, -100, 228,
                -100, 243, 2);
        k[LEFT + 1] = curve(g, 150, 0, 176, 10, 197, 10, 202, 4, 211, 21, 228, 19, 243, 0);
        k[LEFT + 2] = curve(g, 129, -6, 154, -8, 164, -19, 176, -10, 198, -10, 208, -4, 228, -4, 237, -11, 245, -5);
        k[RIGHT] = curve(g, 129, 1, 150, 1, 174, 13, 196, 11, 206, -10, 228, -8, 246, 1);
        k[RIGHT + 1] = curve(g, 196, 0, 206, -7, 228, -7, 244, 0);
        k[RIGHT + 2] = curve(g, 129, 6, 150, 6, 174, 11, 196, 10, 206, 8, 246, 5);
    }

    private void bake() {
        double[] k = new double[MANY];
        double[] at = new double[CAPE];
        double[] fast = new double[CAPE];
        double breath = 0.6;
        double cape = 8;
        double capeV = 0;
        double swing = 0;
        double swingV = 0;
        double dt = 1.0 / (EntranceScene.FPS * STEPS);
        double wasV = 0;
        for (int i = 0; i < baked.length; i++) {
            double g = FROM + (double) i / STEPS;
            double t = g / EntranceScene.FPS;
            keys(g, k);
            double held = curve(g, 150, 1, 178, 0.35, 206, 0.35, 216, 1.25, 240, 1);
            breath += dt * 2 * Math.PI * 0.3;
            double b = Math.sin(breath) * held;
            k[HIP_X] += 0.45 * drift(t, 0.45, 1);
            k[HIP_Z] += 0.25 * drift(t, 0.6, 2);
            k[UP] -= 0.28 * b;
            k[LEAN] += -1.1 * b + 0.6 * drift(t, 0.6, 2);
            k[SIDE] -= 1.0 * drift(t, 0.45, 1);
            k[TWIST] += 1.0 * drift(t, 0.5, 6);
            k[HEAD] += 0.9 * drift(t, 0.7, 7) + 0.6 * b;
            k[HEAD + 1] += 1.3 * drift(t, 0.55, 8);
            k[HEAD + 2] += 0.8 * drift(t, 0.4, 10);
            k[LEFT] += 1.3 * drift(t, 0.6, 11);
            k[LEFT + 2] -= 0.9 * b;
            k[RIGHT] += 2.0 * drift(t, 0.65, 14);
            k[RIGHT + 2] += 1.4 * b;
            if (i == 0) System.arraycopy(k, 0, at, 0, CAPE);
            for (int j = 0; j < CAPE; j++) {
                double w = QUICK[j];
                fast[j] += (w * w * (k[j] - at[j]) - 2 * DAMP[j] * w * fast[j]) * dt;
                at[j] += fast[j] * dt;
                baked[i][j] = (float) at[j];
            }
            double push = (fast[HIP_Z] - wasV) / dt * 0.012;
            wasV = fast[HIP_Z];
            capeV += (70 * (Math.max(4, 7 - 0.8 * Math.max(0, at[LEAN])) - cape) - 5.5 * capeV - push * 900) * dt;
            cape += capeV * dt;
            if (cape < 3) {
                cape = 3;
                capeV = Math.max(0, capeV);
            }
            swingV += (55 * (-0.07 * fast[TWIST] - swing) - 5 * swingV) * dt;
            swing += swingV * dt;
            baked[i][CAPE] = (float) cape;
            baked[i][SWING] = (float) swing;
        }
    }

    private static double drift(double t, double often, int which) {
        double x = t * often * 2 + which * 17.3;
        long i = (long) Math.floor(x);
        double k = x - i;
        k = k * k * k * (k * (k * 6 - 15) + 10);
        double a = EntranceScene.hash(i, 800 + which);
        double b = EntranceScene.hash(i + 1, 800 + which);
        return (a + (b - a) * k) * 2 - 1;
    }

    private double read(double g, int j) {
        double x = Math.max(0, Math.min(baked.length - 1.001, (g - FROM) * STEPS));
        int i = (int) x;
        return baked[i][j] + (baked[i + 1][j] - baked[i][j]) * (x - i);
    }

    public BattleMotions.Body body(double g, double yaw, double pitch) {
        BattleMotions.Body b = new BattleMotions.Body();
        b.planted = 1;
        b.hipX = read(g, HIP_X);
        b.hipZ = read(g, HIP_Z);
        b.upY = read(g, UP);
        b.lean = read(g, LEAN);
        b.twist = read(g, TWIST);
        b.side = read(g, SIDE);
        b.hipTurn = read(g + 2, TWIST) * 0.45;
        double watch = read(g, WATCH);
        if (right) yaw = -yaw;
        b.headX = read(g, HEAD) + watch * Math.max(-50, Math.min(45, pitch)) - b.lean * 0.4;
        b.headY = read(g, HEAD + 1) + watch * Math.max(-24, Math.min(24, yaw * 0.5));
        b.headZ = read(g, HEAD + 2) - b.side * 0.5;
        for (int i = 0; i < 2; i++) {
            double[] arm = i == 0 ? b.ra : b.la;
            int from = i == 0 ? RIGHT : LEFT;
            arm[0] = read(g, from) - b.lean;
            arm[1] = read(g, from + 1) - b.twist * (i == 0 ? 0.5 : 1);
            arm[2] = read(g, from + 2) - b.side;
        }
        b.rfX = RIGHT_X;
        b.rfZ = RIGHT_Z;
        b.rfTurn = b.lfTurn = TOES;
        b.lfX = LEFT_X;
        b.lfZ = LEFT_Z;
        return right ? over(b) : b;
    }

    public double[] cape(double g) {
        return new double[]{read(g, CAPE), right ? -read(g, SWING) : read(g, SWING)};
    }

    private static BattleMotions.Body over(BattleMotions.Body b) {
        b.hipX = -b.hipX;
        b.twist = -b.twist;
        b.side = -b.side;
        b.hipTurn = -b.hipTurn;
        b.headY = -b.headY;
        b.headZ = -b.headZ;
        for (int i = 0; i < 3; i++) {
            double r = b.ra[i];
            double sign = i == 0 ? 1 : -1;
            b.ra[i] = sign * b.la[i];
            b.la[i] = sign * r;
        }
        double x = b.rfX;
        double z = b.rfZ;
        b.rfX = -b.lfX;
        b.rfZ = b.lfZ;
        b.lfX = -x;
        b.lfZ = z;
        return b;
    }

    public double[] palm(double g) {
        return g < DefeatFx.PALM ? lands.clone() : hand(g);
    }

    private float[] arm(double g) {
        Motion.Rig r = Motion.Rig.rest(slim);
        BattleMotions.act(r, body(g, 0, 20), 1);
        return r.part[right ? Motion.RIGHT_ARM : Motion.LEFT_ARM];
    }

    private double[] hand(double g) {
        float[] arm = arm(g);
        double[] p = turned(arm, (right ? -1 : 1) * (slim ? 0.5 : 1), ALONG, -OVER);
        return new double[]{-(arm[Motion.X] + p[0]) * PX, (24.016 - arm[Motion.Y] - p[1]) * PX, -(arm[Motion.Z] + p[2]) * PX};
    }

    private static double[] turned(float[] arm, double x, double y, double z) {
        return BattleMotions.Quat.rotate(BattleMotions.Quat.euler(arm[Motion.XR], arm[Motion.YR], arm[Motion.ZR]), new double[]{x, y, z});
    }

    public double[][] item(double g, DefeatScene.Stage s, double[] at, double[] eye) {
        double sway = Math.toRadians(16) * Math.sin(g * 0.085);
        double way = Math.atan2(eye[0] - at[0], eye[2] - at[2]) + sway + (g < DefeatFx.FALL ? 0 : Math.PI);
        double[] up = {0, 1, 0};
        double[] front = {Math.sin(way), 0, Math.cos(way)};
        double k = Motion.smooth((g - DefeatFx.PALM + 24) / 24);
        if (g >= DefeatFx.FALL && k > 0) {
            float[] arm = arm(Math.max(DefeatFx.PALM, g));
            up = mix(up, out(turned(arm, 0, 0, -1), s), k);
            front = mix(front, out(turned(arm, 0, -1, 0), s), k);
        }
        front = unit(front);
        double[] across = unit(cross(up, front));
        return new double[][]{across, cross(front, across), front};
    }

    private static double[] out(double[] m, DefeatScene.Stage s) {
        return new double[]{s.fz() * m[0] - s.fx() * m[2], -m[1], -s.fx() * m[0] - s.fz() * m[2]};
    }

    private static double[] mix(double[] a, double[] b, double k) {
        return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    private static double[] unit(double[] a) {
        double l = Math.max(1e-9, Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    public double[] palm(double g, double x, double y, double z, double yaw) {
        double[] p = palm(g);
        double a = Math.toRadians(yaw);
        double s = Math.sin(a);
        double c = Math.cos(a);
        return new double[]{x - c * p[0] - s * p[2], y + p[1], z - s * p[0] + c * p[2]};
    }
}
