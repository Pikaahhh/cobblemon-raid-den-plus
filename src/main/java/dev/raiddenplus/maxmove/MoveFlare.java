package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Flare, timed from Sword's eg757_shock sequence (60 frames a second). The user kicks off a ball of fire, a great fireball
 * comes down on the target and goes up in a column of flame, and fire runs out over the field in shafts of sunlight.
 */
final class MoveFlare extends MaxMoveFx.Move {
    static final double SHOT = 49 / 60.0, DROP = 90 / 60.0, HIT = 158 / 60.0, SHOCK_AT = 270 / 60.0, LAST = 289 / 60.0;
    private static final int FIRE = 0xFF7A1E, GOLD = 0xFFC83A, PALE = 0xFFF0A0, EMBER = 0xFF5A10, WHITE = 0xFFFFFF;

    // the first texel row of each piece in the atlas: fireball (8 frames of 64), arcs (4 of 128), puffs (4 kinds, 8 steps across),
    // ground fire (6 of 128), flames (8 strips), leaping flames (8 of 32), field fire (2 of 128)
    private static final int BALLS = TOP, ARCS = TOP + 128, PUFFS = TOP + 384, GROUNDS = TOP + 512, FLAMES = TOP + 896, BURSTS = TOP + 1152, FIELDS = TOP + 1184;
    /** When each frame of the ground fire starts, in frames after the hit. */
    private static final double[] SPLASH_AT = {0, 4, 9, 20, 48, 92};
    private static final int[] EMBERS = {0xFFB040, 0xFF7A1E, 0xFFE070};

    MoveFlare() {
        super("maxflare", "Max Flare", 757, 6.3);
    }

    @Override
    public double launch() {
        return SHOT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("charge at the foot", 0), new Beat("fire shot out", SHOT), new Beat("the fireball over the target", DROP),
                new Beat("hit: the fire column", HIT), new Beat("shock", SHOCK_AT), new Beat("fire over the field", LAST), new Beat("sunlight", 5.2)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("flare", 8 / 60.0, Cue.ALWAYS), new Cue("flare_shock", SHOCK_AT, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SHOT, MaxMoveCam.USER, MaxMoveCam.pose(-16, 1.5, 0.35, 0.5, 58), MaxMoveCam.pose(-10, 1.3, 0.35, 0.5, 56)),
                MaxMoveCam.shot(SHOT, DROP, MaxMoveCam.USER, MaxMoveCam.pose(-34, 2.1, 0.5, 0.6, 62), MaxMoveCam.pose(-44, 2.5, 0.55, 0.7, 64)),
                MaxMoveCam.shot(DROP, HIT, MaxMoveCam.TARGET, MaxMoveCam.pose(30, 4.4, 2.4, 2.3, 58), MaxMoveCam.pose(26, 4.0, 2.0, 0.9, 56)),
                MaxMoveCam.shot(HIT, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(8, 4.2, 0.75, 1.3, 60), MaxMoveCam.pose(4, 4.9, 0.85, 1.6, 62)),
                MaxMoveCam.shot(LAST, 6.3, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.2, 1.9, 0.5, 62), MaxMoveCam.pose(-2, 6.2, 2.2, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /**
     * The charge and the shot, in front of its middle. Sword's comes off Cinderace's foot, but a Dynamax giant's foot is too low.
     */
    private static void user(Scene s, Painter p, double t) {
        if (t >= DROP) return;
        double ku = s.ku();
        double[] foot = s.atStart(0.14);
        double most = p.fit(foot, ku * 0.4) / 0.4, near = near(p, foot, most * 0.3);
        rising(s, p, add(foot, new double[]{0, -0.3 * ku, 0}), 0.3 * ku, 0.7 * ku, 22, 0.6, t, 0, SHOT + 0.1, SPARK, 0.03 * ku, EMBERS, 11);
        if (t < SHOT + 0.1) {
            // flames leaping out of it, and the fire gathering into a ball
            double grow = smooth((t - 0.1) / 0.55);
            for (int i = 0; i < 9; i++) {
                double age = (t - 0.06 - i * 0.075) / 0.36;
                if (age < 0 || age >= 1) continue;
                double ang = Math.PI / 4 * Math.floor(8 * hash(s.seed + 12, i)), out = most * (0.1 + 0.1 * grow);
                double[] at = add(foot, add(mul(p.right, -Math.sin(ang) * out), mul(p.up, Math.cos(ang) * out)));
                card(p, at, most * (0.14 + 0.08 * grow), ang, 32 * (int) (age * 8), BURSTS, 32, argb(WHITE, near), false);
            }
            if (grow > 0) {
                card(p, foot, most * 0.13 * grow, 0, 64 * (frame(t, 12, 8) % 4), BALLS + 64 * (frame(t, 12, 8) / 4), 64, argb(WHITE, near), false);
                p.sprite(GLOW, foot, most * 0.3 * grow, argb(GOLD, 0.5 * near), true);
            }
            // a white star just before the kick
            double star = window(t, SHOT - 0.26, SHOT + 0.08, 0.05, 0.1);
            if (star > 0) p.spin(FLASH, foot, most * 0.36, Math.floor(t * 12) * Math.PI / 16, argb(PALE, star * near), true);
        }
        if (t < SHOT) return;
        // the shot: a blast towards the target and up, with the ball at its head
        double u = (t - SHOT) / (DROP - SHOT), left = quarter((1 - u) / 0.2);
        for (int i = 0; i < 2; i++) {
            double open = clamp01((t - SHOT - i * 0.07) / 0.3);
            if (open > 0 && u < 0.8) {
                double half = most * (0.25 + 0.4 * outCubic(open)), ang = i * 1.3 + Math.floor(t * 20) * Math.PI / 8;
                double[] a = add(mul(s.side, Math.cos(ang) * half), new double[]{0, Math.sin(ang) * half, 0}), b = add(mul(s.side, -Math.sin(ang) * half), new double[]{0, Math.cos(ang) * half, 0});
                plane(p, add(foot, mul(s.fwd, i * ku * 0.15)), a, b, 0, ARCS, 128, 128, argb(WHITE, near * quarter((0.8 - u) / 0.3)), false);
            }
        }
        for (int i = 15; i >= 0; i--) {
            double k = u * 1.15 - i * 0.055;
            if (k < 0) continue;
            double[] at = curve(foot, s.atFront(0.72, 0.9, 0), s.atFront(1.5, 2.2, 0.1), Math.min(1, k));
            double r = ku * (0.13 + 0.2 * smooth(k)) * (1 - i * 0.03), seen = near(p, at, r) * left;
            at = add(at, mul(s.side, ku * 0.07 * (hash(s.seed + 13, i) - 0.5)));
            if (i == 0) great(p, at, r * 1.2, t, seen);
            else card(p, at, p.fit(at, r), 0, 32 * Math.min(5, i / 3), PUFFS + 32 * (i % 4), 32, argb(WHITE, seen), false);
        }
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] foot = {b.x(), b.y() + 0.03, b.z()}, top = {b.x(), b.y() + kt * 0.55, b.z()};
        // the great fireball coming down, arcs turning round it and embers falling off it
        if (t >= DROP && t < HIT + 0.05) {
            double u = (t - DROP) / (HIT - DROP), fall = inCubic(u) * 0.75 + u * 0.25;
            double[] at = lerp(new double[]{b.x() - s.fwd[0] * kt * 0.6, b.y() + kt * 3.4, b.z() - s.fwd[2] * kt * 0.6}, top, fall);
            double r = kt * (0.4 + 0.6 * smooth(u));
            p.light(at, r * 1.7, EMBER, 0.3);
            great(p, at, r, t, 1);
            rising(s, p, at, r * 0.9, -kt * 1.4, 18, 0.5, t, DROP, HIT, SPARK, 0.05 * kt, EMBERS, 21);
        }
        if (t < HIT) return;
        double since = t - HIT, gone = since < 2.2 ? 1 : 0;
        // the flash at the hit and its long rays
        double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.26;
        if (flash > 0) p.lightOn(b, 0.45, kt * (0.9 + 0.5 * smooth(since / 0.2)), PALE, flash);
        double rays = window(t, HIT, HIT + 0.4, 0.02, 0.25);
        for (int i = 0; i < 10 && rays > 0; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 91, i)) / 10, el = Math.toRadians(8 + 50 * hash(s.seed + 92, i));
            double len = kt * (2.0 + 1.5 * hash(s.seed + 93, i)), out = outCubic(since / 0.2);
            double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, from = b.at(0.3);
            p.ribbon(STREAK, add(from, mul(dir, kt * 0.3 + len * 0.4 * out)), add(from, mul(dir, kt * 0.3 + len * out)), kt * 0.06, argb(i % 3 == 0 ? WHITE : PALE, 0.85 * rays), true);
        }
        if (gone > 0) {
            // fire over the ground, and low walls of flame round the column's foot
            splash(p, foot, kt * SPLASH, 0, since * 60, gone);
            int f = frame(t, 12, 8);
            double rise = outCubic(since / 0.25) * (1 - 0.35 * smooth((since - 0.8) / 1.2));
            wall(p, foot, kt * (0.95 + 0.25 * outCubic(since / 0.5)), 1.12, kt * 0.95 * rise, 0, 1, FLAMES + 32 * f, argb(WHITE, gone), false, BOTH);
            wall(p, foot, kt * (1.35 + 0.35 * outCubic(since / 0.7)), 1.1, kt * 0.62 * rise, 1.9, 2, FLAMES + 32 * ((f + 3) % 8), argb(WHITE, gone), false, BOTH);
            p.light(b.at(0.2), kt * 1.5, EMBER, 0.35 * gone);
            column(s, p, b, kt, since, gone);
            // arcs of fire flung round it
            for (int i = 0; i < 2; i++) {
                double u = (since - 0.12 - 0.5 * i) / 1.3;
                if (u <= 0 || u >= 1) continue;
                double half = kt * (1.5 + 0.9 * outCubic(u));
                flat(p, new double[]{foot[0], foot[1] + kt * (0.9 + 0.7 * i + 0.3 * u), foot[2]}, half, i * 2 - Math.floor(since * 24) * Math.PI / 16, 0, 0.14 - 0.3 * i, 128, ARCS + 128 * i, 128, argb(WHITE, quarter((1 - u) / 0.4)), false);
            }
            chunks(s, p, b.at(0.2), kt * 2.4, kt * 5.2, kt * 7, 16, kt * 0.12, since - 0.03, 1.5, ROCK, new int[]{0x5A2E1C, 0x3A1E14, 0x7A3A1C}, 51);
            rising(s, p, foot, kt * 1.2, kt * 3.4, 26, 0.8, t, HIT, HIT + 1.7, SPARK, 0.05 * kt, EMBERS, 61);
        }
        // the shock, and fire running out over the field after it
        shock(s, p, t - LAST, FIRE, GOLD, 3.4);
        if (s.hit && t >= LAST) {
            double u = t - LAST, left = quarter(1 - smooth((u - 1.1) / 0.3)), reach = outCubic(u / 0.7);
            if (left > 0) {
                // burning down to embers at the end
                if (u < 0.8) flat(p, foot, kt * FIELD * (0.45 + 0.55 * reach), 0.6, u < 0.22 ? 0 : 128, FIELDS, 128, argb(WHITE, 1), false);
                else flat(p, foot, kt * FIELD * 0.96, 0.6, u < 1.0 ? 0 : 128, GROUNDS + 256, 128, argb(WHITE, left), false);
                int f = frame(t, 12, 8);
                wall(p, foot, kt * (0.9 + 2.0 * reach), 1.14, kt * (0.95 - 0.35 * reach) * (1 - smooth((u - 0.7) / 0.5)), 0.4, 2, FLAMES + 32 * f, argb(WHITE, left), false, BOTH);
                chunks(s, p, b.at(0.1), kt * 2.6, kt * 6, kt * 7, 12, kt * 0.17, u, 1.4, ROCK, new int[]{0x5A2E1C, 0x3A1E14}, 71);
                rising(s, p, foot, kt * 2.6, kt * 2, 24, 0.7, t, LAST, LAST + 0.7, SPARK, 0.06 * kt, EMBERS, 81);
            }
            // the sun: shafts of warm light coming down round the field
            double sun = window(t, 5.1, 6.3, 0.4, 0.5);
            for (int i = 0; i < 6 && sun > 0; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 81, i)) / 6, d = kt * (1.6 + 1.8 * hash(s.seed + 82, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.pillar(RAYS, base, kt * 0.45, kt * 7, argb(0xFFE6A0, 0.3 * sun), true);
            }
        }
    }

    /** How far the splash of the hit and the fire of the shock reach (half, times kt). */
    private static final double SPLASH = 3.0, FIELD = 4.6;

    /** The fire over the ground at age, in frames. */
    private static void splash(Painter p, double[] at, double half, double turn, double age, double a) {
        int f = 0;
        while (f + 1 < SPLASH_AT.length && age >= SPLASH_AT[f + 1]) f++;
        flat(p, at, half, turn, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, a), false);
    }

    /**
     * The column: balls of fire heaped from a wide foot to a narrow top, shooting up and then rolling slowly. They go from white
     * hot to yellow to a burnt-out brown, the foot's last.
     */
    private static void column(Scene s, Painter p, Body b, double kt, double since, double a) {
        int n = 46;
        double tall = 3.5 * outCubic(since / 0.32);
        for (int i = 0; i < n; i++) {
            double k = (i + 0.5) / n, up = Math.pow(k, 1.25) * tall + 0.16 * since * (0.5 + k), h1 = hash(s.seed + 31, i), h2 = hash(s.seed + 32, i), h3 = hash(s.seed + 33, i);
            double wide = k < 0.5 ? lerp(0.9, 0.22, k / 0.5) : lerp(0.22, 0.4, (k - 0.5) / 0.5);
            double az = i * 2.399 + 0.5 * since, d = kt * wide * (0.35 + 0.8 * h1) * Math.min(1, since / 0.15);
            double size = kt * (k < 0.5 ? lerp(0.54, 0.36, k / 0.5) : lerp(0.36, 0.4, (k - 0.5) / 0.5)) * (0.55 + 0.7 * h2) * (1 + 0.1 * since);
            double burnt = (since - 0.14 - 0.35 * h3 + 0.1 * k) / 1.9 + 0.8 * clamp01((since - 1.95) / 0.22);
            int f = (int) Math.max(0, Math.min(7, Math.floor(burnt * 7.2)));
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * up + size * 0.55, b.z() + Math.sin(az) * d};
            card(p, at, size, 0, 32 * f, PUFFS + 32 * (i % 4), 32, argb(WHITE, a), false);
        }
    }

    /** A great fireball of radius r with arcs of fire flying round it. */
    private static void great(Painter p, double[] at, double r, double t, double a) {
        int f = frame(t, 12, 8), g = frame(t, 24, 16);
        double half = p.fit(at, r * 1.08) / 1.08 / r;
        card(p, at, r * 1.08 * half, 0, 64 * (f % 4), BALLS + 64 * (f / 4), 64, argb(WHITE, a), false);
        card(p, add(at, mul(norm(sub(p.eye, at)), r * 0.05)), r * 2.1 * half, -Math.PI / 2 * (g / 4), 128 * (g % 2), ARCS + 128 * (g % 4 / 2), 128, argb(WHITE, a), false);
    }

    /** Which of n frames shows at t at a rate of fps. */
    private static int frame(double t, double fps, int n) {
        return Math.floorMod((int) Math.floor(t * fps), n);
    }
}
