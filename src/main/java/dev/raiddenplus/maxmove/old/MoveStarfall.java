package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Starfall, timed from Sword's eg767_shock.bseq (frame numbers at 60 a second). The sky changes at 29 (sound at 30), glints
 * appear at 45 and 47, stars fall from 59 and melt where they land from 98, light rises from 115 with a whirl at its foot at 124,
 * and the great column of light with rainbow ribbons rises at 174. The shock sound plays at 250 and pink mist and sparkles run out
 * over the field at 277 (Misty Terrain).
 * <p>Nothing shows at the user as it calls them. The stars are chartreuse, each trailed by a column of white star outlines that
 * stays a moment over where it lands, and yellow-green confetti and little stars fly up after the landings. Rainbow rings run out
 * round the column's foot as it comes up, its glow is salmon pink, and the star outlines flying off it are chartreuse, white and
 * violet.
 */
final class MoveStarfall extends MaxMoveFx.Move {
    static final double SKY = 29 / 60.0, GLINTS = 45 / 60.0, STARS = 54 / 60.0, MELT = 98 / 60.0, AURA = 115 / 60.0, BASE = 124 / 60.0, COLUMN = 174 / 60.0,
            LAST = 277 / 60.0;
    private static final int YELLOW = 0xFFF050, WHITE = 0xFFFFFF, PINK = 0xFF7CD8, MIST = 0xFFB0E8, CYAN = 0x7CF0FF, LIME = 0xC8FF6A,
            STARY = 0xE4F43C, PEACH = 0xFFC8C0, VIOLET = 0xB48CFF;
    private static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, 0x7CF0FF, 0xB48CFF};

    MoveStarfall() {
        super("maxstarfall", "Max Starfall", 767, 5.9);
    }

    @Override
    public double launch() {
        return SKY;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the sky", SKY), new Beat("glints in the sky", GLINTS), new Beat("stars fall", STARS), new Beat("hit: they melt where they land", MELT),
                new Beat("light rising", AURA), new Beat("the column of light", COLUMN), new Beat("shock: mist and sparkles over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("starfall", 30 / 60.0, Cue.ALWAYS), new Cue("starfall_shock", 250 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SKY, MaxMoveCam.USER, MaxMoveCam.pose(-6, 1.3, 0.1, 0.75, 60), MaxMoveCam.pose(-4, 1.2, 0.1, 0.8, 60)),
                MaxMoveCam.shot(SKY, 1.45, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 2.4, 0.2, 3.4, 70), MaxMoveCam.pose(22, 2.3, 0.2, 2.6, 70)),
                MaxMoveCam.shot(1.45, COLUMN, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 4.0, 0.5, 0.9, 62), MaxMoveCam.pose(20, 3.7, 0.45, 1.1, 62)),
                MaxMoveCam.shot(COLUMN, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 2.6, 0.2, 1.5, 66), MaxMoveCam.pose(10, 2.9, 0.25, 2.4, 66)),
                MaxMoveCam.shot(LAST, 5.9, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** A column of white star outlines trailing a falling star above at, each smaller and fainter. */
    private static void outlines(Painter p, double[] at, double r, double a) {
        for (int j = 1; j <= 4; j++)
            p.spin(STAR, new double[]{at[0], at[1] + r * 1.1 * j, at[2]}, r * (0.75 - 0.1 * j), 0, argb(WHITE, 0.5 * a * (1 - 0.2 * j)), true);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        double high = kt * 6;
        // glints high in the sky over it
        for (int i = 0; i < 6; i++) {
            double at = GLINTS + 0.04 * i, since = t - at;
            if (since < 0 || since > 0.5) continue;
            double az = 2 * Math.PI * hash(s.seed + 1311, i), d = kt * 1.6 * hash(s.seed + 1312, i);
            double[] q = {b.x() + Math.cos(az) * d, b.y() + high * (0.8 + 0.2 * hash(s.seed + 1313, i)), b.z() + Math.sin(az) * d};
            double g = 1 - Math.abs(since / 0.5 - 0.3) / 0.7;
            p.spin(FLASH, q, kt * 0.45 * g, 0.785, argb(LIME, g), true);
        }
        // the stars: falling out of the sky onto the ground round it, a column of white star outlines trailing each (staying a moment
        // over where it lands), melting into a splash where they land, a beam of light going up
        for (int i = 0; i < 9; i++) {
            double fall = STARS + 0.06 * i + (i >= 5 ? 86 / 60.0 - 59 / 60.0 : 0), land = fall + 0.4;
            double az = 2 * Math.PI * (i + 0.3 * hash(s.seed + 1321, i)) / 9, d = kt * (0.3 + 1.5 * hash(s.seed + 1322, i));
            double[] spot = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
            double r = kt * (0.4 + 0.25 * hash(s.seed + 1323, i));
            if (t >= fall && t < land) {
                double k = (t - fall) / 0.4;
                double[] at = {spot[0], spot[1] + high * (1 - k * k) + r, spot[2]};
                p.spin(STAR, at, r, t * 6 + i, argb(STARY, 1), false);
                p.sprite(GLOW, at, r * 1.8, argb(LIME, 0.35), true);
                outlines(p, at, r, 1);
            }
            double since = t - land;
            if (since >= 0 && since < 0.5) outlines(p, new double[]{spot[0], spot[1] + r, spot[2]}, r, quarter(1 - since / 0.5));
            if (since >= 0 && since < 2.2) {
                double gone = 1 - smooth((since - 1.4) / 0.8);
                p.pillar(STREAK, spot, r * 0.6, high * 1.2, argb(i % 2 == 0 ? WHITE : MIST, 0.55 * gone * (since < 0.1 ? since / 0.1 : 1)), true);
                p.phase = hash(s.seed + 1326, i);
                p.flat(BLOBS, new double[]{spot[0], spot[1] + 0.06, spot[2]}, r * 1.6 * outCubic(since / 0.3), az, argb(STARY, 0.85 * gone), true);
                if (since < 0.4) burst(s, p, new double[]{spot[0], spot[1] + r, spot[2]}, kt * 1.6, kt * 2, 6, since, 0.6, STAR, kt * 0.05, new int[]{STARY, WHITE}, true, 1324 + i);
            }
        }
        // light rising, the whirl at its foot, then the great column with rainbow ribbons winding up it and star outlines flying
        double aura = window(t, AURA, LAST, 0.2, 0.3);
        if (aura > 0) {
            // yellow-green confetti and little stars flying up
            rising(s, p, feet, kt * 1.4, kt * 4, 18, 0.9, t, AURA, LAST, SHARD, kt * 0.06, new int[]{STARY, YELLOW}, 1331);
            rising(s, p, feet, kt * 1.4, kt * 4, 10, 0.9, t, AURA, LAST, STAR, kt * 0.05, new int[]{STARY}, 1336);
            if (t >= BASE) p.flat(SWIRL, feet, kt * 1.6 * outCubic((t - BASE) / 0.4), -t * 3, argb(PINK, 0.6 * aura), true);
        }
        if (t >= COLUMN && t < LAST + 0.3) {
            double since = t - COLUMN, grow = outCubic(since / 0.25), gone = 1 - smooth((t - LAST + 0.05) / 0.3);
            double hh = high * 1.4;
            p.pillar(BEAM, feet, kt * 0.6 * grow, hh, argb(WHITE, 0.7 * gone), true);
            p.pillar(STREAK, feet, kt * 1.0 * grow, hh, argb(PEACH, 0.45 * gone), true);
            // rainbow rings running out round its foot as it comes up
            for (int k = 0; k < 3; k++) {
                double rk = since - 0.1 * k;
                if (rk < 0 || rk > 0.8) continue;
                p.flat(RING, new double[]{b.x(), b.y() + kt * (0.2 + 0.5 * k), b.z()}, kt * (1.2 + 1.6 * outCubic(rk / 0.8)), k, argb(RAINBOW[(k * 2) % RAINBOW.length], 0.7 * quarter(1 - rk / 0.8)), true);
            }
            for (int k = 0; k < RAINBOW.length; k++) {
                for (int j = 0; j < 20; j++) {
                    double a0 = t * 2.5 + k * 2 * Math.PI / RAINBOW.length + j * 0.3, a1 = a0 + 0.36, r = kt * (1.0 + 0.08 * k);
                    double[] q0 = {b.x() + Math.cos(a0) * r, b.y() + kt * 0.25 * j, b.z() + Math.sin(a0) * r};
                    double[] q1 = {b.x() + Math.cos(a1) * r, b.y() + kt * 0.25 * (j + 1.2), b.z() + Math.sin(a1) * r};
                    p.ribbon(SOLID, q0, q1, kt * 0.045, argb(RAINBOW[k], 0.55 * gone * grow), true);
                }
            }
            burst(s, p, b.at(0.6), kt * 3, -kt * 0.5, 14, since, 1.6, STAR, kt * 0.16, new int[]{STARY, WHITE, VIOLET}, true, 1341);
        }
        // the shock: pink mist and a ring of sparkles running out over the field (the Misty Terrain)
        shock(s, p, t - LAST, PINK, WHITE, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.8) / 0.5);
            for (int i = 0; i < 22 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1351, i), d = reach * (0.2 + 0.8 * hash(s.seed + 1352, i));
                p.spin(PUFF, new double[]{b.x() + Math.cos(az) * d, b.y() + kt * 0.3, b.z() + Math.sin(az) * d}, kt * 0.5, az, argb(MIST, 0.45 * quarter(gone)), true);
            }
            for (int i = 0; i < 30 && gone > 0; i++) {
                double az = 2 * Math.PI * i / 30 + u;
                p.sprite(SPARK, new double[]{b.x() + Math.cos(az) * reach, b.y() + kt * 0.15, b.z() + Math.sin(az) * reach}, kt * 0.08, argb(i % 2 == 0 ? WHITE : CYAN, gone), true);
            }
        }
    }
}
