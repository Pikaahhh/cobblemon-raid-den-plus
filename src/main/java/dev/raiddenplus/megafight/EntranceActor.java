package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/** The trainer's animation in the entrance. */
public final class EntranceActor {
    private static final int FROM = -45;
    private static final int TO = EntranceScene.END + 60;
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
    private static final int RF_X = 15;
    private static final int RF_Z = 16;
    private static final int RF_UP = 17;
    private static final int RF_TURN = 18;
    private static final int LF_X = 19;
    private static final int LF_Z = 20;
    private static final int LF_UP = 21;
    private static final int LF_TURN = 22;
    private static final int WATCH = 23;
    private static final int CAPE = 24;
    private static final int SWING = 25;
    private static final int MANY = 26;
    private static final double[] QUICK = {17, 17, 20, 15, 12, 14, 14, 13, 11, 13, 12, 12, 13, 12, 12};
    private static final double[] DAMP = {0.85, 0.85, 0.7, 0.72, 0.75, 0.75, 0.8, 0.8, 0.7, 0.62, 0.65, 0.6, 0.62, 0.65, 0.6};

    private final float[][] baked = new float[(TO - FROM) * STEPS + 1][MANY];
    private final boolean mirrored;
    private final int who;
    private final double late, much;

    public EntranceActor(int who) {
        this.who = who;
        mirrored = who % 2 == 1;
        late = who == 0 ? 0 : 1 + 4 * EntranceScene.hash(who, 401);
        much = who == 0 ? 1 : 0.86 + 0.24 * EntranceScene.hash(who, 402);
        bake();
    }

    private static void keys(double f, double[] k) {
        k[HIP_X] = curve(f, 0, -0.2, 20, 0.1, 28, 0.6, 38, 0.2);
        k[HIP_Z] = curve(f, 0, 0, 22, 0.1, 30, 0.6, 40, 0.3);
        k[UP] = curve(f, 0, 0.3, 14, 0.2, 26, 0.2, 38, 0.8);
        k[LEAN] = curve(f, 0, 1, 14, -3, 24, -2, 38, 14);
        k[TWIST] = curve(f, 0, 0, 14, -2, 24, 0, 38, 22);
        k[SIDE] = curve(f, 0, 0.4, 24, 0, 38, -1);

        k[HEAD] = curve(f, 0, -2, 4, -3, 15, -17, 24, -16, 34, 2);
        k[HEAD + 1] = curve(f, 0, 2, 4, 2, 15, -5, 24, -4, 34, 0);
        k[HEAD + 2] = curve(f, 0, 0, 15, -2, 34, 0);
        k[WATCH] = curve(f, 24, 0, 38, 1);

        k[RIGHT] = curve(f, 0, 2, 22, 2, 30, 14, 39, 25);
        k[RIGHT + 1] = curve(f, 22, 0, 39, -4);
        k[RIGHT + 2] = curve(f, 0, 6, 22, 7, 39, 23);
        k[LEFT] = curve(f, 0, 1, 24, 1, 41, -62);
        k[LEFT + 1] = 0;
        k[LEFT + 2] = curve(f, 0, -6, 24, -6, 41, -12);

        k[RF_X] = curve(f, 22, -2.7, 30, -5.2);
        k[RF_Z] = curve(f, 22, 0.6, 30, 5.4);
        k[RF_UP] = curve(f, 22, 0, 26, 1.3, 30, 0);
        k[RF_TURN] = curve(f, 22, 7, 30, 34);
        k[LF_X] = curve(f, 30, 2.7, 35, 4.4);
        k[LF_Z] = curve(f, 30, -0.4, 35, -3.6);
        k[LF_UP] = curve(f, 30, 0, 32.5, 0.7, 35, 0);
        k[LF_TURN] = curve(f, 30, 6, 35, 10);
    }

    private void bake() {
        double[] k = new double[MANY];
        double[] at = new double[15];
        double[] fast = new double[15];
        double breath = who * 1.7;
        double cape = 8;
        double capeV = 0;
        double swing = 0;
        double swingV = 0;
        double dt = 1.0 / (EntranceScene.FPS * STEPS);
        double bounce = who * 2.1;
        double wasV = 0;
        for (int i = 0; i < baked.length; i++) {
            double f = FROM + (double) i / STEPS;
            double t = f / EntranceScene.FPS;
            keys(f - late, k);
            if (i == 0) System.arraycopy(k, 0, at, 0, 15);
            breath += dt * 2 * Math.PI * 0.32;
            double b = Math.sin(breath);
            double sway = drift(t, 0.45, 1);
            double rock = drift(t, 0.6, 2);
            k[HIP_X] += 0.5 * sway;
            k[HIP_Z] += 0.3 * rock;
            k[UP] -= 0.28 * b;
            k[LEAN] += -1.1 * b + 0.7 * rock;
            k[SIDE] += -1.1 * sway;
            k[TWIST] += 1.2 * drift(t, 0.5, 6);
            k[HEAD] += 1.0 * drift(t, 0.7, 7) + 0.7 * b;
            k[HEAD + 1] += 1.5 * drift(t, 0.55, 8);
            k[HEAD + 2] += 0.8 * drift(t, 0.4, 10);
            k[RIGHT] += 2.0 * drift(t, 0.6, 11);
            k[RIGHT + 2] += 1.5 * b;
            k[LEFT] += 2.0 * drift(t, 0.65, 14);
            k[LEFT + 2] += -1.5 * b;
            bounce += dt * 2 * Math.PI * (1.0 + 0.2 * drift(t, 0.4, 19));
            double set = curve(f, 42, 0, 56, 0.5);
            k[UP] += 0.6 * set * Math.sin(bounce);
            k[LEAN] += 2.0 * set * Math.sin(bounce - 0.7);
            k[LEFT] += 5.5 * set * Math.sin(bounce - 1.1);
            k[RIGHT] += 4.5 * set * Math.sin(bounce - 1.5);
            double[] out = new double[MANY];
            for (int j = 0; j < 15; j++) {
                double w = QUICK[j];
                fast[j] += (w * w * (k[j] - at[j]) - 2 * DAMP[j] * w * fast[j]) * dt;
                at[j] += fast[j] * dt;
                out[j] = at[j];
            }
            System.arraycopy(k, 15, out, 15, WATCH + 1 - 15);
            double push = (fast[HIP_Z] - wasV) / dt * 0.012;
            wasV = fast[HIP_Z];
            double off = 7 - 0.8 * Math.max(0, at[LEAN]);
            capeV += (70 * (Math.max(4, off) - cape) - 5.5 * capeV - push * 900) * dt;
            cape += capeV * dt;
            if (cape < 3) {
                cape = 3;
                capeV = Math.max(0, capeV);
            }
            swingV += (55 * (-0.07 * fast[TWIST] - swing) - 5 * swingV) * dt;
            swing += swingV * dt;
            out[CAPE] = cape;
            out[SWING] = swing;
            for (int j = 0; j < MANY; j++) {
                baked[i][j] = (float) out[j];
            }
        }
    }

    private double drift(double t, double often, int which) {
        double x = t * often * 2 + which * 17.3;
        long i = (long) Math.floor(x);
        double k = x - i;
        k = k * k * k * (k * (k * 6 - 15) + 10);
        double a = EntranceScene.hash(i, 500 + which + 40L * who);
        double b = EntranceScene.hash(i + 1, 500 + which + 40L * who);
        return (a + (b - a) * k) * 2 - 1;
    }

    private double read(double f, int j) {
        double x = Math.max(0, Math.min(baked.length - 1.001, (f - FROM) * STEPS));
        int i = (int) x;
        return baked[i][j] + (baked[i + 1][j] - baked[i][j]) * (x - i);
    }

    public BattleMotions.Body body(double f, double yaw, double pitch) {
        BattleMotions.Body b = new BattleMotions.Body();
        double way = mirrored ? -1 : 1;
        b.planted = 1;
        b.hipX = way * read(f, HIP_X);
        b.hipZ = read(f, HIP_Z);
        b.upY = read(f, UP);
        b.lean = read(f, LEAN) * much;
        b.twist = way * read(f, TWIST) * much;
        b.side = way * read(f, SIDE) * much;
        b.hipTurn = way * read(f + 2, TWIST) * much * 0.55;
        double watch = read(f, WATCH);
        b.headX = read(f, HEAD) + watch * pitch - b.lean * 0.4;
        b.headY = way * read(f, HEAD + 1) + watch * yaw;
        b.headZ = way * read(f, HEAD + 2) - b.side * 0.5;
        for (int i = 0; i < 2; i++) {
            boolean right = i == 0 ^ mirrored;
            double[] arm = i == 0 ? b.ra : b.la;
            int from = right ? RIGHT : LEFT;
            arm[0] = read(f, from) - b.lean;
            arm[1] = way * read(f, from + 1);
            arm[2] = way * read(f, from + 2) - b.side;
        }
        double[] r = {read(f, RF_X), read(f, RF_Z), Math.max(0, read(f, RF_UP)), read(f, RF_TURN)};
        double[] l = {read(f, LF_X), read(f, LF_Z), Math.max(0, read(f, LF_UP)), read(f, LF_TURN)};
        double[] first = mirrored ? l : r;
        double[] second = mirrored ? r : l;
        b.rfX = way * first[0] + UNDER;
        b.rfZ = first[1];
        b.rfUp = first[2];
        b.rfTurn = first[3];
        b.lfX = way * second[0] - UNDER;
        b.lfZ = second[1];
        b.lfUp = second[2];
        b.lfTurn = second[3];
        return b;
    }

    private static final double UNDER = 1.9;

    public double[] cape(double f) {
        return new double[]{read(f, CAPE), (mirrored ? -1 : 1) * read(f, SWING)};
    }
}
