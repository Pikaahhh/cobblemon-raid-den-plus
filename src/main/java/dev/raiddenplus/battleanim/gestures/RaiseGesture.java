package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;

/**
 * The gesture for every transformation: the arm with the item thrust straight up (the Mega Bracelet's or Dynamax Band's wrist, or the
 * right hand holding a Tera Orb or form item; mirrored for a band on the left wrist).
 * <p>After a small dip (knees bent, head down) the arm goes up past vertical and settles high and straight, 17 degrees out and 4
 * forward so it stands clear of the head. The wrist turns at the same time so the Key Stone on its outer side faces 35 degrees off
 * straight ahead and a little down, square to the arena's close shot and towards the Pokémon. The body sets into it: chest up, turned
 * a little open to that side, hips over the leg under the raised arm, torso bent slightly away from it, the free arm hanging relaxed
 * and the head up and turned to the item. The pose holds through the arena's hold, then reaches up onto the toes at RELEASE, when
 * arena.ArenaFx's streaks leave the item for the Pokémon. The arm stays up while they fly, with the head turning to the Pokémon, then
 * the wrist turns back and the arm comes down in front and back into the stance.
 */
final class RaiseGesture implements Gesture {
    /** Key times in seconds, not counting the hold: item up at HOLD_AT, streaks leave at RELEASE, held up through UP and DOWN while
     *  they leave, down in front by BACK and back in the stance by END. */
    static final double HOLD_AT = 0.62, RELEASE = 0.80, UP = 1.0, DOWN = 1.25, BACK = 1.65, END = 1.95;
    /** The body at the hold, in the gesture's own frame with the right arm up: twist (positive opens to the right), side (torso bent
     *  away from the raised arm) and hips over the leg under it (px, negative is right). Set as whole values rather than over the
     *  stance, so the left-wrist mirror comes out the same. */
    static final double TWIST = 10, SIDE = 3, HIPS = -0.9;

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
        // reaching a little higher, up onto the toes, looking up at it
        b.ra[0] -= 3 * k;
        b.upY -= 0.12 * k;
        b.headX -= 3 * k;
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        // after the release the arm stays up only while the streaks leave it (Mega's take 0.24 s, Tera's 0.45: UP, DOWN), then comes
        // straight down to BACK
        double t = u, end = END, h = HOLD_AT, r = RELEASE, d = DOWN, a = UP, k1 = DOWN + 0.12, k2 = DOWN + 0.26, k3 = BACK, k4 = BACK + 0.16;
        double w = curve(t, 0, 0, 0.2, 1, k3, 1, end, 0);
        // the item arm: a dip, thrust up past vertical and settled high, the wrist turned as it gets there; a last reach at the
        // release, held up while the streaks leave, brought down past the stance and back
        double rx = curve(t, 0, -17, 0.14, -6, 0.30, -95, 0.44, -168, 0.52, -181, h, -175, r, -178, a, -177, d, -176, k1, -168,
                k2, -110, k3, -10, k4, -19, end, -17);
        double ry = curve(t, 0, 0, 0.30, -4, 0.42, -14, h, -64, r, -62, a, -61, d, -58, k1, -10, k2, -2, k3, 0, end, 0);
        double rz = curve(t, 0, 12, 0.14, 14, 0.30, 4, 0.44, -16, 0.52, -28, h, -25, r, -23, a, -23, d, -22, k1, -18, k2, -10,
                k3, 12, end, 12);
        // the free arm: hanging relaxed by the side, a little swing back as the other goes up
        double lx = curve(t, 0, -30, 0.14, -24, 0.44, -6, 0.52, -2, h, -6, d, -8, k3, -30, end, -30);
        double ly = curve(t, 0, 0, 0.44, 2, d, 2, k3, 0, end, 0);
        double lz = curve(t, 0, -12, 0.14, -14, 0.44, -9, h, -9, d, -10, k3, -12, end, -12);
        Arms.to(b.ra, w, rx, ry, rz);
        Arms.to(b.la, w, lx, ly, lz);
        // twist, side and hips are set as whole values so both sides match; the dip and the reach are added to the stance
        b.twist += (curve(t, 0, 12, 0.14, 13, 0.44, 9, h, TWIST, r, TWIST + 1, d, TWIST, k3, 12, end, 12) - b.twist) * w;
        b.side += (curve(t, 0, 0, 0.14, -0.5, 0.44, SIDE + 0.5, h, SIDE, r, SIDE + 0.5, d, SIDE, k3, 0, end, 0) - b.side) * w;
        b.hipX += (curve(t, 0, 0, 0.44, HIPS, r, HIPS - 0.1, d, HIPS, k3, 0, end, 0) - b.hipX) * w;
        b.lean += curve(t, 0, 0, 0.14, 2.5, 0.44, -4, h, -5, r, -6, a, -5, d, -4.5, k3, 0.5, end, 0);
        b.upY += curve(t, 0, 0, 0.14, 0.45, 0.40, -0.1, h, 0, r, -0.35, a, -0.2, d, 0, k2, 0.1, end, 0);
        // the head: down in the dip, up at the item and turned to it, then round to the Pokémon as the streaks fly
        b.headX += curve(t, 0, 0, 0.14, 3, 0.44, -18, h, -22, r, -24, a, -14, k2, -4, k3, -2, k4, 1, end, 0);
        b.headY += curve(t, 0, 0, 0.44, 10, h, 12, r, 12, a, 4, k2, 0, end, 0);
        b.headZ += curve(t, 0, 0, 0.44, -3, h, -3, r, -3, d, 0, end, 0);
        double towards = aim * curve(t, 0, 0, 0.85, 0, a + 0.05, 1, k3, 1, end, 0);
        b.twist += 0.3 * towards;
        b.headY += 0.7 * towards;
    }
}
