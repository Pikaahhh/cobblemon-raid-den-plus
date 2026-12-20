package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;

/**
 * Max Darkness, timed from Sword's eg772.bseq (frame numbers at 60 a second; this move has no shock stage or shock sound). Two white
 * rings flash at the user's front at 6 with black spiky splotches popping round it in red crackles (sound at 10). A see-through red
 * and pink worm with magenta lights along it snakes over the ground at 41 and coils round the target at 87, a black dome closes over
 * it at 122 with blue lightning over and in it and a red rim at its foot, and it bursts at 151. Everything is gone by about 3.9 s.
 */
final class MoveDarkness extends MaxMoveFx.Move {
    static final double SMOKE = 6 / 60.0, WORM = 41 / 60.0, COIL = 87 / 60.0, DOME = 122 / 60.0, BURST = 151 / 60.0, GONE = 3.9;
    private static final int BLACK = 0x120814, DARK = 0x2A0E2E, RED = 0xFF2A4A, CRIMSON = 0xC0183A, PINK = 0xFF6AB0, BLUE = 0x3C7CFF, ICEBLUE = 0x9CD8FF,
            MAGENTA = 0xFF40C0, WHITE = 0xFFFFFF;

    MoveDarkness() {
        super("maxdarkness", "Max Darkness", 772, 4.0);
    }

    @Override
    public double launch() {
        return WORM;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("black smoke pours off the user", SMOKE), new Beat("the dark worm snakes out", WORM), new Beat("it coils round the target", COIL),
                new Beat("hit: the dark dome", DOME), new Beat("its burst", BURST), new Beat("gone", GONE)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("darkness", 10 / 60.0, Cue.ALWAYS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, WORM + 0.1, MaxMoveCam.USER, MaxMoveCam.pose(-10, 1.3, 0.45, 0.6, 60), MaxMoveCam.pose(-6, 1.2, 0.45, 0.6, 60)),
                MaxMoveCam.shot(WORM + 0.1, COIL + 0.1, MaxMoveCam.USER, MaxMoveCam.pose(-60, 1.4, 0.12, 0.2, 64, 0.45), MaxMoveCam.pose(-55, 1.5, 0.12, 0.2, 64, 0.7)),
                MaxMoveCam.shot(COIL + 0.1, BURST, MaxMoveCam.TARGET, MaxMoveCam.pose(20, 3.8, 0.35, 0.6, 62), MaxMoveCam.pose(16, 3.5, 0.35, 0.6, 62)),
                MaxMoveCam.shot(BURST, 4.0, MaxMoveCam.TARGET, MaxMoveCam.pose(10, 2.8, 0.3, 0.6, 62), MaxMoveCam.pose(6, 3.1, 0.35, 0.6, 62))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // the muzzle: two white rings flashing at its front, black spiky splotches popping round it with red crackles about them, a red
        // light
        for (int k = 0; k < 2; k++) {
            double since = t - SMOKE - 0.08 * k;
            if (since < 0 || since > 0.4) continue;
            double[] at = s.atFront(0.56 - 0.12 * k, 0.1, k == 0 ? -0.2 : 0.25, 0.25);
            p.sprite(RING, at, p.fit(at, ku * (0.12 + 0.18 * outCubic(since / 0.3)) * (k == 0 ? 1 : 0.6)), argb(WHITE, 0.9 * quarter(1 - since / 0.4) * p.nearFade(at)), true);
        }
        double smoke = window(t, SMOKE, COIL, 0.15, 0.4);
        if (smoke > 0) {
            for (int i = 0; i < 6; i++) {
                double cyc = (t - SMOKE) / 0.35 + hash(s.seed + 1603, i), age = cyc - Math.floor(cyc);
                long gen = (long) Math.floor(cyc) * 7 + i;
                double[] at = s.atFront(0.25 + 0.5 * hash(s.seed + 1604, gen), 0.05, (hash(s.seed + 1605, gen) - 0.5) * 1.2, 0.25);
                p.spin(p.still(MaxMoveFx.BURST), at, ku * 0.16 * (3 - Math.floor(age * 3)) / 3, 2 * Math.PI * hash(s.seed + 1606, gen), argb(BLACK, 0.9 * smoke), false);
            }
            MovePhantasm.crackle(s, p, u, t, 4, ku * 0.03, 0.85 * smoke, 1602, RED, CRIMSON);
            glow(p, s.atStart(0.05), ku * 0.2, RED, 0.35 * smoke);
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the dark worm: snaking out over the ground from the user to the target, then coiling round it
        if (t >= WORM && t < DOME + 0.3) {
            double[] from = s.atFront(0, 0.2, 0), to = b0.feet();
            from[1] = u.y();
            double head = smooth((t - WORM) / (COIL - WORM)), fade = 1 - smooth((t - DOME) / 0.3);
            double len = len(sub(to, from));
            int n = 24;
            double w0 = ku * 0.12, w1 = Math.min(Math.max(w0, kt0 * 0.25), w0 + s.dist * 0.02);
            // a smooth body of overlapping beads: see-through red and pink, crimson at its edge, magenta lights along it
            n = (int) Math.max(24, Math.min(80, len / (w0 * 0.6)));
            for (int i = 0; i <= n; i++) {
                double k = (double) i / n * head;
                double[] q = lerp(from, to, k);
                double w = lerp(w0, w1, k);
                q = add(q, mul(s.side, Math.sin(k * 9 - t * 6) * Math.min(len * 0.06, w * 2.5)));
                q[1] += w * 0.8;
                bead(p, q, w, fade * p.nearFade(q), i);
            }
            // coiling round the target
            if (t >= COIL) {
                double coil = smooth((t - COIL) / 0.5);
                for (int j = 0; j <= 40; j++) {
                    double a = j / 40.0 * 2 * Math.PI * 1.5 * coil + t * 2, r = kt0 * (1.3 - 0.2 * j / 40.0);
                    double[] q = {b0.x() + Math.cos(a) * r, b0.y() + w1 * 0.8 + kt0 * 0.6 * j / 40.0, b0.z() + Math.sin(a) * r};
                    bead(p, q, w1, fade, j);
                }
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** One bead of the worm: a red glow, its crimson edge, its red-pink body, a magenta light on every third. */
    private static void bead(Painter p, double[] q, double w, double fade, int i) {
        p.sprite(GLOW, q, w * 1.7, argb(RED, 0.12 * fade), true);
        p.sprite(DISC, q, w * 1.15, argb(CRIMSON, 0.85 * fade), false);
        p.sprite(DISC, q, w * 0.95, argb(RED, 0.8 * fade), false);
        if (i % 3 == 0) p.sprite(DISC, add(q, mul(p.up, w * 0.3)), w * 0.4, argb(MAGENTA, 0.75 * fade), true);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // the dark dome closing over it: a black dome, blue lightning over it and in it, its red rim at its foot
        if (t >= DOME && t < GONE) {
            double grow = outCubic((t - DOME) / 0.35), crack = t >= BURST ? smooth((t - BURST - 0.25) / 1.0) : 0, gone = 1 - smooth((t - GONE + 0.5) / 0.5);
            double r0 = kt * 1.5 * grow, turn = Math.floor(t * 10) * 0.05;
            double[] foot = {b.x(), b.y() + 0.02, b.z()};
            p.dome(SOLID, foot, r0, r0 * 0.85, 10, 3, 0, argb(BLACK, 0.9 * quarter((1 - crack) * gone)), false);
            p.dome(CRACK, foot, r0 * 1.01, r0 * 0.86, 10, 3, turn, argb(BLUE, 0.75 * quarter(gone)), true);
            p.flat(RING, feet, r0 * 1.0, t, argb(RED, 0.9 * gone), true);
            p.flat(RING, feet, r0 * 1.05, -t, argb(CRIMSON, 0.8 * gone), true);
            MovePhantasm.crackle(s, p, new Body(b.x(), b.y(), b.z(), Math.max(b.h(), kt * 1.2), Math.max(b.w(), kt * 1.6)), t, 4, kt * 0.04, 0.9 * gone, 1611, ICEBLUE, BLUE);
        }
        // its burst: red rays, then the dome cracking open over the black ground, blue sparks, a red glow
        if (t >= BURST) {
            double since = t - BURST, gone = 1 - smooth((t - GONE + 0.5) / 0.5);
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) {
                p.lightOn(b, 0.4, kt * 1.2, RED, flash);
                double[] rays = p.onFront(b, 0.4);
                // fitted to the frame and faded near the eye, since in front of the target it can reach the lens
                p.spin(RAYS, rays, p.fit(rays, kt * 1.8 * p.kept(b.at(0.4), rays)), 0, argb(RED, quarter(flash) * p.nearFade(rays)), true);
            }
            burst(s, p, b.at(0.4), kt * 3.6, 0, 18, since, 0.6, STREAK, kt * 0.12, new int[]{RED, PINK}, true, 1621);
            p.flat(DISC, feet, kt * 2.4 * outCubic(since / 0.4), 0, argb(BLACK, 0.7 * gone), false);
            p.flat(CRACK, feet, kt * 2.2 * outCubic(since / 0.4), 0.4, argb(BLUE, 0.85 * gone), true);
            burst(s, p, b.at(0.5), kt * 2.6, kt * 2, 22, since, 1.2, SHARD, kt * 0.1, new int[]{BLACK, DARK}, false, 1622);
            rising(s, p, feet, kt * 1.6, kt * 1.2, 22, 0.6, t, BURST, GONE - 0.3, SPARK, kt * 0.05, new int[]{BLUE, ICEBLUE}, 1623);
            p.lightOn(b, 0.2, kt * 0.9, RED, 0.4 * gone);
        }
    }
}
