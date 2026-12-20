package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Mindstorm, timed from Sword's eg769_shock.bseq (frame numbers at 60 a second). A dark whirl gathers in front of the user's
 * head from 1 (sound at 4), a ring of light turns round its head at 42 and pink rings are shot out at 73, coming down on the target
 * at 112. A rainbow ring opens on the ground at 132, beams of light shoot up at 215, the shock sound plays at 250 and pink runs out
 * over the field at 289 (Psychic Terrain).
 * <p>A white sparkle shows at the user's head over the dark whirl as it gathers. The ring round its head is hot pink round a white
 * core, with rainbow sparks. The rings of power are as big as the user as they leave it and come down to lie stacked over the
 * target, hanging there until the beams. The sparkles off the ground ring are white and cyan, and the beams are every colour
 * (yellow, green, cyan, magenta, red) round a green-cyan column.
 */
final class MoveMindstorm extends MaxMoveFx.Move {
    static final double CHARGE = 1 / 60.0, CIRCLE = 42 / 60.0, SHOT = 73 / 60.0, DOWN = 112 / 60.0, RING_AT = 132 / 60.0, BEAMS = 215 / 60.0, LAST = 289 / 60.0;
    private static final int PINK = 0xFF4CC8, HOT = 0xFF78E0, PALE = 0xFFD0F4, DARK = 0x4A1048, CYAN = 0x5CF0FF, WHITE = 0xFFFFFF, MINT = 0x6CF8C8;
    private static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, 0x5CF0FF, 0xB48CFF};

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
                new Beat("they come down on the target", DOWN), new Beat("hit: a rainbow ring on the ground", RING_AT), new Beat("beams shoot up", BEAMS),
                new Beat("shock: pink over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("mindstorm", 4 / 60.0, Cue.ALWAYS), new Cue("mindstorm_shock", 250 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SHOT, MaxMoveCam.USER, MaxMoveCam.pose(0, 1.05, 0.7, 0.72, 58), MaxMoveCam.pose(0, 1.2, 0.68, 0.72, 58)),
                MaxMoveCam.shot(SHOT, DOWN, MaxMoveCam.USER, MaxMoveCam.pose(35, 1.4, 0.5, 1.0, 66, 0.12), MaxMoveCam.pose(40, 1.5, 0.5, 1.4, 66, 0.2)),
                MaxMoveCam.shot(DOWN, BEAMS, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 4.0, 1.2, 1.0, 62), MaxMoveCam.pose(20, 3.6, 0.9, 0.8, 62)),
                MaxMoveCam.shot(BEAMS, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 2.8, 0.15, 1.4, 66), MaxMoveCam.pose(10, 3.1, 0.2, 2.0, 66)),
                MaxMoveCam.shot(LAST, 6.1, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        double[] head = s.atStart(0.2);
        double[] up = {0, 1, 0};
        // a dark whirl gathering in front of its head
        double whirl = window(t, CHARGE, SHOT + 0.1, 0.25, 0.15);
        if (whirl > 0) {
            double r = ku * (0.12 + 0.1 * smooth(t / SHOT)), ang = -t * 4;
            p.plane(VORTEX, head, add(mul(s.side, Math.cos(ang) * r), mul(up, Math.sin(ang) * r)), add(mul(s.side, -Math.sin(ang) * r), mul(up, Math.cos(ang) * r)),
                    argb(DARK, 0.85 * whirl), false);
            p.plane(PSY, head, mul(s.side, r * 1.3), mul(up, r * 1.3), argb(PINK, 0.25 * whirl), true);
        }
        // a white sparkle at its head as it gathers, kept off the lens
        double sparkle = window(t, CHARGE, CIRCLE + 0.1, 0.1, 0.1) * p.nearFade(head);
        if (sparkle > 0) p.spin(FLASH, head, p.fit(head, ku * 0.14), t * 2, argb(WHITE, quarter(sparkle)), true);
        // a ring of light turning round its head
        double circle = window(t, CIRCLE, SHOT + 0.3, 0.15, 0.25);
        if (circle > 0) {
            // facing the foe round its head, turning
            double r = Math.max(u.w() * 0.55, ku * 0.3) * outCubic((t - CIRCLE) / 0.3), ang = t * 3;
            double[] a = add(mul(s.side, Math.cos(ang) * r), mul(up, Math.sin(ang) * r)), b = add(mul(s.side, -Math.sin(ang) * r), mul(up, Math.cos(ang) * r));
            p.plane(RING, head, a, b, argb(PALE, 0.7 * circle), true);
            p.plane(RING, head, mul(a, 1.12), mul(b, 1.12), argb(HOT, 0.6 * circle), true);
            burst(s, p, head, ku * 1.2, 0, 12, t - CIRCLE, 0.8, SPARK, ku * 0.025, RAINBOW, true, 1501);
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // pink rings of power as big as the user shot out of its head, up and over, coming down to lie stacked over the target, where
        // they hang until the beams
        for (int i = 0; i < 8; i++) {
            double go = SHOT + 0.07 * i, land = DOWN + 0.08 * i + 0.25;
            if (t < go || t > BEAMS) continue;
            double k = smooth((t - go) / (land - go)), hang = t <= land ? 1 : 1 - smooth((t - BEAMS + 0.4) / 0.4);
            double[] top = add(lerp(head, b0.at(0.5), 0.6), new double[]{0, Math.max(ku, kt0) * 2.5, 0});
            double[] end = {b0.x(), b0.y() + kt0 * (0.8 + 0.35 * i), b0.z()};
            double[] at = curve(head, top, end, k);
            double r = lerp(ku * 0.5, kt0 * (1.6 - 0.05 * i), k);
            double k2 = Math.min(k, 0.98);
            double[] dir = norm(sub(curve(head, top, end, k2 + 0.02), curve(head, top, end, k2)));
            double[] a = norm(cross(dir, up));
            if (len(a) < 1e-6 || Double.isNaN(a[0])) a = s.side;
            double[] b = norm(cross(a, dir));
            p.plane(RING, at, mul(a, r), mul(b, r), argb(i % 2 == 0 ? PINK : HOT, 0.8 * quarter(hang)), true);
            p.plane(PSY, at, mul(a, r * 0.8), mul(b, r * 0.8), argb(PALE, (t <= land ? 0.35 : 0.2) * quarter(hang)), true);
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // the rainbow ring on the ground round it, sparkles off it
        double ring = window(t, RING_AT, LAST, 0.3, 0.3);
        if (ring > 0) {
            double grow = outCubic((t - RING_AT) / 0.6);
            for (int k = 0; k < RAINBOW.length; k++) {
                p.phase = 0.25 * k;
                p.flat(PSY, new double[]{feet[0], feet[1] + 0.01 * k, feet[2]}, kt * (1.1 + 0.22 * k) * grow, t * (k % 2 == 0 ? 1 : -1), argb(RAINBOW[k], 0.85 * ring), false);
            }
            p.flat(DISC, feet, kt * 1.0 * grow, 0, argb(PINK, 0.2 * ring), true);
            rising(s, p, feet, kt * 1.9, kt * 1.6, 26, 0.8, t, RING_AT, LAST, SPARK, kt * 0.05, new int[]{WHITE, CYAN, PALE}, 1511);
        }
        // beams of light shooting up round it
        if (t >= BEAMS && t < LAST + 0.3) {
            double since = t - BEAMS, gone = 1 - smooth((t - LAST + 0.05) / 0.3);
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.2, PALE, flash);
            for (int i = 0; i < 16; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1521, i), d = kt * (0.2 + 1.3 * hash(s.seed + 1522, i));
                double rise = outCubic((since - 0.04 * (i % 5)) / 0.3);
                if (rise <= 0) continue;
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.pillar(STREAK, base, kt * (0.12 + 0.1 * hash(s.seed + 1523, i)), kt * (3 + 3 * hash(s.seed + 1524, i)) * rise, argb(RAINBOW[i % RAINBOW.length], 0.75 * gone), true);
            }
            p.pillar(BEAM, feet, kt * 0.7, kt * 6 * outCubic(since / 0.3), argb(MINT, 0.6 * gone), true);
        }
        // the shock: pink running out over the field with a rainbow edge (the Psychic Terrain)
        shock(s, p, t - LAST, PINK, CYAN, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.8) / 0.5);
            p.flat(DISC, feet, reach, 0, argb(PINK, 0.3 * quarter(gone)), true);
            for (int k = 0; k < 3 && gone > 0; k++)
                p.flat(PSY, new double[]{feet[0], feet[1] + 0.02 * k, feet[2]}, reach * (1 + 0.06 * k), 0, argb(RAINBOW[k + 1], 0.8 * quarter(gone)), false);
        }
    }
}
