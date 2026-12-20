package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;

/**
 * Max Strike, timed from Sword's eg760_shock sequence (60 frames a second). The user charges and stamps, throwing out rings of
 * white spikes. The ground cracks open under the target, light runs out along the cracks, and a column of gold swells up with
 * ribbons whirling round it.
 */
final class MoveStrike extends MaxMoveFx.Move {
    static final double CHARGE = 6 / 60.0, AURA = 11 / 60.0, STAMP = 31 / 60.0, GROUND = 117 / 60.0, ORB = 185 / 60.0, COLUMN = 205 / 60.0, SHARDS = 210 / 60.0, LAST = 289 / 60.0;
    private static final int YELLOW = 0xFFE040, GOLD = 0xFFB81C, CYAN = 0x70E8FF, PINK = 0xFF78D8, WHITE = 0xFFFFFF;
    private static final int[] SPARKS = {YELLOW, CYAN, PINK, WHITE};

    static final int AT = TOP + 1920, CRACKS = AT, BEAM = AT + 512, BEAM_CORE = AT + 576, SPIKES = AT + 640, GOLD_RIBBON = AT + 896, CYAN_RIBBON = AT + 912;
    /** When each frame of the cracks starts, in seconds after the ground gives. */
    private static final double[] CRACK_AT = {0, 0.14, 0.34, 0.54, 0.80, ORB - GROUND - 0.06, ORB - GROUND + 0.06, LAST - GROUND + 0.05};
    /** The column's outline from its foot up (eg760_beam01_m), {height, how far out}, and the wall the spikes stand on. */
    private static final double[][] SHAPE = {{0, 0.30}, {0.04, 0.62}, {0.09, 0.81}, {0.2, 0.88}, {0.45, 0.95}, {0.7, 1.0}, {1, 1.04}}, LEAN = {{1.14, 1}, {1.04, 0.45}, {1, 0}};

    MoveStrike() {
        super("maxstrike", "Max Strike", 760, 6.3);
    }

    @Override
    public double launch() {
        return STAMP;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("charge: the aura", AURA), new Beat("the stamp: spikes over the ground", STAMP), new Beat("the ground cracks at the target", GROUND),
                new Beat("hit: the light bursts out", ORB), new Beat("the golden column", COLUMN), new Beat("shock", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("strike_shock", 6 / 60.0, Cue.HIT), new Cue("strike", 6 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, STAMP, MaxMoveCam.USER, MaxMoveCam.pose(-20, 2.0, 0.22, 0.52, 58), MaxMoveCam.pose(-14, 1.9, 0.25, 0.52, 58)),
                MaxMoveCam.shot(STAMP, GROUND, MaxMoveCam.USER, MaxMoveCam.pose(-12, 2.2, 0.35, 0.45, 60), MaxMoveCam.pose(-24, 2.9, 0.7, 0.4, 62)),
                MaxMoveCam.shot(GROUND, ORB + 0.12, MaxMoveCam.TARGET, MaxMoveCam.pose(30, 3.0, 3.9, 0, 60), MaxMoveCam.pose(40, 2.7, 3.5, 0, 60)),
                MaxMoveCam.shot(ORB + 0.12, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(26, 3.9, 2.3, 0.9, 64), MaxMoveCam.pose(14, 4.9, 2.1, 1.35, 64)),
                MaxMoveCam.ending(LAST, 6.3)};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private static void user(Scene s, Painter p, double t) {
        if (t < CHARGE || t > GROUND + 0.1) return;
        double ku = s.ku(), end = GROUND - 0.25;
        Body u = s.user;
        double[] foot = {u.x(), u.y() + 0.02, u.z()};
        // the shared wind-up in gold, with cyan flames among the yellow ones
        windup(s, p, t, CHARGE, STAMP, CHARGED, false);
        flames(s, p, t, AURA, end, 0xFFA81C, 0xFFF07C, 8, 1.15, 701);
        flames(s, p, t, AURA + 0.1, end, 0x30B0E8, 0xD8FBFF, 4, 0.9, 704);
        MovePhantasm.crackle(s, p, u, t, 3, ku * 0.035, 0.9 * window(t, AURA, GROUND, 0.1, 0.2), 707, YELLOW, WHITE);
        if (t < STAMP) return;
        // the stamp: a flash at its feet, rings of white spikes running out, and crystals left standing among them
        double since = t - STAMP, left = quarter((GROUND - t) / 0.2);
        floor(p, foot, ku * 1.5 * outCubic(since / 0.3), 0.6, HEAT, 0.12 + 0.75 * since / (GROUND - STAMP), 0xC02890, 0xFFB8EC, left);
        double flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.25;
        if (flash > 0) p.light(new double[]{foot[0], foot[1] + ku * 0.1, foot[2]}, p.fit(foot, ku * 0.7), WHITE, flash);
        for (int i = 0; i < 5; i++) spikes(p, foot, ku * 0.40, ku * 1.55, ku * 0.28, (since - 0.26 * i) / 0.75, i * 2.2);
        for (int i = 0; i < 12; i++) {
            double born = 0.35 + 0.75 * hash(s.seed + 711, i), age = (since - born) / 0.55;
            if (age < 0 || age >= 1) continue;
            double az = 2 * Math.PI * (i + hash(s.seed + 712, i)) / 12, d = ku * (0.85 + 0.75 * hash(s.seed + 713, i)), h = ku * (0.28 + 0.30 * hash(s.seed + 714, i)) * (age < 0.2 ? age / 0.2 : 1);
            p.phase = hash(s.seed + 715, i);
            p.pillar(ICE, new double[]{foot[0] + Math.cos(az) * d, foot[1], foot[2] + Math.sin(az) * d}, ku * 0.075, h, argb(CYAN, quarter(2 * (1 - age))), false);
        }
        p.phase = 0;
        burst(s, p, new double[]{foot[0], foot[1] + 0.08 * ku, foot[2]}, ku * 2.6, ku * 2.4, 18, since, 0.7, SPARK, 0.05 * ku, SPARKS, true, 716);
    }

    /** The shared wind-up's look while it charges. */
    private static final Look CHARGED = look(new double[][]{{0, GOLD}}, new double[][]{{0, 0xFFF6A0}}, HEAT, 0xF09010, 0xFFF07C, SPARK, YELLOW);

    /** A ring of spikes of light round foot, running out from r0 to r1, at share u of the way through. */
    private static void spikes(Painter p, double[] foot, double r0, double r1, double h, double u, double turn) {
        if (u < 0 || u >= 1) return;
        // up quickly, then breaking up as it runs out
        int f = (int) Math.min(7, 1 + u * 7);
        lathe(p, LEAN, foot, lerp(r0, r1, outCubic(u)), h * (0.8 + 0.4 * u), turn, SPIKES + 32 * f, 32, 32, 1, argb(WHITE, quarter(1.5 - u)), false, BOTH);
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < GROUND) return;
        double kt = s.kt(b), since = t - GROUND, thin = kt * 0.002;
        double[] foot = {b.x(), b.y() + 0.02 + thin, b.z()};
        // the cracks, then the light in them
        int f = 0;
        while (f + 1 < CRACK_AT.length && since >= CRACK_AT[f + 1]) f++;
        ground(p, foot, kt * 4.6 * (f == 0 ? 0.9 : 1), 0.4, 128 * (f % 2), CRACKS + 128 * (f / 2), 128, argb(WHITE, quarter(1 - smooth((t - LAST - 0.9) / 0.5))));
        rising(s, p, foot, kt * 2.6, kt * 0.9, t < ORB ? 34 : 22, 0.5, t, GROUND + 0.35, LAST - 0.3, SPARK, kt * 0.055, new int[]{CYAN, YELLOW, PINK, WHITE}, 721);
        if (t >= GROUND + 0.2 && t < ORB) {
            // lightning leaping up off the middle as the light gathers there
            double k = smooth((t - GROUND - 0.2) / (ORB - GROUND - 0.2));
            MovePhantasm.crackle(s, p, new Body(b.x(), b.y(), b.z(), kt * (0.4 + 0.8 * k), kt * (0.8 + 1.4 * k)), t, 5, kt * 0.05, 0.95, 722, PINK, WHITE);
            p.lightOn(b, 0.1, kt * (0.3 + 0.7 * k * k), 0xFFB8EC, 0.35 + 0.5 * k);
        }
        if (t >= ORB) {
            // it bursts
            double u = t - ORB, flash = u < 0.06 ? u / 0.06 : 1 - (u - 0.06) / 0.35;
            if (flash > 0) p.lightOn(b, 0.35, kt * 1.7, WHITE, flash);
            double[] at = p.onFront(b, 0.35);
            corona(p, at, p.fit(at, kt * (0.6 + 2.2 * outCubic(u / 0.35))), t, argb(0xFFD8F4, quarter(1 - u / 0.4) * p.nearFade(at)));
            burst(s, p, b.at(0.3), kt * 6, 0, 22, u, 0.4, STREAK, kt * 0.22, new int[]{WHITE, PINK, YELLOW, CYAN}, true, 723);
            for (int i = 0; i < 7; i++) {
                double born = 0.26 * i, life = 0.7;
                if (ORB + born < LAST - 0.35) spikes(p, foot, kt * 1.0, kt * (1.9 + 0.25 * (i % 3)), kt * (0.85 - 0.1 * (i % 3)), (u - born) / life, i * 1.7);
            }
            MoveGeyser.rocks(s, p, b, u, kt, 7, 0.1, 1.0, 0xFF8A7C90, 724);
        }
        if (t >= SHARDS && t < LAST + 0.1) for (int i = 0; i < 4; i++)
            wave(p, new double[]{foot[0], foot[1] + thin, foot[2]}, kt * 3.6, (t - SHARDS - 0.32 * i) * 1.3, RINGS, i * 1.3, quarter((LAST + 0.1 - t) / 0.2));
        column(s, p, b, t, kt);
        shock(s, p, t - LAST, CYAN, PINK, 3.6);
    }

    /** The rings rolling out of the column (df_bom_shock's keys). */
    private static final Look RINGS = look(new double[][]{{0, 0xFFFFFF}, {0.17, 0x20E0FF}, {0.8, 0xFF40FF}}, new double[][]{{0, 0xFF4000}, {0.49, 0xFFFF00}, {0.76, 0xFF4000}}, NONE, 0, 0, SPARK, WHITE);

    /** The golden column: swelling up out of the ground like an egg, then running up, then a thin line dying down. */
    private static void column(Scene s, Painter p, Body b, double t, double kt) {
        double u = t - COLUMN;
        if (u < 0 || t > LAST + 1.1) return;
        double over = t - LAST, grow = outCubic(u / 0.5), r, h, left = 1;
        if (over < 0) {
            r = kt * 1.05 * (0.55 + 0.45 * grow) * (1 + 0.04 * Math.sin(Math.floor(t * 20) * 2.1));
            h = kt * lerp(0.7, 7.5, smooth((u - 0.08) / 0.55));
        } else {
            // after the last shock it drops to a fifth, then to a line
            r = kt * 1.05 * keyed(new double[][]{{0, 0.8}, {0.08, 0.22}, {0.21, 0.09}, {0.6, 0.05}, {0.85, 0.02}}, over);
            h = kt * 9;
            left = quarter((1.1 - over) / 0.3);
        }
        // its texels stay square, up to 40 steps of it
        double step = Math.max(h / 40, Math.max(r, kt * 0.25) * 0.40);
        int n = Math.max(3, (int) Math.round(h / step));
        double[][] at = line(new double[]{b.x(), b.y() + 0.03, b.z()}, new double[]{b.x(), b.y() + h, b.z()}, n);
        // its top is closed while it swells
        double close = over < 0 ? 1 - smooth((u - 0.35) / 0.3) : 0;
        Wide w = (i, x, g) -> {
            double k = (double) i / n, d = k * h / Math.max(1e-6, r);
            double shape = over >= 0 ? 1 : keyed(SHAPE, k * h / (kt * 7.5));
            return r * shape * lerp(1, Math.sqrt(clamp01((1 - k) * h / r * 1.6)), close) * (over >= 0 ? 1 : Math.min(1, 0.25 + Math.sqrt(d) * 1.1));
        };
        double spin = Math.floor(t * 30) * 0.05;
        tube(p, at, (i, x, g) -> w.at(i, x, g) * 0.66, BEAM_CORE, t * 170, spin, argb(WHITE, left), NEAR);
        tube(p, at, w, BEAM, t * 110, -spin, argb(WHITE, left), NEAR);
        if (over >= 0) return;
        // the light about it, and the ribbons whirling round it
        p.lightOn(b, 0.2, kt * 1.5, YELLOW, 0.5 * quarter(u / 0.2));
        for (int i = 0; i < 7; i++) {
            double c = u / 0.8 - i / 7.0, k = c - Math.floor(c);
            if (c < 0) continue;
            long gen = (long) Math.floor(c) * 16 + i;
            double high = kt * (0.25 + 0.5 * hash(s.seed + 731, gen) + 2.6 * k), out = r * (1.10 + 0.55 * k), span = 2.2 + 1.2 * hash(s.seed + 732, gen);
            ribbon(p, b, high, out, 2 * Math.PI * hash(s.seed + 733, gen) + t * 7, span, kt * 0.26 * Math.sin(Math.PI * Math.min(1, 0.15 + k)), kt * 0.8, i % 3 == 2 ? CYAN_RIBBON : GOLD_RIBBON, t, argb(WHITE, quarter(2.2 * (1 - k))));
        }
        for (int i = 0; i < 18; i++) {
            double c = u / 0.6 - hash(s.seed + 741, i), k = c - Math.floor(c);
            if (c < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + 742, (long) Math.floor(c) * 32 + i) + 3 * k, d = r * (1.15 + 0.6 * k);
            p.spin(SHARD, new double[]{b.x() + Math.cos(az) * d, b.y() + kt * (0.2 + 4.2 * k), b.z() + Math.sin(az) * d}, kt * 0.13 * (3 - Math.floor(k * 3)) / 3, Math.floor(az * 4 + k * 8) * 0.4,
                    argb(i % 3 == 0 ? CYAN : i % 3 == 1 ? YELLOW : GOLD, 1), false);
        }
    }

    /** A ribbon whirling round the column, high over its foot and out from its middle, rising along its span, half wide. */
    static void ribbon(Painter p, Body b, double high, double out, double g0, double span, double half, double rise, int strip, double t, int argb) {
        int n = 16;
        double[][] a = new double[n + 1][], c = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double k = (double) i / n, w = half * Math.sin(Math.PI * Math.pow(k, 0.6)), g = g0 + span * k, d = out * (1 + 0.25 * (1 - k)), y = b.y() + high + rise * (k - 0.5);
            a[i] = new double[]{b.x() + Math.cos(g) * d, y + w, b.z() + Math.sin(g) * d};
            c[i] = new double[]{b.x() + Math.cos(g) * (d + w * 0.4), Math.max(b.y() + 0.05, y - w), b.z() + Math.sin(g) * (d + w * 0.4)};
        }
        band(p, a, c, strip, 16, 12, t * 60, argb, false);
    }
}
