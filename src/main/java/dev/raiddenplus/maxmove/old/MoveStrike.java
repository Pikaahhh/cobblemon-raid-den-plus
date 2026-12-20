package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Strike, timed from Sword's eg760_shock.bseq (frame numbers at 60 a second). The charge and sound start at 6 with a crackling
 * aura at 11, the stamp sends pale spikes of light out over the ground at 31, the ground at the target cracks with pink lightning at
 * 117, a golden orb bursts out at 185, a column of yellow and cyan shards rises at 210 and a ring of sparks runs out over the field
 * at 289.
 * <p>The aura's bolts are yellow, a few cyan. The stamp throws up thin white spikes first, then cyan crystals (ICE) standing round
 * its feet, with a pink glow running out under it. At the target the ground cracks dark first and the pink lightning runs along the
 * cracks after, with thin white spikes of light flickering up along them. The orb is gold with a cyan edge, and a thick yellow beam
 * runs up through the shard column.
 */
final class MoveStrike extends MaxMoveFx.Move {
    static final double AURA = 11 / 60.0, STAMP = 31 / 60.0, GROUND = 117 / 60.0, ORB = 185 / 60.0, SHARDS = 210 / 60.0, LAST = 289 / 60.0;
    private static final int YELLOW = 0xFFE040, CYAN = 0x70E8FF, PINK = 0xFF78D8, WHITE = 0xFFFFFF, PALE = 0xE0F8FF;
    private static final int[] SPARKS = {YELLOW, CYAN, PINK, WHITE};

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
                new Beat("hit: the orb bursts out", ORB), new Beat("the shard column", SHARDS), new Beat("shock", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("strike_shock", 6 / 60.0, Cue.HIT), new Cue("strike", 6 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, STAMP, MaxMoveCam.USER, MaxMoveCam.pose(-22, 0.85, 0.1, 0.5, 58), MaxMoveCam.pose(-12, 0.78, 0.12, 0.56, 56)),
                MaxMoveCam.shot(STAMP, GROUND, MaxMoveCam.USER, MaxMoveCam.pose(-30, 1.55, 0.06, 0.42, 62), MaxMoveCam.pose(-36, 1.8, 0.08, 0.45, 62)),
                MaxMoveCam.shot(GROUND, ORB, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 2.0, 2.2, 0, 56), MaxMoveCam.pose(32, 1.75, 2.0, 0, 54)),
                MaxMoveCam.shot(ORB, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(10, 2.6, 0.35, 1.0, 58), MaxMoveCam.pose(6, 3.1, 0.4, 1.45, 60)),
                MaxMoveCam.shot(LAST, 6.3, MaxMoveCam.TARGET, MaxMoveCam.pose(100, 2.6, 3.6, 0.2, 64), MaxMoveCam.pose(106, 3.0, 4.0, 0.2, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // the aura: short bolts crackling over the user's body, each a few frames, yellow, cyan and pink
        double aura = window(t, AURA, GROUND + 0.2, 0.15, 0.3);
        if (aura > 0) {
            int step = (int) Math.floor(t / 0.07);
            for (int i = 0; i < 14; i++) {
                long id = step * 31L + i;
                double az = 2 * Math.PI * hash(s.seed + 5, id), up = 0.1 + 0.85 * hash(s.seed + 6, id), r = u.w() * 0.5 + 0.08 * ku;
                double[] a = {u.x() + Math.cos(az) * r, u.y() + u.h() * up, u.z() + Math.sin(az) * r};
                double[] b = add(a, new double[]{(hash(s.seed + 7, id) - 0.5) * 0.5 * ku, (hash(s.seed + 8, id) - 0.3) * 0.4 * ku, (hash(s.seed + 9, id) - 0.5) * 0.5 * ku});
                p.ribbon(BOLT, a, b, 0.1 * ku, argb(i % 4 == 3 ? CYAN : YELLOW, aura), true);
            }
        }
        // the stamp: pale spikes of light bursting up from the ground round its feet in waves, a ring running out
        if (t >= STAMP && t < GROUND + 0.3) {
            double since = t - STAMP;
            double fade = 1 - smooth((t - GROUND + 0.1) / 0.4);
            for (int i = 0; i < 44; i++) {
                double born = 1.1 * hash(s.seed + 11, i), age = (since - born) / 0.45;
                if (age < 0 || age >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 12, i), d = ku * (0.25 + 1.1 * hash(s.seed + 13, i)) * (0.6 + 0.4 * age);
                double[] base = {u.x() + Math.cos(az) * d, u.y(), u.z() + Math.sin(az) * d};
                double h = ku * (0.25 + 0.4 * hash(s.seed + 14, i)) * (age < 0.3 ? age / 0.3 : 1);
                // thin white spikes of light first, then cyan crystals standing round its feet
                if (born < 0.45) p.pillar(STREAK, base, ku * 0.035, h, argb(PALE, 0.9 * quarter((1 - age) * fade)), true);
                else p.pillar(ICE, base, ku * 0.06, h, argb(CYAN, 0.8 * quarter((1 - age) * fade)), true);
            }
            double ring = since / 0.6;
            if (ring < 1) p.flat(SHOCK, new double[]{u.x(), u.y() + 0.05, u.z()}, ku * (0.3 + 1.4 * outCubic(ring)), 0, argb(PINK, 0.75 * (1 - ring)), true);
            burst(s, p, new double[]{u.x(), u.y() + 0.1 * ku, u.z()}, ku * 2.2, ku * 2, 16, since, 0.7, SPARK, 0.04 * ku, SPARKS, true, 15);
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // the ground cracking under the target, dark first, then pink lightning running along the cracks towards it
        double crack = window(t, GROUND, SHARDS + 0.9, 0.2, 0.5);
        if (crack > 0) {
            double grow = outCubic((t - GROUND) / 0.9);
            p.flat(CRACK, feet, kt * (0.4 + 1.8 * grow), 0.4, argb(0x2A2050, 0.7 * crack), false);
            double zap = window(t, GROUND + 0.25, SHARDS + 0.9, 0.15, 0.5);
            if (zap > 0) {
                p.flat(CRACK, new double[]{feet[0], feet[1] + 0.005, feet[2]}, kt * (0.4 + 1.8 * grow), 0.4, argb(PINK, 0.6 * zap), true);
                int step = (int) Math.floor(t / 0.06);
                for (int i = 0; i < 6; i++) {
                    double az = 2 * Math.PI * (i + hash(s.seed + 21, i)) / 6, d = kt * (0.4 + 1.6 * grow);
                    double[] a = {b.x() + Math.cos(az) * d, b.y() + 0.07, b.z() + Math.sin(az) * d};
                    double[] m = {b.x() + Math.cos(az + 0.3 * (hash(s.seed + 22, step + i) - 0.5)) * d * 0.5, b.y() + 0.07, b.z() + Math.sin(az + 0.3 * (hash(s.seed + 23, step + i) - 0.5)) * d * 0.5};
                    p.ribbon(BOLT, a, m, 0.06 * kt, argb(i % 2 == 0 ? PINK : WHITE, 0.85 * zap), true);
                    p.ribbon(BOLT, m, feet, 0.05 * kt, argb(PINK, 0.85 * zap), true);
                }
                // thin white spikes of light flickering up along the cracks
                for (int i = 0; i < 12; i++) {
                    double born = GROUND + 0.4 + 0.6 * hash(s.seed + 24, i), age = (t - born) / 0.3;
                    if (age < 0 || age >= 1) continue;
                    double az = 2 * Math.PI * ((i % 6) + hash(s.seed + 21, i % 6)) / 6, d = kt * (0.3 + 1.4 * grow * hash(s.seed + 25, i));
                    double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                    p.pillar(STREAK, base, kt * 0.04, kt * (0.25 + 0.3 * hash(s.seed + 26, i)), argb(WHITE, 0.8 * quarter((1 - age) * zap)), true);
                }
            }
        }
        // the orb: gold, coming up out of the ground and bursting
        if (t >= ORB && t < SHARDS + 0.25) {
            double u = (t - ORB) / (SHARDS - ORB);
            double[] at = {b.x(), b.y() + kt * (0.1 + 0.45 * smooth(u)), b.z()};
            double r = kt * (0.5 + 0.4 * smooth(u)) * (u > 1 ? 1 + 2 * (u - 1) : 1);
            double a = u > 1 ? 1 - (u - 1) * 3 : 1;
            p.sprite(DISC, at, r, argb(YELLOW, 0.95 * quarter(a)), false);
            p.sprite(FIREBALL, at, r * 0.95, argb(0xFFF4B0, 0.7 * quarter(a)), true);
            p.spin(RING, at, r * 1.05, t * 2, argb(CYAN, 0.6 * quarter(a)), true);
            p.light(at, r * 1.7, YELLOW, a * 0.75);
        }
        // the column of shards going up, yellow and cyan, beams of light out of it
        if (t >= SHARDS) {
            double since = t - SHARDS, fade = 1 - smooth((since - 0.8) / 0.5);
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.45, kt * 1.9, WHITE, flash);
            if (fade > 0) {
                // a thick yellow beam up through the shards
                p.pillar(STREAK, feet, kt * 0.45, kt * 4.5 * outCubic(since / 0.2), argb(YELLOW, 0.6 * quarter(fade)), true);
                for (int i = 0; i < 34; i++) {
                    double life = 0.55 + 0.3 * hash(s.seed + 31, i), age = (since - 0.03 * (i % 12)) / life;
                    if (age < 0) continue;
                    age = age % 1;
                    double az = 2 * Math.PI * hash(s.seed + 32, i), rr = kt * (0.15 + 0.5 * hash(s.seed + 33, i)) * (1 + 0.6 * age);
                    double[] at = {b.x() + Math.cos(az) * rr, b.y() + kt * 3.6 * outCubic(age), b.z() + Math.sin(az) * rr};
                    p.spin(SHARD, at, kt * (0.16 + 0.12 * hash(s.seed + 34, i)) * (1 - 0.4 * age), az + age * 3, argb(i % 2 == 0 ? YELLOW : CYAN, 0.95 * quarter(fade * (1 - age * 0.5))), true);
                }
                for (int i = 0; i < 7; i++) {
                    double az = 2 * Math.PI * (i + hash(s.seed + 35, i)) / 7;
                    double[] from = b.at(0.2), to = add(from, new double[]{Math.cos(az) * kt * 1.4, kt * (2.2 + hash(s.seed + 36, i)), Math.sin(az) * kt * 1.4});
                    p.ribbon(STREAK, from, lerp(from, to, outCubic(since / 0.3)), kt * 0.1, argb(i % 2 == 0 ? CYAN : YELLOW, 0.6 * quarter(fade)), true);
                }
            }
        }
        // the shock: the ring of cyan and pink over the field, a thin light up the middle
        shock(s, p, t - LAST, CYAN, PINK, 3.6);
        double beam = s.hit ? window(t, LAST, LAST + 0.8, 0.05, 0.4) : 0;
        if (beam > 0) p.pillar(STREAK, feet, kt * 0.12, kt * 6.5, argb(YELLOW, 0.8 * beam), true);
    }
}
