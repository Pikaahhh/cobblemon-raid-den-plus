package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

/**
 * Max Wyrmwind, timed from Sword's eg768_shock sequence (60 frames a second). Bands of violet wind whirl out round the user and let
 * go, two great wings burst up out of the ground at the target, and a storm of crimson wind closes over them. Low black waves lit
 * blue roll out from under it.
 */
final class MoveWyrmwind extends MaxMoveFx.Move {
    static final double CRACKLE = 6 / 60.0, AURA = 11 / 60.0, LET_GO = 46 / 60.0, WHIRL = 97 / 60.0, WINGS = 137 / 60.0, STORM = 147 / 60.0, BURST = 190 / 60.0,
            LAST = 289 / 60.0;
    private static final int MAGENTA = 0xFF30C8, VIOLET = 0xB43CFF, BLUE = 0x3C8CFF, ICEBLUE = 0x8CE0FF, BLACK = 0x14081C,
            YELLOW = 0xFFE070, PALE = 0xFFB0F0, RUBBLE = 0x4A3C4A;

    // the first texel row of each piece in the atlas
    private static final int TOP = 250 * CELL, WALL = TOP, GUSTS = TOP + 320, BANDS = TOP + 448, WING = TOP + 544, SHARDS = TOP + 544, ROCKS = TOP + 608, GROUND = TOP + 640,
            WAVES = TOP + 896, FLAMES = TOP + 1024;
    /** The storm's frames, its tiers (one under the other in a frame, the top one first) and a tier's rows. */
    private static final int STORM_FRAMES = 4, TIERS = 5, TALL = 16;
    /** A wing's height over its 150 frames (Sword's scale keys). */
    private static final double[][] RISE = {{0, 0}, {0.04, 0.47}, {0.08, 1.5}, {0.12, 1.42}, {0.16, 1.0}, {0.21, 0.95}, {0.26, 1.0}, {1, 1.3}},
    /** The whirl closing in on the target, and the waves' size over their life. */
            CLOSE = {{0, 1}, {0.5, 0.89}, {0.75, 0.6}, {1, 0.12}}, ROLL = {{0, 0.52}, {0.33, 1.16}, {0.62, 1.88}, {0.86, 2.6}, {1, 2.9}};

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
                new Beat("a whirl closes on the target", WHIRL), new Beat("hit: great wings rise", WINGS), new Beat("the dark storm", STORM),
                new Beat("black waves from under it", BURST), new Beat("shock: blue sparks over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("wyrmwind", 6 / 60.0, Cue.ALWAYS), new Cue("wyrmwind_shock", 254 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, LET_GO + 0.4, MaxMoveCam.USER, MaxMoveCam.pose(27, 2.0, 0.35, 0.55, 60), MaxMoveCam.pose(22, 1.75, 0.4, 0.55, 60)),
                MaxMoveCam.shot(LET_GO + 0.4, STORM + 0.15, MaxMoveCam.TARGET, MaxMoveCam.pose(28, 4.6, 0.4, 0.75, 60), MaxMoveCam.pose(22, 4.2, 0.35, 0.9, 60)),
                MaxMoveCam.shot(STORM + 0.15, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(34, 4.1, 0.35, 1.15, 64), MaxMoveCam.pose(48, 4.9, 0.6, 1.2, 64)),
                MaxMoveCam.shot(LAST, 6.1, MaxMoveCam.TARGET, MaxMoveCam.pose(44, 5.0, 1.6, 0.5, 62), MaxMoveCam.pose(36, 6.0, 1.9, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        if (t < LET_GO + 0.9) user(s, p, s.user, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private static void user(Scene s, Painter p, Body u, double t) {
        double ku = s.ku(), thick = Math.max(u.w() * 0.55, ku * 0.32);
        double aura = window(t, CRACKLE, LET_GO + 0.5, 0.1, 0.3);
        if (aura > 0) MovePhantasm.crackle(s, p, u, t, 3, ku * 0.03, 0.9 * aura, 1401, 0xFFFFFF, MAGENTA);
        // pale flames licking up off its feet and back
        for (int i = 0; i < 18; i++) {
            double life = 0.62, age = aged(t, AURA + 0.045 * i, life);
            if (age < 0 || t > LET_GO + 0.7) continue;
            double az = 2 * Math.PI * hash(s.seed + 1402, i), r = thick * (1.05 + 0.3 * hash(s.seed + 1403, i)), grow = keyed(new double[][]{{0, 0.3}, {0.27, 0.85}, {1, 1.2}}, age);
            double[] at = {u.x() + Math.cos(az) * r, u.y() + u.h() * (0.5 * hash(s.seed + 1404, i) + 0.25 * age), u.z() + Math.sin(az) * r};
            stand(p, at, ku * 0.13 * grow, ku * 0.46 * grow, 48 * Math.min(3, (int) (age * 4)), FLAMES, 48, 64, argb(0xFFFFFF, 0.9), false);
        }
        // kept short of the camera until they are let go
        double clear = 0.5 * Math.hypot(p.eye[0] - u.x(), p.eye[2] - u.z());
        // the bands of wind, each opening out as it turns, a new one every few frames
        for (int i = 0; i < 8; i++) {
            double age = aged(t, AURA + 5 * i / 60.0, 0.75);
            if (age < 0) continue;
            double blown = smooth((t - LET_GO) / 0.5), r = Math.min(Math.max(thick * 1.2, clear + ku * blown), thick * 1.15 + ku * (0.1 + 0.55 * outCubic(age) + 0.5 * blown));
            double az = 2 * Math.PI * hash(s.seed + 1406, i), tip = 0.10 + 0.16 * hash(s.seed + 1407, i), up = u.h() * (0.2 + 0.68 * ((i * 5 % 8) / 7.0)) + ku * 0.1 * blown;
            double tall = ku * 0.17 * Math.min(1, 0.35 + age * 3) * quarter((1 - age) / 0.35);
            band(p, new double[]{u.x(), u.y() + up, u.z()}, r, tall, az - t * (9 - 4 * age), 32, Math.cos(az) * tip, Math.sin(az) * tip, 0, BANDS + 16 * (i % 2), 256, 16, WHITE);
        }
        // thin arcs spinning at its feet as it lets go
        for (int i = 0; i < 2; i++) {
            double age = aged(t, LET_GO - 0.1 + 0.08 * i, 0.8);
            if (age < 0) continue;
            band(p, new double[]{u.x(), u.y() + ku * (0.06 + 0.08 * i), u.z()}, thick + ku * (0.25 + 0.7 * age), ku * 0.1, i * 2.5 - t * 10, 32, 0.05, 0, 0, BANDS + 64 + 16 * i, 256, 16,
                    argb(0xFFFFFF, quarter((1 - age) / 0.4)));
        }
        rising(s, p, u.feet(), thick * 2, u.h() * 1.1, 26, 0.7, t, AURA, LET_GO + 0.2, SPARK, ku * 0.025, new int[]{MAGENTA, PALE, VIOLET}, 1409);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        if (t < WHIRL) return;
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.02, b.z()};
        double lift = 0.012 + kt * 0.0015;
        if (t < WINGS + 0.12) whirl(s, p, b, t, kt);
        if (t >= LAST + 0.35) {
            last(s, p, b, t, kt);
            return;
        }
        double out = t < LAST ? 0 : (t - LAST) / 0.35, left = quarter(1 - out);
        // the ground torn up, turned by the storm, its burst rolling out blue
        if (t >= WINGS - 0.03) {
            double since = t - WINGS + 0.03, f = since * 60;
            int frame = f < 12 ? 0 : t < BURST ? 1 : t < BURST + 0.75 ? 2 : 3;
            double half = kt * 3.6 * (f < 12 ? 0.55 + 0.45 * outCubic(f / 10) : t < BURST ? 1 : 1 + 0.22 * outCubic((t - BURST) / 0.9));
            double turn = -Math.floor(since * 20) * 2 * Math.PI / 160;
            for (int i = 0; i < 2; i++) ground(p, new double[]{feet[0], feet[1] + lift * i, feet[2]}, half * (1 - 0.3 * i), turn + 2.1 * i, 128 * (frame % 2), GROUND + 128 * (frame / 2), 128, argb(0xFFFFFF, left));
        }
        if (t < WINGS) return;
        wings(shots(), s, p, b, t, kt, left);
        rubble(s, p, b, t, kt);
        double flash = 1 - (t - WINGS) / 0.12;
        if (t < WINGS + 0.4) {
            if (flash > 0) p.lightOn(b, 0.25, kt * 0.8, MAGENTA, flash * 0.75);
            burst(s, p, b.at(0.1), kt * 5, 0, 16, t - WINGS, 0.4, STREAK, kt * 0.16, new int[]{MAGENTA, PALE, VIOLET}, true, 1412);
        }
        if (t >= STORM) storm(s, p, b, t, kt, out, left);
        if (t >= LAST) last(s, p, b, t, kt);
    }

    /**
     * The wide shallow whirl that closes on the target: dark bands with a magenta core, wider with height, over a glow and little
     * cyan sparks.
     */
    private static void whirl(Scene s, Painter p, Body b, double t, double kt) {
        double[] feet = {b.x(), b.y() + 0.03, b.z()};
        double u = (t - WHIRL) / (WINGS + 0.08 - WHIRL), in = window(t, WHIRL, WINGS + 0.1, 0.12, 0.1);
        p.flat(DISC, feet, kt * 2.6 * keyed(CLOSE, u), 0, argb(MAGENTA, 0.3 * in), true);
        p.flat(GLOW, feet, kt * 1.8, 0, argb(PALE, 0.5 * quarter(u) * in), true);
        for (int i = 0; i < 9; i++) {
            double born = WHIRL + 0.02 * i, age = clamp01((t - born) / (WINGS + 0.1 - born));
            if (t < born) continue;
            double level = (i + 0.5) / 9, close = keyed(CLOSE, age), r = Math.max(b.w() * 0.55, kt * (0.75 + 1.75 * level) * close), az = 2 * Math.PI * hash(s.seed + 1414, i), tip = 0.07 + 0.11 * hash(s.seed + 1415, i);
            int kind = i % 3 == 2 ? 4 + i / 3 % 2 : 2 + i % 2;
            band(p, new double[]{b.x(), b.y() + kt * (0.12 + 1.15 * level * (0.4 + 0.6 * close)), b.z()}, r, kt * (kind < 4 ? 0.26 : 0.16) * Math.min(1, age * 5 + 0.2), az - t * (6 + 3 * age), 32,
                    Math.cos(az) * tip, Math.sin(az) * tip, 0, BANDS + 16 * kind, 256, 16, argb(0xFFFFFF, in));
        }
        rising(s, p, feet, kt * 1.4, kt * 0.45, 18, 0.5, t, WHIRL, WINGS - 0.2, SPARK, kt * 0.045, new int[]{ICEBLUE, 0x5CF0FF}, 1413);
    }

    /** Two wings out of the ground either side of it, turning with the storm, magenta and then burning orange. */
    private static void wings(MaxMoveCam.Shot[] shots, Scene s, Painter p, Body b, double t, double kt, double left) {
        double age = (t - WINGS) / 2.5, tall = kt * 2.1 * keyed(RISE, Math.min(1, age));
        if (tall <= 0) return;
        int x = t < WINGS + 0.5 ? 0 : 64;
        // standing as they burst out, then carried round
        double spin = Math.max(0, t - STORM - 0.1), turn = -spin * spin / (0.25 + spin) * 2.6, root = Math.max(b.w() * 0.5, kt * 0.36) + kt * 0.72 * smooth(spin / 0.45);
        double[] right = MoveShapes.across(shots, s, s.target(), WINGS);
        double across = Math.atan2(right[2], right[0]);
        for (int k = 0; k < 2; k++) {
            // to either side as the camera sees it, so both show
            double a = across + turn + k * Math.PI;
            double cx = Math.cos(a), cz = Math.sin(a), wide = kt * 1.5;
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 6; j++) {
                    double[] q = new double[12];
                    for (int c = 0; c < 4; c++) {
                        double u = (i + (c == 0 || c == 3 ? 1 : 0)) / 4.0, v = (j + (c < 2 ? 0 : 1)) / 6.0;
                        // its tip swept back along the turn
                        double far = root + wide * u - kt * 0.1, bend = -kt * 0.28 * v * v;
                        q[c * 3] = b.x() + cx * far - cz * bend;
                        q[c * 3 + 1] = b.y() + tall * v;
                        q[c * 3 + 2] = b.z() + cz * far + cx * bend;
                    }
                    // the picture's tip is on its left, the side away from the target
                    p.piece(q, x + 48 - 16 * i, WING + 16 * (5 - j), x + 64 - 16 * i, WING + 16 * (6 - j), argb(0xFFFFFF, left), false);
                }
            }
        }
    }

    /**
     * The heap thrown up at its foot: lumps of rubble swelling out of the ground and sinking, blocks and black splinters flying.
     */
    private static void rubble(Scene s, Painter p, Body b, double t, double kt) {
        double since = t - WINGS, foot = Math.max(b.w() * 0.5, kt * 0.4);
        for (int i = 0; i < 26; i++) {
            // thrown up as the wings break out, then carried round the storm's foot
            double born = WINGS + (i < 16 ? 0.004 * i : 0.1 + 0.03 * i), gone = clamp01((t - LAST + 0.1) / 0.35), up = outCubic((t - born) / 0.16);
            if (t < born || gone >= 1) continue;
            double az = 2 * Math.PI * (i * 0.381966 + 0.1) - Math.max(0, t - STORM) * 1.4, r = foot + kt * (0.25 + 0.55 * hash(s.seed + 1422, i)) * (0.4 + 0.6 * outCubic(since / 0.5)) + kt * 0.35 * smooth((t - STORM) / 0.3);
            double half = kt * (0.17 + 0.15 * hash(s.seed + 1423, i)) * up * (1 - gone) * (t < STORM ? 1.2 : 1);
            sprite(p, new double[]{b.x() + Math.cos(az) * r, b.y() + half * 0.75, b.z() + Math.sin(az) * r}, half, half, 0, 128 + 32 * (i % 4), ROCKS, 32, 32, WHITE, false);
        }
        if (since < 1.1) {
            for (int i = 0; i < 16; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1425, i), v = kt * (1.2 + 2.2 * hash(s.seed + 1426, i)), up = kt * (2.4 + 2.6 * hash(s.seed + 1427, i));
                double y = up * since - 0.5 * kt * 7.5 * since * since, size = kt * (0.04 + 0.05 * hash(s.seed + 1428, i));
                if (y < 0) continue;
                p.block(ROCK, new double[]{b.x() + Math.cos(az) * (foot * 0.5 + v * since), b.y() + y + size, b.z() + Math.sin(az) * (foot * 0.5 + v * since)}, size, size, size, az + since * 6, since * 5, argb(RUBBLE, 1));
            }
        }
    }

    private static void storm(Scene s, Painter p, Body b, double t, double kt, double out, double left) {
        double since = t - STORM, grow = 1 + 0.16 * since / (LAST - STORM) + 0.5 * out, up = 1 + 0.10 * since / (LAST - STORM);
        double wide = Math.max(1, (b.w() * 0.55) / (kt * 0.8));
        int f = (int) (t * 10) % STORM_FRAMES;
        for (int i = 0; i < TIERS; i++) {
            // it closes from the ground up, and each tier turns and sways on its own
            double in = outCubic((since - 0.1 - 0.05 * i) / 0.22);
            if (in <= 0) continue;
            double foot = kt * (1.05 + 0.22 * i) * grow * wide * (0.25 + 0.75 * in), y = kt * 0.55 * i * up, tall = kt * 0.55 * up * in;
            double[] at = {b.x() + Math.sin(t * 2.6 + i * 0.8) * kt * 0.035 * i, b.y() + y, b.z() + Math.cos(t * 2.1 + i * 0.8) * kt * 0.035 * i};
            double turn = i * 1.3 - Math.floor(t * (46 - 4 * i)) * 2 * Math.PI / 64;
            double[][] prof = {{foot + kt * 0.08, tall}, {foot + kt * 0.13, tall * 0.75}, {foot + kt * 0.12, tall * 0.5}, {foot + kt * 0.06, tall * 0.25}, {foot, 0}};
            wall(p, at, prof, turn, 0, WALL + (f * TIERS + TIERS - 1 - i) * TALL, 256, TALL, argb(0xFFFFFF, left), false, NEAR);
            // the dark under its overhanging foot
            if (i > 0) wall(p, at, new double[][]{{foot, 0}, {foot - kt * 0.17, 0.004 * kt}}, turn, 0, WALL + (f * TIERS + TIERS - 1 - i) * TALL, 256, 1, argb(0xFFFFFF, left), false, NEAR);
        }
        double in = outCubic((since - 0.2) / 0.25) * grow * wide;
        if (in > 0) {
            // torn wind outside it, and thin red arcs flying wide
            double[][] prof = {{kt * 2.3 * in, kt * 2.75 * up}, {kt * 2.15 * in, kt * 1.85 * up}, {kt * 1.85 * in, kt * 0.95 * up}, {kt * 1.45 * in, kt * 0.1}};
            wall(p, b.feet(), prof, -t * 8.5, 0, GUSTS + 64 * ((int) (t * 8) % 2), 256, 64, argb(0xFFFFFF, left), false, BOTH);
            for (int i = 0; i < 3; i++) {
                double az = i * 2.1 + Math.floor(t * 1.5 + i * 0.3) * 1.7, tip = 0.16 + 0.06 * i;
                band(p, new double[]{b.x(), b.y() + kt * (0.5 + 0.75 * i), b.z()}, kt * (1.75 + 0.3 * i) * in, kt * 0.17, az - t * 7, 32, Math.cos(az) * tip, Math.sin(az) * tip, 0, BANDS + 64 + 16 * (i % 2), 256, 16,
                        argb(0xFFFFFF, left));
            }
        }
        if (out > 0) return;
        // long lightning beside it, a new one every few frames
        for (int i = 0; i < 2; i++) {
            double cyc = t * 4.5 + 0.5 * i;
            long gen = (long) Math.floor(cyc) * 2 + i;
            double age = cyc - Math.floor(cyc);
            if (age > 0.55 || since < 0.15) continue;
            double az = Math.atan2(p.eye[2] - b.z(), p.eye[0] - b.x()) + (hash(s.seed + 1431, gen) - 0.5) * 3.4, r = kt * (1.45 + 0.3 * hash(s.seed + 1432, gen)) * wide;
            double[] at = {b.x() + Math.cos(az) * r, b.y(), b.z() + Math.sin(az) * r};
            stand(p, at, kt * 0.34, kt * (0.9 + 0.6 * hash(s.seed + 1433, gen)), 192 + 32 * (gen & 1), FLAMES, 32, 64, WHITE, false);
        }
        // black splinters round its foot, tall and lit blue once it bursts
        double tallest = t < BURST ? 0.5 : 1.25;
        for (int i = 0; i < 18; i++) {
            double cyc = t / 0.36 + hash(s.seed + 1435, i);
            long gen = (long) Math.floor(cyc) * 18 + i;
            double age = cyc - Math.floor(cyc), pop = outCubic(age / 0.3) * (age > 0.75 ? quarter((1 - age) / 0.25) : 1);
            double az = 2 * Math.PI * (i + hash(s.seed + 1436, gen)) / 18, r = kt * (1.2 + 0.55 * hash(s.seed + 1437, gen)) * grow * wide * (t < BURST ? 1 : 1.12);
            stand(p, new double[]{b.x() + Math.cos(az) * r, b.y() - kt * 0.02, b.z() + Math.sin(az) * r}, kt * 0.15, kt * tallest * (0.55 + 0.45 * hash(s.seed + 1438, gen)) * pop, 128 + 32 * (gen & 3), SHARDS, 32, 64,
                    WHITE, false);
        }
        for (int i = 0; i < 16; i++) {
            double az = -t * 5 + i * 2 * Math.PI / 16, d = kt * (1.7 + 0.5 * hash(s.seed + 1441, i)) * wide, y = kt * 2.4 * hash(s.seed + 1442, i);
            p.spin(SHARD, new double[]{b.x() + Math.cos(az) * d, b.y() + y, b.z() + Math.sin(az) * d}, kt * 0.07, Math.floor(az * 4) / 2, argb(BLACK, 1), false);
        }
        // its burst: low black waves rolling out from under it, edged in light
        for (int i = 0; i < 4; i++) {
            double age = aged(t, BURST + 0.28 * i, 0.95);
            if (age < 0) continue;
            double r = kt * 1.25 * keyed(ROLL, age) * wide, h = kt * 0.55 * (0.6 + 0.5 * age);
            wall(p, b.feet(), new double[][]{{r * 1.07, h}, {r * 1.02, h * 0.5}, {r, 0}}, i * 1.9 - Math.floor(age * 40) * 2 * Math.PI / 256, 0, WAVES + 32 * (int) (age * 4), 256, 32,
                    argb(0xFFFFFF, quarter((1 - age) / 0.25)), false, BOTH);
        }
    }

    /** The shock: a flash, then a ring of blue sparks over the darkened field. */
    private static void last(Scene s, Painter p, Body b, double t, double kt) {
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        double flash = s.hit ? window(t, LAST, LAST + 0.4, 0.04, 0.3) : 0;
        if (flash > 0) p.lightOn(b, 0.3, kt * 1.4, YELLOW, flash);
        if (b == s.target()) shock(s, p, t - LAST, VIOLET, BLUE, 3.6);
        if (!s.hit) return;
        double u = t - LAST, reach = kt * (0.8 + 3.0 * outCubic(Math.min(1, u / 0.9))), gone = 1 - smooth((u - 0.8) / 0.5);
        field(p, b, kt, u, 0, GROUND + 128, 128, 0, WAVES, 32, 4, 0.5);
        for (int i = 0; i < 40 && gone > 0; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 1441, i)) / 40, d = reach * (0.95 + 0.1 * hash(s.seed + 1442, i));
            double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
            p.phase = hash(s.seed + 1444, i);
            p.pillar(BOLT, base, kt * 0.06, kt * (0.25 + 0.35 * hash(s.seed + 1443, i)), argb(i % 2 == 0 ? BLUE : ICEBLUE, gone), true);
        }
        p.phase = 0;
    }
}
