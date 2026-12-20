package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Knuckle, timed from Sword's eg761_shock.bseq (frame numbers at 60 a second). Power wells up round the user from 2 (sound at
 * 10), the punch bursts at 41, a glint appears high over the target at 78 and a great fist of light comes down out of the sky at
 * 111. It hits at 189, the ground bursts at 194, the shock sound plays at 258 and the crater's glow runs out at 289.
 * <p>The fist is a clenched fist of textured blocks (the FIST cell on every face): back of the hand, four fingers with knuckles
 * leading, the thumb wrapped across, wrist and forearm. It drops in at a slant from off to the target's left with a thin orange rim
 * (Painter.shell) and streaks and flame trailing behind. The hit is a pixel burst (the BURST cell) facing the eye and flat on the
 * ground, with rays, a white beam and shards.
 * <p>The power welling up is gold and pale with a few blue streaks, and the punch's burst is mostly gold, pale and white with
 * rainbow streaks among them. The fist is red-orange with its knuckles the brightest, trailing mostly long cyan and blue streaks
 * with pale and gold among them. The white beam out of the hit is thick, slabs of grey-brown rock are thrown up with the shards, and
 * the crater's middle is nearly black.
 */
final class MoveKnuckle extends MaxMoveFx.Move {
    static final double AURA = 2 / 60.0, PUNCH = 41 / 60.0, GLINT = 78 / 60.0, HAND = 111 / 60.0, HIT = 189 / 60.0, LAST = 289 / 60.0;
    private static final int ORANGE = 0xFF8A1E, GOLD = 0xFFD040, PALE = 0xFFF2B0, RED = 0xE0401C, WHITE = 0xFFFFFF, BLUE = 0x4AB8FF;
    private static final int[] RAINBOW = {0xFF5A5A, 0xFFB040, 0xFFF060, 0x7CFF8A, 0x6AD8FF, 0xB48CFF, 0xFF8AE0};

    MoveKnuckle() {
        super("maxknuckle", "Max Knuckle", 761, 6.4);
    }

    @Override
    public double launch() {
        return PUNCH;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("power welling up", AURA), new Beat("the punch's burst", PUNCH), new Beat("a glint over the target", GLINT),
                new Beat("the fist coming down", HAND), new Beat("hit: the ground bursts", HIT), new Beat("shock: the crater glows", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("knuckle", 10 / 60.0, Cue.ALWAYS), new Cue("knuckle_shock", 258 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, GLINT, MaxMoveCam.USER, MaxMoveCam.pose(6, 1.6, 0.3, 0.55, 58), MaxMoveCam.pose(4, 1.25, 0.35, 0.6, 56)),
                MaxMoveCam.shot(GLINT, HIT - 0.45, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 3.4, 0.3, 4.5, 64), MaxMoveCam.pose(30, 3.6, 0.4, 3.6, 64)),
                MaxMoveCam.shot(HIT - 0.45, HIT, MaxMoveCam.TARGET, MaxMoveCam.pose(35, 3.1, 0.8, 3.5, 62), MaxMoveCam.pose(32, 3.0, 0.8, 1.4, 62)),
                MaxMoveCam.shot(HIT, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(16, 3.0, 1.6, 0.5, 62), MaxMoveCam.pose(12, 3.4, 1.8, 0.7, 62)),
                MaxMoveCam.shot(LAST, 6.4, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.3, 3.8, 0, 64), MaxMoveCam.pose(-100, 2.7, 4.2, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // power welling up: streaks of light going up round it
        double aura = window(t, AURA, GLINT, 0.2, 0.3);
        if (aura > 0) {
            for (int i = 0; i < 16; i++) {
                double life = 0.5, born = (GLINT - life) * hash(s.seed + 301, i), a = (t - born) / life;
                if (a < 0 || a >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 302, i), r = u.w() * 0.55 + 0.05 * ku;
                double[] base = {u.x() + Math.cos(az) * r, u.y() + u.h() * (0.1 + 0.9 * a), u.z() + Math.sin(az) * r};
                p.ribbon(STREAK, base, add(base, new double[]{0, ku * 0.35, 0}), ku * 0.03, argb(i % 4 == 3 ? BLUE : i % 2 == 0 ? GOLD : PALE, aura * (1 - a)), true);
            }
            glow(p, s.atStart(0.05, 0.3), ku * 0.3, ORANGE, 0.4 * aura);
        }
        // the punch: streaks of every colour bursting out of its fist
        double[] fist = s.atStart(0.15);
        double punch = window(t, PUNCH, PUNCH + 0.6, 0.04, 0.4);
        if (punch > 0) {
            double k = outCubic((t - PUNCH) / 0.35);
            glow(p, fist, ku * (0.2 + 0.1 * k), PALE, punch);
            for (int i = 0; i < 22; i++) {
                double az = 2 * Math.PI * hash(s.seed + 311, i), el = (hash(s.seed + 312, i) - 0.5) * 2.6;
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)};
                double len = ku * (0.6 + 0.8 * hash(s.seed + 313, i));
                double[] tip = add(fist, mul(dir, len * k));
                // the burst: gold, pale and white, rainbow streaks among them
                int col = i % 3 == 0 ? RAINBOW[(i / 3) % RAINBOW.length] : i % 3 == 1 ? GOLD : i % 2 == 0 ? WHITE : PALE;
                p.ribbon(STREAK, add(fist, mul(dir, len * 0.3 * k)), tip, ku * 0.035, argb(col, 0.9 * punch * p.nearFade(tip)), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()}, high = {b.x(), b.y() + kt * DROP_FROM, b.z()};
        // where the fist comes from: high over it, off to its left (as the user sees it), so it drives down across the shot at a slant
        double[] start = {high[0] - s.side[0] * kt * SLANT, high[1], high[2] - s.side[2] * kt * SLANT};
        // the glint there
        double glint = window(t, GLINT, HAND + 0.2, 0.08, 0.15);
        if (glint > 0) {
            p.spin(FLASH, start, kt * 0.45 * glint, t * 3, argb(WHITE, glint), true);
            p.light(start, kt * 0.3, GOLD, glint);
        }
        // the fist of light coming down onto it at a slant, knuckles leading, a fiery rim round it, streaks of blue and gold and flame
        // behind it
        if (t >= HAND && t < HIT + 0.05) {
            double u = Math.min(1, (t - HAND) / (HIT - HAND)), fall = inCubic(u) * 0.8 + u * 0.2;
            double r = kt * (0.6 + 0.4 * smooth(u));
            double[] to = b.at(1.0 + 0.55 * r / kt);
            double[] at = lerp(start, to, fall), way = norm(sub(to, start));
            double pitch = Math.atan2(Math.sqrt(way[0] * way[0] + way[2] * way[2]), -way[1]);
            fist(s, p, at, r, pitch, t);
            // the trail, from behind the fist back up the way it came, round its outline (never over it): streaks, a few blue as
            // Sword's, the rest gold, and flame licking back off its arm
            double[] across = norm(cross(way, new double[]{-s.fwd[2], 0, s.fwd[0]})), side2 = norm(cross(way, across));
            for (int i = 0; i < 12; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 322, i)) / 12, d = r * (0.62 + 0.25 * hash(s.seed + 323, i));
                double[] a = add(sub(at, mul(way, r * 0.5)), add(mul(across, Math.cos(az) * d), mul(side2, Math.sin(az) * d)));
                double len = kt * (1.0 + 1.0 * hash(s.seed + 321, i));
                p.ribbon(STREAK, a, sub(a, mul(way, len)), kt * (i % 2 == 0 ? 0.04 : 0.05), argb(i % 2 == 0 ? BLUE : i % 4 == 1 ? PALE : GOLD, 0.7), true);
            }
            int step = (int) Math.floor(t * 12);
            for (int i = 0; i < 5; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(step, i)) / 5, d = r * 0.25;
                double[] a = add(sub(at, mul(way, r * 0.95)), add(mul(across, Math.cos(az) * d), mul(side2, Math.sin(az) * d)));
                p.ribbon(FLAME, sub(a, mul(way, r * (0.7 + 0.5 * hash(step + 3, i)))), a, r * 0.2, argb(i % 2 == 0 ? ORANGE : GOLD, 0.6), true);
            }
        }
        // the hit: a pixel burst facing the eye and running out over the ground, rays thrown out and up, a white beam, shards
        if (t >= HIT) {
            double since = t - HIT;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) p.lightOn(b, 0.3, kt * 1.4, PALE, flash);
            double[] mid = p.onFront(b, 0.35);
            double grow = outCubic(since / 0.16), held = window(t, HIT, HIT + 0.8, 0.02, 0.35), kept = kt * p.kept(b.at(0.35), mid);
            if (held > 0) {
                double turn = Math.floor(since * 10) * 0.12;
                // the burst breaks up over the hit (BURST's frames, played once)
                int burst = p.once(BURST, since / 0.8);
                p.spin(burst, mid, kept * (0.4 + 1.3 * grow), turn, argb(WHITE, held), false);
                p.spin(burst, mid, kept * (0.4 + 1.3 * grow), turn, argb(GOLD, 0.35 * held), true);
                p.spin(burst, mid, kept * (0.6 + 2.0 * grow), -turn + 0.4, argb(WHITE, 0.55 * window(t, HIT, HIT + 0.5, 0.02, 0.3)), false);
            }
            double ground = window(t, HIT, LAST + 0.1, 0.02, 0.5);
            if (ground > 0) {
                p.flat(BURST, feet, kt * (0.6 + 2.8 * outCubic(since / 0.45)), 0.3, argb(WHITE, 0.95 * ground), false);
                p.flat(SHOCK, feet, kt * (0.5 + 2.4 * outCubic(since / 0.6)), 0, argb(ORANGE, 0.7 * window(t, HIT, HIT + 1.3, 0.02, 0.6)), true);
                p.flat(GLOW, feet, kt * 1.6, 0, argb(ORANGE, 0.45 * ground), true);
            }
            // embers rising off the burnt ground till the shock
            rising(s, p, feet, kt * 1.6, kt * 2.2, 26, 0.8, t, HIT + 0.3, LAST, SPARK, kt * 0.05, new int[]{GOLD, ORANGE, PALE}, 351);
            // rays of light thrown out and up, long and thin, out fast and gone
            double rays = window(t, HIT, HIT + 0.75, 0.02, 0.45);
            for (int i = 0; i < 22 && rays > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 332, i)) / 22, el = Math.toRadians(12 + 70 * hash(s.seed + 334, i));
                double len = kt * (1.8 + 2.0 * hash(s.seed + 333, i)), out = outCubic(since / 0.2);
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)};
                double[] from = add(b.at(0.15), mul(dir, kt * 0.3 + len * 0.45 * out)), to = add(b.at(0.15), mul(dir, kt * 0.3 + len * out));
                p.ribbon(STREAK, from, to, kt * 0.07, argb(i % 4 == 0 ? WHITE : i % 2 == 0 ? GOLD : ORANGE, 0.85 * rays), true);
            }
            // the white beam straight up out of it
            double beam = window(t, HIT + 0.04, HIT + 0.9, 0.06, 0.4);
            if (beam > 0) {
                p.pillar(STREAK, feet, kt * 0.35, kt * 6, argb(WHITE, 0.8 * beam), true);
                p.pillar(STREAK, feet, kt * 0.8, kt * 5, argb(GOLD, 0.35 * beam), true);
            }
            if (since < 1.4) burst(s, p, b.at(0.15), kt * 4, kt * 6, 36, since, 1.4, SHARD, kt * 0.15, new int[]{ORANGE, GOLD, RED, PALE}, false, 331);
            // slabs of rock thrown up out of the burst
            MoveGeyser.rocks(s, p, b, since, kt, 8, 0.1, 1.0, 0xFF6E6058, 335);
        }
        // the shock: the crater, dark red in the middle, glowing shards round it, its glow running out
        shock(s, p, t - LAST, ORANGE, GOLD, 3.4);
        if (s.hit && t >= LAST) {
            double u = t - LAST, gone = 1 - smooth((u - 0.8) / 0.6), reach = kt * (0.8 + 2.2 * outCubic(u / 0.8));
            if (gone > 0) {
                p.flat(DISC, feet, reach * 0.55, 0, argb(0x3A0E06, 0.8 * quarter(gone)), false);
                for (int i = 0; i < 30; i++) {
                    double az = 2 * Math.PI * hash(s.seed + 341, i), d = reach * (0.35 + 0.65 * hash(s.seed + 342, i));
                    double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.07, b.z() + Math.sin(az) * d};
                    p.flat(SHARD, at, kt * (0.2 + 0.15 * hash(s.seed + 343, i)), -az, argb(i % 2 == 0 ? ORANGE : GOLD, 0.9 * quarter(gone)), true);
                }
                p.pillar(STREAK, feet, kt * 0.1, kt * 5, argb(GOLD, 0.7 * window(t, LAST, LAST + 0.8, 0.05, 0.4)), true);
            }
        }
    }

    /** How far the fist comes in from the user's side as it drops (times the target's size). */
    static final double SLANT = 1.2;
    /** How high over the target the fist comes from (times its size): low enough that the drop shot has all of it in frame. */
    static final double DROP_FROM = 4.4;
    /** The fist's blocks, in its own frame (times its size r): x across the knuckles, y up its arm (knuckles at -y, leading), z out of
     *  its palm side (turned to the user and the camera): centre x y z, half sizes, its shade (0 hand, 1 finger, 2 knuckle, 3 arm). */
    private static final double[][] FIST_BLOCKS = {
            {0, 0.16, -0.1, 0.44, 0.28, 0.2, 0},
            {-0.33, -0.22, -0.02, 0.1, 0.13, 0.27, 1}, {-0.11, -0.23, -0.02, 0.1, 0.14, 0.27, 1}, {0.11, -0.23, -0.02, 0.1, 0.14, 0.27, 1},
            {0.33, -0.21, -0.02, 0.095, 0.12, 0.26, 1},
            {-0.33, -0.37, -0.14, 0.085, 0.05, 0.1, 2}, {-0.11, -0.39, -0.14, 0.085, 0.05, 0.1, 2}, {0.11, -0.39, -0.14, 0.085, 0.05, 0.1, 2},
            {0.33, -0.36, -0.14, 0.08, 0.05, 0.1, 2},
            {-0.33, 0.04, 0.25, 0.095, 0.19, 0.08, 1}, {-0.11, 0.05, 0.25, 0.095, 0.21, 0.08, 1}, {0.11, 0.05, 0.25, 0.095, 0.21, 0.08, 1},
            {0.33, 0.05, 0.25, 0.09, 0.17, 0.08, 1},
            {-0.08, -0.1, 0.36, 0.27, 0.075, 0.07, 2}, {-0.37, 0.1, 0.18, 0.1, 0.18, 0.13, 0},
            {0, 0.56, -0.06, 0.3, 0.16, 0.22, 3}, {0, 0.86, -0.06, 0.26, 0.15, 0.19, 3}};
    /** The blocks' tints by shade (the knuckles and thumb the brightest, the arm the darkest), and the faces' shades: top, underside,
     *  sides (the underside clearly darker). */
    private static final int[] FIST_TINTS = {0xFFF0A890, 0xFFFFD8C0, 0xFFFFFFFF, 0xFFE08068};
    private static final double[] FIST_SHADES = {1.0, 0.58, 0.8, 0.93};

    /** The fist of light at at, size r, its palm side turned to the user, tilted pitch along its drop; a thin orange rim round each
     *  block's own edges, a fainter red one past it (no square). */
    private static void fist(Scene s, Painter p, double[] at, double r, double pitch, double t) {
        double yaw = Math.atan2(s.fwd[0], -s.fwd[2]);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double[] ax = {cy, 0, sy}, az0 = {-sy, 0, cy};
        double[] ay = add(mul(new double[]{0, 1, 0}, cp), mul(az0, sp)), az = add(mul(az0, cp), mul(new double[]{0, -1, 0}, sp));
        double rim = r * 0.045;
        for (double[] k : FIST_BLOCKS) {
            double[] c = add(at, add(mul(ax, k[0] * r), add(mul(ay, k[1] * r), mul(az, k[2] * r))));
            p.block(FIST, c, k[3] * r, k[4] * r, k[5] * r, yaw, pitch, FIST_TINTS[(int) k[6]], FIST_SHADES);
            p.shell(SOLID, c, k[3] * r + rim, k[4] * r + rim, k[5] * r + rim, yaw, pitch, argb(ORANGE, 0.75));
            p.shell(SOLID, c, k[3] * r + rim * 2.4, k[4] * r + rim * 2.4, k[5] * r + rim * 2.4, yaw, pitch, argb(RED, 0.35));
        }
    }
}
