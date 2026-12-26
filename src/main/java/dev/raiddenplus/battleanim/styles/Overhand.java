package dev.raiddenplus.battleanim.styles;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/** The default send-out throw, used by every trainer. */
public final class Overhand implements SendStyle {
    public static final String ID = "overhand";
    static final double RELEASE = 0.72;
    static final double LENGTH = 1.5;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public double release() {
        return RELEASE;
    }

    @Override
    public double length() {
        return LENGTH;
    }

    @Override
    public void toss(BattleMotions.Body b, double u, double aim) {
        double r = RELEASE;
        double end = LENGTH;
        if (u <= 0 || u >= end) return;
        b.twist += curve(u, 0, 0, 0.12, -4, 0.30, 12, 0.48, 38, 0.56, 35, 0.64, 8, r, -14, 0.86, -30, 1.0, -26, 1.2, -6, 1.38, 2, end, 0);
        b.lean += curve(u, 0, 0, 0.12, 1.5, 0.30, -2, 0.48, -11, 0.60, -5, r, 8, 0.86, 14, 1.0, 11, 1.25, 2, 1.4, -0.8, end, 0);
        b.side += curve(u, 0, 0, 0.30, -1, 0.48, -4, 0.62, 0, 0.86, 4, 1.1, 2, end, 0);
        b.hipZ += curve(u, 0, 0, 0.12, 0.2, 0.48, 1.4, 0.62, -0.6, 0.86, -2.4, 1.05, -2.2, 1.35, 0.15, end, 0);
        b.hipX += curve(u, 0, 0, 0.48, -0.9, 0.70, 0.2, 0.90, 0.8, end, 0);
        b.upY += curve(u, 0, 0, 0.12, 0.35, 0.30, -0.1, 0.48, 0.1, r, 0.35, 0.86, 0.5, 1.1, 0.2, end, 0);
        b.lfZ += curve(u, 0, 0, 0.40, 0.6, 0.50, 0.4, 0.62, -4.0, 0.66, -4.2, 1.05, -4.0, 1.25, -0.6, 1.4, 0.15, end, 0);
        b.lfX += curve(u, 0, 0, 0.62, -0.5, 1.05, -0.5, 1.4, 0, end, 0);
        b.ra[0] += curve(u, 0, 0, 0.12, 10, 0.32, 75, 0.48, 152, 0.60, 146, r, 192, 0.80, 258, 0.92, 318, 1.05, 338, 1.3, 357, 1.42, 364,
                end, 360);
        b.ra[2] += curve(u, 0, 0, 0.12, 2, 0.32, 8, 0.50, 17, 0.57, 1, 0.63, -8, r, -18, 0.82, -19, 0.95, -24, 1.08, -22, 1.3, -4, 1.42, 1,
                end, 0);
        b.la[0] += curve(u, 0, 0, 0.12, 4, 0.30, -26, 0.48, -64, 0.58, -68, r, -16, 0.82, 29, 0.95, 42, 1.08, 38, 1.3, 4, 1.42, -2, end, 0);
        b.la[2] += curve(u, 0, 0, 0.12, 2, 0.30, -2, 0.48, -6, 0.58, -4, r, -10, 0.82, -12, 0.95, -8, 1.08, -6, 1.3, -1, 1.42, 0.5, end, 0);
        b.headX += curve(u, 0, 0, 0.12, 2, 0.48, -1, 0.60, 1, r, -5, 0.86, -9, 1.0, 7, 1.08, 5, 1.3, 1, end, 0);
        b.headZ += curve(u, 0, 0, 0.48, -2, 0.60, 3, r, 5, 0.86, 4, 1.05, 2, end, 0);
        double towards = aim * curve(u, 0, 0, 0.30, 1, 1.1, 1, end, 0);
        b.twist += 0.5 * towards;
        b.ra[1] += 0.5 * towards * curve(u, 0, 1, 0.48, 1, 0.58, 0.2, 0.80, 0.2, 0.92, 1, end, 1);
        b.la[1] += 0.5 * towards;
        b.headY += towards * curve(u, 0, 0.3, 0.50, 0.3, 0.62, 0.55, 0.84, 0.6, 1.0, 1.05, 1.1, 0.95, end, 1);
        b.headY += curve(u, 0, 0, 0.46, 0, 0.60, 15, 0.70, 7, 0.80, -4, 0.90, -6, 1.05, 0, end, 0);
    }
}
