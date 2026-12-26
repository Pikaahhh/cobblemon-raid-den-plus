package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;
import static dev.raiddenplus.battleanim.Motion.smooth;

/** The trainer's side of the arena Dynamax: recall the Pokémon, grow the ball, then heave it. */
public final class DynamaxGesture implements Gesture {
    public static final double BEAM_FROM = 0.10;
    public static final double BEAM_REACH = 0.30;
    public static final double CATCH = 0.65;
    public static final double HOLD_OUT = 0.90;
    public static final double GRIP_FROM = 1.02;
    public static final double GRIP_ON = 1.30;
    public static final double GROW_FROM = 1.30;
    public static final double GROW_TO = 2.40;
    public static final double WIND_FROM = 2.85;
    public static final double SQUAT = 3.40;
    public static final double DRIVE = 3.60;
    public static final double RELEASE = 3.82;
    public static final double LET_GO = 3.95;
    public static final double END = 5.0;
    static final double SWING0 = Math.toDegrees(Math.atan2(8.3, 8.5 - 2));
    static final double REACH0 = Math.hypot(8.3, 8.5 - 2);
    public static final double SMALL_R = 4 * 0.54;
    public static final double BIG_R = 5.0;

    private final boolean behind;
    static final double TURN_FROM = 2.36;
    static final double BACK_FROM = 4.36;
    static final double BACK_TO = 4.92;

    public DynamaxGesture() {
        this(false);
    }

    DynamaxGesture(boolean behind) {
        this.behind = behind;
    }

    @Override
    public int kind() {
        return Gestures.DYNAMAX;
    }

    @Override
    public String id() {
        return "dynamax";
    }

    @Override
    public double release() {
        return RELEASE;
    }

    @Override
    public double length() {
        return END;
    }

    @Override
    public double holdAt() {
        return RELEASE;
    }

    @Override
    public double itemUntil() {
        return 0;
    }

    public static double radius(double u) {
        if (u >= LET_GO) return 0;
        return SMALL_R + (BIG_R - SMALL_R) * smooth((u - GROW_FROM) / (GROW_TO - GROW_FROM));
    }

    public static double grown(double u) {
        return smooth((u - GROW_FROM) / (GROW_TO - GROW_FROM));
    }

    public static double grip(double u) {
        return smooth((u - GRIP_FROM) / (GRIP_ON - GRIP_FROM)) * (1 - smooth((u - RELEASE) / (LET_GO - RELEASE)));
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        double t = u;
        double c = CATCH;
        double h = HOLD_OUT;
        double g0 = GRIP_FROM;
        double g1 = GROW_FROM;
        double g2 = GROW_TO;
        double w0 = WIND_FROM;
        double s0 = SQUAT;
        double d0 = DRIVE;
        double r = RELEASE;
        double e = END;
        double shared = curve(t, 0, 0, 0.55, 0, g0, 1, 4.3, 1, e, 0);
        if (shared > 0) {
            BattleMotions.Body s = new BattleMotions.Body();
            BattleMotions.stance(s, 0);
            for (int i = 0; i < 3; i++) {
                b.ra[i] += (s.ra[i] - b.ra[i]) * shared;
                b.la[i] += (s.la[i] - b.la[i]) * shared;
            }
        }
        double bx = curve(t, 0, -2, g1, -1, g2, 0, w0, 0);
        double by = curve(t, 0, 6, g1, 6.5, 1.9, 7.2, g2, 8.2, 2.5, 9.0, 2.62, 8.4, w0, 8.5);
        double bz = curve(t, 0, -6.5, g1, -7.2, g2, -8.3, w0, -8.3);
        double leanKey = curve(t, 0, 0, 0.30, 4, 0.42, 3, c, 4.5, c + 0.08, 2, c + 0.2, 4, h, 4, g1, 1, 1.9, -2, g2, -4, 2.5, -2.5, w0, -3,
                3.10, 12, s0, 31, 3.50, 32.5, d0, 32.5, 3.70, 31, 3.76, 27, 3.79, 20, r, 12, 3.86, 7, 3.92, 6.5, 4.0, 10, 4.1, 16, 4.4, 9,
                4.8, 1, e, 0);
        if (t > w0) {
            double world = curve(t, w0, 0, 3.10, -13, s0, -35, 3.50, -36, d0, -36, 3.68, -35.7, 3.73, -35.4, 3.78, -31, 3.86, 38, 3.90, 52,
                    3.96, 58, 4.05, 60);
            double swing = Math.toRadians(SWING0 + world + leanKey + 3);
            double reach = curve(t, w0, REACH0, s0, 10.6, e, 10.6);
            by = 2 + reach * Math.cos(swing);
            bz = -reach * Math.sin(swing);
        }
        b.bigR = radius(u);
        b.bigX = bx;
        b.bigY = by;
        b.bigZ = bz;
        b.bigOn = t < RELEASE ? smooth((t - (g0 + 0.06)) / (g1 - g0)) : 0;
        b.ra[0] += curve(t, 0, 0, 0.08, 9, 0.30, -76, 0.42, -66, c, -63, c + 0.09, -80, c + 0.22, -69, h, -68, 1.15, -42, g1, -30, 1.9, -26,
                g2, -22, 2.55, -20, w0, -22, s0, -4, d0, -4, 3.77, -24, r, -50, 3.86, -86, 3.93, -104, 4.05, -110, 4.35, -96, 4.7, -30, e,
                0);
        b.ra[1] += curve(t, 0, 0, h, 0, g1, 10, g2, 14, w0, 14, s0, 12, r, 12, 4.05, 10, 4.35, 8, e, 0);
        b.ra[2] += curve(t, 0, 0, 0.08, 2, 0.30, -6, 0.42, -5, h, -5, 1.15, -26, g1, -30, g2, -22, w0, -22, s0, -16, d0, -16, r, -16, 4.05,
                -14, 4.35, -12, 4.7, -2, e, 0);
        b.la[0] += curve(t, 0, 0, 0.30, 24, 0.42, 20, h, 20, 1.15, -10, g1, -20, g2, -14, w0, -14, s0, 6, d0, 6, 3.77, -12, r, -38, 3.86,
                -74, 3.93, -92, 4.05, -98, 4.35, -84, 4.7, -24, e, 0);
        b.la[1] += curve(t, 0, 0, h, 0, g1, -10, g2, -14, w0, -14, s0, -12, r, -12, 4.05, -10, 4.35, -8, e, 0);
        b.la[2] += curve(t, 0, 0, 0.30, -12, 0.42, -10, h, -10, 1.15, 24, g1, 34, g2, 30, w0, 30, s0, 26, d0, 26, r, 26, 4.05, 22, 4.35, 18,
                4.7, 2, e, 0);
        b.twist += curve(t, 0, 0, 0.08, 3, 0.30, -12, 0.42, -9, h, -9, g1, -11, g2, -11, w0, -10, 4.4, -10, e, 0);
        double square = curve(t, 0, 0, 2.45, 0, w0, 1, 4.4, 1, e, 0);
        b.twist *= 1 - square;
        b.side *= 1 - square;
        b.hipX *= 1 - square;
        b.lean += leanKey;
        b.upY += curve(t, 0, 0, 0.08, 0.25, 0.30, -0.15, 0.42, 0.05, c, 0, c + 0.08, -0.35, c + 0.2, 0, h, 0, g1, 0.1, 1.9, 0.3, g2, 0.55,
                2.5, 0.95, 2.65, 0.45, w0, 0.5, s0, 1.6, 3.50, 1.75, d0, 1.75, 3.70, 1.55, 3.76, 1.25, 3.79, 0.9, r, 0.05, 3.88, -0.3, 4.15,
                0.45, 4.5, 0.25, e, 0);
        b.hipZ += curve(t, 0, 0, 0.30, -0.8, h, -0.8, g1, -0.3, g2, 0.2, w0, 0.2, s0, 1.4, d0, 1.5, 3.70, 1.35, 3.76, 1.1, r, -0.9, 3.88,
                -1.8, 3.95, -1.9, 4.25, -2.2, 4.65, -0.6, e, 0);
        b.rfX += curve(t, 0, 0, 2.55, 0, 2.80, -1.3, 4.5, -1.3, 4.9, 0, e, 0);
        b.lfX += curve(t, 0, 0, 2.50, 0, 2.72, 1.3, r, 1.3, 4.0, 0.9, 4.5, 0.9, 4.9, 0, e, 0);
        b.lfZ += curve(t, 0, 0, r, 0, 3.98, -2.4, 4.45, -2.4, 4.85, 0, e, 0);
        b.headX += curve(t, 0, 0, 0.30, 5, c, 3, c + 0.08, 1, h, 3, g1, 10, 1.9, 14, g2, 12, 2.6, 2, w0, 2, s0, -6, d0, -7, 3.72, -6, r,
                -10, 4.0, -14, 4.4, -8, e, 0);
        double towards = aim * curve(t, 0, 0, 0.30, 1, h, 1, g1, 0.5, g2, 0.6, w0, 0.6, s0, 0.9, r, 1, 4.4, 1, e, 0);
        b.twist += 0.4 * towards;
        b.ra[1] += 0.6 * towards * curve(t, 0, 1, h, 1, g1, 0, e, 0);
        b.headY += 0.7 * towards;
        if (behind) {
            b.yaw += curve(t, 0, 0, TURN_FROM, 0, WIND_FROM, 180, BACK_FROM, 180, BACK_TO, 0, e, 0);
            b.rfZ += curve(t, 0, 0, TURN_FROM, 0, 2.48, -1.6, 2.64, 0, BACK_FROM, 0, 4.62, 0, 4.76, -1.4, BACK_TO, 0, e, 0);
            b.lfZ += curve(t, 0, 0, 2.58, 0, 2.70, -1.6, WIND_FROM, 0, BACK_FROM, 0, 4.48, -1.4, 4.62, 0, e, 0);
            b.headY += curve(t, 0, 0, TURN_FROM - 0.1, 0, 2.52, 24, WIND_FROM, 0, BACK_FROM - 0.1, 0, 4.54, -24, BACK_TO, 0, e, 0);
        }
        double under = curve(t, 0, 0.2, g2, 0.35, w0, 0.35, s0, 0.45, d0, 0.45, r, 0.25, e, 0.25);
        BattleMotions.gripBig(b, grip(u), under);
    }
}
