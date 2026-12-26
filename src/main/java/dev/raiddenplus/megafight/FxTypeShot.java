package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.HandFx.*;

/** The effect of a single-target move that has no animation of its own. */
final class FxTypeShot extends HandFx.Effect {
    static final int[] SHOT_CELL = {STAR, FIREBALL, BLADE, BLOBS, ROCK, ROCK, SPARK, WISP, SHARD, FIREBALL, BUBBLE, LEAF, SPARK, PSY,
            ICEBALL, VORTEX, VORTEX, STAR_Y};
    static final int[] BURST_CELL = {SPARK, BURST, WIND, SPLAT, PUFF, SHARD, SPARK, VORTEX, SHARD, FIREPUFF, SPLASH, LEAF, BOLT, PSY, FLAKE,
            VORTEX, SHARD, TWINKLE};
    static final double SHOT_SIZE = 0.9;
    static final double SHOT_LEAST = 0.3;
    static final double TRAIL_GAP = 0.035;
    static final int TRAIL = 5;
    static final double BURST_TIME = 0.45;
    static final double MUZZLE = 0.2;
    static final double RISE = 0.6;
    static final int BURST_PIECES = 7;

    @Override
    void draw(HandFx.Use u, double t, Painter p) {
        HandFx.ready(u, t, p);
        if (u.user == null || u.release < 0 || t < u.release) return;
        int type = u.type;
        int c = main(type);
        int l = light(type);
        int d = dark(type);
        double since = t - u.release;
        boolean flies = false;
        for (HandFx.Shot s : u.shots) {
            flies |= s.flies();
        }
        if (flies && since < MUZZLE) {
            double[] at = u.scene(false).atStart(0.1);
            double f = quarter(1 - since / MUZZLE) * p.nearFade(at);
            p.sprite(FLASH, at, p.fit(at, 0.45 * Math.sqrt(u.ku())), argb(l, f), true);
            p.sprite(GLOW, at, p.fit(at, 0.7 * Math.sqrt(u.ku())), argb(c, 0.6 * f), true);
        }
        for (HandFx.Shot s : u.shots) {
            double age = t - s.at;
            if (age < 0) continue;
            if (s.flies()) {
                shot(u, s, age, p, c, l);
            } else {
                burst(u, s.from, age, p, c, l, d, s.radius, u.physical);
            }
        }
        if (u.shots.isEmpty() && since < RISE + 0.3) {
            Body b = u.user;
            double k = clamp01(since / RISE);
            double a = quarter(1 - clamp01((since - RISE) / 0.3));
            double[] at = {b.x(), b.y() + b.h() * (0.05 + 0.9 * smooth(k)), b.z()};
            p.flat(RING, at, b.half() + 0.3, since * 2, argb(c, 0.9 * a), true);
            p.flat(RING, at, (b.half() + 0.3) * 0.85, -since * 2, argb(l, 0.7 * a), true);
            rising(u.scene(false), p, b.feet(), b.half() + 0.2, b.h(), 10, 0.5, since, 0, RISE, SPARK, 0.12, new int[]{c, l}, u.seed + 71);
        }
    }

    private void shot(HandFx.Use u, HandFx.Shot s, double age, Painter p, int c, int l) {
        double size = Math.max(SHOT_LEAST, s.radius * SHOT_SIZE);
        boolean alive = s.spent < 0 ? age < s.life : s.at + age < s.spent;
        int cell = SHOT_CELL[Math.floorMod(u.type, SHOT_CELL.length)];
        if (alive) {
            double[] head = s.pos(age);
            double spin = age * 9;
            double f = u.boss ? quarter(p.nearFade(head)) : 1;
            if (f <= 0) return;
            for (int k = TRAIL; k >= 1; k--) {
                double back = age - k * TRAIL_GAP;
                if (back < 0) continue;
                double shrink = 1 - k / (double) (TRAIL + 1);
                p.sprite(cell == ROCK ? SHARD : cell, s.pos(back), size * 0.7 * shrink,
                        argb(k % 2 == 0 ? l : c, 0.85 * f * quarter(shrink)), true);
            }
            if (cell == ROCK) {
                p.block(ROCK, head, size * 0.5, size * 0.5, size * 0.5, spin, spin * 0.7, argb(c, f));
            } else if (cell == BLADE) {
                p.spin(BLADE, head, size * 1.4, Math.atan2(s.vel[1], Math.hypot(s.vel[0], s.vel[2])), argb(0xFFFFFF, 0.95 * f), false);
            } else {
                p.spin(cell, head, size, cell == FIREBALL || cell == BUBBLE || cell == ICEBALL ? 0 : spin, argb(c, f), cell != BUBBLE);
                p.sprite(GLOW, head, size * 1.3, argb(l, 0.35 * f), true);
            }
        } else if (s.spent >= 0) {
            burst(u, s.pos(s.spent - s.at), age - (s.spent - s.at), p, c, l, dark(u.type), s.radius, false);
        }
    }

    static void burst(HandFx.Use u, double[] at, double since, Painter p, int c, int l, int d, double radius, boolean swipe) {
        if (since < 0 || since > BURST_TIME) return;
        double k = since / BURST_TIME;
        double r = Math.max(0.5, radius);
        double f = quarter(1 - k) * p.nearFade(at);
        int cell = BURST_CELL[Math.floorMod(u.type, BURST_CELL.length)];
        if (since < 0.12) p.sprite(FLASH, at, p.fit(at, r * (0.8 + 1.5 * since)), argb(l, f), true);
        p.sprite(RING, at, p.fit(at, r * (0.4 + 0.9 * outCubic(k))), argb(c, 0.9 * f), true);
        if (cell == BURST) {
            p.sprite(p.once(cell, k), at, p.fit(at, r * 0.9), argb(0xFFFFFF, f), false);
        } else if (cell == BOLT) {
            for (int i = 0; i < 4; i++) {
                double az = 2 * Math.PI * (i + hash(u.seed + 81, i)) / 4;
                double[] tip = {at[0] + Math.cos(az) * r * 1.2, at[1] + (hash(u.seed + 82, i) - 0.5) * r, at[2] + Math.sin(az) * r * 1.2};
                p.ribbon(BOLT, at, tip, 0.12 * r, argb(i % 2 == 0 ? l : c, f), true);
            }
        }
        for (int i = 0; i < BURST_PIECES; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(u.seed + 83, i)) / BURST_PIECES;
            double up = (hash(u.seed + 84, i) - 0.3) * r;
            double out = r * (0.3 + 1.1 * outCubic(k));
            double[] q = {at[0] + Math.cos(az) * out, at[1] + up * outCubic(k) - 2 * since * since, at[2] + Math.sin(az) * out};
            double size = r * 0.22 * (3 - Math.floor(k * 3)) / 3;
            if (cell == PUFF) {
                p.spin(PUFF, q, size * 1.4, az, argb(i % 2 == 0 ? c : d, 0.9 * f), false);
            } else {
                p.spin(cell == BURST || cell == BOLT ? SPARK : cell, q, size, az + since * 6, argb(i % 3 == 0 ? l : c, f),
                        cell != SPLAT && cell != SHARD);
            }
        }
        if (swipe && since < 0.2) {
            double s = since / 0.2;
            p.spin(ARC, at, p.fit(at, r * 1.3), -0.7 + 1.4 * s, argb(0xFFFFFF, quarter(1 - s) * p.nearFade(at)), false);
        }
    }
}
