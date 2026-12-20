package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

/**
 * Max Guard, timed from Sword's eg743.bseq (frame numbers at 60 a second). The shield forms at 15 (sound at 20) with a glint in
 * front of the user at 25. Hexagon outlines grow one inside another, white at first and turning cyan as a deep blue honeycomb face
 * fills in under them; the shield glows cyan with a thick bright rim (a second ring just inside the first), then its rim opens out
 * and fades, 2.6 s in all.
 * <p>The face (the SHIELD cell) is drawn blended so it stays blue against a bright sky; only the rim and a faint glow are additive.
 * It is about as tall as the user, and the camera stays far enough back that it never fills more than about half the screen.
 */
final class MoveGuard extends MaxMoveFx.Move {
    static final double SHIELD_AT = 15 / 60.0, FLASH_AT = 25 / 60.0, DISC_AT = 1.45, OPEN = 1.9;
    /** The shield's radius (times the user's size) and how far it stands out in front of the user's body (the same). */
    static final double RADIUS = 0.45, OUT = 0.2;
    private static final int CYAN = 0x5CDCFF, BLUE = 0x2E6CFF, PALE = 0xC8F4FF, WHITE = 0xFFFFFF;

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
                MaxMoveCam.shot(FLASH_AT, DISC_AT, MaxMoveCam.USER, MaxMoveCam.pose(14, 2.2, 0.4, 0.48, 58), MaxMoveCam.pose(55, 2.05, 0.45, 0.48, 58)),
                MaxMoveCam.shot(DISC_AT, 2.7, MaxMoveCam.USER, MaxMoveCam.pose(42, 2.1, 0.45, 0.48, 56), MaxMoveCam.pose(30, 2.0, 0.44, 0.48, 56))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        double[] c = s.atStart(OUT, 0.5);
        double[] side = s.side, up = {0, 1, 0};
        double big = RADIUS * ku;
        // the glint as the shield is made: a star in a thin circle
        double glint = window(t, SHIELD_AT, FLASH_AT + 0.25, 0.12, 0.2);
        if (glint > 0) {
            p.spin(FLASH, c, ku * (0.1 + 0.12 * glint), t * 2, argb(WHITE, glint), true);
            p.plane(RING, c, mul(side, big * 0.35), mul(up, big * 0.35), argb(PALE, 0.7 * glint), true);
        }
        if (t < FLASH_AT) return;
        double since = t - FLASH_AT;
        // hexagon outlines one inside another, each coming in on its turn, turning both ways, till the face has filled in under them
        double hexes = 1 - smooth((t - DISC_AT + 0.15) / 0.4);
        for (int i = 0; i < 3 && hexes > 0; i++) {
            double in = smooth((since - i * 0.12) / 0.2);
            if (in <= 0) continue;
            double r = big * (0.35 + 0.3 * i) * in, ang = Math.floor(((i % 2 == 0 ? 1 : -1) * since * (0.8 + 0.3 * i) + i * 0.5) * 12) / 12;
            double[][] ax = turned(side, up, r, ang);
            p.plane(HEX, c, ax[0], ax[1], argb(i == 0 || since < 0.6 ? PALE : CYAN, 0.6 * quarter(hexes)), true);
        }
        // the shield's face: deep blue honeycomb filling in, turning slowly in steps (blended: it stays blue on a bright sky)
        double face = window(t, FLASH_AT + 0.25, 2.55, 0.55, 0.5);
        double open = smooth((t - OPEN) / 0.7), r = big * (1 + 0.45 * open);
        if (face > 0) {
            double ang = Math.floor(since * 0.4 * 12) / 12;
            double[][] ax = turned(side, up, big, ang);
            p.plane(SHIELD, c, ax[0], ax[1], argb(WHITE, 0.95 * face * (1 - open * 0.6)), false);
        }
        // its glow: faint in the face, the rim bright, brightest as the shield glows
        double glow = window(t, DISC_AT - 0.2, 2.5, 0.25, 0.5);
        if (glow > 0) {
            p.plane(GLOW, c, mul(side, big * 1.25), mul(up, big * 1.25), argb(BLUE, 0.15 * glow), true);
            p.light(c, big * 0.3, PALE, 0.55 * glow);
        }
        // the rim: a cyan ring on the shield's edge from the start, opening out and gone at the end
        double rim = window(t, FLASH_AT + 0.2, 2.7, 0.3, 0.5);
        if (rim > 0) {
            double ang = since * 0.6;
            double[][] ax = turned(side, up, r * 1.02, ang);
            p.plane(RING, c, ax[0], ax[1], argb(CYAN, (0.4 + 0.3 * glow) * rim), true);
            if (glow > 0) {
                // a thick bright band as it glows: a second ring just inside
                double[][] in = turned(side, up, r * 0.95, -ang);
                p.plane(RING, c, in[0], in[1], argb(CYAN, 0.5 * glow * rim), true);
            }
            if (t >= OPEN) p.plane(SHOCK, c, mul(side, r * 1.1), mul(up, r * 1.1), argb(BLUE, 0.45 * rim * (1 - open)), true);
        }
        // sparks drifting off its edge
        rising(s, p, c, big * 0.9, big * 0.8, 16, 0.7, t, FLASH_AT, 2.3, SPARK, 0.02 * ku, new int[]{CYAN, PALE, WHITE}, 91);
    }

    /** A plane's two half axes in the side-up plane, r long, turned ang. */
    private static double[][] turned(double[] side, double[] up, double r, double ang) {
        double ca = Math.cos(ang), sa = Math.sin(ang);
        return new double[][]{add(mul(side, ca * r), mul(up, sa * r)), add(mul(side, -sa * r), mul(up, ca * r))};
    }
}
