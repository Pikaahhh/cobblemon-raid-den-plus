package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/** A trainer Mega Evolving their Pokémon in the middle of a Mega fight, timed as in Z-A. */
final class MegaRingGesture implements Gesture {
    static final double PRESS = 0.11;
    static final double RELEASE = 0.53;
    static final double DOWN = 1.2;
    static final double END = 1.68;

    @Override
    public int kind() {
        return Gestures.RING;
    }

    @Override
    public String id() {
        return "mega_ring";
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
        return PRESS;
    }

    @Override
    public double itemUntil() {
        return END - 0.2;
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        double t = u;
        double p = PRESS;
        double r = RELEASE;
        double d = DOWN;
        double end = END;
        double w = curve(t, 0, 0, 0.08, 1, 1.45, 1, end, 0);
        Arms.to(b.ra, w,
                curve(t, 0, -17, 0.06, -80, p, -118, 0.17, -118, 0.25, -122, 0.32, -124, 0.41, -126, 0.46, -98, 0.50, -146, r, -190, 0.60,
                        -184, d, -183, 1.32, -108, 1.44, -34, end, -17),
                curve(t, 0, 0, 0.06, 0, p, 1, 0.17, 1, 0.25, -44, 0.32, -54, 0.41, -52, 0.46, -14, r, 0, d, 0, 1.32, -4, end, 0),
                curve(t, 0, 12, 0.06, 24, p, 130, 0.17, 130, 0.25, 26, 0.31, 0, 0.41, 0, r, -24, 0.60, -20, d, -20, 1.32, -8, 1.44, 8, end,
                        12));
        Arms.to(b.la, w,
                curve(t, 0, -30, 0.06, -70, p, -87, 0.17, -87, 0.25, -62, 0.31, -56, 0.41, -54, 0.46, -14, r, 54, 0.60, 46, d, 44, 1.32, 14,
                        1.44, -14, end, -30),
                curve(t, 0, 0, 0.06, 40, p, 53, 0.17, 53, 0.25, 18, 0.31, 13, 0.41, 12, r, 0, end, 0),
                curve(t, 0, -12, 0.06, 6, p, 34, 0.17, 34, 0.25, 0, 0.31, -4, 0.41, -4, r, -20, 0.60, -26, d, -26, 1.32, -18, end, -12));
        b.twist += (curve(t, 0, 12, 0.06, 12, p, 12, 0.17, 12, 0.25, 36, 0.34, 43, 0.41, 44, 0.46, 14, r, -12, 0.60, -16, d, -16, 1.32, -10,
                1.5, 4, end, 12) - b.twist) * w;
        b.side += (curve(t, 0, 0, p, 1, 0.17, 1, 0.40, 5, r, 9, 0.60, 10, d, 10, 1.32, 4, 1.44, 0, end, 0) - b.side) * w;
        b.raUp += curve(t, 0, 0, 0.47, 0, r, 1.2, 0.60, 1, d, 1, 1.32, 0, end, 0);
        b.lean += curve(t, 0, 0, p, 7, 0.17, 7, 0.24, 9, 0.40, 3, r, -9, 0.60, -11, d, -11, 1.32, -4, 1.44, 5, end, 0);
        b.upY += curve(t, 0, 0, p, 0.8, 0.22, 1.3, 0.40, 1.1, 0.47, 0.3, r, -0.25, 0.60, -0.3, d, -0.3, 1.40, 0.9, end, 0);
        b.hipZ += curve(t, 0, 0, 0.22, 0.9, 0.40, 0.7, r, -1.1, 0.60, -1.3, d, -1.3, 1.44, 0, end, 0);
        b.headX += curve(t, 0, 0, p, 22, 0.17, 22, 0.26, 18, 0.40, 8, r, -4, d, -3, 1.36, -4, 1.48, 6, end, 0);
        b.headY += curve(t, 0, 0, 0.17, 0, 0.26, 16, 0.40, 10, r, -5, d, -5, 1.4, 0, end, 0);
        double towards = aim * curve(t, 0, 0, 0.40, 0, 0.60, 1, d, 1, end, 0);
        b.twist += 0.3 * towards;
        b.headY += 0.7 * towards;
    }
}
