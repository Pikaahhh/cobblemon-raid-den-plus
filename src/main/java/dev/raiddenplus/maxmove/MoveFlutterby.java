package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

/** Max Flutterby's effect, timed like Sword and Shield's. */
final class MoveFlutterby extends MaxMoveFx.Move {
    static final double MUZZLE = 6 / 60.0;
    static final double SWARM = 51 / 60.0;
    static final double ARRIVE = 97 / 60.0;
    static final double HITS = 119 / 60.0;
    static final double FLASHES = 156 / 60.0;
    static final double BIGFLASH = 181 / 60.0;
    static final double DOME = 213 / 60.0;
    static final double LAST = 289 / 60.0;
    private static final int LIME = 0xA8F03C;
    private static final int GREEN = 0x3CD878;
    private static final int TEAL = 0x2CC8C0;
    private static final int CYAN = 0x6AE8FF;
    private static final int YELLOW = 0xFFF070;
    private static final int PALE = 0xEAFFF4;
    private static final int DARK = 0x0E3A3A;
    private static final int SLAB = 0x98FFF0;
    private static final int[] GLITTER = {YELLOW, CYAN, LIME, PALE, GREEN, TEAL};

    private static final int TOP = 284 * CELL;
    private static final int DOMES = TOP;
    private static final int DOME_TOPS = TOP + 256;
    private static final int FLAMES = TOP + 384;
    private static final int SWIRL = TOP + 480;
    private static final int MASS = TOP + 512;
    private static final int MASS_TOPS = TOP + 576;
    private static final int STARS = TOP + 576;
    private static final int SMALL = TOP + 640;
    private static final int GROUND = TOP + 672;
    private static final double[][] SWELL = {{0, 0.24}, {0.05, 0.86}, {0.11, 1.1}, {0.28, 1.31}, {0.57, 1.45}, {1, 1.54}};
    private static final double[][] LUMP = {{0, 0.13}, {0.08, 0.74}, {0.22, 1}, {0.42, 1.16}, {1, 1.26}};
    private static final double[][] BURSTS = {{6 / 60.0, 0.78, 0.74}, {11 / 60.0, -0.82, 0.30}, {16 / 60.0, 0.70, 0.16},
            {26 / 60.0, -0.66, 0.86}};
    private static final int BUTTERFLIES = 34;

    MoveFlutterby() {
        super("maxflutterby", "Max Flutterby", 758, 6.3);
    }

    @Override
    public double launch() {
        return SWARM;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("bursts round the user", MUZZLE), new Beat("the swarm let go", SWARM),
                new Beat("butterflies at the target", ARRIVE), new Beat("hit: the many hits pile up", HITS), new Beat("flashes", FLASHES),
                new Beat("the big flash", BIGFLASH), new Beat("the dome of plates", DOME),
                new Beat("shock: it breaks, streaks over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("flutterby_shock", 12 / 60.0, Cue.HIT), new Cue("flutterby", 12 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SWARM + 0.25, MaxMoveCam.USER, MaxMoveCam.pose(27, 1.9, 0.4, 0.52, 60),
                        MaxMoveCam.pose(22, 1.75, 0.45, 0.55, 60)),
                MaxMoveCam.shot(SWARM + 0.25, DOME, MaxMoveCam.TARGET, MaxMoveCam.pose(28, 4.4, 0.9, 0.6, 60),
                        MaxMoveCam.pose(20, 4.0, 1.15, 0.6, 60)),
                MaxMoveCam.shot(DOME, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 4.0, 0.6, 0.85, 62),
                        MaxMoveCam.pose(6, 4.5, 0.85, 0.85, 62)),
                MaxMoveCam.shot(LAST, 6.3, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 5.0, 1.6, 0.5, 62),
                        MaxMoveCam.pose(6, 6.0, 1.9, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        if (t < SWARM + 0.6) user(s, p, t);
        swarm(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            target(s, p, b, t);
        }
    }

    private static double[] spot(Scene s, int k) {
        double wide = Math.max(1, s.user.w() * 0.75 / s.ku());
        return s.atFront(BURSTS[k][2], 0.1, BURSTS[k][1] * wide);
    }

    private static void user(Scene s, Painter p, double t) {
        double ku = s.ku();
        for (int k = 0; k < BURSTS.length; k++) {
            double since = t - BURSTS[k][0];
            if (since < 0 || since > 0.85) continue;
            double[] at = spot(s, k);
            double near = p.nearFade(at);
            double size = p.fit(at, ku * 0.34);
            if (since < 0.46) {
                int step = (int) (since * 15);
                double grow = (since < 0.1 ? 0.5 + 5 * since : 1) * (0.86 + 0.22 * hash(s.seed + 701 + k, step));
                sprite(p, at, size * grow, size * grow, Math.floor(8 * hash(s.seed + 702 + k, step)) * Math.PI / 4 + 0.2, 128, STARS, 64,
                        64, WHITE, false);
                if (step < 2) p.sprite(RING, at, size * (0.6 + 3 * since), argb(PALE, 0.9 * near), true);
            } else {
                double u = (since - 0.46) / 0.39;
                for (int i = 0; i < 2; i++) {
                    sprite(p, at, size * (0.7 + (0.95 + 0.4 * i) * outCubic(u)), size * (0.7 + (0.95 + 0.4 * i) * outCubic(u)),
                            0.35 + i * 0.22, 192, STARS, 64, 64, argb(0xFFFFFF, quarter((1 - u) / 0.5)), false);
                }
                p.sprite(FLASH, at, size * 0.9 * (1 - u), argb(PALE, 0.9 * near), true);
            }
            burst(s, p, at, ku * 1.5, 0, 12, since, 0.5, SPARK, ku * 0.03, GLITTER, true, 704 + k);
            burst(s, p, at, ku * 1.9, 0, 14, since - 0.46, 0.4, SPARK, ku * 0.035, GLITTER, true, 714 + k);
        }
    }

    private static void butterfly(Painter p, double[] at, double size, double tilt, double beat, int colour) {
        double c = Math.cos(tilt);
        double s = Math.sin(tilt);
        double open = Math.cos(beat);
        double fold = Math.sin(beat);
        double near = clamp01(len(sub(at, p.eye)) - 1.2);
        if (near <= 0) return;
        double[] across = add(mul(p.right, c), mul(p.up, s));
        double[] up = add(mul(p.right, -s * size), mul(p.up, c * size));
        double[] out = norm(sub(p.eye, at));
        for (int k = -1; k <= 1; k += 2) {
            double[] half = add(mul(across, size * open * 0.5), mul(out, k * size * fold * 0.5));
            plane(p, add(at, mul(half, k)), half, up, 32 * colour + (k < 0 ? 0 : 16), SMALL, 16, 32, argb(0xFFFFFF, quarter(near)), false);
        }
    }

    private static void swarm(Scene s, Painter p, double t) {
        if (t < 31 / 60.0 || t > LAST + 0.3) return;
        Body u = s.user;
        Body b = s.target();
        double ku = s.ku();
        double kt = s.kt(b);
        for (int i = 0; i < BUTTERFLIES; i++) {
            long h = s.seed + 711;
            double born = 33 / 60.0 + 0.35 * hash(h, i);
            double leave = SWARM + 0.35 * hash(h + 1, i);
            double arrive = ARRIVE + 0.45 * hash(h + 2, i);
            double az = 2 * Math.PI * hash(h + 3, i) + t * (1.6 + hash(h + 9, i));
            if (t < born) continue;
            boolean stays = i % 3 == 0;
            double hit = HITS + 0.8 * hash(h + 4, i);
            if (!stays && t > hit) continue;
            double up = 0.25 + 0.7 * hash(h + 5, i);
            double size;
            double round = b.w() * 0.55 + kt * (0.55 + 0.5 * hash(h + 6, i));
            if (stays && t > HITS) {
                round += kt * 1.1 * smooth((t - HITS) / 0.5) + kt * 0.9 * smooth((t - DOME) / 0.4);
            } else {
                round *= 1 - 0.75 * smooth((t - arrive) / Math.max(0.1, hit - arrive));
            }
            double[] there = {b.x() + Math.cos(az) * round,
                    b.y() + kt * (up + (t > DOME ? 0.8 * smooth((t - DOME) / 0.4) : 0) + 0.06 * Math.sin(t * 5 + i)),
                    b.z() + Math.sin(az) * round};
            double[] at;
            if (t < leave) {
                double r = Math.max(u.w() * 0.62, ku * 0.4) + ku * 0.2 * hash(h + 6, i);
                double in = outCubic((t - born) / 0.3);
                double[] ring = {u.x() + Math.cos(az) * r, u.y() + u.h() * up, u.z() + Math.sin(az) * r};
                at = lerp(spot(s, i % BURSTS.length), ring, in);
                size = ku * 0.07 * (0.4 + 0.6 * in);
            } else if (t < arrive) {
                double k = smooth((t - leave) / (arrive - leave));
                double[] from = {u.x() + s.fwd[0] * u.w() * 0.7 + Math.cos(az) * ku * 0.4, u.y() + u.h() * up,
                        u.z() + s.fwd[2] * u.w() * 0.7 + Math.sin(az) * ku * 0.4};
                double[] over = add(lerp(from, there, 0.5), new double[]{(hash(h + 7, i) - 0.5) * s.dist * 0.5,
                        s.dist * (0.04 + 0.16 * hash(h + 8, i)), (hash(h + 10, i) - 0.5) * s.dist * 0.5});
                at = curve(from, over, there, k);
                size = lerp(ku * 0.07, kt * 0.15, k);
            } else {
                at = there;
                size = kt * 0.15;
            }
            size = Math.min(size * (0.8 + 0.5 * hash(h + 11, i)), p.fit(at, kt + ku) * 0.45);
            if (t > LAST) size *= quarter(1 - (t - LAST) / 0.3);
            double beat = 1.15 * Math.abs(Math.sin(t * 13 + i * 1.7));
            butterfly(p, at, size, Math.sin(az) * 0.5 + 0.3 * Math.sin(t * 4 + i), beat, i % 4);
            if (i % 2 == 0) {
                p.sprite(GLOW, at, Math.min(size * 1.1, p.fit(at, size * 1.1) * 0.4), argb(GLITTER[i % GLITTER.length], 0.25), true);
            }
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < ARRIVE) return;
        double kt = s.kt(b);
        double lift = 0.012 + kt * 0.0015;
        double[] feet = {b.x(), b.y() + 0.02, b.z()};
        double[] mid = b.at(0.45);
        rising(s, p, feet, kt * 1.3, kt * 1.2, 34, 0.6, t, ARRIVE, DOME, SPARK, kt * 0.045, GLITTER, 731);
        if (t >= HITS && t < DOME + 0.1) hits(s, p, b, t, kt, feet, mid);
        if (t >= DOME) dome(s, p, b, t, kt, feet, lift);
        if (b == s.target()) shock(s, p, t - LAST, LIME, GREEN, 3.6);
        if (s.hit && t >= LAST) {
            field(p, b, kt, t - LAST, 128, GROUND, 128, 0, FLAMES, 32, 3, 0.55);
            double u = t - LAST;
            double reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0)));
            double gone = 1 - smooth((u - 0.8) / 0.6);
            for (int i = 0; i < 32 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 761, i);
                double d = reach * (0.3 + 0.7 * hash(s.seed + 762, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.06, b.z() + Math.sin(az) * d};
                if (i % 4 == 3) {
                    p.flat(SHARD, at, kt * 0.25, az, argb(DARK, 0.9 * quarter(gone)), false);
                } else {
                    p.flat(SHARD, at, kt * 0.25, az, argb(i % 3 == 0 ? LIME : i % 3 == 1 ? TEAL : GREEN, 0.85 * quarter(gone)), true);
                }
            }
        }
    }

    private static void hits(Scene s, Painter p, Body b, double t, double kt, double[] feet, double[] mid) {
        double since = t - HITS;
        double foot = Math.max(b.w() * 0.35, kt * 0.3);
        int step = (int) (since * 12);
        double left = quarter(1 - (t - DOME) / 0.1);
        double half = kt * 3.1 * (since < 0.08 ? 0.7 : 1) * (step % 2 == 0 ? 1 : 0.94);
        int f = since < 0.08 ? 0 : 1;
        ground(p, feet, half, (step % 3) * 0.7, 128 * f, GROUND, 128, argb(0xFFFFFF, left));
        for (int i = 0; i < 13; i++) {
            double age = aged(t, HITS + 0.095 * i, 0.5);
            if (age < 0) continue;
            double late = smooth((t - BIGFLASH) / 0.2);
            double az = i * 2.4;
            double r = kt * (0.62 + 0.22 * hash(s.seed + 733, i) + 0.15 * late) * keyed(LUMP, age) + foot * 0.6;
            double off = i == 0 ? 0 : foot * (0.45 + 0.75 * hash(s.seed + 734, i));
            double[] at = {b.x() + Math.cos(az) * off, b.y() + (i % 3 == 2 ? kt * 0.4 : 0), b.z() + Math.sin(az) * off};
            int torn = age > 0.62 ? 1 : 0;
            MoveShapes.dome(p, at, r, r * (1.15 + 0.2 * hash(s.seed + 735, i)), az, 0, MASS + 32 * torn, 64 * torn, MASS_TOPS, 64,
                    argb(0xFFFFFF, age > 0.85 ? 0.75 : 1), false, torn == 1 ? BOTH : NEAR);
        }
        for (int i = 0; i < 4; i++) {
            double cyc = since * 5 + i * 0.25;
            long gen = (long) Math.floor(cyc) * 4 + i;
            double age = cyc - Math.floor(cyc);
            double az = 2 * Math.PI * hash(s.seed + 736, gen);
            double[] out = add(mul(p.right, Math.cos(az)), mul(p.up, Math.sin(az)));
            double[] q = p.onFront(b, 0.5);
            double from = kt * (0.75 + 0.7 * age) * p.kept(mid, q);
            double size = kt * 0.42 * p.kept(mid, q);
            if (t < DOME) {
                sprite(p, add(q, mul(out, from)), size * (0.6 + 0.5 * age), size * (0.6 + 0.5 * age), az, age < 0.4 ? 128 : 192, STARS, 64,
                        64, argb(0xFFFFFF, quarter((1 - age) / 0.5)), false);
            }
        }
        for (int i = 0; i < 7; i++) {
            double age = aged(t, FLASHES + 0.06 * i, 0.22);
            if (age < 0) continue;
            double[] q = p.onFront(b, 0.2 + 0.9 * hash(s.seed + 741, i));
            q = add(q, mul(p.right, kt * 1.7 * (hash(s.seed + 742, i) - 0.5)));
            p.spin(FLASH, q, p.fit(q, kt * 0.55 * (1 - age)), 0, argb(0xFFFFFF, 0.95), true);
        }
        double big = 1 - Math.abs(t - BIGFLASH - 0.08) / 0.3;
        if (t > BIGFLASH && big > 0) {
            double[] q = p.onFront(b, 0.5);
            p.spin(RAYS, q, p.fit(q, kt * 1.9), 0.3, argb(0xD8FFC0, quarter(big)), true);
            double far = kt * 3.2 * outCubic((t - BIGFLASH) / 0.15);
            p.ribbon(STREAK, add(q, mul(p.right, -far)), add(q, add(mul(p.right, far), mul(p.up, kt * 0.35))), kt * 0.09 * big,
                    argb(0xFFFFFF, quarter(big)), true);
        }
        for (int i = 0; i < 3; i++) {
            double age = aged(t, BIGFLASH + 0.09 * i, 0.6);
            if (age < 0) continue;
            double r = kt * (0.9 + 2.3 * outCubic(age) + 0.3 * i);
            double h = kt * 0.42 * (1 - 0.4 * age);
            wall(p, feet, new double[][]{{r * 1.06, h}, {r, 0}}, i * 2.1 + age, 0, SWIRL, 256, 32, argb(0xFFFFFF, quarter((1 - age) / 0.4)),
                    false, BOTH);
        }
    }

    private static void dome(Scene s, Painter p, Body b, double t, double kt, double[] feet, double lift) {
        double age = (t - DOME) / 2.5;
        double broke = clamp01((t - LAST) / 0.5);
        double wide = Math.max(1, b.w() * 0.62 / kt);
        if (broke >= 1 && t > LAST + 1) return;
        double r = kt * 1.36 * wide * keyed(SWELL, Math.min(1, age));
        double h = r * 0.88;
        double grow = keyed(SWELL, Math.min(1, age)) / 1.45;
        ground(p, new double[]{feet[0], feet[1] + lift, feet[2]}, kt * 4.5 * wide * grow * (1 + 0.25 * outCubic(broke)), 0.4,
                128 * (t < LAST ? 0 : 1), GROUND + 128, 128, argb(0xFFFFFF, quarter(1 - (t - LAST - 0.5) / 0.4)));
        for (int i = 0; i < 9 && broke < 1; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 751, i)) / 9;
            double d = r * (1.28 + 0.3 * hash(s.seed + 752, i));
            double size = kt * (0.26 + 0.26 * hash(s.seed + 753, i));
            double pop = outCubic((t - DOME) / 0.14) * (1 - broke);
            p.block(ROCK, new double[]{b.x() + Math.cos(az) * d, b.y() + size * 0.22 * pop, b.z() + Math.sin(az) * d}, size, size * 0.14,
                    size * 0.7 * pop, az + Math.PI / 2, 0.35 + 0.35 * hash(s.seed + 754, i), argb(SLAB, 1));
        }
        int f = (int) (t * 8) % 8;
        double turn = 0.3;
        if (broke < 1) {
            MoveShapes.dome(p, feet, r * (1 + 0.1 * broke), h * (1 + 0.1 * broke), turn, 0, DOMES + 32 * f, 64 * (f % 4),
                    DOME_TOPS + 64 * (f / 4), 64, argb(0xFFFFFF, quarter((1 - broke) / 0.5)), false, broke > 0 ? BOTH : NEAR,
                    kt * 2.6 * broke, kt * 1.2 * broke * broke);
        }
        if (broke == 0) {
            double tall = kt * 0.62 * Math.min(1, age * 14);
            for (int i = 0; i < 2; i++) {
                int g = ((int) (t * 11) + i) % 3;
                wall(p, b.feet(), new double[][]{{r * (1.02 + 0.07 * i), tall * (1 - 0.3 * i)}, {r * (1.04 + 0.08 * i), 0}},
                        i * 1.7 + Math.floor(t * 11) * 0.9, 0, FLAMES + 32 * g, 256, 32, WHITE, false, i == 0 ? NEAR : BOTH);
            }
            double flash = 1 - (t - DOME) / 0.16;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.6, 0xE8FFC0, flash);
        }
        for (int i = 0; i < 52; i++) {
            double life = 0.62 + 0.4 * hash(s.seed + 755, i);
            double cyc = (t - DOME) / life - (i < 26 ? 0 : hash(s.seed + 756, i));
            if (cyc < 0) continue;
            long gen = (long) Math.floor(cyc) * 52 + i;
            double u = cyc - Math.floor(cyc);
            if (t - u * life > LAST) continue;
            double az = 2 * Math.PI * hash(s.seed + 757, gen);
            double el = 0.12 + 1.15 * hash(s.seed + 758, gen);
            double d = r * (0.98 + (0.4 + 0.75 * hash(s.seed + 759, gen)) * outCubic(u));
            double[] at = {b.x() + Math.cos(az) * Math.cos(el) * d, b.y() + Math.sin(el) * d * 0.95 - kt * 0.35 * u * u,
                    b.z() + Math.sin(az) * Math.cos(el) * d};
            if (at[1] < b.y()) continue;
            double size = kt * (i % 7 == 0 ? 0.24 : 0.07 + 0.08 * hash(s.seed + 760, gen)) * (u > 0.8 ? quarter((1 - u) / 0.2) : 1);
            sprite(p, at, size, size, Math.floor((hash(s.seed + 763, gen) + u) * 8) * Math.PI / 4, 128 + 32 * (gen & 3), SMALL, 32, 32,
                    WHITE, false);
        }
        rising(s, p, feet, r * 1.5, kt * 2.2, 26, 0.8, t, DOME, LAST - 0.4, SPARK, kt * 0.06, new int[]{CYAN, LIME, YELLOW}, 764);
    }
}
