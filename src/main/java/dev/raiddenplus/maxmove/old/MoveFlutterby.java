package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Flutterby, timed from Sword's eg758_shock.bseq (frame numbers at 60 a second). Sparkles burst at the user at 6, 11, 16 and 26
 * (sound at 12, covering the whole move), butterflies gather from 31 and the swarm is let go at 51. It reaches the target at 97,
 * lands its many hits at 119, flashes at 156 and 181, then a faceted lime dome (Painter.dome) swells over the target, throws off
 * dark shards and bursts at 213. Green and teal shards run out over the field at 289.
 * <p>The colours are yellow, cyan, lime and white: the first sparkle is yellow and the butterflies pale yellow, cyan, lime and
 * white. The many hits are a white mass of light bigger than the target with lime, cyan and yellow slashes, blue flames lick up
 * round the dome's foot, and the shock runs green over the field with black shards among the lime, teal and green ones.
 */
final class MoveFlutterby extends MaxMoveFx.Move {
    static final double MUZZLE = 6 / 60.0, SWARM = 51 / 60.0, ARRIVE = 97 / 60.0, HITS = 119 / 60.0, FLASHES = 156 / 60.0, BIGFLASH = 181 / 60.0, DOME = 213 / 60.0,
            LAST = 289 / 60.0;
    private static final int LIME = 0xA8F03C, GREEN = 0x3CD878, TEAL = 0x2CC8C0, CYAN = 0x6AE8FF, YELLOW = 0xFFF070, PALE = 0xEAFFF4, WHITE = 0xFFFFFF, DARK = 0x0E3A3A,
            BLUE = 0x3C9CFF;
    private static final int[] WINGS = {YELLOW, CYAN, LIME, PALE, GREEN, TEAL};

    MoveFlutterby() {
        super("maxflutterby", "Max Flutterby", 758, 6.3);
    }

    @Override
    public double launch() {
        return SWARM;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("sparkles at the user", MUZZLE), new Beat("the swarm let go", SWARM), new Beat("butterflies at the target", ARRIVE),
                new Beat("hit: the many slashes", HITS), new Beat("flashes", FLASHES), new Beat("the big flash", BIGFLASH), new Beat("the dome bursts", DOME),
                new Beat("shock: shards over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("flutterby_shock", 12 / 60.0, Cue.HIT), new Cue("flutterby", 12 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SWARM + 0.2, MaxMoveCam.USER, MaxMoveCam.pose(8, 1.6, 0.3, 0.55, 58), MaxMoveCam.pose(4, 1.45, 0.32, 0.6, 58)),
                MaxMoveCam.shot(SWARM + 0.2, BIGFLASH, MaxMoveCam.TARGET, MaxMoveCam.pose(26, 3.6, 0.6, 0.7, 60), MaxMoveCam.pose(22, 3.3, 0.55, 0.7, 60)),
                MaxMoveCam.shot(BIGFLASH, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 3.0, 0.3, 0.9, 62), MaxMoveCam.pose(8, 3.4, 0.35, 1.0, 62)),
                MaxMoveCam.shot(LAST, 6.3, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // sparkles bursting at the user, butterflies gathering round it
        double[] front = s.atStart(0.15);
        double[] bursts = {6 / 60.0, 11 / 60.0, 16 / 60.0, 26 / 60.0};
        for (int k = 0; k < 4; k++) {
            double since = t - bursts[k];
            if (since < 0 || since > 0.6) continue;
            double[] at = add(front, new double[]{(hash(s.seed + 701, k) - 0.5) * ku * 0.6, (hash(s.seed + 702, k) - 0.5) * ku * 0.5, (hash(s.seed + 703, k) - 0.5) * ku * 0.6});
            p.spin(FLASH, at, ku * 0.18 * (1 - since / 0.6), since * 4, argb(WINGS[k], 0.9), true);
            burst(s, p, at, ku * 1.2, 0, 10, since, 0.6, SPARK, ku * 0.025, WINGS, true, 704 + k);
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the swarm: butterflies circling the user, then flying out to the target on their own curves, then round the target
        for (int i = 0; i < 30; i++) {
            double born = 31 / 60.0 + 0.5 * hash(s.seed + 711, i);
            if (t < born || t > DOME + 0.1) continue;
            double leave = SWARM + 0.4 * hash(s.seed + 712, i), arrive = ARRIVE + 0.4 * hash(s.seed + 713, i);
            double az = 2 * Math.PI * hash(s.seed + 714, i) + t * 2.2;
            double[] at;
            if (t < leave) {
                double r = u.w() * 0.6 + ku * 0.25;
                at = new double[]{u.x() + Math.cos(az) * r, u.y() + u.h() * (0.3 + 0.6 * hash(s.seed + 715, i)), u.z() + Math.sin(az) * r};
            } else if (t < arrive) {
                double k = smooth((t - leave) / (arrive - leave));
                double[] a = s.atFront(0.3 + 0.6 * hash(s.seed + 715, i), 0.3, (hash(s.seed + 716, i) - 0.5) * 1.2);
                double[] c = add(lerp(a, b0.at(0.5), 0.5), new double[]{(hash(s.seed + 717, i) - 0.5) * s.dist * 0.6, s.dist * 0.15 * hash(s.seed + 718, i), (hash(s.seed + 719, i) - 0.5) * s.dist * 0.6});
                double rr = b0.w() * 0.6 + kt0 * 0.5;
                double[] b = {b0.x() + Math.cos(az) * rr, b0.y() + kt0 * (0.2 + 0.8 * hash(s.seed + 715, i)), b0.z() + Math.sin(az) * rr};
                at = curve(a, c, b, k);
            } else {
                double rr = (b0.w() * 0.6 + kt0 * 0.5) * (1 - 0.4 * smooth((t - arrive) / 0.6));
                at = new double[]{b0.x() + Math.cos(az) * rr, b0.y() + kt0 * (0.2 + 0.8 * hash(s.seed + 715, i)), b0.z() + Math.sin(az) * rr};
            }
            double size = lerp(ku * 0.06, kt0 * 0.12, smooth((t - leave) / Math.max(0.01, arrive - leave))) * (1 + 0.4 * hash(s.seed + 720, i));
            double flap = 0.35 + 0.65 * Math.abs(Math.sin(t * 22 + i));
            p.card(BUTTERFLY, at, size * flap, size, argb(WINGS[i % WINGS.length], 0.95), false);
            p.sprite(GLOW, at, size * 1.3, argb(WINGS[i % WINGS.length], 0.3), true);
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] mid = b.at(0.45), feet = {b.x(), b.y() + 0.05, b.z()};
        // the many hits: green slashes across it, a puff of white
        double hits = window(t, HITS, BIGFLASH + 0.2, 0.05, 0.3);
        if (hits > 0) {
            int step = (int) Math.floor((t - HITS) / 0.1);
            for (int i = 0; i < 4; i++) {
                long id = step * 4L + i;
                double ang = Math.PI * hash(s.seed + 731, id), len = kt * (0.9 + 0.5 * hash(s.seed + 732, id));
                double[] dir = add(mul(s.side, Math.cos(ang)), new double[]{0, Math.sin(ang), 0});
                double[] c = add(mid, new double[]{(hash(s.seed + 733, id) - 0.5) * kt * 0.6, (hash(s.seed + 734, id) - 0.5) * kt * 0.6, 0});
                p.ribbon(STREAK, sub(c, mul(dir, len)), add(c, mul(dir, len)), kt * 0.12, argb(i % 3 == 0 ? LIME : i % 3 == 1 ? CYAN : YELLOW, 0.9 * hits), true);
            }
            // the many hits: a white mass of light bigger than the target
            p.sprite(PUFF, mid, kt * 1.1 * hits, argb(WHITE, 0.65 * hits), false);
        }
        // flashes, then the big flash
        for (int i = 0; i < 6; i++) {
            double at = FLASHES + 0.07 * i, since = t - at;
            if (since < 0 || since > 0.25) continue;
            double[] q = add(mid, new double[]{(hash(s.seed + 741, i) - 0.5) * kt, (hash(s.seed + 742, i) - 0.5) * kt, (hash(s.seed + 743, i) - 0.5) * kt});
            p.spin(FLASH, q, kt * 0.35 * (1 - since / 0.25), since * 5, argb(WHITE, 0.9), true);
        }
        double big = window(t, BIGFLASH, BIGFLASH + 0.4, 0.05, 0.3);
        if (big > 0) p.lightOn(b, 0.45, kt * 1.2, 0xE8FFE0, big);
        // the dome: a faceted lime dome of light swelling over it, glowing veins turning over it, rings of light at its foot, dark
        // shards flying off it; then it bursts into dark teal shards
        if (t >= DOME) {
            double since = t - DOME, grow = outCubic(since / 0.3), fade = 1 - smooth((since - 0.75) / 0.45);
            if (fade > 0) {
                double r = kt * 1.7 * grow, turn = Math.floor(since * 10) * 0.05;
                double[] foot = {b.x(), b.y() + 0.02, b.z()};
                p.dome(SOLID, foot, r, r * 0.85, 10, 3, turn, argb(LIME, 0.3 * quarter(fade)), false);
                p.dome(CRACK, foot, r * 1.01, r * 0.86, 10, 3, -turn * 1.5, argb(LIME, 0.8 * quarter(fade)), true);
                p.dome(CRACK, foot, r * 0.97, r * 0.82, 10, 3, turn * 2 + 0.3, argb(CYAN, 0.45 * quarter(fade)), true);
                for (int i = 0; i < 2; i++)
                    p.flat(RING, new double[]{b.x(), b.y() + 0.05 + kt * 0.04 * i, b.z()}, r * (1.02 + 0.08 * i), since * (i % 2 == 0 ? 1 : -1), argb(i == 0 ? CYAN : LIME, 0.8 * quarter(fade)), true);
                rising(s, p, foot, r * 0.95, r * 0.9, 30, 0.6, t, DOME, DOME + 0.9, SHARD, kt * 0.07, new int[]{DARK, TEAL, DARK, LIME}, 752);
                // blue flames licking up round its foot
                for (int i = 0; i < 14; i++) {
                    double az = 2 * Math.PI * (i + hash(s.seed + 753, i)) / 14, fl = 0.7 + 0.3 * hash(s.seed + 754, i);
                    p.phase = hash(s.seed + 755, i);
                    p.pillar(WISP, new double[]{b.x() + Math.cos(az) * r, b.y(), b.z() + Math.sin(az) * r}, kt * 0.12 * fl, kt * 0.4 * fl * grow, argb(i % 3 == 0 ? CYAN : BLUE, 0.85 * quarter(fade)), true);
                }
                p.phase = 0;
            }
            burst(s, p, mid, kt * 3.6, kt * 3, 34, since - 0.75, 1.4, SHARD, kt * 0.12, new int[]{DARK, TEAL, DARK, LIME}, false, 751);
        }
        // the shock: green and teal shards running out over the field
        shock(s, p, t - LAST, LIME, GREEN, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.8) / 0.6);
            for (int i = 0; i < 32 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 761, i), d = reach * (0.3 + 0.7 * hash(s.seed + 762, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.06, b.z() + Math.sin(az) * d};
                if (i % 4 == 3) p.flat(SHARD, at, kt * 0.25, az, argb(DARK, 0.9 * quarter(gone)), false);
                else p.flat(SHARD, at, kt * 0.25, az, argb(i % 3 == 0 ? LIME : i % 3 == 1 ? TEAL : GREEN, 0.85 * quarter(gone)), true);
            }
        }
    }
}
