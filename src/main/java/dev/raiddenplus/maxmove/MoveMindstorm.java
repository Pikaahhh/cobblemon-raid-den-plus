package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;

/**
 * Max Mindstorm, timed from Sword's eg769_shock sequence (60 frames a second). Rings of light shoot out of a whirl over the user
 * and hang over the target in a coil, the floor lights up under it, and a rainbow column bursts up the middle.
 */
final class MoveMindstorm extends MaxMoveFx.Move {
    static final double CHARGE = 1 / 60.0, CIRCLE = 42 / 60.0, SHOT = 73 / 60.0, DOWN = 112 / 60.0, RING_AT = 132 / 60.0, BEAMS = 215 / 60.0, LAST = 289 / 60.0;
    private static final int PINK = 0xFF4CC8, HOT = 0xFF78E0, PALE = 0xFFD0F4, CYAN = 0x5CF0FF, WHITE = 0xFFFFFF, YELLOW = 0xFFE850;
    private static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, 0x5CF0FF, 0xB48CFF};

    private static final int AT = 640 * CELL, TORUS = AT, FLOOR = AT + 64, FRINGE = AT + 576, LINES = AT + 832, VORTEX = AT + 960, SPARKLE = AT + 1024;
    /** A column of light in grey and the light running up in it, to be tinted. Max Starfall's columns use them too. */
    static final int SHAFT = AT + 704, SHAFT_LIGHT = AT + 768;
    /** How many rings there are, and where they hang over the target (times its size), the lowest the widest. */
    private static final int COIL = 6;
    private static final Look FIELD = look(new double[][]{{0, PINK}}, new double[][]{{0, PALE}}, FLOW, 0xE03CC0, 0xFFC8F4, SPARK, PALE);

    MoveMindstorm() {
        super("maxmindstorm", "Max Mindstorm", 769, 6.1);
    }

    @Override
    public double launch() {
        return SHOT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("a dark whirl gathers", CHARGE), new Beat("a ring of light round its head", CIRCLE), new Beat("rings of power shot out", SHOT),
                new Beat("they come down on the target", DOWN), new Beat("hit: the floor lights up", RING_AT), new Beat("the column bursts up", BEAMS),
                new Beat("shock: rings over the pink floor", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("mindstorm", 4 / 60.0, Cue.ALWAYS), new Cue("mindstorm_shock", 250 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SHOT - 0.02, MaxMoveCam.USER, MaxMoveCam.pose(6, 2.3, 0.35, 0.78, 60), MaxMoveCam.pose(3, 2.5, 0.35, 0.95, 60)),
                MaxMoveCam.shot(SHOT - 0.02, DOWN, MaxMoveCam.USER, MaxMoveCam.pose(30, 2.6, 0.5, 1.05, 66, 0.1), MaxMoveCam.pose(36, 3.0, 0.6, 1.25, 66, 0.2)),
                MaxMoveCam.shot(DOWN, BEAMS, MaxMoveCam.TARGET, MaxMoveCam.pose(26, 5.2, 1.4, 1.5, 64), MaxMoveCam.pose(18, 4.9, 1.6, 1.2, 64)),
                MaxMoveCam.shot(BEAMS, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 4.6, 1.2, 1.2, 66), MaxMoveCam.pose(8, 5.2, 1.5, 1.7, 66)),
                MaxMoveCam.ending(LAST, 6.1)};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        coil(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** Where the whirl and the first ring stand: over the user, a little in front of it. */
    private static double[] over(Scene s) {
        double ku = s.ku();
        return new double[]{s.user.x() + s.fwd[0] * ku * 0.25, s.user.y() + s.user.h() + ku * 0.28, s.user.z() + s.fwd[2] * ku * 0.25};
    }

    private static void user(Scene s, Painter p, double t) {
        if (t > DOWN + 0.2) return;
        double ku = s.ku(), open = outCubic((t - CHARGE) / 0.45), left = quarter((SHOT + 0.45 - t) / 0.3);
        double[] over = over(s);
        windup(s, p, t, CHARGE, SHOT, FIELD, false);
        // the dark whirl over it
        if (left > 0) {
            int f = (int) Math.floor(t * 10) & 3;
            double[] back = add(over, mul(s.fwd, -ku * 0.12));
            double spin = -Math.floor(t * 20) * 0.16, r = ku * 0.46 * open;
            double[] a = add(mul(s.side, Math.cos(spin) * r), new double[]{0, Math.sin(spin) * r, 0}), b = add(mul(s.side, -Math.sin(spin) * r), new double[]{0, Math.cos(spin) * r, 0});
            p.piece(corners(back, a, b), 64 * f, VORTEX, 64 * f + 64, VORTEX + 64, argb(WHITE, left * p.nearFade(back)), false);
        }
        // the sparkle going up from its front into the whirl, throwing off bright dashes
        if (t < CIRCLE + 0.35) {
            double[] at = lerp(s.atStart(0.15), over, smooth((t - 0.1) / (CIRCLE - 0.15)));
            double near = p.nearFade(at), k = window(t, CHARGE, CIRCLE + 0.35, 0.1, 0.15);
            square(p, at, p.fit(at, ku * (0.34 + 0.16 * smooth(t / CIRCLE)) * k), Math.floor(t * 12) * 0.4, 64 * ((int) Math.floor(t * 12) & 3), SPARKLE, 64, argb(WHITE, near), false);
            p.light(at, p.fit(at, ku * 0.22 * k), HOT, 0.6 * k);
        }
        burst(s, p, over, ku * 1.9, 0, 26, t - CIRCLE, 0.7, STREAK, ku * 0.05, new int[]{WHITE, CYAN, YELLOW, HOT}, true, 1501);
        // the ring of light standing round it
        if (t >= CIRCLE && left > 0) {
            double u = t - CIRCLE, r = ku * 0.52 * (outCubic(u / 0.3) + 0.12 * Math.sin(Math.min(1, u / 0.45) * Math.PI));
            torus(p, over, r, r * 0.17, add(s.fwd, new double[]{0, -0.12, 0}), Math.floor(t * 30) * 0.12, TORUS, 32, argb(WHITE, left));
            double flash = 1 - u / 0.3;
            if (flash > 0) corona(p, over, p.fit(over, ku * (0.5 + 0.8 * outCubic(u / 0.3))), t, argb(PALE, quarter(flash) * p.nearFade(over)));
        }
    }

    /** The corners of the parallelogram at ± a ± b, as Painter.piece takes them. */
    private static double[] corners(double[] at, double[] a, double[] b) {
        double[] q = new double[12];
        for (int k = 0; k < 4; k++) {
            double i = k == 1 || k == 2 ? 1 : -1, j = k >= 2 ? 1 : -1;
            for (int d = 0; d < 3; d++) q[k * 3 + d] = at[d] + a[d] * i + b[d] * j;
        }
        return q;
    }

    /** The rings: shot out one after another, up and over, and hanging over the target until the column bursts up. */
    private static void coil(Scene s, Painter p, double t) {
        if (t < SHOT || t > BEAMS + 0.4) return;
        Body b = s.target();
        double ku = s.ku(), kt = s.kt(b);
        double[] from = over(s), top = add(lerp(from, b.at(0.5), 0.5), new double[]{0, Math.max(ku * 2.2, kt * 1.3), 0});
        for (int i = 0; i < COIL; i++) {
            double go = SHOT + 0.10 * i, land = DOWN + 0.30 + 0.07 * i;
            if (t < go) continue;
            double k = smooth((t - go) / (land - go)), u = t - land;
            double[] end = {b.x(), b.y() + kt * (1.15 + 0.72 * i), b.z()}, at = curve(from, top, end, k);
            // it faces the way it flies, and lies down over the target, never quite still
            double lean = 0.16 * Math.sin(t * 2.2 + i * 1.1);
            double[] flat = {0.10 + lean, 1, 0.22 + 0.12 * Math.cos(t * 1.9 + i * 0.9)}, along = norm(sub(curve(from, top, end, Math.min(1, k + 0.03)), curve(from, top, end, Math.max(0, k - 0.03))));
            // turned over on the way so its front faces up
            double[] face = norm(lerp(along, flat, smooth((k - 0.45) / 0.5)));
            double r = lerp(ku * 0.52, kt * (2.25 - 0.25 * i), k) * (1 + 0.03 * Math.sin(t * 5 + i));
            // at the end each closes in, up into the column
            double gone = smooth((t - BEAMS + 0.10 - 0.05 * i) / 0.35);
            at = add(at, new double[]{0, kt * 1.6 * gone, 0});
            torus(p, at, r * (1 - 0.8 * gone), r * lerp(0.17, 0.125, k), face, Math.floor(t * 30) * 0.09 * (i % 2 == 0 ? 1 : -1) + i, TORUS + (i % 2 == 0 ? 0 : 32), 32, argb(WHITE, quarter(1.25 - gone)));
            if (u >= 0 && u < 0.35 && i == 0) wave(p, new double[]{b.x(), b.y() + 0.03, b.z()}, kt * 3.4, u * 2.5, FIELD, 0, quarter(1.2 - u / 0.35));
        }
    }

    /** The frames of the floor: lighting up, then two by turns, hotter under the column, and dying down. */
    private static int floorAt(double t) {
        double u = t - RING_AT;
        int turn = (int) Math.floor(t * 7) & 1;
        if (u < 0.08) return 0;
        if (u < 0.20) return 1;
        if (u < 0.36) return 2;
        if (t < BEAMS) return 3 + turn;
        if (t < LAST) return turn == 0 ? 5 : 3;
        return t < LAST + 0.6 ? 3 + turn : t < LAST + 0.95 ? 6 : 7;
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b), half = kt * 4.1;
        if (t < RING_AT) return;
        double[] foot = {b.x(), b.y() + 0.02 + kt * 0.002, b.z()};
        double left = quarter(1 - smooth((t - LAST - 1.0) / 0.3)), u = t - RING_AT;
        int f = floorAt(t);
        ground(p, foot, half, Math.floor(t * 12) * 0.035, 128 * (f % 2), FLOOR + 128 * (f / 2), 128, argb(WHITE, left));
        double flash = u < 0.06 ? u / 0.06 : 1 - (u - 0.06) / 0.35;
        if (flash > 0) p.lightOn(b, 0.2, kt * 1.5, PALE, flash);
        if (t < LAST + 0.15) {
            // the fringe of light standing on the rim, and lines of light shooting up inside it
            double up = smooth((u - 0.25) / 0.2), out = half * 0.80;
            int g = (int) Math.floor(t * 9) & 3;
            double gone = quarter((LAST + 0.15 - t) / 0.15);
            if (up > 0) lathe(p, OUT, foot, out, kt * 0.62 * up, Math.floor(t * 12) * 0.035, FRINGE + 32 * g, 32, 32, 1, argb(WHITE, gone), false, BOTH);
            for (int i = 0; i < 3; i++) {
                double c = (u - 0.3) / 0.7 - i / 3.0, k = c - Math.floor(c);
                if (c < 0 || t - k * 0.7 > LAST - 0.4) continue;
                long gen = (long) Math.floor(c) * 3 + i;
                lathe(p, UPRIGHT, new double[]{foot[0], foot[1] + kt * 1.3 * k * k, foot[2]}, half * (0.30 + 0.16 * (gen % 3)), kt * (t < BEAMS ? 1.5 : 2.4) * outCubic(k * 2.5), gen * 1.7,
                        LINES + 64 * (int) (gen & 1), 64, 32, 2, argb(WHITE, quarter(2.4 * (1 - k))), false, BOTH);
            }
        }
        rising(s, p, foot, half * 0.8, kt * 2.2, 34, 0.8, t, RING_AT + 0.1, LAST + 0.5, SPARK, kt * 0.06, new int[]{WHITE, CYAN, YELLOW, PALE}, 1511);
        if (t >= BEAMS) column(s, p, b, t, kt);
        shock(s, p, t - LAST, look("maxmindstorm", PINK, CYAN).bare(), 3.6);
    }

    private static final double[][] OUT = {{1.10, 1}, {1.03, 0.45}, {1, 0}}, UPRIGHT = {{1.03, 1}, {1, 0}}, FAN = {{1.65, 1}, {1.25, 0.5}, {1, 0}};
    /** The colours the column runs through. */
    private static final double[][] RUN = {{0, YELLOW}, {0.10, 0xA0FF50}, {0.25, 0x30F080}, {0.40, 0x30E0F0}, {0.52, 0xFF50E8}, {0.68, 0xFF40D0}, {0.80, 0x6080FF}, {0.92, 0x40F0A0}, {1, 0x40F0A0}};

    /** A round shaft of light from a up to b, r wide at its foot and flare times that at its top, its heart lighter. */
    private static void shaft(Painter p, double[] a, double[] b, double r, double flare, double t, int rgb, double shown) {
        double h = len(sub(b, a));
        if (r <= 0 || h <= 0) return;
        int n = (int) Math.max(3, Math.min(30, Math.round(h / Math.max(r * 0.42, h / 30))));
        double[][] way = line(a, b, n);
        Wide w = (i, x, g) -> r * lerp(1, flare, (double) i / n);
        // the white hot heart, then the torn body round it, then the light in it
        tube(p, way, (i, x, g) -> w.at(i, x, g) * 0.60, MoveStrike.BEAM_CORE, t * 170, 0, argb(mixRgb(rgb, WHITE, 0.55), shown), NEAR);
        tube(p, way, w, SHAFT, t * 120, -Math.floor(t * 30) * 0.05, argb(rgb, shown), NEAR);
        tube(p, way, w, SHAFT_LIGHT, t * 150, -Math.floor(t * 30) * 0.05, argb(WHITE, shown), NEAR);
    }

    /** A thin shaft of light turned to the camera about its length, halfW wide at its foot and flare times that at its top. */
    static void beam(Painter p, double[] a, double[] b, double halfW, double flare, double slide, int rgb, double shown) {
        double h = len(sub(b, a));
        if (halfW <= 0 || h <= 0) return;
        double[] side = norm(cross(sub(b, a), sub(p.eye, mul(add(a, b), 0.5))));
        int n = (int) Math.max(3, Math.min(12, Math.round(h / (halfW * 2))));
        double[][] l = line(a, b, n), r = line(a, b, n);
        for (int i = 0; i <= n; i++) {
            double w = halfW * lerp(1, flare, (double) i / n);
            l[i] = add(l[i], mul(side, w));
            r[i] = sub(r[i], mul(side, w));
        }
        band(p, l, r, SHAFT + 4, 16, 16, slide, argb(rgb, shown), false);
        band(p, l, r, SHAFT_LIGHT + 4, 16, 16, slide, argb(WHITE, shown), false);
    }

    /** The column bursting up out of the middle, changing colour as it runs, with fans of light leaning out round it. */
    private static void column(Scene s, Painter p, Body b, double t, double kt) {
        double u = t - BEAMS, over = t - LAST, thin = over < 0 ? 1 : 1 - smooth(over / 0.3);
        double flash = u < 0.06 ? u / 0.06 : 1 - (u - 0.06) / 0.4;
        double[] foot = {b.x(), b.y() + 0.03, b.z()};
        if (flash > 0) {
            p.lightOn(b, 0.4, kt * 1.6, WHITE, flash);
            double[] mid = p.onFront(b, 0.4);
            corona(p, mid, p.fit(mid, kt * (0.6 + 2.2 * outCubic(u / 0.4))), t, argb(YELLOW, quarter(flash) * p.nearFade(mid)));
        }
        if (thin <= 0) return;
        int rgb = keyColour(RUN, u / (LAST - BEAMS));
        double h = kt * 8.5 * outCubic(u / 0.3), r = kt * 0.74 * (0.4 + 0.6 * outCubic(u / 0.35)) * (1 + 0.05 * Math.sin(Math.floor(t * 20) * 2.1)) * thin;
        shaft(p, foot, add(foot, new double[]{0, h, 0}), r, 1.15, t, rgb, 1);
        for (int i = 0; i < 6; i++) {
            double go = u - 0.05 * i;
            if (go <= 0) continue;
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 1521, i)) / 6, d = kt * (0.9 + 0.5 * hash(s.seed + 1522, i)), lean = 0.10 + 0.14 * hash(s.seed + 1523, i), tall = kt * (3.2 + 2.6 * hash(s.seed + 1524, i)) * outCubic(go / 0.3);
            double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.03, b.z() + Math.sin(az) * d}, to = {at[0] + Math.cos(az) * tall * lean, at[1] + tall, at[2] + Math.sin(az) * tall * lean};
            beam(p, at, to, kt * (0.13 + 0.08 * hash(s.seed + 1525, i)) * thin, 1.5, t * 150 + 40 * i, RAINBOW[i % RAINBOW.length], 1);
        }
        for (int i = 0; i < 3 && over < 0; i++) {
            double c = u / 0.5 - i / 3.0, k = c - Math.floor(c);
            if (c < 0) continue;
            long gen = (long) Math.floor(c) * 3 + i;
            lathe(p, FAN, foot, kt * (0.75 + 0.45 * (gen % 3)), kt * (2.2 + 1.2 * (gen % 2)) * outCubic(k * 2), gen * 2.3, LINES + 64 * (int) (gen & 1), 64, 32, 2, argb(WHITE, quarter(2.2 * (1 - k))), false, BOTH);
        }
        for (int i = 0; i < 4 && over < 0; i++) {
            double c = u / 0.7 - i / 4.0, k = c - Math.floor(c);
            if (c < 0) continue;
            MoveStrike.ribbon(p, b, kt * (0.8 + 3.6 * k), kt * (1.0 + 0.9 * k), i * 1.9 + t * 5, 2.4, kt * 0.22 * Math.sin(Math.PI * Math.min(1, 0.15 + k)), kt * 0.9, MoveStrike.CYAN_RIBBON, t, argb(WHITE, quarter(2.2 * (1 - k))));
        }
        burst(s, p, b.at(0.3), kt * 5, 0, 24, u, 0.5, STREAK, kt * 0.12, RAINBOW, true, 1531);
    }

    private static int keyColour(double[][] keys, double u) {
        return MaxMoveKit.colour(keys, clamp01(u));
    }
}
