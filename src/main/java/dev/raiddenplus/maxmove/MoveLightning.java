package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Lightning, timed from Sword's eg759_shock sequence (60 frames a second). A storm cloud closes over the target and gathers
 * lightning, then a great bolt strikes and stands there over cracked ground. A ring of lightning runs out over the field.
 * <p>Sword blacks out the sky for this move. Here the screen is never darkened, so the cloud does that work.
 */
final class MoveLightning extends MaxMoveFx.Move {
    static final double SHOUT = 30 / 60.0, CLOUD_AT = 70 / 60.0, WIND_AT = 150 / 60.0, BOLT_AT = 160 / 60.0, STRIKE = 195 / 60.0, LAST = 285 / 60.0;
    private static final int YELLOW = 0xFFE83C, PALE = 0xFFFAC8, WHITE = 0xFFFFFF, ORANGE = 0xFFB030;
    private static final int[] SPARKS = {YELLOW, PALE, WHITE}, SLABS = {0x6A6450, 0x46422E, 0x5A5648};

    // the first texel row of each piece in the atlas: cloud (128) with its eye beside it, ball of lightning (8 frames of 64), great
    // bolt (4 of 64 x 128), crackle (8 of 32), cracked ground (4 steps of 128), ring (4 steps of 128), gusts (4 strips), the ring's
    // tongues (4 strips), then the dome's sides and its top, with the halo beside it
    private static final int T = TOP + 41 * CELL, CLOUDS = T, BALLS = T + 128, BOLTS = T + 256, CRACKLES = T + 384, GROUNDS = T + 416, RINGS = T + 672,
            WINDS = T + 928, TONGUES = T + 1056, DOMES = T + 1184, TOPS = T + 1216;

    MoveLightning() {
        super("maxlightning", "Max Lightning", 759, 6.1);
    }

    @Override
    public double launch() {
        return SHOUT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the user lit up", 0), new Beat("its roar", SHOUT), new Beat("the storm cloud over the target", CLOUD_AT), new Beat("the wind down", WIND_AT),
                new Beat("the bolt down", BOLT_AT), new Beat("hit: the great strike", STRIKE), new Beat("shock: lightning over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("lightning", 6 / 60.0, Cue.ALWAYS), new Cue("lightning_shock", 248 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, CLOUD_AT, MaxMoveCam.USER, MaxMoveCam.pose(14, 2.2, 0.35, 0.55, 58), MaxMoveCam.pose(8, 1.9, 0.35, 0.6, 56)),
                MaxMoveCam.shot(CLOUD_AT, WIND_AT, MaxMoveCam.TARGET, MaxMoveCam.pose(28, 2.4, 0.2, 2.4, 62), MaxMoveCam.pose(22, 2.9, 0.22, 2.2, 62)),
                MaxMoveCam.shot(WIND_AT, STRIKE, MaxMoveCam.TARGET, MaxMoveCam.pose(20, 4.8, 0.5, 1.75, 62), MaxMoveCam.pose(17, 5.2, 0.55, 1.65, 62)),
                MaxMoveCam.shot(STRIKE, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 4.6, 0.9, 1.5, 62), MaxMoveCam.pose(8, 5.2, 1.0, 1.7, 64)),
                MaxMoveCam.shot(LAST, 6.1, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.7, 62), MaxMoveCam.pose(-2, 6.6, 2.4, 0.6, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private static void user(Scene s, Painter p, double t) {
        double ku = s.ku(), lit = window(t, 0, CLOUD_AT + 0.3, 0.2, 0.3);
        if (lit <= 0) return;
        Body u = s.user;
        // light standing over the user, crackles round it and sparks floating up
        double beat = 0.75 + 0.25 * (Math.floor(t * 15) % 2);
        p.pillar(RAYS, u.feet(), Math.max(u.w() * 0.6, ku * 0.3), ku * 2.1, argb(YELLOW, 0.4 * lit * beat), true);
        wall(p, add(u.feet(), new double[]{0, 0.03, 0}), u.half() + ku * 0.1, 1.15, ku * 0.4 * lit, 0, 1, TONGUES + 32 * Math.floorMod((int) Math.floor(t * 15), 4), argb(WHITE, 1), false, BOTH);
        // a shaft of light standing up out of it
        double[] over = {u.x(), u.y() + u.h() * 0.9, u.z()};
        p.pillar(SOLID, over, ku * (0.035 + 0.015 * beat), ku * 1.5, argb(PALE, 0.8 * lit), true);
        p.pillar(SOLID, over, ku * 0.1, ku * 1.3, argb(YELLOW, 0.35 * lit * beat), true);
        double[] heart = s.atStart(0.05, 0.3);
        p.sprite(GLOW, heart, p.fit(heart, ku * 0.4), argb(YELLOW, 0.25 * lit * near(p, heart, 0.3)), true);
        for (int i = 0; i < 6; i++) {
            double cyc = t / 0.4 + i / 6.0 + 0.4, age = cyc - Math.floor(cyc);
            long id = (long) Math.floor(cyc) * 6 + i;
            double az = 2 * Math.PI * hash(s.seed + 201, id), r = u.w() * 0.5 + 0.12 * ku;
            spark(p, new double[]{u.x() + Math.cos(az) * r, u.y() + u.h() * (0.15 + 0.8 * hash(s.seed + 203, id)), u.z() + Math.sin(az) * r}, ku * 0.17, age, id, lit);
        }
        rising(s, p, u.feet(), u.w() * 0.7, u.h(), 20, 0.6, t, 0, CLOUD_AT, GLOW, 0.035 * ku, SPARKS, 202);
        // its roar: a ring of light out over the ground
        double roar = (t - SHOUT) / 0.5;
        if (roar > 0 && roar < 1) ringOut(p, new double[]{u.x(), u.y() + 0.04, u.z()}, ku * (0.5 + 0.9 * outCubic(roar)), roar, 0);
    }

    /** One crackle of small bolts at age (0 to 1) of its life, facing the camera. */
    private static void spark(Painter p, double[] at, double half, double age, long id, double a) {
        int f = 1 + (int) (age * 6);
        card(p, at, half, Math.PI / 2 * (id & 3), 32 * f, CRACKLES, 32, argb(WHITE, a * near(p, at, half)), false);
    }

    /** The ring of lightning at share u of the way out, r to its spikes' tips. */
    private static void ringOut(Painter p, double[] at, double r, double u, double turn) {
        int f = Math.min(3, (int) (u * 4));
        flat(p, at, r / RING_FILL[f], turn, 128 * (f % 2), RINGS + 128 * (f / 2), 128, argb(WHITE, u > 0.9 ? 0.5 : 1), false);
    }

    /** How much of its piece the ring fills at each step. */
    private static final double[] RING_FILL = {0.56, 0.82, 0.95, 0.98};
    /** How high the cloud hangs and how far the cracked ground reaches (half), times kt. */
    private static final double SKY = 3.5, CRACKED = 2.7;

    private void target(Scene s, Painter p, Body b, double t) {
        if (t < CLOUD_AT) return;
        double kt = s.kt(b);
        double[] sky = {b.x(), b.y() + kt * SKY, b.z()}, feet = {b.x(), b.y() + 0.04, b.z()};
        // the storm cloud, dished like a bowl, its dark eye turning against it
        double cloud = window(t, CLOUD_AT, LAST + 0.25, 0.3, 0.25);
        if (cloud > 0) {
            double close = outCubic((t - CLOUD_AT) / 0.9), half = kt * (1.5 + 1.1 * close), turn = Math.floor(t * 12) / 12 * 0.5;
            flat(p, add(sky, new double[]{0, kt * 0.55, 0}), half * 1.18, turn * 0.7 + 1.3, kt * 0.5, 0, 0, CLOUDS, 128, argb(0xC8CAD4, cloud), false);
            flat(p, add(sky, new double[]{0, kt * 0.12, 0}), half, turn, kt * 0.45, 0, 0, CLOUDS, 128, argb(WHITE, cloud), false);
            flat(p, sky, half * 0.52, -turn * 1.8, kt * 0.12, 0, 128, CLOUDS, 128, argb(WHITE, cloud), false);
            // the lightning gathering in it
            double gather = smooth((t - CLOUD_AT - 0.6) / 0.5);
            if (gather > 0) {
                int f = Math.floorMod((int) Math.floor(t * 15), 8);
                double r = kt * 0.55 * gather * (t > STRIKE ? 1.25 : 1);
                p.light(sky, r * 1.9, YELLOW, 0.5 * cloud);
                card(p, sky, r, 0, 64 * (f % 4), BALLS + 64 * (f / 4), 64, argb(WHITE, cloud), false);
            }
            for (int i = 0; i < 4; i++) {
                double cyc = t / 0.35 + i * 0.25, age = cyc - Math.floor(cyc);
                long id = (long) Math.floor(cyc) * 4 + i;
                double az = 2 * Math.PI * hash(s.seed + 214, id), d = kt * (0.6 + 1.1 * hash(s.seed + 215, id));
                spark(p, new double[]{sky[0] + Math.cos(az) * d, sky[1] - kt * 0.05, sky[2] + Math.sin(az) * d}, kt * 0.3, age, id, cloud);
            }
        }
        // white gusts running out over the ground
        for (int i = 0; i < 3; i++) {
            double u = (t - WIND_AT - i * 0.11) / 0.62;
            if (u <= 0 || u >= 1) continue;
            wall(p, feet, kt * lerp(0.9, 3.4, outCubic(u)), 1.35, kt * lerp(0.6, 1.1, u), i * 1.7 + 0.3 * u, 1, WINDS + 32 * (int) (u * 4), argb(WHITE, quarter((1 - u) / 0.3)), false, u < 0.25 ? BOTH : FAR);
        }
        // before it strikes: a thin bolt, a halo over the target and a dome of light swelling round it
        if (t >= BOLT_AT && t < STRIKE + 0.08) {
            double u = (t - BOLT_AT) / (STRIKE - BOLT_AT), r = kt * 1.15 * keyed(u);
            p.ribbon(STREAK, sky, feet, kt * 0.06, argb(WHITE, 0.95), true);
            flat(p, new double[]{b.x(), b.y() + r * 1.05 + kt * 0.25, b.z()}, kt * 0.62, Math.floor(t * 20) * Math.PI / 8, 64, TOPS, 64, argb(WHITE, 1), false);
            if (u < 1) {
                p.sprite(GLOW, b.at(0.1), r * 1.7, argb(YELLOW, 0.3), true);
                shell(p, feet, r, r, 0, DOMES, 0, TOPS, argb(WHITE, 1), false, NEAR);
            }
            for (int i = 0; i < 8; i++) {
                double cyc = t / 0.22 + i / 8.0, age = cyc - Math.floor(cyc);
                long id = (long) Math.floor(cyc) * 8 + i;
                double az = 2 * Math.PI * hash(s.seed + 216, id), el = 1.2 * hash(s.seed + 217, id), d = r * 1.12;
                spark(p, new double[]{b.x() + Math.cos(az) * Math.cos(el) * d, b.y() + Math.sin(el) * d + 0.1 * kt, b.z() + Math.sin(az) * Math.cos(el) * d}, kt * 0.36, age, id, 1);
            }
        }
        if (t >= STRIKE) {
            double since = t - STRIKE, left = window(t, STRIKE, LAST + 0.2, 0, 0.2);
            double flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.25;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.4, PALE, flash);
            // long rays of yellow and orange light thrown out
            double rays = window(t, STRIKE, STRIKE + 0.45, 0.02, 0.3);
            for (int i = 0; i < 10 && rays > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 225, i)) / 10, el = Math.toRadians(10 + 55 * hash(s.seed + 226, i));
                double len = kt * (2.0 + 1.5 * hash(s.seed + 227, i)), out = outCubic(since / 0.2);
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, from = b.at(0.2);
                p.ribbon(STREAK, add(from, mul(dir, kt * 0.3 + len * 0.4 * out)), add(from, mul(dir, kt * 0.3 + len * out)), kt * 0.06, argb(i % 2 == 0 ? YELLOW : ORANGE, 0.85 * rays), true);
            }
            // the ground cracking open, slabs thrown out
            if (t < LAST + 0.5) {
                int f = since < 0.05 ? 0 : since < 0.28 ? 1 : since < 0.95 ? 2 : 3;
                flat(p, feet, kt * CRACKED, 0.4, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, quarter((LAST + 0.5 - t) / 0.25)), false);
            }
            chunks(s, p, b.at(0.15), kt * 2.6, kt * 5.5, kt * 7, 14, kt * 0.15, since, 1.5, ROCK, SLABS, 141);
            // the great bolt, a new shape every third frame, others forking off beside it
            if (left > 0) {
                long step = (long) Math.floor(t * 20);
                double foot = b.y() - kt * 0.1, tall = sky[1] - foot, w = tall / 4 * (since < 0.1 ? 0.6 + 4 * since : 1);
                p.sprite(GLOW, b.at(0.6), kt * 2.0, argb(YELLOW, 0.22 * left), true);
                // 84 of the piece's 128 rows, widened to match
                pillar(p, new double[]{b.x(), foot, b.z()}, w * 128 / 84, tall, 64 * (int) (step & 3), BOLTS + (int) (44 * hash(s.seed + 220, step)), 64, 84, argb(WHITE, left), false);
                for (int i = 0; i < 2; i++) {
                    long id = step / 2 * 2 + i;
                    if (hash(s.seed + 221, id) < 0.55) continue;
                    double az = 2 * Math.PI * hash(s.seed + 222, id), d = kt * (0.7 + 0.8 * hash(s.seed + 223, id));
                    ribbon(p, new double[]{b.x() + Math.cos(az) * d, foot, b.z() + Math.sin(az) * d}, add(sky, new double[]{Math.cos(az) * d * 0.3, 0, Math.sin(az) * d * 0.3}), w * 0.4,
                            64 * (int) (id + 1 & 3), BOLTS, 64, 128, argb(WHITE, left), false);
                }
                for (int i = 0; i < 7; i++) {
                    double cyc = t / 0.3 + i / 7.0, age = cyc - Math.floor(cyc);
                    long id = (long) Math.floor(cyc) * 7 + i;
                    double az = 2 * Math.PI * hash(s.seed + 231, id), d = kt * (0.7 + 1.2 * hash(s.seed + 232, id));
                    spark(p, new double[]{b.x() + Math.cos(az) * d, b.y() + kt * (0.2 + 2.2 * hash(s.seed + 233, id) * hash(s.seed + 234, id)), b.z() + Math.sin(az) * d}, kt * 0.36, age, id, left);
                }
            }
        }
        // the shock: a ring of lightning running out over the field, bolts walking round it
        shock(s, p, t - LAST, YELLOW, PALE, 3.8);
        if (s.hit && t >= LAST) {
            for (int i = 0; i < 2; i++) {
                double u = (t - LAST - 0.18 * i) / 1.0;
                if (u <= 0 || u >= 1) continue;
                double r = kt * (1.0 + 3.6 * outCubic(u)) * (1 - 0.35 * i);
                ringOut(p, new double[]{feet[0], feet[1] + kt * 0.02 * i, feet[2]}, r, u, i * 1.3);
                wall(p, feet, r * 0.6, 1.25, kt * (0.75 - 0.45 * u), i * 2.1 + u, 1, TONGUES + 32 * Math.floorMod((int) Math.floor(t * 15), 4), argb(WHITE, quarter((1 - u) / 0.2)), false, BOTH);
            }
            double left = window(t, LAST, LAST + 1.15, 0, 0.2), u = t - LAST;
            long step = (long) Math.floor(t * 20);
            for (int i = 0; i < 2 && left > 0; i++) {
                double az = i * Math.PI + 0.8 + 2.2 * u, d = kt * (1.2 + 1.6 * outCubic(u)), tall = kt * 4;
                pillar(p, new double[]{b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d}, tall / 4 * 0.55, tall, 64 * (int) (step + i & 3), BOLTS, 64, 128, argb(WHITE, left), false);
            }
            rising(s, p, feet, kt * 2.8, kt * 1.8, 26, 0.6, t, LAST, LAST + 0.7, GLOW, kt * 0.07, SPARKS, 241);
        }
    }

    /** The dome of light's size at share u of the way to the strike (Sword's scale keys). */
    private static double keyed(double u) {
        return u < 0.12 ? lerp(0.1, 0.3, u / 0.12) : u < 0.45 ? lerp(0.3, 0.78, (u - 0.12) / 0.33) : lerp(0.78, 1, (u - 0.45) / 0.55);
    }
}
