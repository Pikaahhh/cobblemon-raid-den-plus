package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Wyrmwind, timed from Sword's eg768_shock.bseq (frame numbers at 60 a second). Crackles run over the user's body at 6 (sound at
 * 6), bands of magenta wind whirl round it at 11 and are let go at 46. A thin whirl winds round the target at 97, two great wings
 * rise out of the ground at 137, a dark storm surrounds it at 147 and bursts at 190. The shock sound plays at 254 and a ring of blue
 * sparks runs out over the dark field at 289.
 * <p>The crackles on the user are white and magenta. The bands of wind whirling round it are wide and thick, out past its body,
 * every third one dark, with pale lavender smoke coming off its body. The whirl at the target is wide and low with dark bands in it
 * and little cyan sparks on the ground under it. The wings are tall, narrow and bright, and the storm is crimson-magenta with pink
 * lightning in it and dark blue spikes round its foot.
 */
final class MoveWyrmwind extends MaxMoveFx.Move {
    static final double CRACKLE = 6 / 60.0, AURA = 11 / 60.0, LET_GO = 46 / 60.0, WHIRL = 97 / 60.0, WINGS = 137 / 60.0, STORM = 147 / 60.0, BURST = 190 / 60.0,
            LAST = 289 / 60.0;
    private static final int MAGENTA = 0xFF30C8, VIOLET = 0xB43CFF, DEEP = 0x5A1060, RED = 0xFF4A2A, BLUE = 0x3C8CFF, ICEBLUE = 0x8CE0FF, BLACK = 0x14081C,
            YELLOW = 0xFFE070, WHITE = 0xFFFFFF, LAVENDER = 0xE6D2FF, CRIMSON = 0xD02878, NAVY = 0x1C2C6C;

    MoveWyrmwind() {
        super("maxwyrmwind", "Max Wyrmwind", 768, 6.1);
    }

    @Override
    public double launch() {
        return LET_GO;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("crackles on its body", CRACKLE), new Beat("bands of wind whirl round it", AURA), new Beat("the wind let go", LET_GO),
                new Beat("a whirl at the target", WHIRL), new Beat("hit: great wings rise", WINGS), new Beat("the dark storm", STORM), new Beat("its burst", BURST),
                new Beat("shock: blue sparks over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("wyrmwind", 6 / 60.0, Cue.ALWAYS), new Cue("wyrmwind_shock", 254 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, LET_GO + 0.35, MaxMoveCam.USER, MaxMoveCam.pose(4, 1.5, 0.35, 0.55, 60), MaxMoveCam.pose(2, 1.3, 0.38, 0.55, 60)),
                MaxMoveCam.shot(LET_GO + 0.35, STORM + 0.4, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 4.0, 0.35, 0.8, 60), MaxMoveCam.pose(22, 3.7, 0.35, 0.9, 60)),
                MaxMoveCam.shot(STORM + 0.4, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(40, 2.9, 0.15, 1.1, 64), MaxMoveCam.pose(50, 3.1, 0.2, 1.2, 64)),
                MaxMoveCam.shot(LAST, 6.1, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // crackles on its body, bands of magenta wind whirling round it
        double aura = window(t, CRACKLE, LET_GO + 0.6, 0.15, 0.3);
        if (aura > 0) {
            MovePhantasm.crackle(s, p, u, t, 3, ku * 0.03, 0.8 * aura, 1401, WHITE, MAGENTA);
            glow(p, s.atStart(0.05, 0.3), Math.min(ku, Math.max(u.h(), u.w())) * 0.3, MAGENTA, 0.18 * aura);
        }
        double bands = window(t, AURA, LET_GO + 0.5, 0.15, 0.2);
        Body b0 = s.target();
        // pale lavender smoke coming off its body
        if (bands > 0) rising(s, p, u.feet(), u.w() * 0.45, u.h() * 0.9, 12, 0.6, t, AURA, LET_GO, PUFF, 0.08 * ku, new int[]{LAVENDER, 0xFFFFFF}, 1402);
        for (int i = 0; i < 9 && bands > 0; i++) {
            // wide, out past its body
            double r = u.w() * 0.6 + ku * (0.35 + 0.15 * (i % 3)), up = u.h() * (0.15 + 0.09 * i), az = t * (5 + i % 3) + i * 1.7;
            double out = t > LET_GO ? smooth((t - LET_GO) / 0.5) : 0;
            double[] centre = lerp(new double[]{u.x(), u.y() + up, u.z()}, b0.at(0.5), out);
            for (int k = 0; k < 3; k++) {
                double a0 = az + k * 0.5, a1 = a0 + 0.5;
                double[] q0 = {centre[0] + Math.cos(a0) * r, centre[1] + 0.05 * k * ku, centre[2] + Math.sin(a0) * r};
                double[] q1 = {centre[0] + Math.cos(a1) * r, centre[1] + 0.05 * (k + 1) * ku, centre[2] + Math.sin(a1) * r};
                if (i % 3 == 2) p.ribbon(WIND, q0, q1, ku * 0.08, argb(DEEP, 0.8 * bands), false);
                else p.ribbon(WIND, q0, q1, ku * 0.08, argb(i % 3 == 0 ? MAGENTA : VIOLET, 0.75 * bands), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // a thin whirl winding round it, wide and low, dark bands in it; little cyan sparks on the ground under it
        double whirl = window(t, WHIRL, STORM + 0.2, 0.1, 0.2);
        for (int j = 0; j < 14 && whirl > 0; j++) {
            double a0 = t * 4 + j * 0.5, r = kt * (2.0 - 0.08 * j);
            double[] q0 = {b.x() + Math.cos(a0) * r, b.y() + kt * 0.1 * j, b.z() + Math.sin(a0) * r};
            double[] q1 = {b.x() + Math.cos(a0 + 0.5) * r, b.y() + kt * 0.1 * (j + 1), b.z() + Math.sin(a0 + 0.5) * r};
            if (j % 3 == 2) p.ribbon(STREAK, q0, q1, kt * 0.06, argb(DEEP, 0.85 * whirl), false);
            else p.ribbon(STREAK, q0, q1, kt * 0.05, argb(MAGENTA, 0.8 * whirl), true);
        }
        rising(s, p, feet, kt * 1.2, kt * 0.3, 14, 0.5, t, WHIRL, WINGS, SPARK, kt * 0.04, new int[]{ICEBLUE, 0x5CF0FF}, 1403);
        // two great wings rising out of the ground either side of it, dust thrown up
        double wings = window(t, WINGS, STORM + 0.5, 0.1, 0.35);
        if (wings > 0) {
            double rise = outCubic((t - WINGS) / 0.35);
            for (int k = 0; k < 2; k++) {
                double sgn = k == 0 ? 1 : -1;
                double[] root = add(feet, mul(s.side, sgn * kt * 0.5));
                // tall and narrow
                double[] out = mul(s.side, sgn * kt * 1.0 * rise), up = {0, kt * 2.6 * rise, 0};
                double[] mid = add(root, mul(add(out, up), 0.5));
                p.plane(WING, mid, mul(out, 0.5), mul(up, -0.5), argb(MAGENTA, 0.8 * wings), true);
            }
            burst(s, p, b.at(0.1), kt * 2.2, -kt * 0.3, 14, t - WINGS, 1.0, PUFF, kt * 0.35, new int[]{0x5A4A5A, 0x3A2A3A}, false, 1411);
        }
        // the dark storm round it: rings of dark wind turning up it, red-hot glows in it, black bits flying; its burst
        double storm = window(t, STORM, LAST, 0.25, 0.3);
        if (storm > 0) {
            for (int i = 0; i < 7; i++) {
                double h = kt * (0.15 + 0.4 * i), r = kt * (1.0 + 0.18 * i);
                p.flat(SWIRL, new double[]{b.x(), b.y() + h, b.z()}, r, -t * (4 + i * 0.5), argb(DEEP, 0.75 * storm), false);
                p.flat(SWIRL, new double[]{b.x(), b.y() + h + kt * 0.1, b.z()}, r * 1.05, -t * (4 + i * 0.5) + 1, argb(i % 2 == 0 ? MAGENTA : CRIMSON, 0.55 * storm), true);
            }
            // pink lightning in it, dark blue spikes round its foot
            MovePhantasm.crackle(s, p, new Body(b.x(), b.y(), b.z(), kt * 2.6, kt * 2.0), t, 4, kt * 0.05, 0.9 * storm, 1424, WHITE, MAGENTA);
            for (int i = 0; i < 12; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1425, i)) / 12, d = kt * (1.0 + 0.4 * hash(s.seed + 1426, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.pillar(SPIKE, base, kt * 0.07, kt * (0.2 + 0.25 * hash(s.seed + 1427, i)) * storm, argb(NAVY, 0.9), false);
            }
            for (int i = 0; i < 4; i++) {
                double az = t * 3 + i * Math.PI / 2, glow = 0.5 + 0.5 * Math.sin(t * 9 + i * 2);
                double[] q = {b.x() + Math.cos(az) * kt * 0.9, b.y() + kt * (0.6 + 0.5 * i), b.z() + Math.sin(az) * kt * 0.9};
                p.sprite(GLOW, q, kt * 0.5, argb(RED, 0.7 * glow * storm), true);
            }
            for (int i = 0; i < 18; i++) {
                double az = -t * 5 + i * 2 * Math.PI / 18, d = kt * (1.2 + 0.4 * hash(s.seed + 1421, i)), up = kt * 2.6 * hash(s.seed + 1422, i);
                p.spin(SHARD, new double[]{b.x() + Math.cos(az) * d, b.y() + up, b.z() + Math.sin(az) * d}, kt * 0.08, az * 2, argb(BLACK, storm), false);
            }
        }
        if (t >= BURST) {
            double since = t - BURST, flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.2, 0xFFB0F0, flash);
            burst(s, p, b.at(0.4), kt * 3.4, kt * 2, 22, since, 1.2, SHARD, kt * 0.1, new int[]{BLACK, MAGENTA}, false, 1431);
        }
        // the shock: a flash, then a ring of blue sparks over the darkened field
        double flash = s.hit ? window(t, LAST, LAST + 0.4, 0.04, 0.3) : 0;
        if (flash > 0) p.lightOn(b, 0.3, kt * 1.4, YELLOW, flash);
        shock(s, p, t - LAST, VIOLET, BLUE, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.8 + 3.0 * outCubic(Math.min(1, u / 0.9))), gone = 1 - smooth((u - 0.8) / 0.5);
            p.flat(DISC, feet, reach * 1.05, 0, argb(BLACK, 0.5 * quarter(gone)), false);
            for (int i = 0; i < 40 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1441, i)) / 40, d = reach * (0.95 + 0.1 * hash(s.seed + 1442, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.phase = hash(s.seed + 1444, i);
                p.pillar(BOLT, base, kt * 0.06, kt * (0.25 + 0.35 * hash(s.seed + 1443, i)), argb(i % 2 == 0 ? BLUE : ICEBLUE, gone), true);
            }
        }
    }
}
