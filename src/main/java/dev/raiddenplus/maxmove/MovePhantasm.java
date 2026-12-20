package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

/**
 * Max Phantasm, timed from Sword's eg762_shock sequence (60 frames a second). Haunted chairs, boots, cups and teapots rise round
 * the user and fly at the target, a dark dome shuts over it, and a tower of magenta flame breaks out and draws everything in.
 */
final class MovePhantasm extends MaxMoveFx.Move {
    static final double FIRE = 0, FOLLOW = 43 / 60.0, BOMB = 169 / 60.0, TOWERS = 193 / 60.0, DRAWN = 209 / 60.0, END = 279 / 60.0, LAST = 282 / 60.0;
    private static final int MAGENTA = 0xFF3CE6, PURPLE = 0x8C3CFF, PINKISH = 0xFFC8F0, BLACK = 0xFF000000;

    // the first texel row of each piece in the atlas
    private static final int TOP = 354 * CELL, TOWER = TOP, UNDER = TOP + 256, SMOKE = TOP + 320, THING = TOP + 416, TONGUE = TOP + 544, FLAME = TOP + 608, SHARD = TOP + 640, GROUND = TOP + 672, CORE = TOP + 800;
    /** The tower's rings of flame from the middle out: {radius, height} from the top down, in the target's size. */
    private static final double[][][] FLAMES = {{{1.5, 4.2}, {0.78, 2.9}, {0.55, 1.5}, {0.6, 0}}, {{2.3, 3.4}, {1.15, 2.3}, {0.78, 1.1}, {0.9, 0}}};
    /** How wide the dome and then the tower open (Sword's scale keys). */
    private static final double[][] DOME = {{0, 0.18}, {0.16, 0.95}, {0.5, 1.02}, {1, 1.06}}, OPEN = {{0, 0.10}, {0.06, 0.2}, {0.18, 0.95}, {0.3, 1.05}, {0.45, 1}, {0.85, 0.94}, {1, 0.1}};
    private static final int COUNT = 11;

    MovePhantasm() {
        super("maxphantasm", "Max Phantasm", 762, 6.0);
    }

    @Override
    public double launch() {
        return FOLLOW;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("ghost fire, things come up round it", FIRE), new Beat("haunted, they fly off", FOLLOW), new Beat("hit: they burst, the dark dome", BOMB),
                new Beat("the tower of magenta flame", TOWERS), new Beat("drawn in", DRAWN), new Beat("the dark gone", END), new Beat("shock: magenta over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("phantasm", 6 / 60.0, Cue.ALWAYS), new Cue("phantasm_shock", 242 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 1.2, MaxMoveCam.USER, MaxMoveCam.pose(24, 3.6, 0.35, 0.6, 38), MaxMoveCam.pose(20, 3.4, 0.4, 0.6, 38)),
                MaxMoveCam.shot(1.2, BOMB, MaxMoveCam.TARGET, MaxMoveCam.pose(36, 4.0, 0.35, 0.85, 62), MaxMoveCam.pose(30, 3.7, 0.3, 0.8, 62)),
                MaxMoveCam.shot(BOMB, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(28, 4.6, 0.85, 1.05, 64), MaxMoveCam.pose(18, 5.4, 1.1, 1.5, 64)),
                MaxMoveCam.shot(LAST, 6.0, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 5.2, 1.7, 0.5, 62), MaxMoveCam.pose(6, 6.0, 2.0, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // ghost fire licking up off the user
        if (t < 1.6) {
            for (int i = 0; i < 34; i++) {
                double life = 0.55 + 0.3 * hash(s.seed + 1201, i), age = aged(t, 1.1 * hash(s.seed + 1202, i), life);
                if (age < 0) continue;
                double az = 2 * Math.PI * hash(s.seed + 1203, i), r = u.w() * 0.5 + ku * (0.04 + 0.12 * hash(s.seed + 1204, i));
                double[] at = {u.x() + Math.cos(az) * r, u.y() + u.h() * (0.05 + 0.85 * hash(s.seed + 1205, i)) + ku * 0.35 * age, u.z() + Math.sin(az) * r};
                double h = ku * (0.10 + 0.09 * hash(s.seed + 1206, i));
                sprite(p, at, h, h, 0, 32 * Math.min(7, (int) (age * 8)), FLAME, 32, 32, argb(0xFFFFFF, quarter((1 - age) / 0.3)), false);
            }
            double lit = window(t, FOLLOW - 0.12, FOLLOW + 0.35, 0.1, 0.3);
            if (lit > 0) p.glow(u.at(0.5), ku * 0.8, MAGENTA, 0.6 * lit);
        }
        if (t < BOMB + 0.05) things(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** The haunted things: up round the user, then over to the target, round it and in on it. */
    private static void things(Scene s, Painter p, double t) {
        double ku = s.ku();
        Body u = s.user, b = s.target();
        double kt = s.kt(b);
        for (int i = 0; i < COUNT; i++) {
            double born = 0.03 + 0.03 * i, leave = FOLLOW + 0.12 + 0.05 * i, arrive = 1.65 + 0.06 * i;
            if (t < born) continue;
            double az = 2 * Math.PI * i / COUNT + 0.5, rise = outCubic((t - born) / 0.45), wide = u.w() * 0.55 + ku * (0.5 + 0.15 * hash(s.seed + 1210, i));
            double spin = az + 0.5 * t, bob = 0.04 * Math.sin(t * 5 + i * 2);
            double[] home = {u.x() + Math.cos(spin) * wide, u.y() + ku * (-0.25 + (0.5 + 0.85 * hash(s.seed + 1211, i)) * rise + bob), u.z() + Math.sin(spin) * wide};
            double far = b.w() * 0.55 + kt * (0.85 + 0.35 * hash(s.seed + 1212, i)), turn = az + 0.9 * t;
            double[] there = {b.x() + Math.cos(turn) * far, b.y() + kt * (0.45 + 1.05 * hash(s.seed + 1213, i) + bob), b.z() + Math.sin(turn) * far}, at;
            double small = ku * (0.17 + 0.07 * hash(s.seed + 1214, i)), big = kt * (0.38 + 0.16 * hash(s.seed + 1214, i)), size, tilt;
            if (t < leave) {
                at = home;
                size = small * (0.5 + 0.5 * rise);
                tilt = 0.5 * Math.sin(t * 2.6 + i);
            } else {
                double k = smooth((t - leave) / (arrive - leave)), in = inCubic((t - BOMB + 0.28) / 0.28);
                double[] c = add(lerp(home, there, 0.5), new double[]{0, s.dist * 0.22 + kt * 0.4, 0});
                at = lerp(curve(home, c, there, k), b.at(0.5), 0.85 * in);
                size = lerp(small, big, k) * (1 - 0.35 * in);
                tilt = 0.5 * Math.sin(t * 2.6 + i) + 2 * Math.PI * k * (i % 2 == 0 ? 1 : -1);
                // ghost fire trailing off it
                for (int j = 0; j < 4 && k < 1; j++) {
                    double back = k - 0.05 * (j + 1);
                    if (back <= 0) break;
                    double[] q = curve(home, c, there, back);
                    double h = p.fit(q, size * (0.95 - 0.18 * j));
                    sprite(p, q, h, h, 0, 32 * ((int) (t * 14 + i + j) % 8), FLAME, 32, 32, argb(0xFFFFFF, quarter(1 - 0.2 * j)), false);
                }
            }
            if (at[1] < (t < leave ? u.y() : b.y()) - size) continue;
            size = p.fit(at, size);
            double near = quarter(p.nearFade(at));
            // the glow goes behind it, so its own shading stays
            if (t > FOLLOW) p.glow(add(at, mul(norm(sub(at, p.eye)), size * 1.2)), size * 1.6, MAGENTA, 0.25 * near);
            sprite(p, at, size, size, Math.round(tilt * 8) / 8.0, 64 * (i % 4), THING + 64 * (i / 4 % 2), 64, 64, argb(0xFFFFFF, near), false);
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < BOMB) return;
        double kt = s.kt(b), foot = Math.max(1, b.w() * 0.55 / (kt * 0.5)), lift = 0.014 + kt * 0.0015, since = t - BOMB;
        double[] feet = {b.x(), b.y() + 0.02, b.z()};
        double left = quarter(1 - (t - LAST) / 0.25);
        // the burst: white, then magenta, with beams of light out of it
        double flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.22;
        if (flash > 0) {
            p.lightOn(b, 0.45, kt * 1.2, PINKISH, flash);
            for (int i = 0; i < 12; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 1221, i)) / 12, el = 0.15 + 1.1 * hash(s.seed + 1222, i);
                double[] out = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, c = b.at(0.3);
                p.ribbon(STREAK, add(c, mul(out, kt * 0.4)), add(c, mul(out, kt * (1.2 + 2.2 * outCubic(since / 0.16)))), kt * 0.16, argb(i % 2 == 0 ? 0xFFFFFF : MAGENTA, quarter(flash)), true);
            }
        }
        if (left > 0) {
            // the black splashed over the ground, its streaks alight
            double half = kt * foot * (1.4 + 1.5 * outCubic(since / 0.4) + 0.9 * outCubic((t - TOWERS) / 0.35));
            ground(p, feet, half, 0.5, 128 * (t < TOWERS ? 0 : 1), GROUND, 128, argb(0xFFFFFF, left));
            ground(p, new double[]{feet[0], feet[1] + lift, feet[2]}, half * 0.62, 2.4, 128 * ((int) (t * 10) % 2), GROUND, 128, argb(0xFFFFFF, left));
            // smoke rolling out over it, black with a violet edge
            for (int i = 0; i < 3; i++) {
                double u = aged(t, (i < 2 ? BOMB + 0.2 : TOWERS) + 0.14 * i, 1.0);
                if (u < 0) continue;
                double r = kt * foot * (1.0 + 3.0 * outCubic(u)), h = kt * (0.34 + 0.16 * u);
                wall(p, feet, new double[][]{{r * 1.15, h}, {r, 0}}, i * 2.1 + 0.4 * t, 0, SMOKE + 32 * Math.min(2, (int) (u * 3)), 256, 32, argb(0xFFFFFF, quarter((1 - u) / 0.3)), false, BOTH);
            }
        }
        dome(s, p, b, t, kt, foot, feet);
        tower(s, p, b, t, kt, foot, feet, left);
        if (b == s.target()) shock(s, p, t - LAST, MAGENTA, PURPLE, 3.6);
        if (s.hit && t >= LAST) field(p, b, kt, t - LAST, 128, GROUND, 128, 0, SMOKE, 32, 3, 0.6);
        if (s.hit && t >= LAST) tongues(s, p, b, t, LAST, 1.0, kt, 16, 3.0, false, 1261);
    }

    /** The dark dome shut over the target, with a line of magenta light round it and sheets of the dark whirling outside. */
    private static void dome(Scene s, Painter p, Body b, double t, double kt, double foot, double[] feet) {
        double since = t - BOMB - 0.06;
        if (since < 0 || t > TOWERS + 0.14) return;
        double gone = quarter((TOWERS + 0.14 - t) / 0.14), r = kt * Math.max(1.65, foot * 1.25) * keyed(DOME, Math.min(1, since / 0.5)), h = Math.max(r * 0.95, b.h() * 1.15);
        double[][] prof = {{r * 0.05, h}, {r * 0.52, h * 0.86}, {r * 0.87, h * 0.5}, {r, 0}};
        // the dark at the back of it, so it isn't see-through
        wall(p, feet, prof, 0, 0, CORE, 256, 32, argb(0xFFFFFF, gone), false, FAR);
        wall(p, feet, prof, 0.6 * t, 0, UNDER + 32 * ((int) (t * 9) % 2), 256, 32, argb(0xFFFFFF, gone), false, BOTH);
        wall(p, feet, new double[][]{{r * 1.07, kt * 0.06}, {r * 1.07, 0}}, 0, SOLID % 8 * CELL + 8, SOLID / 8 * CELL + 8, 16, 16, argb(MAGENTA, gone), false, BOTH);
        halo(p, feet, r * 1.05, h * 1.05, MAGENTA, gone);
        p.flat(RING, new double[]{feet[0], feet[1] + 0.04, feet[2]}, r * 1.14, t, argb(MAGENTA, gone), true);
        // streaks whirling round outside it
        for (int i = 0; i < 44; i++) {
            double az = 2 * Math.PI * hash(s.seed + 1271, i) + 3.2 * since, out = r * (1.2 + 0.9 * hash(s.seed + 1272, i)), low = b.y() + h * (0.08 + 0.95 * hash(s.seed + 1273, i));
            int c = argb(i % 3 == 0 ? 0x0C0412 : i % 3 == 1 ? 0x6C20F0 : 0x2C14D8, gone * quarter(since / 0.12));
            double[] from = {b.x() + Math.cos(az) * out, low, b.z() + Math.sin(az) * out};
            // none across its face
            if (low > b.y() + h * 0.15 && len(sub(from, p.eye)) < len(sub(feet, p.eye)) - r * 0.4) continue;
            for (int j = 1; j < 5; j++) {
                double a = az - 0.16 * j;
                double[] to = {b.x() + Math.cos(a) * out, low - h * 0.02 * j, b.z() + Math.sin(a) * out};
                p.ribbon(SOLID, to, from, p.fit(from, h * (0.30 + 0.3 * hash(s.seed + 1274, i))) * (0.115 - 0.022 * j), c, false);
                from = to;
            }
        }
    }

    /**
     * The tower: a black heart with flames round it opening out at the top, streaks whirling off it and black curling up off the
     * ground.
     */
    private static void tower(Scene s, Painter p, Body b, double t, double kt, double foot, double[] feet, double left) {
        double since = t - TOWERS;
        if (since < 0 || left <= 0) return;
        double life = LAST + 0.1 - TOWERS, open = keyed(OPEN, Math.min(1, since / life)), up = outCubic(since / 0.16), wide = kt * foot * open, high = kt * up * (0.55 + 0.45 * foot);
        double haze = quarter(1 - 0.45 * smooth((t - DRAWN - 0.7) / 0.3));
        wall(p, feet, new double[][]{{wide * 0.42, high * 4.6}, {wide * 0.34, high * 2.2}, {wide * 0.42, 0}}, 0.4 * t, 0, CORE, 256, 32, WHITE, false, BOTH);
        for (int i = 0; i < 2; i++) {
            double[][] prof = new double[4][];
            for (int j = 0; j < 4; j++) prof[j] = new double[]{FLAMES[i][j][0] * wide, FLAMES[i][j][1] * high};
            wall(p, feet, prof, i * 1.9 + (i == 0 ? 0.5 : -0.4) * t, 0, TOWER + 64 * (((int) (t * 12) + i * 2) % 4), 256, 64, argb(haze > 0.8 ? 0xFFFFFF : 0xC890D0, left), false, BOTH);
        }
        if (since < 0.5) p.lightOn(b, 0.4, kt * 0.9, MAGENTA, 0.6 * quarter(1 - since / 0.5));
        // streaks whirling out and up from the tower, then drawn back in
        for (int i = 0; i < 64; i++) {
            double u = aged(t, TOWERS + 0.04 + 1.1 * hash(s.seed + 1231, i), 0.42);
            if (u < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + 1232, i), low = 0.3 + 2.2 * hash(s.seed + 1233, i), pull = t > DRAWN + 0.5 ? 1 - u : u;
            double[][] q = new double[5][];
            for (int j = 0; j < 5; j++) {
                double k = clamp01(pull - 0.10 * j), r = kt * foot * (0.7 + 2.3 * k), a = az + 1.3 * k;
                q[j] = new double[]{b.x() + Math.cos(a) * r, b.y() + kt * (low + 1.5 * k * k), b.z() + Math.sin(a) * r};
            }
            int c = argb(i % 5 == 0 ? 0xFF9CFF : i % 3 == 0 ? 0x6C20F0 : 0xF01CF0, quarter((1 - u) / 0.3));
            for (int j = 0; j < 4; j++) p.ribbon(SOLID, q[j + 1], q[j], kt * (0.035 + 0.03 * hash(s.seed + 1234, i)) * (1 - 0.2 * j), c, false);
        }
        tongues(s, p, b, t, TOWERS, 1.2, kt * foot, 12, 1.7, true, 1241);
        for (int i = 0; i < 40; i++) {
            double u = aged(t, TOWERS + 0.35 * hash(s.seed + 1251, i), 1.0 + 0.4 * hash(s.seed + 1252, i));
            if (u < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + 1253, i), r = kt * foot * (0.5 + 2.4 * hash(s.seed + 1254, i) * outCubic(u)), size = kt * (0.10 + 0.14 * hash(s.seed + 1255, i));
            double[] at = {b.x() + Math.cos(az) * r, b.y() + kt * (0.2 + 2.6 * hash(s.seed + 1256, i) * outCubic(u)), b.z() + Math.sin(az) * r};
            sprite(p, at, size, size, Math.floor(hash(s.seed + 1257, i) * 8) * Math.PI / 4, 32 * Math.min(3, (int) (u * 4)), SHARD, 32, 32, WHITE, false);
        }
    }

    /** n curls thrown up off the ground within reach of the middle, black or magenta, starting at from. */
    private static void tongues(Scene s, Painter p, Body b, double t, double from, double span, double size, int n, double reach, boolean black, long salt) {
        for (int i = 0; i < n; i++) {
            double u = aged(t, from + span * 0.7 * hash(s.seed + salt, i), 0.45);
            if (u < 0) continue;
            double az = 2 * Math.PI * (i + 0.7 * hash(s.seed + salt + 1, i)) / n, r = size * (1.0 + (reach - 1) * hash(s.seed + salt + 2, i)), h = size * (0.5 + 0.45 * hash(s.seed + salt + 3, i));
            stand(p, new double[]{b.x() + Math.cos(az) * r, b.y() - h * 0.15, b.z() + Math.sin(az) * r}, h * 0.5, h, 64 * Math.min(3, (int) (u * 4)), TONGUE, 64, 64, black ? i % 3 == 0 ? WHITE : BLACK : WHITE, false);
        }
    }

    /** MoveLightning's crackles on a body in a move's own two colours (pink and white here; the shared ones are yellow and white). */
    static void crackle(Scene s, Painter p, Body b, double t, int n, double w, double a, long salt, int c0, int c1) {
        if (a <= 0) return;
        int step = (int) Math.floor(t / 0.07);
        double k = Math.max(1, b.h());
        for (int i = 0; i < n; i++) {
            long id = step * 31L + i;
            double az = 2 * Math.PI * hash(s.seed + salt, id), up = 0.1 + 0.85 * hash(s.seed + salt + 1, id), r = b.w() * 0.5 + 0.06 * k;
            double[] from = {b.x() + Math.cos(az) * r, b.y() + b.h() * up, b.z() + Math.sin(az) * r};
            double[] to = add(from, new double[]{(hash(s.seed + salt + 2, id) - 0.5) * 0.45 * k, (hash(s.seed + salt + 3, id) - 0.3) * 0.35 * k, (hash(s.seed + salt + 4, id) - 0.5) * 0.45 * k});
            p.phase = hash(s.seed + 151, i);
            p.ribbon(BOLT, from, to, w, argb(i % 3 == 0 ? c0 : c1, a), true);
        }
        p.phase = 0;
    }
}
