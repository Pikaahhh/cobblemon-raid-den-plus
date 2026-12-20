package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Quake, timed from Sword's eg771_shock.bseq (frame numbers at 60 a second). Power gathers at the user from 0 (sound at 24), its
 * stamp throws up dust at 29 and 54 and rock at 49, and a wave of rock runs over the ground from 59, reaching the target at 151.
 * Rock bursts up there at 199, lit pink from inside, blasts go off at 211 to 234, the shock sound plays at 276 and a ring of dust
 * and rock runs out over the field at 324.
 * <p>The stamp and the burst both throw up big rolling clouds of dust and a column of dust, as in Sword.
 * <p>The dust is olive khaki and the rock olive brown. White and gold light shoots up out of the stamp, the rock wave carries a
 * magenta glow, and the lumps flying in the blasts are dark maroon brown, with orange embers drifting up after them.
 */
final class MoveQuake extends MaxMoveFx.Move {
    static final double STAMP = 29 / 60.0, WAVE_AT = 59 / 60.0, ARRIVES = 151 / 60.0, PILLARS = 199 / 60.0, BLAST = 211 / 60.0, LAST = 324 / 60.0;
    private static final int DUST = 0x9C9250, DARKDUST = 0x625A2C, ROCKY = 0xFF8A7A48, DARKROCK = 0xFF5A4038, PINK = 0xFF3C9C, GOLD = 0xFFD070,
            EMBER = 0xFFA030;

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
                MaxMoveCam.shot(0, WAVE_AT, MaxMoveCam.USER, MaxMoveCam.pose(-6, 1.25, 0.3, 0.5, 60), MaxMoveCam.pose(-4, 1.15, 0.3, 0.5, 60)),
                MaxMoveCam.shot(WAVE_AT, ARRIVES, MaxMoveCam.USER, MaxMoveCam.pose(62, 1.4, 0.15, 0.25, 62, 0.45), MaxMoveCam.pose(58, 1.5, 0.15, 0.25, 62, 0.65)),
                MaxMoveCam.shot(ARRIVES, BLAST, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 3.8, 0.6, 0.8, 60), MaxMoveCam.pose(22, 3.5, 0.55, 0.9, 60)),
                MaxMoveCam.shot(BLAST, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 2.9, 0.3, 1.2, 62), MaxMoveCam.pose(10, 3.4, 0.4, 1.4, 62)),
                MaxMoveCam.shot(LAST, 7.0, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.5, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.9, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        double[] feet = {u.x(), u.y(), u.z()};
        // the stamp: dust billowing out round its feet, rock thrown up
        if (t >= STAMP) {
            double since = t - STAMP;
            burst(s, p, new double[]{u.x(), u.y() + ku * 0.08, u.z()}, ku * 1.6, -ku * 0.2, 24, since, 1.6, PUFF, ku * 0.16, new int[]{DUST, DARKDUST}, false, 901);
            billows(s, p, u, ku, since, 905);
            // white and gold rays shooting up out of the stamp, kept off the camera
            double rays = window(t, STAMP - 0.1, STAMP + 0.4, 0.02, 0.2);
            for (int i = 0; i < 6 && rays > 0; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 991, i)) / 6, r0 = u.w() * 0.6;
                double[] a = {u.x() + Math.cos(az) * r0, u.y() + ku * 0.1, u.z() + Math.sin(az) * r0};
                double[] b = {a[0] + Math.cos(az) * ku * 0.5, a[1] + ku * 1.1, a[2] + Math.sin(az) * ku * 0.5};
                p.ribbon(STREAK, a, b, ku * 0.025, argb(i % 2 == 0 ? 0xFFFFFF : GOLD, 0.9 * rays * p.nearFade(lerp(a, b, 0.5))), true);
            }
            if (since < 0.7) p.flat(SHOCK, new double[]{u.x(), u.y() + 0.05, u.z()}, ku * (0.4 + 1.1 * outCubic(since / 0.7)), 0, argb(DUST, 0.7 * (1 - since / 0.7)), true);
                for (int i = 0; i < 10 && since < 1.0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 902, i), v = ku * (0.2 + 0.25 * hash(s.seed + 903, i)), up = ku * (1.2 + 0.8 * hash(s.seed + 904, i));
                double y = up * since - 0.5 * ku * 4 * since * since;
                if (y < 0 && since > 0.3) continue;
                double r = u.w() * 0.5 + v * since;
                double h = ku * (0.05 + 0.04 * hash(s.seed + 905, i));
                p.block(ROCK, new double[]{u.x() + Math.cos(az) * r, u.y() + Math.max(0, y) + h, u.z() + Math.sin(az) * r}, h, h, h, since * 3 + i, since * 2, ROCKY);
            }
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the rock wave: blocks of rock jutting up out of the ground along the way to the target and sinking back after it, dust behind
        if (t >= WAVE_AT && t < PILLARS + 0.4) {
            double reach = smooth((t - WAVE_AT) / (ARRIVES - WAVE_AT));
            double[] from = s.atFront(0, 0.2, 0), to = b0.feet();
            from[1] = u.y();
            double len = len(sub(to, from)), step = Math.max(0.6, Math.min(ku, kt0) * 0.35);
            int n = (int) Math.max(4, len / step);
            for (int i = 0; i < n; i++) {
                double k = (i + 0.5) / n, behind = reach - k;
                if (behind < 0 || behind > 0.35) continue;
                double rise = behind < 0.08 ? behind / 0.08 : 1 - (behind - 0.08) / 0.27;
                double size = Math.min(lerp(ku * 0.12, kt0 * 0.3, k), ku * 0.12 + s.dist * 0.03);
                double[] at = lerp(from, to, k);
                double jx = (hash(s.seed + 911, i) - 0.5) * size * 2;
                at = add(at, mul(s.side, jx));
                at[1] += size * (rise * 1.4 - 0.4);
                p.block(ROCK, at, size, size * (0.8 + 0.6 * rise), size, i * 0.7, 0.3 * (hash(s.seed + 912, i) - 0.5), ROCKY);
                if (rise > 0.5) p.sprite(PUFF, add(at, new double[]{0, size, 0}), size * 1.4, argb(DUST, 0.6 * rise), false);
                // a magenta glow running in the wave
                if (rise > 0.6) p.pillar(STREAK, new double[]{at[0], u.y(), at[2]}, size * 0.4, size * 2.4, argb(PINK, 0.5 * quarter(rise)), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** Great billows of dust from a stamp or a burst at b (k its size), since seconds ago: a ring of big clouds rolling out over the
     *  ground, slowing, and clouds going up out of the middle, all fading in quarters. */
    private static void billows(Scene s, Painter p, Body b, double k, double since, long salt) {
        if (since < 0 || since > 1.7) return;
        double gone = 1 - smooth((since - 0.8) / 0.8);
        for (int i = 0; i < 14; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + salt, i)) / 14, r = b.w() * 0.5 + k * (0.3 + 1.5 * outCubic(since / 1.4)) * (0.8 + 0.4 * hash(s.seed + salt + 1, i));
            double size = k * (0.35 + 0.35 * outCubic(since / 0.8)) * (0.8 + 0.4 * hash(s.seed + salt + 2, i));
            double[] at = {b.x() + Math.cos(az) * r, b.y() + size * 0.55, b.z() + Math.sin(az) * r};
            p.spin(PUFF, at, size, az + since * 0.8, argb(i % 3 == 0 ? DARKDUST : DUST, 0.9 * quarter(gone)), false);
        }
        for (int i = 0; i < 6; i++) {
            double up = k * (0.3 + 1.1 * outCubic(since / 1.2)) * (0.6 + 0.6 * hash(s.seed + salt + 3, i)), az = 2 * Math.PI * hash(s.seed + salt + 4, i);
            double[] at = {b.x() + Math.cos(az) * k * 0.4, b.y() + up, b.z() + Math.sin(az) * k * 0.4};
            p.spin(PUFF, at, k * (0.4 + 0.3 * outCubic(since / 1.0)), az - since, argb(i % 2 == 0 ? DUST : DARKDUST, 0.85 * quarter(gone)), false);
        }
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // it arrives: rock heaped round it, cracks lit pink, then pillars of rock bursting up lit from inside
        double heap = window(t, ARRIVES, LAST, 0.15, 0.4);
        if (heap > 0) {
            p.flat(CRACK, feet, kt * (0.8 + 0.8 * outCubic((t - ARRIVES) / 0.6)), 0.7, argb(PINK, 0.85 * heap), true);
            for (int i = 0; i < 9; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 921, i)) / 9, d = kt * (0.6 + 0.5 * hash(s.seed + 922, i));
                double up = t >= PILLARS ? outCubic((t - PILLARS) / 0.25) : 0;
                double h = kt * (0.25 + (0.5 + 0.6 * hash(s.seed + 923, i)) * up);
                double[] c = {b.x() + Math.cos(az) * d, b.y() + h - kt * 0.1, b.z() + Math.sin(az) * d};
                double w = kt * (0.18 + 0.08 * hash(s.seed + 924, i));
                p.block(ROCK, c, w, h, w, az, 0.25 * (hash(s.seed + 925, i) - 0.5), ROCKY);
                if (up > 0) p.pillar(STREAK, new double[]{c[0], b.y(), c[2]}, w * 0.6, h * 2.2, argb(PINK, 0.55 * heap), true);
            }
            p.lightOn(b, 0.2, kt * 0.7, PINK, 0.5 * heap);
        }
        billows(s, p, b, kt, t - PILLARS, 961);
        // the blasts: a flash, great lumps of rock flying, dust
        if (t >= BLAST) {
            double since = t - BLAST;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.3, GOLD, flash);
            for (int k = 0; k < 4; k++) {
                double at = new double[]{211, 224, 229, 234}[k] / 60.0, sk = t - at;
                if (sk < 0 || sk > 1.6) continue;
                for (int i = 0; i < 5; i++) {
                    double az = 2 * Math.PI * hash(s.seed + 931 + k, i), v = kt * (1.6 + 1.2 * hash(s.seed + 932 + k, i)), up = kt * (3 + 2 * hash(s.seed + 933 + k, i));
                    double y = up * sk - 0.5 * kt * 7 * sk * sk;
                    if (y < -0.2 && sk > 0.3) continue;
                    double h = kt * (0.14 + 0.1 * hash(s.seed + 934 + k, i));
                    p.block(ROCK, new double[]{b.x() + Math.cos(az) * v * sk, b.y() + Math.max(0, y) + h, b.z() + Math.sin(az) * v * sk}, h, h, h, sk * 3 + i, sk * 2, DARKROCK);
                }
                burst(s, p, b.at(0.3), kt * 2.4, -kt * 0.3, 8, sk, 1.4, PUFF, kt * 0.4, new int[]{DUST, DARKDUST}, false, 941 + k);
            }
            // orange embers drifting up after the blasts
            rising(s, p, b.feet(), kt * 1.6, kt * 2.5, 16, 1.0, t, BLAST, LAST, SPARK, kt * 0.04, new int[]{EMBER, GOLD}, 971);
        }
        // the shock: the ground's ring running out over the field, dust and rock
        shock(s, p, t - LAST, DUST, GOLD, 3.8);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.6 * outCubic(Math.min(1, u / 1.1))), gone = 1 - smooth((u - 0.9) / 0.6);
            for (int i = 0; i < 26 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 951, i)) / 26;
                double[] at = {b.x() + Math.cos(az) * reach, b.y() + kt * 0.15, b.z() + Math.sin(az) * reach};
                p.spin(PUFF, at, kt * 0.35, az, argb(i % 2 == 0 ? DUST : DARKDUST, 0.8 * quarter(gone)), false);
            }
            p.flat(DISC, feet, reach * 0.4, 0, argb(0x3A2A18, 0.5 * quarter(gone)), false);
        }
    }
}
