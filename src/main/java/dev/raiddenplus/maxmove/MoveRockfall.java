package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Rockfall, timed from Sword's eg770_shock sequence (60 frames a second), except the stone at the user, which is timed by eye.
 * A great weathered stone heaves up in front of the user and rises away, then crashes down by the target. Golden spikes break out
 * round its foot and it goes up in a blast of sand. The stone is built of boxes and the rest is flat.
 */
final class MoveRockfall extends MaxMoveFx.Move {
    static final double CHARGE = 0, BREAK = 1.0, HEAVE = 1.25, RISE = 2.2, SHADOW = 169 / 60.0, CRASH = 229 / 60.0, LAST = 319 / 60.0;
    private static final double LIFT = 21 / 60.0, DUST_AT = 38 / 60.0;
    private static final double[] SPIKES_AT = {251 / 60.0, 263 / 60.0, 271 / 60.0, 283 / 60.0, 295 / 60.0, 305 / 60.0};
    private static final int SANDY = 0xA48A54, PALE = 0xFFE8AC, GOLD = 0xFFC848, WHITE = 0xFFFFFF;
    /**
     * The stone's height at the user (ku) and at the target (kt), its half width over its height, how deep it stands in the ground,
     * and how far it leans there (radians).
     */
    private static final double USER_H = 1.75, TARGET_H = 4.0, SLIM = 0.38, BURIED = 0.10, LEAN = 0.17;

    // the first texel row of each piece in the atlas: the stone's side (256 x 64) and, at 128, its top (64) with rubble beside it,
    // more rubble, bits (8 of 32), earth (4 of 64), golden spikes (4 of 64), burst of light (2 of 128), ground (3 steps of 128,
    // then the stone's shadow), streaming sand (2 of 128 x 64), rolling sand (4 strips), grains and needles (4 and 4 of 32)
    private static final int T = 576 * CELL, STONE = T, STONE_TOP = T + 128, RUBBLES = T + 192, BITS = T + 256, SPLASHES = T + 288, SPIKES = T + 352, BURSTS = T + 416,
            GROUNDS = T + 544, SHADE = T + 672, GUSTS = T + 800, SMALL = T + 992;
    static final int ROLLS = T + 864;

    MoveRockfall() {
        super("maxrockfall", "Max Rockfall", 770, 6.8);
    }

    @Override
    public double launch() {
        return BREAK;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the ground shakes round the user", CHARGE), new Beat("rock breaks off", BREAK), new Beat("the great rock heaves up", HEAVE), new Beat("it rises away", RISE), new Beat("its shadow over the target", SHADOW),
                new Beat("hit: the crash", CRASH), new Beat("shock: the blast and the sandstorm", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("rockfall", 2 / 60.0, Cue.ALWAYS), new Cue("rockfall_shock", 310 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, BREAK, MaxMoveCam.USER, MaxMoveCam.pose(-14, 1.5, 0.3, 0.5, 64), MaxMoveCam.pose(-18, 1.6, 0.3, 0.55, 64)),
                MaxMoveCam.shot(BREAK, 2.65, MaxMoveCam.USER, MaxMoveCam.pose(-40, 2.3, 0.2, 0.7, 68, 0.12), MaxMoveCam.pose(-46, 2.5, 0.2, 1.25, 68, 0.12)),
                MaxMoveCam.shot(2.65, SHADOW + 0.45, MaxMoveCam.TARGET, MaxMoveCam.pose(22, 3.2, 3.4, 0.1, 62), MaxMoveCam.pose(20, 3.3, 3.2, 0.2, 62)),
                MaxMoveCam.shot(SHADOW + 0.45, CRASH, MaxMoveCam.TARGET, MaxMoveCam.pose(26, 5.2, 0.35, 2.2, 68), MaxMoveCam.pose(22, 5.4, 0.35, 1.6, 68)),
                MaxMoveCam.shot(CRASH, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 5.2, 0.9, 1.35, 66), MaxMoveCam.pose(12, 5.7, 1.1, 1.35, 66)),
                MaxMoveCam.shot(LAST, 6.8, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.6, 62), MaxMoveCam.pose(-3, 6.8, 2.5, 0.5, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** The stone heaving up in front of the user, dust pouring off it, then going up out of sight. */
    private static void user(Scene s, Painter p, double t) {
        if (t < LIFT || t >= SHADOW + 0.1) return;
        Body u = s.user;
        double ku = s.ku(), h = ku * USER_H, r = h * SLIM, left = quarter((SHADOW + 0.1 - t) / 0.2);
        double[] feet = {u.x(), u.y() + 0.03, u.z()}, spot = s.atFront(0, 0.25 + USER_H * SLIM, 0);
        spot[1] = u.y() + 0.03;
        // small stones lifting off the ground round it as it roars
        for (int i = 0; i < 18; i++) {
            double cyc = (t - LIFT) / 0.8 + hash(s.seed + 1101, i) - 0.5, age = cyc - Math.floor(cyc);
            if (cyc < 0 || t > BREAK + 0.5) continue;
            double az = 2 * Math.PI * hash(s.seed + 1102, i), d = u.half() + ku * (0.1 + 0.6 * hash(s.seed + 1103, i));
            bit(p, new double[]{feet[0] + Math.cos(az) * d, feet[1] + ku * (0.04 + 0.75 * age), feet[2] + Math.sin(az) * d}, ku * (0.05 + 0.06 * hash(s.seed + 1104, i)) * quarter((1 - age) / 0.25), i, t, left);
        }
        double broke = t - DUST_AT, up = t - BREAK;
        if (broke < 0) return;
        // the ground cracking where it will come up
        flat(p, spot, r * 2.3 * outCubic(broke / 0.3), 0.4, 0, GROUNDS + 128, 128, argb(WHITE, left), false);
        dust(s, p, spot, r * 0.8, ku * 0.5, broke, 1.1, 1105);
        bits(s, p, spot, r * 0.8, ku * 0.7, 14, broke, 1.1, 1110);
        if (up < 0) return;
        double rise = 1.06 * outCubic(up / (HEAVE - BREAK + 0.35)), away = inCubic((t - RISE + 0.25) / 0.75);
        double y = h * (rise - 1.08) + ku * 5.5 * away, shake = up < 0.5 ? ku * 0.02 * Math.sin(up * 90) : 0;
        if (away < 1) stone(p, add(spot, new double[]{shake, y, 0}), h, stoneYaw(s), 0.05, WHITE);
        // dust pouring off its sides and rubble heaped at its foot
        for (int i = 0; i < 5; i++) {
            double az = 2 * Math.PI * (i + 0.3) / 5;
            double[] foot = {spot[0] + Math.cos(az) * r * 1.05, spot[1], spot[2] + Math.sin(az) * r * 0.9};
            // never over its face
            if (dot(sub(foot, spot), sub(p.eye, spot)) < 0.35 * r * len(sub(p.eye, spot))) MoveQuake.curtain(p, foot, r * 0.42, h * (0.34 + 0.3 * hash(s.seed + 1115, i)) * Math.min(1, rise), (up - 0.04 * i) / 1.3, t, i);
        }
        rubble(s, p, spot, r * 1.3, ku * 0.24, 10, up / 0.2, 1 - smooth((t - RISE - 0.3) / 0.3), left, 1116);
        dust(s, p, spot, r, ku * 0.75, up, 1.5, 1120);
        bits(s, p, spot, r, ku, 26, up, 1.5, 1125);
        bits(s, p, spot, r, ku, 14, t - RISE, 1.0, 1130);
    }

    private static double stoneYaw(Scene s) {
        return Math.atan2(s.fwd[2], s.fwd[0]) + 4.3;
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b), h = kt * TARGET_H, r = h * SLIM, yaw = stoneYaw(s), since = t - CRASH;
        // on the far side of the target, so the target shows in front of it
        double[] feet = {b.x(), b.y() + 0.04, b.z()}, foot = add(feet, mul(s.fwd, kt * 1.35));
        double shade = window(t, SHADOW - 0.15, CRASH + 0.04, 0.3, 0.04);
        if (shade > 0) flat(p, add(feet, mul(s.fwd, kt * 0.35)), kt * (0.9 + 2.0 * smooth((t - SHADOW + 0.15) / 0.95)), 0.3, 128, SHADE, 128, argb(WHITE, shade), false);
        if (t >= SHADOW + 0.3 && t < CRASH) {
            double u = (t - SHADOW - 0.3) / (CRASH - SHADOW - 0.3);
            stone(p, add(foot, new double[]{0, -h * BURIED + kt * 8.5 * (1 - u * u), 0}), h, yaw, LEAN, WHITE);
            for (int i = 0; i < 10; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1141, i);
                bit(p, add(foot, new double[]{Math.cos(az) * r * 1.2, kt * 8.5 * (1 - u * u) + h * (hash(s.seed + 1142, i) + 0.5 * u), Math.sin(az) * r * 1.2}), kt * 0.12, i, t, 1);
            }
        }
        if (since < 0) return;
        double blast = t - LAST, left = quarter(1 - blast / 0.35), flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.3;
        // the ground struck, with light in its cracks, then dark
        if (left > 0) {
            int f = since < 0.08 ? 0 : since < 0.5 || t >= SPIKES_AT[2] ? 1 : 2;
            flat(p, add(feet, mul(s.fwd, kt * 0.3)), kt * 2.9 * (f == 0 ? 0.85 : 1), 0.9, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, left), false);
        }
        if (flash > 0) p.lightOn(b, 0.2, kt * 1.4, PALE, flash);
        light(p, p.onFront(b, 0.4, 0.5), kt * 2.7, since, 0.42, 0.3);
        // the stone, lit up at the end, then gone in the blast
        if (blast < 0.08) {
            double jolt = since < 0.25 ? kt * 0.05 * Math.sin(since * 70) * (1 - since / 0.25) : 0;
            stone(p, add(foot, new double[]{jolt, -h * BURIED, 0}), h, yaw, LEAN, mixRgb(0xFFFFFF, 0xFFE0D0, smooth((t - SPIKES_AT[3]) / 0.4)));
        }
        rubble(s, p, feet, kt * 1.55, kt * 0.46, 15, since / 0.16, 1, 1 - smooth((blast - 0.9) / 0.3), 1151);
        splashes(s, p, feet, kt * 1.35, kt * 0.85, 9, since, 0.55, 1155);
        splashes(s, p, feet, kt * 1.9, kt * 0.6, 8, since - 0.14, 0.5, 1159);
        dust(s, p, foot, r, kt * 0.9, since, 1.4, 1163);
        rocks(s, p, b, kt, 13, since, 1.6, 1167);
        bits(s, p, feet, kt * 1.1, kt * 1.35, 34, since, 1.5, 1171);
        // golden light spiking out round its foot, more and more of it
        for (int k = 0; k < SPIKES_AT.length; k++) {
            double go = t - SPIKES_AT[k];
            for (int i = 0; i < 4 + k && go >= 0 && blast < 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1175 + k, i)) / (4 + k), u = (go - 0.02 * i) / 0.28, half = kt * (0.42 + 0.09 * k) * (0.8 + 0.4 * hash(s.seed + 1181 + k, i));
                if (u < 0 || u >= 1) continue;
                double[] at = {foot[0] + Math.cos(az) * r * 1.25, b.y(), foot[2] + Math.sin(az) * r * 1.15};
                pillar(p, at, half, half * 2, 64 * (int) (u * 4), SPIKES, 64, 64, argb(WHITE, near(p, at, half)), false);
            }
            if (go >= 0 && go < 0.2) p.light(add(foot, new double[]{0, kt * 0.2, 0}), kt * (0.7 + 0.12 * k), GOLD, 0.45 * (1 - go / 0.2));
        }
        // the shock: the stone goes up in a blast and sand rolls out over the field
        if (b == s.target()) shock(s, p, blast, SANDY, PALE, 3.8);
        if (blast < 0) return;
        if (blast < 0.4) p.lightOn(b, 0.4, kt * 1.5, GOLD, 1 - blast / 0.4);
        light(p, add(foot, new double[]{0, h * 0.4, 0}), kt * 2.3, blast, 0.4, 1.1);
        rocks(s, p, b, kt, 12, blast, 1.4, 1187);
        bits(s, p, feet, kt * 0.8, kt * 1.5, 30, blast, 1.4, 1191);
        if (s.hit) sandstorm(s, p, b, feet, kt, blast);
    }

    /** Sand rolling out over the field in three rings, and streaming over it till the end. */
    private static void sandstorm(Scene s, Painter p, Body b, double[] feet, double kt, double since) {
        double gone = quarter((6.8 - LAST - since) / 0.3);
        for (int k = 0; k < 3; k++) {
            double u = (since - 0.12 * k) / 1.3;
            if (u <= 0 || u >= 1) continue;
            double r = kt * (1.1 + (3.9 - 0.7 * k) * outCubic(u * 1.2)), h = kt * (1.1 - 0.12 * k) * Math.min(1, u / 0.12) * (1 - 0.45 * smooth((u - 0.5) / 0.5));
            wall(p, feet, r, 1.06, h, 0.7 * k + (k % 2 == 0 ? 0.25 : -0.25) * since, 1, ROLLS + 32 * Math.floorMod((int) Math.floor(since * 10) + k, 4), argb(WHITE, gone * quarter((1 - u) / 0.2)), false, BOTH);
        }
        for (int i = 0; i < 12; i++) {
            double az = 2 * Math.PI * i / 12 + since * (1.5 + 0.4 * (i % 3)), q = kt * (1.5 + 0.8 * (i % 4)) * outCubic(since / 0.5), show = quarter((since - 0.04 * i) / 0.2) * gone;
            double[] way = {Math.cos(az), 0, Math.sin(az)}, at = {b.x() + way[0] * q, b.y() + kt * (0.35 + 0.28 * (i % 5)), b.z() + way[2] * q}, along = {-way[2] * kt * 1.05, 0, way[0] * kt * 1.05};
            if (show > 0) plane(p, at, along, new double[]{0, kt * 0.5, 0}, 128 * (i % 2), GUSTS, 128, 64, argb(WHITE, 0.94 * show * near(p, at, kt)), false);
        }
        for (int i = 0; i < 46; i++) {
            double az = 2 * Math.PI * hash(s.seed + 1195, i) + since * 2.2, d = kt * 3.8 * Math.sqrt(hash(s.seed + 1196, i)) * outCubic(since / 0.5);
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.1 + 1.7 * hash(s.seed + 1197, i)), b.z() + Math.sin(az) * d};
            card(p, at, kt * 0.26, 0, 32 * (i % 4), SMALL, 32, argb(WHITE, gone * quarter((since - 0.2) / 0.2) * near(p, at, 0.2)), false);
        }
    }

    /** The stone's boxes, {x0, y0, z0, x1, y1, z1} in texels from the middle of its foot. It is STONE_HIGH texels tall. */
    private static final int[][] STONE_BOXES = {
            {-18, 0, -14, 18, 51, 14}, {-24, 0, -19, 21, 11, 18}, {18, 14, -9, 27, 41, 12}, {-27, 9, -11, -18, 36, 8}, {-14, 0, 14, 9, 29, 24}, {-2,
            29, 14, 14, 44, 20}, {-18, 51, -14, 9, 60, 11}, {-16, 60, -10, -1, 64, 7}, {9, 51, -10, 15, 56, 10}, {-11, 11, -24, 13, 42, -14}, {-23,
            36, -8, -18, 48, 7}, {18, 41, -5, 22, 48, 9}, {9, 0, 18, 22, 17, 23}, {21, 0, -11, 29, 7, 9}, {-22, 11, 8, -14, 22, 20}};
    private static final int STONE_HIGH = 64;
    private static final Skin STONE_SKIN = new Skin(new int[]{0, STONE, 256, 64}, new int[]{0, STONE_TOP, 64, 64});

    /** The stone, h tall on base, turned yaw and leaning lean. */
    private static void stone(Painter p, double[] base, double h, double yaw, double lean, int rgb) {
        model(p, base, turned(yaw, 0, -lean), h / STONE_HIGH, STONE_BOXES, STONE_SKIN, STONE_HIGH, argb(rgb, 1));
    }

    /** A burst of light at a point: rays with a white heart, then rays alone. */
    private static void light(Painter p, double[] at, double half, double since, double life, double ang) {
        if (since < 0 || since >= life) return;
        double u = since / life;
        int f = u < 0.4 ? 0 : 1;
        card(p, at, half * (0.6 + 0.4 * outCubic(u * 2.5)), ang, 128 * f, BURSTS, 128, argb(WHITE, near(p, at, half * 0.3)), false);
    }

    /** Rubble heaped in a ring r wide, low in front. It comes up as u goes from 0 to 1 and sinks back as down falls to 0. */
    private static void rubble(Scene s, Painter p, double[] feet, double r, double size, int n, double u, double down, double left, long salt) {
        if (u <= 0 || down <= 0 || left <= 0) return;
        double[] see = {p.eye[0] - feet[0], 0, p.eye[2] - feet[2]};
        double far = Math.max(1e-6, len(see));
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + salt, i)) / n, ahead = (Math.cos(az) * see[0] + Math.sin(az) * see[2]) / far;
            double half = size * (0.65 + 0.6 * hash(s.seed + salt + 1, i)) * (1 - 0.4 * smooth((ahead - 0.6) / 0.35)), d = r * (0.9 + 0.35 * hash(s.seed + salt + 2, i));
            double pop = u < 1 ? outCubic(u) * (1 + 1.1 * Math.sin(Math.PI * Math.min(1, u))) : 1;
            double[] at = {feet[0] + Math.cos(az) * d, feet[1] + half * (0.62 * pop - 1.5 * (1 - down)), feet[2] + Math.sin(az) * d};
            int k = (int) (hash(s.seed + salt + 3, i) * 7);
            card(p, at, half, 0, 64 * (k < 3 ? k + 1 : k - 3), k < 3 ? STONE_TOP : RUBBLES, 64, argb(WHITE, quarter(left) * near(p, at, half)), false);
        }
    }

    /** Cream earth thrown up in a ring r wide. */
    private static void splashes(Scene s, Painter p, double[] feet, double r, double half, int n, double since, double life, long salt) {
        for (int i = 0; i < n; i++) {
            double u = (since - 0.03 * (i % 3)) / life, az = 2 * Math.PI * (i + 0.5 * hash(s.seed + salt, i)) / n, d = r * (1 + 0.25 * outCubic(u));
            if (u < 0 || u >= 1) continue;
            double[] at = {feet[0] + Math.cos(az) * d, feet[1] + half * 0.82, feet[2] + Math.sin(az) * d};
            card(p, at, half, 0, 64 * (int) (u * 4), SPLASHES, 64, argb(WHITE, near(p, at, half)), false);
        }
    }

    /** Max Quake's clouds of dust. */
    private static void dust(Scene s, Painter p, double[] feet, double r, double k, double since, double life, long salt) {
        MoveQuake.dust(s, p, feet, r, k, since, life, 2, salt);
    }

    /** Rocks thrown out of the crash, whirling by quarter turns. */
    private static void rocks(Scene s, Painter p, Body b, double kt, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + 0.8 * hash(s.seed + salt, i)) / n, half = kt * (0.16 + 0.26 * hash(s.seed + salt + 1, i)), v = kt * (1.3 + 1.9 * hash(s.seed + salt + 2, i)), up = kt * (2.4 + 2.6 * hash(s.seed + salt + 3, i));
            double y = up * since - 0.5 * kt * 4.6 * since * since;
            if (y < -half) continue;
            double[] at = {b.x() + Math.cos(az) * (kt * 0.9 + v * since), b.y() + kt * 0.1 + y, b.z() + Math.sin(az) * (kt * 0.9 + v * since)};
            card(p, at, half, Math.PI / 4 * Math.floor(since * (4 + 4 * hash(s.seed + salt + 4, i)) + i), 64 * (i % 4), RUBBLES, 64, argb(WHITE, near(p, at, half)), false);
        }
    }

    private static void bit(Painter p, double[] at, double half, int i, double t, double a) {
        card(p, at, half, Math.PI / 4 * Math.floorMod((int) Math.floor(t * 8) + i, 8), 32 * (i % 8), BITS, 32, argb(WHITE, a * near(p, at, half)), false);
    }

    /** n bits of rock thrown up out of a ring r wide and falling back, over life seconds. */
    private static void bits(Scene s, Painter p, double[] feet, double r, double k, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), out = r + k * (0.2 + 1.2 * hash(s.seed + salt + 1, i)) * since, y = k * (1.6 + 2.6 * hash(s.seed + salt + 2, i)) * since - 0.5 * k * 5 * since * since;
            if (y >= 0) bit(p, new double[]{feet[0] + Math.cos(az) * out, feet[1] + y, feet[2] + Math.sin(az) * out}, k * (0.05 + 0.09 * hash(s.seed + salt + 1, i + 40)), i, since, 1);
        }
    }
}
