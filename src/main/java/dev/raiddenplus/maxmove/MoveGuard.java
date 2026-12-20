package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Guard, timed from Sword's eg743 sequence (60 frames a second). Arcs of light close round the user, and hexagons grow out of a
 * star over a face of blue glass until a ring of light round it opens out and breaks up.
 * <p>The face is blended rather than added light, so it stays blue against a bright sky.
 */
final class MoveGuard extends MaxMoveFx.Move {
    static final double SHIELD_AT = 15 / 60.0, FLASH_AT = 25 / 60.0, DISC_AT = 1.45, OPEN = 1.9;
    /** The shield's radius (times the user's size) and how far it stands out in front of the user's body (the same). */
    static final double RADIUS = 0.45, OUT = 0.2;
    private static final int CYAN = 0x5CDCFF, BLUE = 0x2E6CFF, PALE = 0xC8F4FF, WHITE = 0xFFFFFF;

    // the first texel row of each piece in the atlas: face (2 of 128), hexagons (one of 128, two of 64 beside it) with the star
    // under the small ones, ring (4 of 128)
    private static final int T = TOP + 114 * CELL, FACES = T, HEXES = T + 128, STARS = T + 192, RINGS = T + 256;
    /** How much of its piece the ring's middle line reaches at each step. */
    private static final double[] RING_AT = {0.76, 0.76, 0.86, 0.92};

    MoveGuard() {
        super("maxguard", "Max Guard", 743, 2.7);
    }

    @Override
    public double launch() {
        return SHIELD_AT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the shield made", SHIELD_AT), new Beat("the glint", FLASH_AT), new Beat("the shield glows", DISC_AT), new Beat("the ring opens", OPEN)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("guard", 20 / 60.0, Cue.ALWAYS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, FLASH_AT, MaxMoveCam.USER, MaxMoveCam.pose(4, 2.3, 0.36, 0.5, 58), MaxMoveCam.pose(6, 2.2, 0.38, 0.5, 58)),
                MaxMoveCam.shot(FLASH_AT, DISC_AT, MaxMoveCam.USER, MaxMoveCam.pose(12, 2.15, 0.42, 0.48, 58), MaxMoveCam.pose(44, 2.05, 0.5, 0.48, 58)),
                MaxMoveCam.shot(DISC_AT, 2.7, MaxMoveCam.USER, MaxMoveCam.pose(34, 2.0, 0.5, 0.48, 56), MaxMoveCam.pose(22, 2.0, 0.46, 0.48, 56))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        if (t < SHIELD_AT) return;
        double ku = s.ku(), big = RADIUS * ku, since = t - FLASH_AT;
        double[] c = s.atStart(OUT, 0.5);
        // two arcs of light closing round it, then the star in its circle
        if (t < FLASH_AT + 0.35) {
            double u = (t - SHIELD_AT) / (FLASH_AT + 0.35 - SHIELD_AT);
            piece(s, p, c, big * 1.35 * (1.3 - 0.3 * outCubic(u)) / RING_AT[3], steps(u * 3), 128, RINGS + 128, 128, argb(WHITE, quarter(Math.min(u / 0.15, (1 - u) / 0.2))));
        }
        double glint = window(t, SHIELD_AT + 0.04, FLASH_AT + 0.35, 0.04, 0.1);
        if (glint > 0) {
            double grow = outCubic((t - SHIELD_AT - 0.04) / 0.15);
            piece(s, p, c, big * 0.44 * grow, 0, 128, STARS, 64, argb(WHITE, glint));
            p.light(c, p.fit(c, big * 0.5 * grow), PALE, 0.5 * glint);
        }
        if (since < 0) return;
        // once the ring is at its brightest the hexagons and the face go and it opens out
        double gone = quarter(1 - smooth((t - OPEN) / 0.3)), glow = window(t, DISC_AT - 0.22, OPEN + 0.25, 0.22, 0.25), open = smooth((t - OPEN) / 0.7);
        double face = quarter(smooth((since - 0.18) / 0.3)) * gone;
        if (face > 0) {
            piece(s, p, c, big * 1.02 * Math.min(1, 0.4 + since / 0.6), 0, 128 * Math.floorMod((int) Math.floor(t * 5), 2), FACES, 128, argb(WHITE, face));
            p.sprite(GLOW, c, p.fit(c, big * 1.5), argb(BLUE, 0.3 * face * (0.5 + 0.5 * glow)), true);
        }
        // the hexagons, the biggest first, each a little further out in front
        for (int i = 0; i < 4 && gone > 0; i++) {
            double in = outCubic((since - 0.05 - i * 0.11) / 0.28);
            if (in <= 0 || i == 1 && t >= DISC_AT) continue;
            double beat = glow > 0 && i == 3 ? 1.12 : 1, r = big * (i == 0 ? 1.0 : i == 1 ? 0.86 : i == 2 ? 0.62 : 0.44) * (0.25 + 0.75 * in) * beat;
            double ang = Math.floor((i % 2 == 0 ? 1 : -1) * since * (1.6 - 0.3 * i) * 12) / 12 * (1 - 0.6 * glow);
            double[] at = add(c, mul(s.fwd, ku * (0.015 + 0.035 * i)));
            // white as they come in, cyan once they are set
            int col = argb(since < 0.25 + 0.15 * i || glow > 0.9 ? WHITE : 0xA8E4FF, gone);
            if (i < 2) piece(s, p, at, r, ang, 0, HEXES, 128, col);
            else piece(s, p, at, r, ang, i == 2 ? 128 : 192, HEXES, 64, col);
        }
        // the ring: thin and turning at first, thick and white as the shield glows, then breaking up
        double[] front = add(c, mul(s.fwd, ku * 0.02));
        if (glow <= 0 && t < DISC_AT && since > 0.15) {
            piece(s, p, front, big * 1.02 / RING_AT[2], steps(since * 4), 0, RINGS + 128, 128, argb(WHITE, quarter((since - 0.15) / 0.2)));
        } else if (t >= DISC_AT - 0.22) {
            int f = t < OPEN + 0.12 ? Math.floorMod((int) Math.floor(t * 8), 2) : t < OPEN + 0.42 ? 2 : 3;
            double r = big * (1 + 0.5 * open) / RING_AT[f], a = quarter((2.65 - t) / 0.2);
            piece(s, p, front, r, steps(since * 5), 128 * (f % 2), RINGS + 128 * (f / 2), 128, argb(WHITE, a));
            if (glow > 0) p.sprite(GLOW, c, p.fit(c, big * 1.9), argb(CYAN, 0.28 * glow), true);
        }
        // sparks off its edge, and bits of light thrown out as it opens
        rising(s, p, c, big * 0.95, big * 0.9, 14, 0.7, t, FLASH_AT, 2.2, SPARK, 0.022 * ku, new int[]{CYAN, PALE, WHITE}, 91);
        double out = t - OPEN + 0.1;
        for (int i = 0; i < 16 && out > 0 && out < 0.75; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 92, i)) / 16, d = big * (0.95 + 1.1 * outCubic(out / 0.75) * (0.5 + 0.5 * hash(s.seed + 93, i)));
            double[] at = add(c, add(mul(s.side, Math.cos(az) * d), add(new double[]{0, Math.sin(az) * d, 0}, mul(s.fwd, ku * 0.15 * out))));
            p.spin(SHARD, at, ku * 0.035 * (0.6 + 0.6 * hash(s.seed + 94, i)), az, argb(i % 3 == 0 ? WHITE : CYAN, quarter((0.75 - out) / 0.2)), false);
        }
    }

    /** A turn in sixteenths of a circle, so the pixels step round. */
    private static double steps(double ang) {
        return Math.floor(ang * 8 / Math.PI) * Math.PI / 8;
    }

    /** A square piece standing in the shield's plane, half across, turned ang. */
    private static void piece(Scene s, Painter p, double[] at, double half, double ang, int x, int y, int n, int argb) {
        if (half <= 0) return;
        double ca = Math.cos(ang) * half, sa = Math.sin(ang) * half;
        double[] up = {0, 1, 0};
        plane(p, at, add(mul(s.side, ca), mul(up, sa)), add(mul(s.side, -sa), mul(up, ca)), x, y, n, n, argb, false);
    }
}
