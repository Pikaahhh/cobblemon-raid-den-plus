package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

/**
 * Max Steelspike, timed from Sword's eg774_shock sequence (60 frames a second). Steel spikes burst up round the user, a line of
 * them runs over the ground to the target and breaks up all round it, and two great ones cross at it and splay out in a V. Rings of
 * steel teeth roll out over the field.
 */
final class MoveSteelspike extends MaxMoveFx.Move {
    static final double AURA = 6 / 60.0, FEET = 33 / 60.0, LINE = 87 / 60.0, CROSS = 165 / 60.0, BIG = 200 / 60.0, LAST = 289 / 60.0;
    private static final int STEEL_GREY = 0xD8DCE6, BRIGHT = 0xFFFFFF, BLUEISH = 0xA8C0E0, DARKSTEEL = 0x6A7084;
    private static final int[] DASH = {0xFFFFFF, 0xC8FFF0, 0xFFFFFF, 0xFFF4B0, 0xFFFFFF, 0xD8D0FF};

    // the first texel row of each piece in the atlas
    private static final int TOP = 313 * CELL, SPIKES = TOP, POOLS = TOP + 64, GROUND = TOP + 128, RINGS = TOP + 384, BUBBLES = TOP + 480, SMALL = TOP + 480;
    /**
     * A spike's height as it bursts up, a great one's, the ring's width and height over its life, and a glint's flicker (Sword's
     * scale keys).
     */
    private static final double[][] BURST = {{0, 0.02}, {0.15, 0.62}, {0.45, 0.93}, {0.6, 1.04}, {1, 1}}, GREAT = {{0, 0.1}, {0.15, 0.84}, {0.45, 1.02}, {1, 1}},
            ROLL = {{0, 1}, {0.19, 2.81}, {0.48, 4.6}, {0.7, 5.36}, {0.84, 5.73}, {1, 6}}, TEETH = {{0, 0.59}, {0.19, 1.3}, {0.48, 3.07}, {0.7, 3.58}, {0.84, 3.05}, {0.93, 2.02}, {1, 0}},
            GLINTS = {{0, 1.98}, {0.2, 0.56}, {0.38, 1.23}, {0.46, 0.86}, {0.59, 0.08}, {0.78, 0.86}, {0.93, 0.34}, {1, 0.56}};
    private static final int ALONG = 22, ROUND = 17;

    MoveSteelspike() {
        super("maxsteelspike", "Max Steelspike", 774, 6.0);
    }

    @Override
    public double launch() {
        return FEET;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the bubble and dashes of light", AURA), new Beat("spikes round its feet", FEET), new Beat("the line of spikes runs", LINE),
                new Beat("hit: a thicket of spikes", CROSS), new Beat("two great spikes cross, rings of teeth roll out", BIG), new Beat("shock: a ring of spikes", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("steelspike", 16 / 60.0, Cue.ALWAYS), new Cue("steelspike_shock", 271 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, LINE, MaxMoveCam.USER, MaxMoveCam.pose(27, 1.9, 0.45, 0.6, 58), MaxMoveCam.pose(22, 2.1, 0.5, 0.45, 60)),
                // low beside the line as it starts, then from the target's side as it comes in
                MaxMoveCam.shot(LINE, LINE + 0.6, MaxMoveCam.USER, MaxMoveCam.pose(-72, 1.9, 0.35, 0.3, 64, 0.22), MaxMoveCam.pose(-84, 2.1, 0.5, 0.3, 64, 0.55)),
                MaxMoveCam.shot(LINE + 0.6, CROSS, MaxMoveCam.TARGET, MaxMoveCam.pose(32, 4.4, 0.45, 0.5, 60), MaxMoveCam.pose(25, 4.0, 0.45, 0.65, 60)),
                MaxMoveCam.shot(CROSS, BIG, MaxMoveCam.TARGET, MaxMoveCam.pose(24, 3.9, 0.45, 0.7, 60), MaxMoveCam.pose(18, 4.0, 0.5, 0.75, 60)),
                MaxMoveCam.shot(BIG, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 4.1, 0.75, 1.0, 64), MaxMoveCam.pose(4, 5.0, 1.25, 0.85, 64)),
                MaxMoveCam.shot(LAST, 6.0, MaxMoveCam.TARGET, MaxMoveCam.pose(8, 5.0, 1.6, 0.5, 62), MaxMoveCam.pose(2, 6.0, 1.9, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        if (t < LINE + 0.1) user(s, p, s.user, t);
        if (t >= LINE && t < LAST + 0.4) line(s, p, s.target(), t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t, t < CROSS ? s.side : across(shots(), s, s.target(), BIG + 0.6));
    }

    /**
     * A spike bursting up at born and sinking from gone, leaning by shares of its height along x and z, in a splash of steel. seed
     * picks its picture and its turn.
     */
    private static void steel(Painter p, double[] at, double tall, double leanX, double leanZ, double t, double born, double gone, long seed, boolean pool) {
        double up = keyed(BURST, Math.min(1, (t - born) / 0.18)) * (t < gone ? 1 : 1 - smooth((t - gone) / 0.22));
        if (t < born || up <= 0.02) return;
        double wide = tall * (0.21 + 0.05 * hash(seed, 1)), since = t - born;
        if (pool) ground(p, new double[]{at[0], at[1] + 0.006 + tall * 0.002 + 0.004 * hash(seed, 4), at[2]}, wide * 2.5 * outCubic(since / 0.2) * Math.min(1, up * 2), 2 * Math.PI * hash(seed, 2), 128 + 64 * (int) (2 * hash(seed, 3)), POOLS, 64, WHITE, 2);
        double h = tall * up;
        spike(p, new double[]{at[0], at[1] - tall * 0.02, at[2]}, new double[]{leanX * h, h, leanZ * h}, wide, 128 + 64 * (int) (2 * hash(seed, 5)), 32, 64, 2, Math.PI / 4);
        if (since < 0.34) {
            double u = since / 0.34, az = 2 * Math.PI * hash(seed, 6);
            for (int i = 0; i < 2; i++) {
                double[] q = {at[0] + Math.cos(az + i * 2.6) * wide * 1.3, at[1], at[2] + Math.sin(az + i * 2.6) * wide * 1.3};
                stand(p, q, wide * 1.0, tall * 0.42 * Math.sin(Math.PI * (0.25 + 0.75 * u)), 128 + 32 * (int) (u * 4), SMALL + 32, 32, 32, WHITE, false);
            }
        }
    }

    /**
     * A spike standing on base with its tip at the end of axis, wide across its foot. Its flat picture (w x h texels at x) is drawn
     * twice, crossed like a plant's, each half in cuts parts so the two sort through each other.
     */
    private static void spike(Painter p, double[] base, double[] axis, double wide, int x, int w, int h, int cuts, double turn) {
        double[] a = norm(axis), level = cross(a, new double[]{0, 1, 0});
        level = len(level) < 1e-6 ? new double[]{1, 0, 0} : norm(level);
        double[] over = cross(a, level);
        // the picture has a texel of light rim either side of the spike
        double half = wide * w / (w - 2), tall = (double) h / cuts;
        for (int i = 0; i < 4; i++) {
            double g = turn + Math.PI / 2 * (i + 1);
            double[] side = mul(add(mul(level, Math.cos(g)), mul(over, Math.sin(g))), half);
            boolean right = i < 2;
            for (int j = 0; j < cuts; j++) {
                double[] low = add(base, mul(axis, (double) j / cuts)), top = add(base, mul(axis, (j + 1.0) / cuts)), far = add(low, side), tip = add(top, side);
                double y = SPIKES + h - tall * (j + 1);
                int argb = fade(WHITE, quarter((len(sub(mul(add(low, tip), 0.5), p.eye)) - 1.2) / 0.8));
                if (right) p.piece(corners(low, far, tip, top), x + w / 2.0, y, x + w, y + tall, argb, false);
                else p.piece(corners(far, low, top, tip), x, y, x + w / 2.0, y + tall, argb, false);
            }
        }
    }

    private static void user(Scene s, Painter p, Body u, double t) {
        double ku = s.ku(), big = Math.max(ku, u.w());
        double[] mid = u.at(0.5);
        if (t >= AURA) {
            // the bubble, teal and then green, drawn behind the body
            double a = (t - AURA) / 0.83, b = (t - AURA - 0.42) / 0.83;
            if (a < 1) sprite(p, mid, big * (0.62 + 0.42 * outCubic(a)), big * (0.62 + 0.42 * outCubic(a)), 0, 0, BUBBLES, 64, 64, argb(0xFFFFFF, quarter((1 - a) / 0.4)), false);
            if (b > 0 && b < 1) sprite(p, mid, big * (0.60 + 0.5 * outCubic(b)), big * (0.60 + 0.5 * outCubic(b)), 0.4, 64, BUBBLES, 64, 64, argb(0xFFFFFF, quarter((1 - b) / 0.4)), false);
            // fine dashes of light streaming out past the bubble
            for (int i = 0; i < 300; i++) {
                double age = aged(t, AURA + 0.95 * hash(s.seed + 1204, i), 0.26 + 0.16 * hash(s.seed + 1205, i));
                if (age < 0) continue;
                double az = 2 * Math.PI * hash(s.seed + 1206, i), from = big * (0.58 + 0.35 * hash(s.seed + 1207, i) + 0.95 * age), len = big * (0.09 + 0.13 * hash(s.seed + 1208, i)) * Math.sin(Math.PI * Math.min(1, age * 1.4));
                double[] out = add(mul(p.right, Math.cos(az)), mul(p.up, Math.sin(az))), q = add(mid, mul(out, from));
                if (q[1] < u.y()) continue;
                p.ribbon(SOLID, q, add(q, mul(out, len)), big * 0.011, argb(DASH[i % DASH.length], quarter((1 - age) / 0.4)), false);
            }
            for (int i = 0; i < 7; i++) {
                double age = aged(t, AURA + 0.13 + 0.12 * i, 0.5);
                if (age < 0) continue;
                double[] q = p.onFront(u, 0.2 + 0.75 * hash(s.seed + 1201, i));
                q = add(q, mul(p.right, u.w() * 1.3 * (hash(s.seed + 1202, i) - 0.5)));
                double size = p.fit(q, ku * 0.15 * keyed(GLINTS, age));
                sprite(p, q, size, size, i * 0.3, 128, SMALL, 32, 32, WHITE, false);
            }
        }
        for (int i = 0; i < 13; i++) {
            // a ring of them leaning out, the biggest to the sides, its front left open to the camera
            double az = 2 * Math.PI * (i + 0.35 * hash(s.seed + 1211, i)) / 13, f = Math.cos(az), r = Math.max(u.w() * 0.62, ku * 0.42) + ku * 0.28 * hash(s.seed + 1212, i);
            double tall = ku * (f > 0.35 ? 0.26 + 0.12 * hash(s.seed + 1213, i) : 0.5 + 0.4 * hash(s.seed + 1213, i));
            double[] way = add(mul(s.fwd, f), mul(s.side, Math.sin(az)));
            steel(p, new double[]{u.x() + way[0] * r, u.y(), u.z() + way[2] * r}, tall, way[0] * 0.16, way[2] * 0.16, t, FEET + 0.018 * i, 1e9, s.seed * 31 + 1220 + i, true);
        }
    }

    /** Clusters of spikes breaking up one after another along the ground from the user's feet to the target's. */
    private static void line(Scene s, Painter p, Body b, double t) {
        double ku = s.ku(), kt = s.kt(b), from = Math.max(s.user.w() * 0.6, ku * 0.5), to = s.dist - b.w() * 0.5 - kt * 0.75;
        if (to <= from) return;
        for (int i = 0; i < ALONG; i++) {
            double u = (i + 0.5) / ALONG, d = lerp(from, to, u), size = lerp(ku, Math.min(kt, ku * 4), u), off = (hash(s.seed + 1231, i) - 0.5) * size * 0.8;
            double tall = size * (i % 3 == 0 ? 0.75 : 0.42) * (0.75 + 0.5 * hash(s.seed + 1232, i));
            double[] at = {s.user.x() + s.fwd[0] * d + s.side[0] * off, b.y(), s.user.z() + s.fwd[2] * d + s.side[2] * off};
            steel(p, at, tall, s.fwd[0] * 0.10, s.fwd[2] * 0.10, t, LINE - 0.03 + 1.2 * u, LAST, s.seed * 31 + 1240 + i, true);
        }
    }

    /** right is the direction to the right as the camera sees it (MoveShapes.across). */
    private static void target(Scene s, Painter p, Body b, double t, double[] right) {
        double[] away = {right[2], 0, -right[0]};
        if (t < CROSS) return;
        double kt = s.kt(b), foot = Math.max(b.w() * 0.5, kt * 0.4);
        double[] feet = {b.x(), b.y() + 0.02, b.z()};
        if (t < LAST + 0.3) {
            double sink = 1 - smooth((t - LAST) / 0.3), since = t - CROSS;
            int f = t < CROSS + 0.07 ? 0 : t < BIG ? 1 : t < LAST - 0.2 ? 2 : 3;
            double half = kt * (t < BIG ? 2.1 : 2.1 + 0.9 * outCubic((t - BIG) / 0.3)) * (since < 0.07 ? 0.75 : 1) * Math.max(1, foot / (kt * 0.8)) * (0.4 + 0.6 * sink);
            ground(p, feet, half, 0.5, 128 * (f % 2), GROUND + 128 * (f / 2), 128, argb(0xFFFFFF, quarter(sink * 1.5)));
            // the thicket: the tallest further out, all leaning away, none right in front of the camera
            for (int i = 0; i < ROUND; i++) {
                double az = 2 * Math.PI * (i * 0.381966 + 0.06), far = 0.25 + 1.0 * Math.sqrt((i + 0.5) / ROUND), r = foot * 0.75 + kt * far * 0.85, back = Math.cos(az);
                double[] way = add(mul(away, back), mul(right, Math.sin(az)));
                // low on the camera's side, so the target shows
                double tall = kt * (back < -0.45 ? 0.38 : 0.62 + 0.55 * hash(s.seed + 1251, i)) * (t < BIG ? 1 : 1 - 0.4 * smooth((t - BIG) / 0.1));
                steel(p, new double[]{b.x() + way[0] * r, b.y(), b.z() + way[2] * r}, tall, way[0] * 0.2, way[2] * 0.2, t, CROSS + 0.22 * hash(s.seed + 1252, i), LAST, s.seed * 31 + 1260 + i, i % 2 == 0);
            }
            double hit = 1 - (t - CROSS) / 0.12;
            if (hit > 0) p.lightOn(b, 0.3, kt * 0.7, 0xF0F4FF, hit);
            burst(s, p, b.at(0.3), kt * 3.6, kt * 3, 22, since, 0.7, SHARD, kt * 0.08, new int[]{BRIGHT, STEEL_GREY, DARKSTEEL}, false, 1253);
            if (t >= BIG) great(s, p, b, t, kt, foot, feet, sink, right, away);
            // glints on the steel
            for (int i = 0; i < 4; i++) {
                double cyc = t * 1.9 + i * 0.25;
                long gen = (long) Math.floor(cyc) * 4 + i;
                double age = cyc - Math.floor(cyc), az = 2 * Math.PI * hash(s.seed + 1255, gen), r = foot + kt * (0.2 + 0.7 * hash(s.seed + 1256, gen));
                double[] q = {b.x() + Math.cos(az) * r, b.y() + kt * (0.5 + 1.1 * hash(s.seed + 1257, gen)), b.z() + Math.sin(az) * r};
                double size = p.fit(q, kt * 0.16 * keyed(GLINTS, age));
                if (since > 0.15 && age < 0.9) sprite(p, q, size, size, 0.785, 128, SMALL, 32, 32, argb(0xE8F4FF, 1), false);
            }
        }
        if (b == s.target()) shock(s, p, t - LAST, STEEL_GREY, BLUEISH, 3.6);
        if (s.hit && t >= LAST) {
            field(p, b, kt, t - LAST, 0, GROUND + 128, 128, 0, RINGS, 32, 3, 0.45);
            double u = t - LAST, gone = 1 - smooth((u - 0.75) / 0.4);
            for (int i = 0; i < 26 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1271, i)) / 26, d = kt * (1.0 + 2.6 * outCubic(Math.min(1, u / 0.8))) * (0.94 + 0.12 * hash(s.seed + 1272, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                steel(p, at, kt * (0.3 + 0.3 * hash(s.seed + 1273, i)) * gone, Math.cos(az) * 0.2, Math.sin(az) * 0.2, 1, 0, 1e9, s.seed * 31 + 1280 + i, false);
            }
        }
    }

    /**
     * The two great spikes crossing low at the target and splaying out either side of it, and what they send out over the field.
     */
    private static void great(Scene s, Painter p, Body b, double t, double kt, double foot, double[] feet, double sink, double[] right, double[] away) {
        double since = t - BIG, up = keyed(GREAT, Math.min(1, since / 0.3)) * sink, tall = kt * 2.75 + foot;
        for (int i = 0; i < 2 && up > 0.02; i++) {
            double sgn = i == 0 ? 1 : -1, near = i == 0 ? -0.95 : 0.7;
            // one in front and one behind, so they cross where it stands
            double[] at = add(feet, add(mul(right, sgn * (foot * 0.5 + kt * 0.35)), mul(away, near * (foot + kt * 0.22))));
            at[1] -= kt * 0.15;
            double h = tall * up * (i == 0 ? 1.06 : 0.96);
            spike(p, at, add(mul(right, -sgn * h * (i == 0 ? 0.80 : 0.66)), new double[]{0, h * (i == 0 ? 0.72 : 0.80), 0}), kt * 0.40 + foot * 0.3, 64 * i, 48, 128, 4, 0);
        }
        double flash = 1 - since / 0.14;
        if (flash > 0) {
            p.lightOn(b, 0.5, kt * 0.9, 0xB8D8FF, flash);
            double[] q = p.onFront(b, 0.5);
            p.spin(FLASH, q, p.fit(q, kt * 1.3), 0, argb(0xFFFFFF, quarter(flash)), true);
        }
        burst(s, p, b.at(0.4), kt * 4.4, kt * 4, 26, since, 0.8, SHARD, kt * 0.1, new int[]{BRIGHT, STEEL_GREY, DARKSTEEL}, false, 1261);
        // rings of steel teeth rolling out one after another, rising as they go and then sinking
        for (int i = 0; i < 4; i++) {
            double age = aged(t, BIG + 0.04 + 0.32 * i, 0.95);
            if (age < 0 || sink < 1) continue;
            double r = foot * 0.6 + kt * 0.56 * keyed(ROLL, age), h = kt * 0.155 * keyed(TEETH, age);
            wall(p, feet, new double[][]{{r * 1.06, h}, {r, 0}}, i * 1.3, 0, RINGS + 32 * Math.min(2, (int) (age * 3)), 256, 32, WHITE, false, BOTH);
        }
        // lines of light rising off the field all round
        for (int i = 0; i < 110; i++) {
            double age = aged(t, BIG + 0.08 + 1.25 * hash(s.seed + 1291, i), 0.45);
            if (age < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + 1292, i), r = foot + kt * (0.5 + 2.1 * hash(s.seed + 1293, i)), h = kt * (0.3 + 0.5 * hash(s.seed + 1294, i)) * Math.sin(Math.PI * Math.min(1, age * 1.3));
            double[] q = {b.x() + Math.cos(az) * r, b.y() + kt * (0.1 + 1.5 * age), b.z() + Math.sin(az) * r};
            p.ribbon(SOLID, q, add(q, new double[]{0, h, 0}), kt * 0.016, argb(i % 3 == 0 ? BLUEISH : i % 3 == 1 ? 0xC8F4FF : BRIGHT, quarter((1 - age) / 0.4)), false);
        }
    }
}
