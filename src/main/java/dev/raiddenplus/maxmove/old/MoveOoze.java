package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Ooze, timed from Sword's eg764_shock.bseq (frame numbers at 60 a second). Bubbles rise round the user from 6 (sound at 28) and
 * poison spreads from its feet at 31. Pools open round the target at 97, 107 and 117 with spikes bursting up at 112 and 127, the
 * great spire rises at 167 and bursts at 186, the shock sound plays at 260 and the poison's glow runs out over the field at 289.
 * <p>The sludge moves in its textures (MaxMoveFx.ANIMS): the pools' surface drifts (SLUDGE, drawn dark and again as a faint glow),
 * the lumps wobble (BLOBS), a flow runs up the crystals (POISON), the splash round the spire runs up (WAVE), bubbles burst at the
 * top of their rise (POP) and the spire's burst throws splats of sludge that break into drops (GOO).
 * <p>The poison is violet going blue in its pools and its crystals are a pale see-through lavender with a violet glow; only the
 * splashes are pink. The sheet of poison from the user's feet spreads wider than it, and the spikes stand tall and far out from the
 * target, rising out of their pools. Before the spire a pink light swells on the ground at the target and a white crown of splash
 * bursts up. The spire is a broad pale crystal tower wider than the target with pink and lilac splash round its foot, and its burst
 * throws pink and lilac sludge.
 */
final class MoveOoze extends MaxMoveFx.Move {
    static final double BUBBLES = 6 / 60.0, GROUND = 31 / 60.0, POOL1 = 97 / 60.0, PILLAR1 = 112 / 60.0, PILLAR2 = 127 / 60.0, SPIRE = 167 / 60.0, BURST = 186 / 60.0,
            LAST = 289 / 60.0;
    private static final int PURPLE = 0x8A52F0, MAGENTA = 0xFF5AD8, LILAC = 0xD8B8FF, DARK = 0x34187A, WHITE = 0xFFFFFF, CRYSTAL = 0xDCD0FF, BLUSH = 0xFFB8F0;
    private static final int[] TOXIC = {PURPLE, LILAC}, SPLASH = {MAGENTA, LILAC, BLUSH};

    MoveOoze() {
        super("maxooze", "Max Ooze", 764, 5.9);
    }

    @Override
    public double launch() {
        return GROUND;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("bubbles at the user", BUBBLES), new Beat("poison spreads from its feet", GROUND), new Beat("pools open round the target", POOL1),
                new Beat("spikes burst up", PILLAR1), new Beat("hit: the great spire", SPIRE), new Beat("its burst", BURST), new Beat("shock: poison over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("ooze", 28 / 60.0, Cue.ALWAYS), new Cue("ooze_shock", 260 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 0.95, MaxMoveCam.USER, MaxMoveCam.pose(-10, 1.55, 0.3, 0.5, 58), MaxMoveCam.pose(-6, 1.35, 0.32, 0.55, 56)),
                MaxMoveCam.shot(0.95, POOL1, MaxMoveCam.USER, MaxMoveCam.pose(-42, 1.3, 0.1, 0.2, 62), MaxMoveCam.pose(-50, 1.4, 0.12, 0.22, 62)),
                MaxMoveCam.shot(POOL1, SPIRE, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 4.0, 0.3, 0.5, 60), MaxMoveCam.pose(22, 3.7, 0.3, 0.6, 60)),
                MaxMoveCam.shot(SPIRE, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(15, 3.3, 0.35, 1.5, 62), MaxMoveCam.pose(10, 3.7, 0.4, 1.7, 62)),
                MaxMoveCam.shot(LAST, 5.9, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // bubbles going up round the user
        rising(s, p, u.feet(), u.w() * 0.7, u.h() * 1.1, 26, 0.9, t, BUBBLES, POOL1, BUBBLE, 0.04 * ku, TOXIC, 501);
        // the poison spreading from its feet: a pool and blobs, bubbles popping in it
        double pool = window(t, GROUND, SPIRE + 0.5, 0.1, 0.5);
        if (pool > 0) {
            double grow = outCubic((t - GROUND) / 0.8);
            double[] feet = {u.x(), u.y() + 0.05, u.z()};
            // the sheet of poison runs out well past the user's sides
            sludge(p, feet, (u.w() * 0.8 + ku * 0.75) * grow, 0, pool);
            for (int i = 0; i < 10; i++) {
                double az = 2 * Math.PI * hash(s.seed + 511, i), d = (u.w() * 0.6 + ku * 0.7 * hash(s.seed + 512, i)) * grow;
                p.phase = hash(s.seed + 513, i);
                p.flat(BLOBS, new double[]{u.x() + Math.cos(az) * d, u.y() + 0.07, u.z() + Math.sin(az) * d}, ku * 0.15, az, argb(i % 2 == 0 ? PURPLE : LILAC, 0.85 * pool), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        double fade = 1 - smooth((t - LAST + 0.1) / 0.4);
        // pools of poison opening round it, spikes bursting up out of them
        for (int k = 0; k < 5 && fade > 0; k++) {
            double open = POOL1 + 0.17 * (k % 3), pillar = k % 2 == 0 ? PILLAR1 : PILLAR2;
            if (t < open) continue;
            // the pools and spikes stand well out from the target, the spikes tall pale crystal
            double az = 2 * Math.PI * (k + 0.3 * hash(s.seed + 521, k)) / 5, d = kt * (1.5 + 0.6 * hash(s.seed + 522, k));
            double[] spot = {b.x() + Math.cos(az) * d, b.y() + 0.06, b.z() + Math.sin(az) * d};
            p.phase = hash(s.seed + 524, k);
            sludge(p, spot, kt * 0.45 * outCubic((t - open) / 0.3), az, fade);
            p.flat(BLOBS, spot, kt * 0.5 * outCubic((t - open) / 0.3), az, argb(LILAC, 0.7 * fade), true);
            if (t >= pillar) {
                double h = kt * (1.6 + 0.8 * hash(s.seed + 523, k)) * outCubic((t - pillar) / 0.25);
                p.pillar(POISON, spot, kt * 0.38, h, argb(CRYSTAL, 0.85 * quarter(fade)), false);
                p.pillar(POISON, spot, kt * 0.41, h, argb(PURPLE, 0.35 * quarter(fade)), true);
            }
        }
        // before the spire: a pink light swelling on the ground at it, then a white crown of splash bursting up there
        double swell = window(t, SPIRE - 0.45, SPIRE + 0.1, 0.3, 0.1);
        if (swell > 0) p.lightOn(b, 0.1, kt * (0.4 + 0.4 * smooth((t - SPIRE + 0.45) / 0.45)), BLUSH, swell);
        double crown = window(t, SPIRE - 0.2, SPIRE + 0.2, 0.05, 0.15);
        for (int i = 0; i < 7 && crown > 0; i++) {
            double az = 2 * Math.PI * (i + 0.3 * hash(s.seed + 535, i)) / 7, d = kt * 0.35;
            p.phase = hash(s.seed + 536, i);
            p.pillar(WAVE, new double[]{b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d}, kt * 0.3, kt * 0.8 * outCubic((t - SPIRE + 0.2) / 0.15), argb(WHITE, 0.8 * crown), true);
        }
        // the great spire at it: a broad tower of pale crystal, pink and lilac splashes round its foot, bubbles, then its burst
        if (t >= SPIRE) {
            double since = t - SPIRE, grow = outCubic(since / 0.35);
            if (fade > 0) {
                p.pillar(POISON, feet, kt * 1.2, kt * 3.8 * grow, argb(CRYSTAL, 0.85 * quarter(fade)), false);
                p.pillar(POISON, feet, kt * 1.3, kt * 3.9 * grow, argb(PURPLE, 0.4 * quarter(fade)), true);
                p.pillar(STREAK, feet, kt * 0.4, kt * 4.4 * grow, argb(WHITE, 0.5 * quarter(fade)), true);
                for (int i = 0; i < 10; i++) {
                    double az = 2 * Math.PI * i / 10 + 0.2, d = kt * 1.1;
                    double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                    p.phase = hash(s.seed + 533, i);
                    p.pillar(WAVE, base, kt * 0.4, kt * (0.7 + 0.4 * hash(s.seed + 531, i)) * grow, argb(i % 2 == 0 ? MAGENTA : LILAC, 0.55 * quarter(fade)), true);
                }
                rising(s, p, feet, kt * 1.2, kt * 3, 30, 0.8, t, SPIRE, LAST, BUBBLE, kt * 0.07, SPLASH, 532);
            }
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.1, LILAC, flash);
            if (t >= BURST) {
                burst(s, p, b.at(0.5), kt * 3.6, kt * 4, 30, t - BURST, 1.3, BLOBS, kt * 0.16, SPLASH, true, 541);
                splats(s, p, b, t - BURST, kt);
            }
        }
        // the shock: the poison's glow running out over the field
        shock(s, p, t - LAST, PURPLE, MAGENTA, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.7) / 0.5);
            for (int i = 0; i < 20 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 551, i), d = reach * (0.3 + 0.7 * hash(s.seed + 552, i));
                p.phase = hash(s.seed + 553, i);
                p.flat(BLOBS, new double[]{b.x() + Math.cos(az) * d, b.y() + 0.06, b.z() + Math.sin(az) * d}, kt * 0.3, az, argb(i % 2 == 0 ? MAGENTA : LILAC, 0.7 * quarter(gone)), true);
            }
        }
    }

    /** A pool of sludge on the ground: SLUDGE drawn dark (blended), then again faintly as light so its surface shows. */
    private static void sludge(Painter p, double[] at, double half, double turn, double a) {
        p.flat(SLUDGE, at, half, turn, argb(DARK, 0.8 * a), false);
        p.flat(SLUDGE, new double[]{at[0], at[1] + 0.005, at[2]}, half, turn, argb(PURPLE, 0.35 * quarter(a)), true);
    }

    /** Splats of sludge thrown off the spire's burst, breaking into drops (GOO, played once over 0.8 s), each a beat after the last. */
    private static void splats(Scene s, Painter p, Body b, double since, double kt) {
        for (int i = 0; i < 5; i++) {
            double u = (since - 0.06 * i) / 0.8;
            if (u < 0 || u >= 1) continue;
            double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 561, i)) / 5, d = kt * (0.6 + 0.8 * u);
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (1.4 + 1.6 * hash(s.seed + 562, i)) - kt * 1.2 * u * u, b.z() + Math.sin(az) * d};
            p.sprite(p.once(GOO, u), at, kt * (0.38 + 0.16 * hash(s.seed + 563, i)), argb(i % 2 == 0 ? MAGENTA : LILAC, 0.9), true);
        }
    }
}
