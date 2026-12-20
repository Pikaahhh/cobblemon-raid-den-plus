package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Quake, timed from Sword's eg771_shock sequence (60 frames a second). The user stamps, mounds of earth burrow to the target
 * and close in round it, and the ground bursts open under it and throws out great rocks. A ring of dust runs out over the field.
 */
final class MoveQuake extends MaxMoveFx.Move {
    static final double STAMP = 29 / 60.0, HEAVE = 49 / 60.0, WAVE_AT = 59 / 60.0, ARRIVES = 151 / 60.0, PILLARS = 199 / 60.0, BLAST = 211 / 60.0, LAST = 324 / 60.0;
    private static final double[] BLASTS = {211 / 60.0, 224 / 60.0, 229 / 60.0, 234 / 60.0};
    private static final int DUST = 0xB09A50, EARTH = 0xDCC89C, PALE = 0xF0E4B4, PINK = 0xFF48B4, GOLD = 0xFFD474, WHITE = 0xFFFFFF;
    /**
     * The mounds round the target: degrees from the user's side, how far (kt), half width, height (kt). Those on the camera's side
     * are low.
     */
    private static final double[][] MOUNDS_AT = {{-72, 1.75, 0.95, 0.95}, {-118, 1.9, 1.15, 1.25}, {-160, 1.9, 1.0, 1.05}, {158, 1.85, 1.2, 1.35}, {112, 2.0, 0.95, 0.9}, {-40, 2.5, 0.6, 0.36}};

    // the first texel row of each piece in the atlas: long rock (8 frames of 64), slabs (4 of 64), bits (8 of 32), mounds (4 of 64
    // and 2 of 128 x 64), curtains of dust (4 of 64 x 128), clouds (2 olive and 2 tan of 64), cones of light (4 of 64 x 128), fire
    // (2 of 128 x 64), ground (3 steps of 128, then the dust's ring), embers and needles (4 and 4 of 32)
    private static final int T = 544 * CELL, ROCKS = T, SLABS = T + 128, BITS = T + 192, MOUNDS = T + 224, HILLS = T + 288, CURTAINS = T + 352, CLOUDS = T + 480, BEAMS = T + 544,
            FIRES = T + 672, GROUNDS = T + 736, DUST_RING = T + 864, SMALL = T + 992;

    MoveQuake() {
        super("maxquake", "Max Quake", 771, 7.0);
    }

    @Override
    public double launch() {
        return STAMP;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the stamp: dust and rock", STAMP), new Beat("the rock wave runs", WAVE_AT), new Beat("it reaches the target", ARRIVES),
                new Beat("hit: rock bursts up", PILLARS), new Beat("the blasts", BLAST), new Beat("shock: the ground's ring", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("quake", 24 / 60.0, Cue.ALWAYS), new Cue("quake_shock", 276 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, WAVE_AT + 0.15, MaxMoveCam.USER, MaxMoveCam.pose(-18, 1.5, 0.35, 0.5, 66), MaxMoveCam.pose(-14, 1.65, 0.45, 0.5, 68)),
                MaxMoveCam.shot(WAVE_AT + 0.15, ARRIVES, MaxMoveCam.USER, MaxMoveCam.pose(58, 2.1, 0.55, 0.3, 64, 0.35), MaxMoveCam.pose(52, 2.2, 0.6, 0.3, 64, 0.65)),
                MaxMoveCam.shot(ARRIVES, BLAST, MaxMoveCam.TARGET, MaxMoveCam.pose(24, 5.2, 0.9, 0.9, 62), MaxMoveCam.pose(20, 5.0, 0.7, 0.9, 62)),
                MaxMoveCam.shot(BLAST, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 4.9, 1.2, 1.0, 64), MaxMoveCam.pose(9, 5.3, 1.6, 0.9, 64)),
                MaxMoveCam.shot(LAST, 7.0, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.6, 62), MaxMoveCam.pose(-3, 6.8, 2.5, 0.5, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        stamp(s, p, t);
        wave(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** The stamp: light, dust and rock out from under the user, then the ground heaved up round it. */
    private static void stamp(Scene s, Painter p, double t) {
        double since = t - STAMP, ku = s.ku(), gone = 1 - smooth((t - ARRIVES) / 0.4);
        if (since < 0 || gone <= 0) return;
        Body u = s.user;
        double[] feet = {u.x(), u.y() + 0.03, u.z()};
        double r = u.half() + ku * 0.25;
        if (since < 0.16) p.light(add(feet, new double[]{0, ku * 0.15, 0}), ku * 0.7, GOLD, 0.7 * (1 - since / 0.16));
        needles(s, p, feet, r, ku, since, 911);
        needles(s, p, feet, r, ku, since - 0.16, 915);
        dust(s, p, feet, r * 0.9, ku * 0.8, since, 1.1, 0, 921);
        for (int i = 0; i < 6; i++) {
            double az = 2 * Math.PI * (i + 0.5) / 6, life = 1.7 + 0.3 * hash(s.seed + 925, i), u0 = (since - 0.05 * (i % 3)) / life;
            double[] foot = {feet[0] + Math.cos(az) * r * 1.15, feet[1], feet[2] + Math.sin(az) * r * 1.15};
            // only behind it, where they don't hide it
            if (dot(sub(foot, feet), sub(p.eye, feet)) < 0) curtain(p, foot, ku * (0.42 + 0.14 * hash(s.seed + 926, i)), ku * (1.1 + 0.5 * hash(s.seed + 927, i)), u0, t, i);
        }
        bits(s, p, feet, r, ku, 26, since, 1.5, 931);
        double up = t - HEAVE;
        if (up < 0) return;
        flat(p, feet, (r + ku * 0.75) * outCubic(up / 0.12), 0.6, 0, GROUNDS + 128, 128, argb(WHITE, quarter(gone)), false);
        for (int i = 0; i < 11; i++) {
            double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 941, i)) / 11, half = ku * (0.24 + 0.12 * hash(s.seed + 942, i));
            double[] way = {Math.cos(az), 0, Math.sin(az)};
            boolean ahead = dot(way, sub(p.eye, feet)) > 0.75 * len(sub(p.eye, feet));
            slab(p, add(feet, mul(way, r + ku * (ahead ? 0.42 : 0.22))), half * (ahead ? 0.7 : 1), (up - 0.015 * i) / 0.16, gone, i);
        }
        bits(s, p, feet, r, ku, 18, up, 1.4, 945);
    }

    /** Mounds of earth burrowing from the user to the target, dust and magenta fire over them. */
    private static void wave(Scene s, Painter p, double t) {
        if (t < WAVE_AT || t >= ARRIVES + 0.7) return;
        Body b = s.target();
        double ku = s.ku(), kt = s.kt(b), reach = smooth((t - WAVE_AT) / (ARRIVES - WAVE_AT));
        double[] from = s.atFront(0, 0.5, 0), to = b.feet();
        from[1] = s.user.y();
        double size0 = Math.min(ku * 0.75, s.dist * 0.13), size1 = Math.min(kt * 0.95, s.dist * 0.16);
        int n = (int) Math.max(5, Math.min(14, len(sub(to, from)) / (0.5 * (size0 + size1) * 0.8)));
        for (int i = 0; i < n; i++) {
            double k = (i + 0.5) / n, since = (reach - k) / 0.46;
            if (since <= 0 || since >= 1) continue;
            double half = lerp(size0, size1, k) * (0.8 + 0.4 * hash(s.seed + 951, i)), up = since < 0.25 ? outCubic(since / 0.25) : 1 - smooth((since - 0.6) / 0.4);
            double[] at = add(lerp(from, to, k), mul(s.side, (hash(s.seed + 952, i) - 0.5) * half * 1.5));
            mound(p, at, half, half * 1.15 * up, i % 4, false);
            double[] back = add(at, mul(norm(flatTo(at, p.eye)), -half * 0.5));
            curtain(p, back, half * 0.8, half * 2.6, since, t, i);
            if (i % 2 == 0 && since > 0.08 && since < 0.8) arch(p, add(back, new double[]{0, half * 0.3, 0}), half * 1.5, half * 2.0 * Math.min(1, up * 1.2), t, i);
            bits(s, p, at, half * 0.5, half * 1.3, 7, since * 1.1, 1.0, 955 + 3 * i);
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < ARRIVES) return;
        double kt = s.kt(b), in = t - ARRIVES, since = t - BLAST, left = 1 - smooth((t - LAST + 0.1) / 0.25);
        double[] feet = {b.x(), b.y() + 0.04, b.z()};
        for (int i = 0; i < MOUNDS_AT.length && left > 0; i++) {
            double[] m = MOUNDS_AT[i];
            double az = Math.toRadians(m[0]), c = Math.cos(az) * kt * m[1], q = Math.sin(az) * kt * m[1], late = 0.07 * ((i * 3) % 7);
            double[] at = {b.x() - s.fwd[0] * c + s.side[0] * q, b.y() + 0.02, b.z() - s.fwd[2] * c + s.side[2] * q};
            double up = outCubic((in - late) / 0.2), swell = 1 + 0.22 * outCubic((t - PILLARS) / 0.12) + 0.05 * Math.sin(t * 34 + i) * (t >= PILLARS && t < BLAST ? 1 : 0);
            if (up <= 0) continue;
            double worn = 1 - 0.45 * smooth((since - 0.2) / 1.4);
            mound(p, at, kt * m[2] * swell, kt * m[3] * up * swell * worn * left, i, true);
            boolean tall = m[3] > 0.8;
            double[] back = add(at, mul(norm(flatTo(at, p.eye)), -kt * 0.35));
            if (tall && since < 0.1) curtain(p, back, kt * m[2] * 0.75, kt * m[3] * 1.9, Math.min(0.85, (in - late) / 0.9), t, i);
            if (tall && i % 2 == 1 && since < 0) arch(p, add(back, new double[]{0, kt * 0.35, 0}), kt * 1.15, kt * 1.5 * up, t, i);
            if (tall) bits(s, p, at, kt * 0.4, kt, 8, in - late, 1.0, 961 + 5 * i);
            // a cone of light out of it at one of the four blasts
            double lit = t - BLASTS[i % 4];
            if (lit >= 0 && lit < 0.6) beam(p, add(at, new double[]{0, kt * m[3] * 0.55, 0}), b, kt * (tall ? 1 : 0.7), lit / 0.6, i);
        }
        double open = t - PILLARS;
        if (open < 0) return;
        // the hit: the ground bursts open, slabs and rocks go up
        if (left > 0) {
            int f = open < 0.1 ? 0 : t < BLAST + 1.1 ? 1 : 2;
            flat(p, feet, kt * 2.5 * (f == 0 ? 0.8 : 1), 0.4, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, quarter(left)), false);
            for (int i = 0; i < 12; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 971, i)) / 12;
                double[] way = {Math.cos(az), 0, Math.sin(az)};
                boolean ahead = dot(way, sub(p.eye, feet)) > 0.8 * len(sub(p.eye, feet));
                slab(p, add(feet, mul(way, kt * (1.05 + 0.2 * hash(s.seed + 972, i)))), kt * (0.30 + 0.16 * hash(s.seed + 973, i)) * (ahead ? 0.6 : 1), (open - 0.01 * i) / 0.14, left, i);
            }
        }
        if (open < 0.25) p.lightOn(b, 0.2, kt * 1.2, PINK, 1 - open / 0.25);
        dust(s, p, feet, kt * 0.9, kt * 0.8, open, 1.0, 0, 975);
        rocks(s, p, b, kt, 9, open, 2.1, 0.75, 981);
        // the blasts: a flash, great rocks, tan smoke and embers
        double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
        if (flash > 0 && since >= 0) p.lightOn(b, 0.4, kt * 1.4, GOLD, flash);
        for (int k = 0; k < BLASTS.length; k++) {
            double go = t - BLASTS[k];
            rocks(s, p, b, kt, k == 0 ? 10 : 6, go, 2.3, 1, 985 + 7 * k);
            if (k % 2 == 0) dust(s, p, feet, kt * (0.6 + 0.2 * k), kt * 0.95, go, 1.6, 2, 1015 + k);
        }
        bits(s, p, feet, kt * 0.8, kt * 1.3, 30, since, 1.6, 1021);
        embers(s, p, b, kt, t);
        // the shock: a ring of dust running out over the field
        if (b == s.target()) shock(s, p, t - LAST, DUST, PALE, 3.8);
        double run = t - LAST;
        if (s.hit && run >= 0 && run < 1.4) {
            double v = run / 1.4, fade = quarter((1 - v) / 0.25), r = kt * (1.4 + 3.6 * outCubic(v * 1.3));
            flat(p, feet, r, 0.3 + 0.1 * v, 128, DUST_RING, 128, argb(WHITE, fade), false);
            // dust rolling at its edge, on Max Rockfall's sand strips
            wall(p, feet, r * 0.93, 1.06, kt * 0.85 * Math.min(1, v / 0.12) * (1 - 0.5 * smooth((v - 0.4) / 0.6)), 0.2 * v, 1, MoveRockfall.ROLLS + 32 * Math.floorMod((int) Math.floor(run * 10), 4), argb(EARTH, fade), false, BOTH);
            for (int i = 0; i < 20; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1031, i)) / 20, half = kt * (0.30 + 0.20 * hash(s.seed + 1032, i)) * (1 - 0.5 * v);
                double[] at = {b.x() + Math.cos(az) * r * 0.84, b.y() + half * 0.75, b.z() + Math.sin(az) * r * 0.84};
                card(p, at, half, 0, 64 * (i % 4), CLOUDS, 64, argb(WHITE, fade * near(p, at, half)), false);
            }
            bits(s, p, feet, r * 0.8, kt, 24, run, 1.1, 1035);
        }
    }

    private static double[] flatTo(double[] from, double[] to) {
        return new double[]{to[0] - from[0], 0, to[2] - from[2]};
    }

    /** A slab of ground heaved up, its foot still in the earth. u goes from 0 to 1 as it comes up. */
    private static void slab(Painter p, double[] foot, double half, double u, double left, int i) {
        if (u <= 0 || left <= 0) return;
        double over = u < 1 ? 1.15 * outCubic(u) : 1 + 0.15 * Math.max(0, 1 - (u - 1) / 0.6);
        double[] at = {foot[0], foot[1] + half * (1.35 * over * left - 0.95), foot[2]};
        card(p, at, half, 0, 64 * (i % 4), SLABS, 64, argb(WHITE, near(p, at, half)), false);
    }

    private static void mound(Painter p, double[] foot, double half, double h, int i, boolean wide) {
        if (h <= half * 0.15) return;
        double a = near(p, foot, half);
        if (wide) pillar(p, foot, half, h, 128 * (i % 2), HILLS, 128, 64, argb(WHITE, a), false);
        else pillar(p, foot, half, h, 64 * (i % 4), MOUNDS, 64, 64, argb(WHITE, a), false);
    }

    /** A torn curtain of dust at share u of its life: shooting up, streaming, then worn away. */
    static void curtain(Painter p, double[] foot, double halfW, double h, double u, double t, int i) {
        if (u <= 0 || u >= 1) return;
        int f = u > 0.78 ? 3 : Math.floorMod((int) Math.floor(t * 9) + i, 3);
        double grow = outCubic(u / 0.2) * (1 - 0.35 * smooth((u - 0.78) / 0.22));
        pillar(p, foot, halfW, h * grow, 64 * f, CURTAINS, 64, 128, argb(WHITE, 0.94 * near(p, foot, halfW)), false);
    }

    /** Magenta fire arching over a mound. */
    private static void arch(Painter p, double[] foot, double halfW, double h, double t, int i) {
        pillar(p, foot, halfW, h, 128 * Math.floorMod((int) Math.floor(t * 10) + i, 2), FIRES, 128, 64, argb(WHITE, near(p, foot, halfW * 0.5)), false);
    }

    /** A cone of light blown out of a mound at share u of its life, leaning away from the target. */
    private static void beam(Painter p, double[] from, Body b, double k, double u, int i) {
        double[] out = norm(flatTo(new double[]{b.x(), 0, b.z()}, from)), top = add(from, add(mul(out, k * 0.9), new double[]{0, k * 3.4 * outCubic(u * 4), 0}));
        int f = i == 2 ? 2 : i == 5 ? 3 : Math.floorMod((int) Math.floor(u * 8) + i, 2);
        ribbon(p, from, top, k * 0.62 * quarter((1 - u) / 0.4), 64 * f, BEAMS, 64, 128, argb(WHITE, 0.94 * Math.min(near(p, from, 0.5), near(p, top, 0.5))), false);
    }

    /** White needles of light shot up out of the ground in a ring r wide. */
    private static void needles(Scene s, Painter p, double[] feet, double r, double k, double since, long salt) {
        if (since < 0 || since >= 0.45) return;
        for (int i = 0; i < 9; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + salt, i)) / 9, u = since / 0.45, el = Math.toRadians(50 + 30 * hash(s.seed + salt + 1, i));
            double[] way = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, from = add(feet, new double[]{way[0] * r, 0, way[2] * r});
            double far = k * (0.5 + 1.5 * outCubic(u * 1.6)), near = k * 1.6 * inCubic(u);
            if (far > near) ribbon(p, add(from, mul(way, near)), add(from, mul(way, far)), k * 0.14 * quarter(1.2 - u), 160, SMALL, 32, 32, argb(WHITE, near(p, from, 0.3)), false);
        }
    }

    /** Clouds of dust rolling out over the ground and up, from the first kind of four (0 olive, 2 tan). */
    static void dust(Scene s, Painter p, double[] feet, double r, double k, double since, double life, int kind, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < 15; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + salt, i)) / 15, u = clamp01(since / life + 0.12 * (hash(s.seed + salt + 1, i) - 0.5)), far = r + k * (0.2 + 1.5 * outCubic(u * 1.4)) * (0.6 + 0.4 * hash(s.seed + salt + 2, i));
            if (u >= 1) continue;
            double half = k * (0.42 + 0.24 * hash(s.seed + salt + 3, i)) * Math.min(1, since / 0.08) * (1 - 0.45 * smooth((u - 0.6) / 0.4));
            // small in front, where they would hide what they roll out from
            double[] see = flatTo(feet, p.eye);
            half *= 1 - 0.55 * smooth(((Math.cos(az) * see[0] + Math.sin(az) * see[2]) / Math.max(1e-6, len(see)) - 0.35) / 0.4);
            double[] at = {feet[0] + Math.cos(az) * far, feet[1] + half * 0.7 + k * (i % 3 == 0 ? 1.5 : 0.4) * u, feet[2] + Math.sin(az) * far};
            card(p, at, half, 0, 64 * (kind + i % 2), CLOUDS, 64, argb(WHITE, 0.94 * quarter((1 - u) / 0.22) * near(p, at, half)), false);
        }
    }

    /** Great rocks thrown out of the ground, tumbling and falling back. */
    private static void rocks(Scene s, Painter p, Body b, double kt, int n, double since, double life, double k, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + 0.8 * hash(s.seed + salt, i)) / n, half = kt * k * (0.26 + 0.62 * Math.pow(hash(s.seed + salt + 1, i), 1.6)), v = kt * (0.9 + 1.5 * hash(s.seed + salt + 2, i)), up = kt * (2.5 + 2.3 * hash(s.seed + salt + 3, i));
            double y = up * since * (1 - 0.18 * since) - 0.5 * kt * 3.1 * since * since;
            if (y < -half) continue;
            double[] at = {b.x() + Math.cos(az) * (kt * 0.6 + v * since), b.y() + kt * 0.1 + y, b.z() + Math.sin(az) * (kt * 0.6 + v * since)};
            int f = Math.floorMod((int) Math.floor(since * (5 + 4 * hash(s.seed + salt + 4, i)) + 3 * i), 8);
            card(p, at, half, 0, 64 * (f % 4), ROCKS + 64 * (f / 4), 64, argb(WHITE, near(p, at, half)), false);
        }
    }

    /** n bits of rock thrown up out of a ring r wide and falling back, over life seconds. */
    private static void bits(Scene s, Painter p, double[] feet, double r, double k, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), out = k * (0.1 + 0.9 * hash(s.seed + salt + 1, i)) * since, y = k * (1.6 + 2.4 * hash(s.seed + salt + 2, i)) * since - 0.5 * k * 4.6 * since * since;
            if (y < 0) continue;
            double half = k * (0.05 + 0.10 * Math.pow(hash(s.seed + salt + 1, i + 40), 2));
            double[] at = {feet[0] + Math.cos(az) * (r + out), feet[1] + y, feet[2] + Math.sin(az) * (r + out)};
            card(p, at, half, Math.PI / 4 * Math.floor(since * 8 + i), 32 * (i % 8), BITS, 32, argb(WHITE, near(p, at, half)), false);
        }
    }

    /** Embers drifting up after the blasts. */
    private static void embers(Scene s, Painter p, Body b, double kt, double t) {
        for (int i = 0; i < 34; i++) {
            double cyc = (t - BLAST) / 1.2 + hash(s.seed + 1041, i) - 1, age = cyc - Math.floor(cyc), from = t - age * 1.2;
            if (cyc < 0 || from > LAST - 0.5) continue;
            double az = 2 * Math.PI * hash(s.seed + 1042, i), d = kt * (0.5 + 2.2 * hash(s.seed + 1043, i));
            double[] at = {b.x() + Math.cos(az + age) * d, b.y() + kt * (0.1 + 2.6 * age * (0.4 + 0.6 * hash(s.seed + 1044, i))), b.z() + Math.sin(az + age) * d};
            card(p, at, kt * 0.075 * quarter((1 - age) / 0.4), 0, 32 * (i % 4), SMALL, 32, argb(WHITE, near(p, at, 0.1)), false);
        }
    }
}
