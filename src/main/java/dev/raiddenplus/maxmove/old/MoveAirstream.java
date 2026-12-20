package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Airstream, timed from Sword's eg766_shock.bseq (frame numbers at 60 a second). A spiral of wind gathers in front of the user
 * from 0 (sound at 6), a tunnel of wind is let go at 53 and runs over the ground to the target, kicking up dust. The storm hits the
 * target at 117, the big hit at 153 and its burst at 163, then rings of wind run out over the field at 289 (sound at 294).
 * <p>The tube is drawn as blended streaks of white wind so it still reads as solid against a bright sky.
 * <p>The spiral grows as big as the user. At the target the tube runs on over it: rings of wind turned along the way the wind goes,
 * white streaks winding along them, grey dust rolling along the ground at its foot and black bits flying in it. The big hit adds
 * dark navy and cyan blades sweeping round the target, and the shock has an inner ring of wind inside the shared one, with grey dust
 * rolled out round its edge.
 */
final class MoveAirstream extends MaxMoveFx.Move {
    static final double LET_GO = 53 / 60.0, STORM = 117 / 60.0, BIGHIT = 153 / 60.0, BURST = 163 / 60.0, LAST = 289 / 60.0;
    private static final int WHITE = 0xFFFFFF, PALE = 0xDCEEFF, SKY = 0x9CCCFF, DUST = 0x8C8A92, DARK = 0x3A3840, NAVY = 0x1C3470, CYAN = 0x7CE4FF;

    MoveAirstream() {
        super("maxairstream", "Max Airstream", 766, 6.4);
    }

    @Override
    public double launch() {
        return LET_GO;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the spiral gathers", 0), new Beat("the wind let go", LET_GO), new Beat("the storm at the target", STORM),
                new Beat("hit: the big gust", BIGHIT), new Beat("its burst", BURST), new Beat("shock: wind over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("airstream", 6 / 60.0, Cue.ALWAYS), new Cue("airstream_shock", 294 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, LET_GO, MaxMoveCam.USER, MaxMoveCam.pose(4, 1.6, 0.4, 0.6, 58), MaxMoveCam.pose(2, 1.45, 0.42, 0.62, 58)),
                MaxMoveCam.shot(LET_GO, 1.55, MaxMoveCam.USER, MaxMoveCam.pose(128, 1.3, 0.45, 0.4, 62, 0.45), MaxMoveCam.pose(134, 1.4, 0.5, 0.35, 62, 0.6)),
                MaxMoveCam.shot(1.55, STORM, MaxMoveCam.TARGET, MaxMoveCam.pose(30, 3.6, 0.25, 0.6, 60), MaxMoveCam.pose(34, 3.4, 0.25, 0.6, 60)),
                MaxMoveCam.shot(STORM, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(62, 2.7, 0.3, 0.8, 62), MaxMoveCam.pose(70, 3.0, 0.35, 0.9, 62)),
                MaxMoveCam.shot(LAST, 6.4, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        double[] front = s.atStart(0.2, 0.5);
        double[] up = {0, 1, 0};
        // the spiral gathering in front of it, facing the foe, gusts closing in on it
        double spiral = window(t, 0, LET_GO + 0.25, 0.2, 0.25);
        if (spiral > 0) {
            // as big as the user by the time it's let go
            double r = ku * (0.25 + 0.3 * smooth(t / LET_GO)), ang = -t * 5;
            p.plane(SWIRL, front, add(mul(s.side, Math.cos(ang) * r), mul(up, Math.sin(ang) * r)), add(mul(s.side, -Math.sin(ang) * r), mul(up, Math.cos(ang) * r)),
                    argb(WHITE, 0.85 * spiral), true);
            p.plane(RING, front, mul(s.side, r * 1.15), mul(up, r * 1.15), argb(SKY, 0.6 * spiral), true);
            for (int i = 0; i < 6; i++) {
                double az = t * 4 + i * Math.PI / 3, rr = r * (1.8 - 0.6 * ((t * 1.5 + i * 0.2) % 1));
                double[] a = add(front, add(mul(s.side, Math.cos(az) * rr), mul(up, Math.sin(az) * rr)));
                double[] b = add(front, add(mul(s.side, Math.cos(az + 0.9) * rr * 0.8), mul(up, Math.sin(az + 0.9) * rr * 0.8)));
                p.ribbon(WIND, a, b, ku * 0.05, argb(PALE, 0.6 * spiral), true);
            }
        }
        Body b0 = s.target();
        double[] aim = b0.at(0.4);
        // the wind let go: a tunnel of turning rings going out from it to the target, gusts winding round it, dust thrown up under it
        if (t >= LET_GO && t < BURST + 0.5) {
            double reach = smooth((t - LET_GO) / (STORM - LET_GO)), fade = 1 - smooth((t - BURST) / 0.5);
            double[] head = lerp(front, aim, reach);
            double len = len(sub(head, front));
            // narrow at the user, as wide as the target at its end
            double w0 = ku * 0.35, w1 = Math.max(w0, s.kt(b0) * 0.6), w = lerp(w0, w1, reach);
            int n = (int) Math.max(3, len / (lerp(w0, w, 0.5) * 0.5));
            for (int i = 0; i < n; i++) {
                double k = (i + (t * 4) % 1) / n;
                double[] at = lerp(front, head, k);
                double rr = lerp(w0, w1, k * reach) * (0.7 + 0.5 * k), ang = t * 6 + i;
                p.plane(i % 2 == 0 ? SWIRL : RING, at, add(mul(s.side, Math.cos(ang) * rr), mul(up, Math.sin(ang) * rr)), add(mul(s.side, -Math.sin(ang) * rr), mul(up, Math.cos(ang) * rr)),
                        argb(i % 3 == 0 ? SKY : WHITE, 0.55 * fade), true);
            }
            for (int i = 0; i < 6; i++) {
                double ph = t * 8 + i * Math.PI / 3;
                double wa = lerp(w0, w1, 0.2 * reach);
                double[] a = add(lerp(front, head, 0.2), add(mul(s.side, Math.cos(ph) * wa), mul(up, Math.sin(ph) * wa)));
                double[] b = add(head, add(mul(s.side, Math.cos(ph + 1.2) * w), mul(up, Math.sin(ph + 1.2) * w)));
                p.ribbon(STREAK, a, b, lerp(wa, w, 0.5) * 0.08, argb(PALE, 0.5 * fade), true);
            }
            // the tube's body: streaks of white wind winding along all of it
            for (int i = 0; i < 20; i++) {
                double k0 = ((t * 1.4 + hash(s.seed + 604, i)) % 1) * reach, k1 = Math.min(reach, k0 + 0.25);
                if (k1 - k0 < 0.03) continue;
                double ph = hash(s.seed + 605, i) * 2 * Math.PI + t * 7;
                double r0 = lerp(w0, w1, k0) * (0.55 + 0.4 * hash(s.seed + 606, i)), r1 = lerp(w0, w1, k1) * (0.55 + 0.4 * hash(s.seed + 606, i));
                double[] a = add(lerp(front, aim, k0), add(mul(s.side, Math.cos(ph) * r0), mul(up, Math.sin(ph) * r0)));
                double[] b = add(lerp(front, aim, k1), add(mul(s.side, Math.cos(ph + 1.3) * r1), mul(up, Math.sin(ph + 1.3) * r1)));
                p.ribbon(WIND, a, b, (r0 + r1) * 0.14, argb(i % 3 == 0 ? PALE : WHITE, 0.75 * fade), false);
            }
            for (int i = 0; i < 16; i++) {
                double k = hash(s.seed + 601, i) * reach, age = ((t - LET_GO) * 1.5 + hash(s.seed + 602, i)) % 1;
                double[] at = lerp(front, head, k);
                double wk = lerp(w0, w1, k);
                at[1] = Math.min(at[1], s.user.y()) + wk * 0.5 * age + wk * 0.2;
                at = add(at, mul(s.side, (hash(s.seed + 603, i) < 0.5 ? -1 : 1) * wk * (0.8 + 0.6 * hash(s.seed + 607, i))));
                p.spin(PUFF, at, wk * (0.5 + 0.4 * age), age * 3, argb(i % 3 == 0 ? DARK : DUST, 0.85 * fade * (1 - age * 0.7)), false);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // the storm at it: the tube of wind running on over it, its rings turned along the way the wind goes, white wind winding along
        // it, grey dust rolling along the ground at its foot, black bits flying in it
        double storm = window(t, STORM, LAST, 0.2, 0.5);
        if (storm > 0) {
            double[] up = {0, 1, 0};
            double r = kt * 1.1;
            double[] axis = {b.x(), b.y() + r * 0.8, b.z()};
            for (int i = 0; i < 6; i++) {
                double k = (i + (t * 4) % 1) / 6 - 0.5, ang = t * 6 + i;
                double[] at = add(axis, mul(s.fwd, k * kt * 2.6));
                double rr = r * (0.9 + 0.2 * (i % 2));
                p.plane(i % 2 == 0 ? SWIRL : RING, at, add(mul(s.side, Math.cos(ang) * rr), mul(up, Math.sin(ang) * rr)), add(mul(s.side, -Math.sin(ang) * rr), mul(up, Math.cos(ang) * rr)),
                        argb(i % 3 == 0 ? SKY : WHITE, 0.55 * storm), true);
            }
            for (int i = 0; i < 10; i++) {
                double k0 = (t * 1.4 + hash(s.seed + 613, i)) % 1 - 0.6, k1 = k0 + 0.3;
                double ph = hash(s.seed + 614, i) * 2 * Math.PI + t * 7, rr = r * (0.6 + 0.4 * hash(s.seed + 615, i));
                double[] a = add(add(axis, mul(s.fwd, k0 * kt * 2.6)), add(mul(s.side, Math.cos(ph) * rr), mul(up, Math.sin(ph) * rr)));
                double[] c = add(add(axis, mul(s.fwd, k1 * kt * 2.6)), add(mul(s.side, Math.cos(ph + 1.3) * rr), mul(up, Math.sin(ph + 1.3) * rr)));
                p.ribbon(WIND, a, c, rr * 0.28, argb(i % 3 == 0 ? PALE : WHITE, 0.75 * storm), false);
            }
            for (int i = 0; i < 14; i++) {
                double along = ((t * 0.6 + hash(s.seed + 611, i)) % 1 * 2.6 - 1.0) * kt, sgn = i % 2 == 0 ? 1 : -1;
                double[] at = add(add(feet, mul(s.fwd, along)), mul(s.side, sgn * (r * 0.8 + kt * 0.4 * hash(s.seed + 612, i))));
                at[1] += kt * (0.15 + 0.25 * hash(s.seed + 616, i));
                p.spin(PUFF, at, kt * 0.4, along * 2, argb(i % 5 == 0 ? DARK : DUST, 0.85 * storm), false);
                if (i % 2 == 0) {
                    double az = -t * 5 + i;
                    double[] bit = add(add(axis, mul(s.fwd, along * 0.8)), add(mul(s.side, Math.cos(az) * r * 0.8), mul(up, Math.sin(az) * r * 0.8)));
                    p.spin(SHARD, bit, kt * 0.06, az * 2, argb(DARK, storm), false);
                }
            }
        }
        if (t >= BIGHIT) {
            double since = t - BIGHIT;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.1, WHITE, flash);
            if (t >= BURST) burst(s, p, b.at(0.4), kt * 3.4, kt * 2, 22, t - BURST, 1.2, PUFF, kt * 0.3, new int[]{DUST, PALE}, false, 621);
            double ring = since / 0.6;
            if (ring < 1) p.flat(SHOCK, feet, kt * (0.5 + 2.0 * outCubic(ring)), 0, argb(WHITE, 0.7 * (1 - ring)), true);
            // blades at the big hit: a dark navy one and a cyan one sweeping round it
            double sl = since / 0.5;
            if (sl < 1) {
                double[] mid = b.at(0.45), up = {0, 1, 0};
                for (int j = 0; j < 2; j++) {
                    double a0 = (j == 0 ? 0.6 : 3.8) + sl * 2.4, rr = kt * (1.2 + 0.2 * j);
                    for (int k = 0; k < 6; k++) {
                        double a = a0 - k * 0.18, a1 = a - 0.18;
                        double[] q0 = add(mid, add(mul(s.side, Math.cos(a) * rr), mul(up, Math.sin(a) * rr)));
                        double[] q1 = add(mid, add(mul(s.side, Math.cos(a1) * rr), mul(up, Math.sin(a1) * rr)));
                        p.ribbon(STREAK, q0, q1, kt * 0.07 * (1 - k / 6.0), argb(j == 0 ? NAVY : CYAN, 0.9 * quarter(1 - sl)), j == 1);
                    }
                }
            }
        }
        // the shock: an inner ring of wind and the outer one running out over the field, grey dust round the edge
        shock(s, p, t - LAST, SKY, WHITE, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, gone = 1 - smooth((u - 0.8) / 0.6), out = outCubic(Math.min(1, u / 1.1));
            if (gone > 0) p.flat(RING, feet, kt * (0.4 + 1.6 * out), 0, argb(WHITE, 0.7 * quarter(gone)), true);
            for (int i = 0; i < 16 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 631, i)) / 16, d = kt * (0.8 + (3.2 + 0.8 * hash(s.seed + 632, i)) * out);
                double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.2 + 0.15 * hash(s.seed + 633, i)), b.z() + Math.sin(az) * d};
                p.spin(PUFF, at, kt * 0.4, az, argb(i % 5 == 0 ? DARK : DUST, 0.85 * quarter(gone)), false);
            }
        }
    }
}
