package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/**
 * A trainer setting themselves for a Max raid (compat.MaxRaidOpening, after Sword's ba_g_combine01): a small dip, the right fist
 * clenched up in front of the shoulder and held a moment with the chest up, then pumped down past the side and back into the stance.
 */
final class ReadyGesture implements Gesture {
    private static final double UP = 0.32, HOLD = 0.62, DOWN = 0.82, END = 1.2;

    @Override
    public int kind() {
        return Gestures.READY;
    }

    @Override
    public String id() {
        return "ready";
    }

    @Override
    public double release() {
        return DOWN;
    }

    @Override
    public double length() {
        return END;
    }

    @Override
    public double holdAt() {
        return 0;
    }

    @Override
    public double itemUntil() {
        return 0;
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        double w = curve(u, 0, 0, 0.16, 1, DOWN, 1, END, 0);
        Arms.to(b.ra, w, curve(u, 0, -17, 0.14, -2, UP, -112, HOLD, -116, DOWN, 12, END, -17), curve(u, 0, 0, UP, -8, HOLD, -8, DOWN, 0, END, 0),
                curve(u, 0, 12, UP, 8, HOLD, 8, DOWN, 14, END, 12));
        b.lean += curve(u, 0, 0, 0.14, 3, UP, -3, HOLD, -3.5, DOWN, 4, END, 0);
        b.upY += curve(u, 0, 0, 0.14, 0.5, UP, -0.1, HOLD, 0, DOWN, 0.5, END, 0);
        b.headX += curve(u, 0, 0, 0.14, 4, UP, -4, HOLD, -5, DOWN, 4, END, 0);
    }
}
