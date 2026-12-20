package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Hailstorm, timed from Sword's eg763_shock sequence (60 frames a second). Cold clouds gather over the target and drop hail,
 * then two balls of ice, then a great one that freezes the ground and breaks apart in slabs. A ring of ice runs out over the field.
 */
final class MoveHailstorm extends MaxMoveFx.Move {
    static final double CLOUDS = 15 / 60.0, HAIL_AT = 25 / 60.0, BALL1 = 100 / 60.0, BALL2 = 140 / 60.0, BALL3 = 165 / 60.0, CRYSTALS = 205 / 60.0,
            BREAK = 238 / 60.0, LAST = 320 / 60.0;
    private static final int ICY = 0x9CE4FF, PALE = 0xE4F8FF, WHITE = 0xFFFFFF;

    // the first texel row of each piece in the atlas: ball of ice (8 frames of 64), frost (7 of 64, 4 here and 3 beside the mound's
    // top), dark shards (4 of 64), bits of ice (8 of 32), standing frost (4 strips), frozen ground (4 steps of 128), ring of ice (2
    // of 128), clouds (4 of 64), gust (2 of 128 x 64), then the mound's sides and its top
    private static final int T = TOP + 82 * CELL, BALLS = T, SPLASHES = T + 128, SHARDS = T + 192, BITS = T + 256, FROSTS = T + 288, GROUNDS = T + 416,
            RINGS = T + 672, COLDS = T + 800, GUSTS = T + 864, MOUNDS = T + 928, MOUND_TOP = T + 960;

    MoveHailstorm() {
        super("maxhailstorm", "Max Hailstorm", 763, 7.0);
    }

    @Override
    public double launch() {
        return CLOUDS;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the storm whirls up", 0), new Beat("clouds", CLOUDS), new Beat("hail", HAIL_AT), new Beat("ice ball 1", BALL1), new Beat("ice ball 2", BALL2),
                new Beat("ice ball 3", BALL3), new Beat("hit: the ice bursts up", CRYSTALS), new Beat("the ground breaks", BREAK), new Beat("shock: frost over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("hailstorm_shock", 6 / 60.0, Cue.HIT), new Cue("hailstorm", 6 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 0.7, MaxMoveCam.USER, MaxMoveCam.pose(-14, 1.9, 0.4, 0.6, 60), MaxMoveCam.pose(-10, 1.9, 0.35, 0.75, 60)),
                MaxMoveCam.shot(0.7, BALL1, MaxMoveCam.USER, MaxMoveCam.pose(-22, 2.0, 0.25, 1.1, 66), MaxMoveCam.pose(-18, 2.1, 0.22, 1.35, 68)),
                MaxMoveCam.shot(BALL1, BALL3 + 0.1, MaxMoveCam.TARGET, MaxMoveCam.pose(22, 5.4, 0.7, 1.5, 62), MaxMoveCam.pose(19, 5.2, 0.7, 1.4, 62)),
                MaxMoveCam.shot(BALL3 + 0.1, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 5.2, 0.75, 1.9, 62), MaxMoveCam.pose(8, 5.6, 1.1, 1.2, 62)),
                MaxMoveCam.shot(LAST, 7.0, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.6, 62), MaxMoveCam.pose(-3, 6.8, 2.5, 0.5, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        sky(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** The storm the user calls up: cold welling up over it, gusts round it, frost at its feet. */
    private static void user(Scene s, Painter p, double t) {
        if (t >= BALL1) return;
        double ku = s.ku(), left = quarter((BALL1 - t) / 0.2);
        Body u = s.user;
        double[] feet = {u.x(), u.y() + 0.03, u.z()};
        wall(p, feet, u.half() + ku * 0.15, 1.2, ku * 0.4 * smooth(t / 0.3), 0, 1, FROSTS + 32 * Math.floorMod((int) Math.floor(t * 10), 4), argb(WHITE, left), false, BOTH);
        for (int i = 0; i < 9; i++) {
            double cyc = t / 0.9 + i / 9.0 - 0.35, age = cyc - Math.floor(cyc);
            if (cyc < 0) continue;
            long id = (long) Math.floor(cyc) * 9 + i;
            double az = 2 * Math.PI * hash(s.seed + 401, id) + age * 2, r = (u.half() + 0.25 * ku) * (1 - 0.5 * age);
            double[] at = {u.x() + Math.cos(az) * r, u.y() + u.h() * (0.1 + 1.6 * age), u.z() + Math.sin(az) * r};
            bit(p, at, ku * 0.07, id, t, left * quarter((1 - age) / 0.2));
        }
        // the cold gathering over its head
        double well = smooth((t - CLOUDS) / 0.6);
        for (int i = 0; i < 7 && well > 0; i++) {
            double az = i * 2.4 + t * 0.8, r = ku * (0.15 + 0.35 * hash(s.seed + 404, i));
            double[] at = {u.x() + Math.cos(az) * r, u.y() + u.h() * 1.2 + ku * (0.15 + 0.35 * hash(s.seed + 405, i)) * well, u.z() + Math.sin(az) * r};
            double half = ku * (0.16 + 0.14 * hash(s.seed + 406, i)) * well;
            card(p, at, half, 0, 64 * (i % 4), COLDS, 64, argb(WHITE, left * near(p, at, half)), false);
        }
        double[] over = {u.x(), u.y() + u.h() * 1.2 + ku * 0.3, u.z()};
        if (well > 0) p.light(over, p.fit(over, ku * 0.5), ICY, 0.3 * well * left);
        // long white crescents swung round it, one after another
        for (int i = 0; i < 4; i++) {
            double v = (t - 0.15 - 0.34 * i) / 0.42;
            if (v <= 0 || v >= 1) continue;
            double way = i % 2 == 0 ? 1 : -1, ang = way * (Math.floor(v * 10) / 10 - 0.5) * 2.2, half = ku * (0.8 + 0.12 * i);
            double[] mid = {u.x(), u.y() + u.h() * 0.75, u.z()}, at = add(mid, add(mul(p.right, -Math.sin(ang) * half * 0.35), mul(p.up, Math.cos(ang) * half * 0.35)));
            at = add(at, mul(norm(sub(p.eye, at)), u.half() + 0.1 * ku));
            card(p, at, half, half * 0.5, ang, 128 * (v < 0.6 ? 0 : 1), GUSTS, 128, 64, argb(WHITE, near(p, at, 0.3) * quarter((1 - v) / 0.25)), false);
        }
    }

    /** A bit of ice, tumbling by quarter turns. */
    private static void bit(Painter p, double[] at, double half, long id, double t, double a) {
        card(p, at, half, Math.PI / 4 * Math.floor(t * 8 + id), 32 * (int) Math.floorMod(id, 8L), BITS, 32, argb(WHITE, a * near(p, at, half)), false);
    }

    /** Cold clouds drawing together over the field, and hail falling out of them. */
    private static void sky(Scene s, Painter p, double t) {
        Body u = s.user, b0 = s.target();
        double kt0 = s.kt(b0), cloud = window(t, CLOUDS, LAST + 0.25, 0.5, 0.3);
        if (cloud > 0) {
            double up = Math.max(u.y() + u.h() * 1.9, b0.y() + kt0 * CLOUD_UP), gather = 1 + 0.7 * (1 - outCubic((t - CLOUDS) / 1.0));
            for (int i = 0; i < CLOUD_COUNT; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 411, i)) / CLOUD_COUNT + t * 0.25, d = kt0 * (i % 3 == 0 ? 0.7 : 1.5 + 1.6 * hash(s.seed + 412, i)) * gather;
                double[] at = {b0.x() + Math.cos(az) * d, up + kt0 * 0.5 * hash(s.seed + 413, i), b0.z() + Math.sin(az) * d};
                double half = kt0 * (0.7 + 0.45 * hash(s.seed + 414, i));
                card(p, at, half, 0, 64 * (i % 4), COLDS, 64, argb(WHITE, cloud * near(p, at, half)), false);
            }
        }
        double hail = window(t, HAIL_AT, 7.0, 0.4, 0.4);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            double kt = s.kt(b);
            for (int i = 0; i < 44 && hail > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 421, i), d = kt * 3.5 * Math.sqrt(hash(s.seed + 422, i)), fall = (t * 1.5 + hash(s.seed + 423, i)) % 1;
                double[] at = {b.x() + Math.cos(az) * d + kt * 0.6 * fall, b.y() + kt * CLOUD_UP * (1 - fall), b.z() + Math.sin(az) * d};
                if (i % 5 == 0) bit(p, at, kt * 0.1, i, t, hail);
                else p.sprite(HAIL, at, kt * 0.06, argb(i % 3 == 0 ? WHITE : ICY, 0.95 * hail), false);
            }
        }
    }

    /** How many clouds gather over the target, and how high (times kt). */
    private static final int CLOUD_COUNT = 14;
    private static final double CLOUD_UP = 3.9;
    /** The great ball's radius, the two before it, and how far the ice spreads over the ground (half), times kt. */
    private static final double GREAT = 1.55, SMALL = 0.75, FROZEN = 3.1;

    private void target(Scene s, Painter p, Body b, double t) {
        if (t < BALL1) return;
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.04, b.z()};
        // two balls of ice crash down beside it and stick in the ground until the last breaks them
        for (int k = 0; k < 2; k++) {
            double start = k == 0 ? BALL1 : BALL2, side = k == 0 ? -1 : 1, r = kt * SMALL * (k == 0 ? 0.9 : 1.1), land = start + FALL;
            double[] spot = add(feet, add(mul(s.fwd, side * kt * 2.1), mul(s.side, -kt * (0.6 - 0.5 * k))));
            if (t < start || t >= BREAK) continue;
            if (t < land) {
                double u = (t - start) / FALL;
                iceball(p, new double[]{spot[0] + s.fwd[0] * side * kt * (1 - u), spot[1] + r * 0.35 + kt * 4.4 * (1 - u * u), spot[2] + s.fwd[2] * side * kt * (1 - u)}, r, t, 1);
                continue;
            }
            double since = t - land;
            if (t < CRYSTALS + 0.1) iceball(p, add(spot, new double[]{0, r * 0.3, 0}), r, land + 0.2 * k, 1);
            landing(s, p, spot, kt * 0.75, since, 431 + 10 * k);
            if (since < 0.9) p.flat(SHOCK, spot, kt * (0.5 + 1.2 * outCubic(since / 0.5)), 0, argb(PALE, 0.5 * quarter(1 - since / 0.9)), true);
        }
        // the great one, down onto the target itself
        if (t >= BALL3 && t < CRYSTALS) {
            double u = (t - BALL3) / (CRYSTALS - BALL3), r = kt * GREAT;
            double[] at = {b.x() - s.fwd[0] * kt * 0.8 * (1 - u), b.y() + r * 0.2 + kt * 5.5 * (1 - u * u), b.z() - s.fwd[2] * kt * 0.8 * (1 - u)};
            p.sprite(GLOW, at, r * 1.5, argb(ICY, 0.25), true);
            iceball(p, at, r, t * 0.6, 1);
        }
        if (t < CRYSTALS) return;
        double since = t - CRYSTALS, br = t - BREAK, left = quarter((LAST + 0.1 - t) / 0.2);
        double flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.25;
        if (flash > 0) p.lightOn(b, 0.5, kt * 1.5, PALE, flash);
        // the frozen ground
        if (left > 0) {
            int f = since < 0.07 ? 0 : since < 0.2 ? 1 : since < 1.45 ? 2 : 3;
            flat(p, feet, kt * FROZEN, 0.9, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, left), false);
            int w = Math.floorMod((int) Math.floor(t * 10), 4);
            double rise = outCubic(since / 0.2) * (1 - smooth((since - 0.9) / 0.9));
            wall(p, feet, kt * (1.45 + 0.5 * outCubic(since / 0.5)), 1.2, kt * 1.35 * rise, 0, 1, FROSTS + 32 * w, argb(WHITE, left), false, BOTH);
        }
        // what is left of the ball: a mound of ice over the target, then broken from inside
        if (br < 0.06) {
            double shake = since < 0.12 ? 1 + 0.06 * (1 - since / 0.12) : 1;
            shell(p, feet, kt * 1.45 * shake, kt * 1.5 / shake, 0.5, MOUNDS, 0, MOUND_TOP, argb(WHITE, 1), false, NEAR);
        }
        for (int i = 0; i < 6; i++) {
            double az = 2 * Math.PI * (i + 0.3) / 6, u = (since - 0.04 * (i % 3)) / 0.7;
            thrown(p, new double[]{b.x() + Math.cos(az) * kt * 1.5, b.y(), b.z() + Math.sin(az) * kt * 1.5}, kt * 0.95, u);
        }
        // dark slabs of ice burst up out of it, then fly out as it breaks
        if (left > 0) for (int i = 0; i < 18; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 451, i)) / 18, el = Math.toRadians(8 + 62 * hash(s.seed + 452, i)), grow = outCubic((since - 0.05 - 0.2 * hash(s.seed + 453, i)) / 0.2);
            if (grow <= 0) continue;
            double out = kt * 1.45, fly = br < 0 ? 0 : br * (3.6 + 2.6 * hash(s.seed + 454, i)) * (1 - 0.22 * br), drop = br < 0 ? 0 : 2.6 * br * br;
            double d = out + kt * fly * 0.6, h = Math.sin(el) * d + kt * (0.12 + (br < 0 ? 0 : 1.5 * br) - drop);
            if (br > 0.15 && h < 0.1 * kt) continue;
            double[] at = {b.x() + Math.cos(az) * Math.cos(el) * d, b.y() + h, b.z() + Math.sin(az) * Math.cos(el) * d};
            double half = kt * (0.5 + 0.5 * hash(s.seed + 455, i)) * grow, ang = (hash(s.seed + 456, i) - 0.5) * 0.9 + (br < 0 ? 0 : Math.floor(br * 10) * 0.25 * (i % 2 == 0 ? 1 : -1));
            card(p, at, half, ang, 64 * (i % 4), SHARDS, 64, argb(WHITE, left * near(p, at, half)), false);
        }
        if (br >= 0) {
            // cold blown out of the break, and bits of ice
            for (int i = 0; i < 12 && br < 1.3; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 461, i)) / 12, u = outCubic(br / 1.3), d = kt * (0.5 + 1.9 * u * (0.6 + 0.4 * hash(s.seed + 462, i)));
                double half = kt * (0.5 + 0.2 * hash(s.seed + 464, i)) * (1 - 0.6 * smooth((br - 0.6) / 0.7));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.35 + 1.1 * hash(s.seed + 463, i) * u), b.z() + Math.sin(az) * d};
                card(p, at, half, 0, 64 * (i % 4), COLDS, 64, argb(WHITE, quarter((1.3 - br) / 0.35) * near(p, at, half)), false);
            }
            bits(s, p, b.at(0.4), kt, 34, br, 1.35, 471);
        }
        // the shock: a ring of ice slivers in a whirl of wind
        shock(s, p, t - LAST, ICY, WHITE, 3.8);
        if (s.hit && t >= LAST) {
            double u = (t - LAST) / 1.45, gone = quarter((1 - u) / 0.25);
            if (u >= 1) return;
            double r = kt * (1.6 + 3.4 * outCubic(u * 1.3));
            flat(p, feet, r, 0.2 + 0.25 * u, u < 0.3 ? 0 : 128, RINGS, 128, argb(WHITE, gone), false);
            flat(p, add(feet, new double[]{0, 0.02 * kt, 0}), r * 0.62, 1.1 - 0.4 * u, 128, RINGS, 128, argb(WHITE, gone), false);
            for (int i = 0; i < 5; i++) {
                double az = 2 * Math.PI * i / 5 - Math.floor((t - LAST) * 20) / 20 * 5, q = r * (0.34 + 0.06 * (i % 3));
                double[] way = {Math.cos(az), 0, Math.sin(az)}, at = {b.x() + way[0] * q, b.y() + kt * (0.12 + 0.13 * i), b.z() + way[2] * q};
                plane(p, at, new double[]{-way[2] * q * 0.95, 0, way[0] * q * 0.95}, mul(way, q * 0.5), 128 * (i % 2), GUSTS, 128, 64, argb(WHITE, gone), false);
            }
            bits(s, p, b.at(0.1), kt * 1.1, 24, t - LAST, 1.2, 481);
        }
    }

    /** How long a ball falls before it lands, in seconds. */
    private static final double FALL = 0.42;

    private static void iceball(Painter p, double[] at, double r, double t, double a) {
        int f = Math.floorMod((int) Math.floor(t * 12), 8);
        card(p, at, r * 1.06, 0, 64 * (f % 4), BALLS + 64 * (f / 4), 64, argb(WHITE, a * near(p, at, r)), false);
    }

    /** Frost thrown up where a ball lands, at share u of its life. */
    private static void thrown(Painter p, double[] foot, double half, double u) {
        if (u < 0 || u >= 1) return;
        int f = (int) (u * 7);
        double[] at = {foot[0], foot[1] + half * 0.85, foot[2]};
        card(p, at, half, 0, 64 * (f < 4 ? f : f - 3), f < 4 ? SPLASHES : MOUND_TOP, 64, argb(WHITE, near(p, at, half)), false);
    }

    private static void landing(Scene s, Painter p, double[] spot, double k, double since, long salt) {
        for (int i = 0; i < 5; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + salt, i)) / 5;
            thrown(p, new double[]{spot[0] + Math.cos(az) * k * 0.9, spot[1], spot[2] + Math.sin(az) * k * 0.9}, k * 0.75, (since - 0.03 * i) / 0.5);
        }
        if (since < 0.8) wall(p, spot, k * (1.0 + 0.6 * outCubic(since / 0.4)), 1.2, k * 0.9 * (1 - smooth(since / 0.8)), 0, 1, FROSTS + 32 * Math.floorMod((int) (since * 10), 4), argb(WHITE, 1), false, BOTH);
        bits(s, p, add(spot, new double[]{0, k * 0.3, 0}), k, 14, since, 1.1, salt + 3);
    }

    /** n bits of ice thrown out of a point and falling back, over life seconds. */
    private static void bits(Scene s, Painter p, double[] from, double k, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), v = k * (1.2 + 2.6 * hash(s.seed + salt + 1, i)), up = k * (2.2 + 3.6 * hash(s.seed + salt + 2, i));
            double y = up * since - 0.5 * k * 7.5 * since * since;
            if (from[1] + y < from[1] - k * 0.5) continue;
            bit(p, new double[]{from[0] + Math.cos(az) * v * since, from[1] + y, from[2] + Math.sin(az) * v * since}, k * (0.07 + 0.12 * hash(s.seed + salt + 3, i)), i, since, quarter((life - since) / 0.2));
        }
    }
}
