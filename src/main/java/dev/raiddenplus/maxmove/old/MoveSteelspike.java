package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Steelspike, timed from Sword's eg774_shock.bseq (frame numbers at 60 a second). A glittering aura surrounds the user from 6
 * (sound at 16), steel spikes burst up at its feet at 33, a line of spikes runs over the ground to the target from 87, two great
 * spikes cross at it at 165 and the biggest rises at 200. The shock sound plays at 271 and a ring of spikes runs out over the field
 * at 289.
 * <p>The aura's bubble is see-through teal green with white and yellow twinkles, and fine white lines stream out from it. The spikes
 * stand side by side in chrome, bright, grey and darker grey, each cluster in a puddle of steel. The two great spikes cross low at
 * the target and splay outward in a V, with white lines rising round them at the biggest.
 */
final class MoveSteelspike extends MaxMoveFx.Move {
    static final double AURA = 6 / 60.0, FEET = 33 / 60.0, LINE = 87 / 60.0, CROSS = 165 / 60.0, BIG = 200 / 60.0, LAST = 289 / 60.0;
    private static final int STEEL_GREY = 0xD8DCE6, BRIGHT = 0xFFFFFF, BLUEISH = 0xA8C0E0, DARKSTEEL = 0x6A7084, CHROME = 0x9098A8, TEAL = 0x9CEBD0;
    private static final int[] GLITTER = {0xFFFFFF, 0xFFF0A0, 0xFFFFFF, 0xFFE070, 0xC8FFF0};
    /** Chrome side by side: bright, grey, darker. */
    private static final int[] SHINE = {BRIGHT, STEEL_GREY, CHROME};

    MoveSteelspike() {
        super("maxsteelspike", "Max Steelspike", 774, 6.0);
    }

    @Override
    public double launch() {
        return FEET;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the glittering aura", AURA), new Beat("spikes at its feet", FEET), new Beat("the line of spikes runs", LINE),
                new Beat("hit: two great spikes cross", CROSS), new Beat("the biggest", BIG), new Beat("shock: a ring of spikes", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("steelspike", 16 / 60.0, Cue.ALWAYS), new Cue("steelspike_shock", 271 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, FEET, MaxMoveCam.USER, MaxMoveCam.pose(0, 1.6, 0.35, 0.55, 58), MaxMoveCam.pose(0, 1.5, 0.36, 0.56, 58)),
                MaxMoveCam.shot(FEET, LINE, MaxMoveCam.USER, MaxMoveCam.pose(-40, 1.5, 0.12, 0.3, 62), MaxMoveCam.pose(-44, 1.6, 0.12, 0.3, 62)),
                MaxMoveCam.shot(LINE, CROSS, MaxMoveCam.USER, MaxMoveCam.pose(-28, 1.2, 0.12, 0.15, 64, 0.55), MaxMoveCam.pose(-24, 1.2, 0.12, 0.15, 64, 0.75)),
                MaxMoveCam.shot(CROSS, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(15, 2.9, 0.3, 0.9, 62), MaxMoveCam.pose(10, 3.3, 0.35, 1.1, 62)),
                MaxMoveCam.shot(LAST, 6.0, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // the glittering aura: a pale bubble round it, sparkles of every colour on it
        double aura = window(t, AURA, LINE, 0.15, 0.4);
        if (aura > 0) {
            p.sprite(p.still(BUBBLE), u.at(0.5), Math.max(u.h(), u.w()) * 0.7, argb(TEAL, 0.35 * aura), true);
            // fine white lines streaming out from it, kept off the camera
            for (int i = 0; i < 16; i++) {
                double life = 0.3, born = AURA + (LINE - AURA - life) * hash(s.seed + 1104, i), a = (t - born) / life;
                if (a < 0 || a >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 1105, i), el = (hash(s.seed + 1106, i) - 0.4) * 1.6, r = Math.max(u.h(), u.w()) * (0.5 + 0.6 * a);
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, c = u.at(0.5);
                double[] q0 = add(c, mul(dir, r)), q1 = add(c, mul(dir, r + ku * 0.35));
                p.ribbon(STREAK, q0, q1, ku * 0.008, argb(BRIGHT, 0.8 * aura * p.nearFade(q0)), true);
            }
            for (int i = 0; i < 18; i++) {
                double life = 0.35, born = (LINE - life) * hash(s.seed + 1101, i), a = (t - born) / life;
                if (a < 0 || a >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 1102, i), el = (hash(s.seed + 1103, i) - 0.3) * 2, r = Math.max(u.h(), u.w()) * 0.68;
                double[] at = {u.x() + Math.cos(az) * Math.cos(el) * r, u.y() + u.h() * 0.5 + Math.sin(el) * r * 0.9, u.z() + Math.sin(az) * Math.cos(el) * r};
                p.spin(FLASH, at, ku * 0.06 * (1 - Math.abs(a - 0.5) * 2), a * 3, argb(GLITTER[i % GLITTER.length], 0.95), true);
            }
        }
        // spikes bursting up at its feet
        if (t >= FEET) spikes(s, p, u.feet(), u.w() * 0.55 + ku * 0.1, u.w() * 0.55 + ku * 0.55, 12, ku * 0.4, t - FEET, LINE + 0.6 - FEET, 1101);
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // a line of spikes running over the ground to the target, each cluster coming up as the line passes and going after
        if (t >= LINE && t < LAST) {
            double[] from = s.atFront(0, 0.3, 0), to = b0.feet();
            from[1] = u.y();
            double reach = smooth((t - LINE) / (CROSS - LINE)), len = len(sub(to, from));
            int n = (int) Math.max(4, len / Math.max(0.8, Math.min(ku, kt0) * 0.45));
            for (int i = 0; i < n; i++) {
                double k = (i + 0.5) / n, since = (reach - k) * (CROSS - LINE);
                if (since < 0) continue;
                double fade = 1 - smooth((t - LAST + 0.3) / 0.3);
                double size = Math.min(lerp(ku * 0.25, kt0 * 0.5, k), ku * 0.25 + s.dist * 0.04) * outCubic(since / 0.2) * fade;
                double[] at = add(lerp(from, to, k), mul(s.side, (hash(s.seed + 1111, i) - 0.5) * size * 1.5));
                for (int j = 0; j < 3; j++) {
                    double[] q = add(at, new double[]{(hash(s.seed + 1112, i * 3L + j) - 0.5) * size, 0, (hash(s.seed + 1113, i * 3L + j) - 0.5) * size});
                    p.phase = hash(s.seed + 1115, i * 3L + j);
                    p.pillar(SPIKE, q, size * 0.3, size * (0.8 + 0.7 * hash(s.seed + 1114, i * 3L + j)), argb(SHINE[j], 1), false);
                }
                // the cluster stands in a puddle of steel
                p.flat(p.still(SPLAT), new double[]{at[0], at[1] + 0.04, at[2]}, size * 0.9, hash(s.seed + 1116, i) * 6, argb(STEEL_GREY, 0.9 * fade), false);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** Steel spikes bursting up out of the ground in a ring between r0 and r1 round at, n of them, h tall at most, since seconds after
     *  they started, gone at life. */
    private static void spikes(Scene s, Painter p, double[] at, double r0, double r1, int n, double h, double since, double life, long salt) {
        if (since < 0 || since > life) return;
        double fade = 1 - smooth((since - life + 0.35) / 0.35);
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + salt, i)) / n, d = lerp(r0, r1, hash(s.seed + salt + 1, i));
            double grow = outCubic((since - 0.04 * (i % 4)) / 0.2);
            if (grow <= 0) continue;
            double[] base = {at[0] + Math.cos(az) * d, at[1], at[2] + Math.sin(az) * d};
            p.phase = hash(s.seed + salt + 3, i);
            p.pillar(SPIKE, base, h * 0.22, h * (0.6 + 0.6 * hash(s.seed + salt + 2, i)) * grow * fade, argb(SHINE[i % 3], 1), false);
            p.flat(p.still(SPLAT), new double[]{base[0], base[1] + 0.04, base[2]}, h * 0.3 * grow, az * 3, argb(STEEL_GREY, 0.9 * fade), false);
        }
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        double fade = 1 - smooth((t - LAST + 0.2) / 0.35);
        // two great spikes crossing low at it and splaying outward in a V, growing bigger at the biggest, smaller spikes round them,
        // white lines rising
        if (t >= CROSS && fade > 0) {
            double g = outCubic((t - CROSS) / 0.25), gb = t >= BIG ? outCubic((t - BIG) / 0.25) : 0;
            for (int k = 0; k < 2; k++) {
                double side = k == 0 ? 1 : -1, len = kt * (2.2 + 1.2 * gb) * g;
                double[] base = add(feet, mul(s.side, side * kt * 0.3));
                double[] tip = add(add(feet, mul(s.side, -side * kt * 1.3)), new double[]{0, len, 0});
                double[] axis = norm(sub(tip, base)), across = norm(cross(axis, sub(p.eye, base)));
                double hw = kt * (0.6 + 0.3 * gb);
                p.plane(SPIKE, lerp(base, tip, 0.5), mul(across, hw), mul(sub(tip, base), 0.5), argb(k == 0 ? BRIGHT : STEEL_GREY, fade), false);
            }
            if (gb > 0) spikes(s, p, b.feet(), kt * 0.6, kt * 1.6, 14, kt * 0.9, t - BIG, LAST - BIG, 1121);
            double flash = t - CROSS < 0.06 ? (t - CROSS) / 0.06 : 1 - (t - CROSS - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.0, BRIGHT, flash);
            double flash2 = t >= BIG ? (t - BIG < 0.06 ? (t - BIG) / 0.06 : 1 - (t - BIG - 0.06) / 0.35) : 0;
            if (flash2 > 0) p.lightOn(b, 0.5, kt * 1.3, BRIGHT, flash2);
            rising(s, p, b.feet(), kt * 1.6, kt * 3.5, 20, 0.6, t, BIG, LAST, STREAK, kt * 0.12, new int[]{BRIGHT, 0xE0E8FF}, 1131);
        }
        // the shock: a ring of spikes running out over the field
        shock(s, p, t - LAST, BLUEISH, BRIGHT, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.8 + 3.2 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.8) / 0.4);
            int n = 36;
            for (int i = 0; i < n && gone > 0; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 1141, i)) / n, d = reach * (0.92 + 0.12 * hash(s.seed + 1142, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.phase = hash(s.seed + 1144, i);
                p.pillar(SPIKE, base, kt * 0.13, kt * (0.35 + 0.3 * hash(s.seed + 1143, i)) * gone, argb(SHINE[i % 3], 1), false);
            }
            p.flat(DISC, feet, reach * 0.3, 0, argb(DARKSTEEL, 0.25 * quarter(gone)), true);
        }
    }
}
