package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/** The gesture for every transformation: the arm with the item thrust straight up. */
final class RaiseGesture implements Gesture {
    static final double HOLD_AT = 0.62;
    static final double RELEASE = 0.80;
    static final double UP = 1.0;
    static final double DOWN = 1.25;
    static final double BACK = 1.65;
    static final double END = 1.95;
    static final double TWIST = 10;
    static final double SIDE = 3;
    static final double HIPS = -0.9;

    private final int kind;
    private final String id;

    RaiseGesture(int kind, String id) {
        this.kind = kind;
        this.id = id;
    }

    @Override
    public int kind() {
        return kind;
    }

    @Override
    public String id() {
        return id;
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
        return HOLD_AT;
    }

    @Override
    public double itemUntil() {
        return END - 0.3;
    }

    @Override
    public void charge(BattleMotions.Body b, double k, double q) {
        b.ra[0] -= 3 * k;
        b.upY -= 0.12 * k;
        b.headX -= 3 * k;
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        double t = u;
        double end = END;
        double h = HOLD_AT;
        double r = RELEASE;
        double d = DOWN;
        double a = UP;
        double k1 = DOWN + 0.12;
        double k2 = DOWN + 0.26;
        double k3 = BACK;
        double k4 = BACK + 0.16;
        double w = curve(t, 0, 0, 0.2, 1, k3, 1, end, 0);
        double rx = curve(t, 0, -17, 0.14, -6, 0.30, -95, 0.44, -168, 0.52, -181, h, -175, r, -178, a, -177, d, -176, k1, -168, k2, -110,
                k3, -10, k4, -19, end, -17);
        double ry = curve(t, 0, 0, 0.30, -4, 0.42, -14, h, -64, r, -62, a, -61, d, -58, k1, -10, k2, -2, k3, 0, end, 0);
        double rz = curve(t, 0, 12, 0.14, 14, 0.30, 4, 0.44, -16, 0.52, -28, h, -25, r, -23, a, -23, d, -22, k1, -18, k2, -10, k3, 12, end,
                12);
        double lx = curve(t, 0, -30, 0.14, -24, 0.44, -6, 0.52, -2, h, -6, d, -8, k3, -30, end, -30);
        double ly = curve(t, 0, 0, 0.44, 2, d, 2, k3, 0, end, 0);
        double lz = curve(t, 0, -12, 0.14, -14, 0.44, -9, h, -9, d, -10, k3, -12, end, -12);
        Arms.to(b.ra, w, rx, ry, rz);
        Arms.to(b.la, w, lx, ly, lz);
        b.twist += (curve(t, 0, 12, 0.14, 13, 0.44, 9, h, TWIST, r, TWIST + 1, d, TWIST, k3, 12, end, 12) - b.twist) * w;
        b.side += (curve(t, 0, 0, 0.14, -0.5, 0.44, SIDE + 0.5, h, SIDE, r, SIDE + 0.5, d, SIDE, k3, 0, end, 0) - b.side) * w;
        b.hipX += (curve(t, 0, 0, 0.44, HIPS, r, HIPS - 0.1, d, HIPS, k3, 0, end, 0) - b.hipX) * w;
        b.lean += curve(t, 0, 0, 0.14, 2.5, 0.44, -4, h, -5, r, -6, a, -5, d, -4.5, k3, 0.5, end, 0);
        b.upY += curve(t, 0, 0, 0.14, 0.45, 0.40, -0.1, h, 0, r, -0.35, a, -0.2, d, 0, k2, 0.1, end, 0);
        b.headX += curve(t, 0, 0, 0.14, 3, 0.44, -18, h, -22, r, -24, a, -14, k2, -4, k3, -2, k4, 1, end, 0);
        b.headY += curve(t, 0, 0, 0.44, 10, h, 12, r, 12, a, 4, k2, 0, end, 0);
        b.headZ += curve(t, 0, 0, 0.44, -3, h, -3, r, -3, d, 0, end, 0);
        double towards = aim * curve(t, 0, 0, 0.85, 0, a + 0.05, 1, k3, 1, end, 0);
        b.twist += 0.3 * towards;
        b.headY += 0.7 * towards;
    }
}
