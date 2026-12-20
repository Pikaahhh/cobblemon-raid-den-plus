package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Hailstorm, timed from Sword's eg763_shock.bseq (frame numbers at 60 a second). A storm whirls up round the user from 0 (sound
 * at 6, covering the whole move), clouds gather at 15 and hail starts at 25. Great balls of ice crash down round the target at 100,
 * 140 and 165, tall ice crystals burst up at 205, the ground breaks at 238 and frost whirls out over the field at 320. Hail keeps
 * falling to the end.
 * <p>The storm clouds are blocky, like Minecraft's own: flat slate slabs (the STORM cell) with lumps on top, shaded light on top and
 * dark underneath, with hail streaks hanging below. They are small and scattered over the picture rather than a ceiling of cloud.
 * <p>The great balls of ice are round balls of cracked ice (the ICEBALL cell), the target's size and the last bigger still. They
 * fall onto the ground and burst into solid blue chunks of ice and snow. The crystals are pale and a deeper icy blue, and the ground
 * breaks into big blue blocks of ice.
 */
final class MoveHailstorm extends MaxMoveFx.Move {
    static final double CLOUDS = 15 / 60.0, HAIL_AT = 25 / 60.0, BALL1 = 100 / 60.0, BALL2 = 140 / 60.0, BALL3 = 165 / 60.0, CRYSTALS = 205 / 60.0,
            BREAK = 238 / 60.0, LAST = 320 / 60.0;
    private static final int ICY = 0x9CE4FF, PALE = 0xE4F8FF, BLUE = 0x4A9CFF, WHITE = 0xFFFFFF, CLOUDY = 0xC8D6E8, CRYSTAL = 0x78BEF4, CHUNK = 0x6CC4F4;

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
                MaxMoveCam.shot(0, 1.15, MaxMoveCam.USER, MaxMoveCam.pose(-14, 1.05, 0.2, 0.7, 60), MaxMoveCam.pose(-8, 0.95, 0.2, 0.78, 58)),
                MaxMoveCam.shot(1.15, BALL1 + 0.15, MaxMoveCam.USER, MaxMoveCam.pose(-40, 1.25, 0.25, 1.9, 68), MaxMoveCam.pose(-30, 1.25, 0.25, 2.3, 68)),
                MaxMoveCam.shot(BALL1 + 0.15, CRYSTALS, MaxMoveCam.TARGET, MaxMoveCam.pose(22, 4.2, 0.8, 1.5, 60), MaxMoveCam.pose(18, 3.8, 0.7, 1.1, 60)),
                MaxMoveCam.shot(CRYSTALS, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 2.8, 0.45, 1.2, 60), MaxMoveCam.pose(8, 3.3, 0.55, 1.5, 62)),
                MaxMoveCam.shot(LAST, 7.0, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 4.0, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.4, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // the storm whirling up round the user: gusts circling it, snow going up
        double whirl = window(t, 0, BALL1, 0.2, 0.4);
        if (whirl > 0) {
            for (int i = 0; i < 8; i++) {
                double az = t * 3.2 + i * Math.PI / 4, r = u.w() * 0.6 + 0.15 * ku, up = u.h() * (0.2 + 0.1 * i);
                double[] a = {u.x() + Math.cos(az) * r, u.y() + up, u.z() + Math.sin(az) * r};
                double[] b = {u.x() + Math.cos(az + 0.8) * r, u.y() + up + 0.1 * ku, u.z() + Math.sin(az + 0.8) * r};
                p.ribbon(WIND, a, b, ku * 0.06, argb(PALE, 0.7 * whirl), true);
            }
            rising(s, p, u.feet(), u.w() * 0.8, u.h() * 1.4, 30, 0.9, t, 0, BALL1, HAIL, 0.025 * ku, new int[]{WHITE, ICY}, 401);
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the storm cloud turning over the field between them, hail falling out of it
        double[] eye = {(u.x() + b0.x()) / 2, Math.max(u.y() + u.h() * 1.5, b0.y() + kt0 * CLOUD_UP), (u.z() + b0.z()) / 2};
        // (gone with the shock: the high shot over the frost looks down past where they were)
        double cloud = window(t, CLOUDS, LAST + 0.25, 0.6, 0.4);
        if (cloud > 0) {
            double span = Math.max(s.dist * 0.6, kt0 * 2.5), gather = 1 + 0.7 * (1 - outCubic((t - CLOUDS) / 1.0));
            for (int i = 0; i < CLOUD_COUNT; i++) {
                double az = 2 * Math.PI * (i + 0.35 * hash(s.seed + 411, i)) / CLOUD_COUNT + t * 0.3;
                double d = span * (i == 0 ? 0.08 : 0.3 + 0.45 * hash(s.seed + 412, i)) * gather;
                double[] at = {eye[0] + Math.cos(az) * d, eye[1] + span * 0.1 * (hash(s.seed + 413, i) - 0.5), eye[2] + Math.sin(az) * d};
                stormCloud(s, p, at, span * (0.2 + 0.08 * hash(s.seed + 414, i)), az + Math.PI / 2, cloud, i);
            }
        }
        double hail = window(t, HAIL_AT, 7.0, 0.4, 0.4);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            double kt = s.kt(b);
            for (int i = 0; i < 40 && hail > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 421, i), d = kt * 3.5 * Math.sqrt(hash(s.seed + 422, i));
                double fall = ((t * 1.5 + hash(s.seed + 423, i)) % 1);
                double[] at = {b.x() + Math.cos(az) * d + kt * 0.6 * fall, b.y() + kt * CLOUD_UP * (1 - fall), b.z() + Math.sin(az) * d};
                p.sprite(HAIL, at, kt * 0.07, argb(i % 3 == 0 ? WHITE : ICY, 0.9 * hail), false);
            }
            target(s, p, b, t);
        }
    }

    /** How many storm clouds turn over the field, and how high (times the target's size, at least the user's height and a half). */
    static final int CLOUD_COUNT = 7;
    static final double CLOUD_UP = 3.3;
    /** A storm cloud's face shades: top, bottom, sides (its underside slate, not black). */
    private static final double[] CLOUD_SHADES = {1.0, 0.72, 0.84, 0.9};

    /** A blocky storm cloud: a flat slab w across (half), lumps on its top, a lower lump under one end, two hail streaks hanging. */
    private static void stormCloud(Scene s, Painter p, double[] at, double w, double yaw, double a, int i) {
        int col = argb(0xFFFFFF, a);
        double c = Math.cos(yaw), sn = Math.sin(yaw);
        p.block(STORM, at, w, w * 0.26, w * 0.72, yaw, 0, col, CLOUD_SHADES);
        for (int k = 0; k < 3; k++) {
            double ox = (hash(s.seed + 415, i * 7 + k) - 0.5) * w * 1.1, oz = (hash(s.seed + 416, i * 7 + k) - 0.5) * w * 0.7;
            double hw = w * (0.3 + 0.18 * hash(s.seed + 417, i * 7 + k));
            p.block(STORM, new double[]{at[0] + c * ox - sn * oz, at[1] + w * 0.26 + hw * 0.4, at[2] + sn * ox + c * oz}, hw, hw * 0.42, hw * 0.75, yaw, 0, col, CLOUD_SHADES);
        }
        double ox = (hash(s.seed + 418, i) - 0.5) * w;
        p.block(STORM, new double[]{at[0] + c * ox, at[1] - w * 0.36, at[2] + sn * ox}, w * 0.5, w * 0.14, w * 0.45, yaw, 0, col, CLOUD_SHADES);
        for (int k = 0; k < 2; k++) {
            double hx = (hash(s.seed + 419, i * 3 + k) - 0.5) * w * 1.4;
            double[] top = {at[0] + c * hx, at[1] - w * 0.3, at[2] + sn * hx};
            p.ribbon(STREAK, top, add(top, new double[]{0, -w * (0.8 + 0.6 * hash(s.seed + 420, i * 3 + k)), 0}), w * 0.07, argb(PALE, 0.35 * a), true);
        }
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // great balls of ice crashing down round it, each bursting into snow and shards
        double[] balls = {BALL1, BALL2, BALL3};
        for (int k = 0; k < 3; k++) {
            double land = balls[k] + 0.45, since = t - land;
            double az = 2 * Math.PI * (k * 0.37 + 0.1), d = kt * (k == 2 ? 0.2 : 1.2);
            double[] spot = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
            if (t >= balls[k] && t < land) {
                // a round icy ball, the last the biggest, coming down onto the ground
                double u = (t - balls[k]) / 0.45, r = kt * (k == 2 ? 1.1 : 0.75);
                double[] at = {spot[0] - kt * 1.2 * (1 - u), spot[1] + kt * 4.5 * (1 - u * u) + r * 0.8, spot[2]};
                p.spin(ICEBALL, at, r, t * 2, argb(ICY, 1), false);
                p.sprite(GLOW, at, r * 1.4, argb(PALE, 0.3), true);
            }
            if (since >= 0 && since < 1.0) {
                double fade = 1 - since;
                p.flat(SHOCK, new double[]{spot[0], spot[1] + 0.05, spot[2]}, kt * (0.4 + 1.2 * outCubic(since / 0.4)), 0, argb(PALE, 0.7 * quarter(fade)), true);
                burst(s, p, new double[]{spot[0], spot[1] + kt * 0.3, spot[2]}, kt * 2.4, kt * 4, 14, since, 0.9, PUFF, kt * 0.3, new int[]{WHITE, PALE}, false, 431 + k);
                burst(s, p, new double[]{spot[0], spot[1] + kt * 0.3, spot[2]}, kt * 3, kt * 6, 12, since, 0.9, SHARD, kt * 0.1, new int[]{CHUNK, ICY}, false, 441 + k);
            }
        }
        // the ice bursting up at it: tall crystals round it, then the ground breaking into blocks of ice
        if (t >= CRYSTALS) {
            double since = t - CRYSTALS, grow = outCubic(since / 0.3), fade = 1 - smooth((t - LAST + 0.2) / 0.4);
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.1, PALE, flash);
            for (int i = 0; i < 9 && fade > 0; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 451, i)) / 9, d = kt * (0.25 + 0.55 * hash(s.seed + 452, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                double h = kt * (1.2 + 1.4 * hash(s.seed + 453, i)) * grow;
                p.phase = hash(s.seed + 455, i);
                p.pillar(ICE, base, kt * (0.25 + 0.12 * hash(s.seed + 454, i)), h, argb(i % 2 == 0 ? ICY : CRYSTAL, 0.95 * quarter(fade)), false);
                p.pillar(ICE, base, kt * 0.3, h, argb(BLUE, 0.25 * quarter(fade)), true);
            }
            if (t >= BREAK) {
                double br = t - BREAK;
                if (br < 1.4) {
                    for (int i = 0; i < 12; i++) {
                        double az = 2 * Math.PI * hash(s.seed + 461, i), v = kt * (1.6 + 1.6 * hash(s.seed + 462, i)), up = kt * (3 + 2 * hash(s.seed + 463, i));
                        double y = up * br - 0.5 * kt * 9 * br * br;
                        if (y < -0.2 && br > 0.3) continue;
                        double[] c = {b.x() + Math.cos(az) * v * br * 0.7, b.y() + Math.max(0, y) + kt * 0.1, b.z() + Math.sin(az) * v * br * 0.7};
                        double h = kt * (0.12 + 0.1 * hash(s.seed + 464, i));
                        p.block(ICE, c, h, h, h, br * 4 + i, br * 3, 0xFF9CD2F4);
                    }
                }
                burst(s, p, b.at(0.2), kt * 3.2, kt * 3, 20, br, 1.2, PUFF, kt * 0.35, new int[]{WHITE, PALE, CLOUDY}, false, 471);
            }
        }
        // the shock: frost running out over the field in a whirl
        shock(s, p, t - LAST, ICY, WHITE, 3.8);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.9) / 0.6);
            for (int i = 0; i < 36 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 481, i), d = reach * (0.3 + 0.7 * hash(s.seed + 482, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.06, b.z() + Math.sin(az) * d};
                p.phase = hash(s.seed + 484, i);
                p.flat(ICE, at, kt * (0.18 + 0.14 * hash(s.seed + 483, i)), az + Math.PI / 2, argb(i % 2 == 0 ? PALE : ICY, 0.85 * quarter(gone)), true);
            }
            for (int i = 0; i < 3 && gone > 0; i++)
                p.flat(SWIRL, feet, kt * (0.8 + 0.6 * i) * outCubic(u / 0.6), -u * (2 + i), argb(WHITE, 0.4 * quarter(gone)), true);
        }
    }
}
