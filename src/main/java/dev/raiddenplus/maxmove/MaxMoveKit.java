package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Pieces the Max Moves share: the ending every landed move finishes on ({@link #ending}), the wind-up on its user
 * ({@link #windup}), and the shapes they are built from.
 * <p>The ending is Sword's last shock, rings of torn light rolling out 15 frames apart, with each move's own colours and ground
 * ({@link Look}). The art is grey, a body and a light over it, each tinted when drawn. Plain Java with no Minecraft types, like
 * {@link MaxMoveFx}.
 */
public final class MaxMoveKit {
    /** The atlas's first texel row of these pieces, and where each one is. */
    static final int TOP = 120 * CELL;
    private static final int RINGS = TOP, GROUNDS = TOP + 256, AURA = TOP + 768, WHIRL = TOP + 896, CORONA = TOP + 1024;
    private static final int RING_FRAMES = 8, GROUND_FRAMES = 8;
    /** A strip's length in texels before it repeats. Its first 16 follow again, so a piece may start anywhere. */
    static final int LOOP = 240;
    /** The shared grounds: HEAT is streaks of fire, FLOW is liquid, NONE draws none. */
    public static final int HEAT = 0, FLOW = 1, NONE = -1;
    /** Which faces are drawn: those towards the eye, those away from it, or both. */
    static final int NEAR = 1, FAR = 2, BOTH = 3;
    /** A ring's size over its 140 frames (Sword's scale keys), and the seconds between one ring and the next. */
    private static final double[][] ROLL = {{0, 0.086}, {0.11, 0.35}, {0.24, 0.61}, {0.44, 0.85}, {0.70, 1.0}, {1, 1.19}};
    private static final double RING_LIFE = 140 / 60.0, RING_EVERY = 15 / 60.0;

    /**
     * How a move's shared pieces look. body and light are colour keys over a ring's life, {share of the life, colour}. floor is
     * HEAT, FLOW or NONE in its own two colours, fleck the cell of the small pieces carried on the first rings, rings how many roll
     * out, and show how strongly the rings and the ground are drawn.
     * <p>A move with an ending of its own turns the shared one down with {@link #own}, {@link #bare}, {@link #rings(int)} or
     * {@link #faint}.
     */
    public record Look(double[][] body, double[][] light, int floor, int floorBody, int floorLight, int fleck, int fleckColour, int rings, double show) {
        /** Without the shared rings and ground. */
        public Look own() {
            return bare().rings(0);
        }

        /** Without the shared ground. */
        public Look bare() {
            return new Look(body, light, NONE, floorBody, floorLight, fleck, fleckColour, rings, show);
        }

        /** With n rings, 0 to 4. */
        public Look rings(int n) {
            return new Look(body, light, floor, floorBody, floorLight, fleck, fleckColour, n, show);
        }

        /** With its rings and ground only k as strong. */
        public Look faint(double k) {
            return new Look(body, light, floor, floorBody, floorLight, fleck, fleckColour, rings, k);
        }

        int bodyAt(double u) {
            return colour(body, u);
        }

        /** The light's colour, added to the body's so that cyan and yellow make white. */
        int lightAt(double u) {
            int a = colour(body, u), b = colour(light, u);
            return mixRgb(Math.min(255, (a >> 16 & 255) + (b >> 16 & 255)) << 16 | Math.min(255, (a >> 8 & 255) + (b >> 8 & 255)) << 8 | Math.min(255, (a & 255) + (b & 255)), 0xFFFFFF, 0.2);
        }
    }

    private static final Map<String, Look> LOOKS = new HashMap<>();

    public static Look look(double[][] body, double[][] light, int floor, int floorBody, int floorLight, int fleck, int fleckColour) {
        return new Look(body, light, floor, floorBody, floorLight, fleck, fleckColour, 3, 1);
    }

    private static double[][] keys(double... k) {
        double[][] out = new double[k.length / 2][];
        for (int i = 0; i < out.length; i++) out[i] = new double[]{k[i * 2], k[i * 2 + 1]};
        return out;
    }

    static {
        // each move's colours from its own shock in Sword, then its ground's
        LOOKS.put("maxflare", look(keys(0.05, 0xFFE890, 0.17, 0xFF6900, 0.45, 0xFF3E07), keys(0.08, 0xFFA05B, 0.29, 0xEBD530, 0.66, 0xFF7A20),
                HEAT, 0xFF4E0C, 0xFFD040, SPARK, 0xFFD040).own());
        LOOKS.put("maxflutterby", look(keys(0.05, 0x00FFFF, 0.17, 0x00E000, 0.45, 0x1450FF), keys(0, 0xFFFF00, 0.65, 0x00FF3C),
                HEAT, 0x00A878, 0xC8FF9A, SHARD, 0xA8F03C).own());
        LOOKS.put("maxlightning", look(keys(0, 0xFF3C00, 0.1, 0xFFC400, 0.52, 0xFFE000), keys(0, 0xFF7F00, 0.17, 0xFFFF00, 0.34, 0xFFFF46),
                HEAT, 0xFFB400, 0xFFF88C, SPARK, 0xFFF46A).own());
        LOOKS.put("maxstrike", look(keys(0, 0x00FFFF, 0.1, 0x00FFFF, 0.21, 0x44FFB0, 0.34, 0xFF60FF, 0.52, 0xFFE040), keys(0, 0xFF7F00, 0.17, 0xFFFF00, 0.34, 0xFFFF46),
                NONE, 0, 0, SPARK, 0xE0FCFF));
        LOOKS.put("maxknuckle", look(keys(0.05, 0xFFE890, 0.17, 0xFF6900, 0.45, 0xFF3200), keys(0, 0xFFFF00, 0.25, 0xFFB020),
                NONE, 0, 0, SPARK, 0xFFD040));
        LOOKS.put("maxphantasm", look(keys(0, 0x7A1CE0, 0.5, 0x4D02FF), keys(0, 0xF026B5, 0.54, 0xFF00FF),
                FLOW, 0x5A14A8, 0xFF78F0, SPARK, 0xFF8CF4).own());
        LOOKS.put("maxhailstorm", look(keys(0, 0x8DE1FF), keys(0, 0x78C8FF),
                FLOW, 0x5CB0F0, 0xF0FCFF, HAIL, 0xF0FCFF).own());
        LOOKS.put("maxooze", look(keys(0, 0x00FFFF, 0.21, 0xFF40FF, 0.53, 0x6420FF), keys(0, 0xFF7F00, 0.17, 0xFFFF00, 0.51, 0xD23EFF),
                FLOW, 0x7028D0, 0xFF8CFF, BUBBLE, 0xFFB0FF).own());
        LOOKS.put("maxgeyser", look(keys(0.05, 0x06D5FF, 0.17, 0x06B5FF, 0.45, 0x0F78D0), keys(0.05, 0x80D0FF, 0.45, 0x60A8F0),
                FLOW, 0x0678F0, 0xC8F6FF, DROP, 0xC8F6FF).own());
        LOOKS.put("maxairstream", look(keys(0, 0x9CA8BC), keys(0, 0xC8E6FF),
                NONE, 0, 0, SPARK, 0xFFFFFF));
        LOOKS.put("maxstarfall", look(keys(0, 0xFF5CC8, 0.2, 0xFF70D8, 0.5, 0xB070FF), keys(0, 0xFFF0A0, 0.3, 0xC0FFF0),
                FLOW, 0xF060C8, 0xFFE4F8, STAR, 0xFFF4A0));
        LOOKS.put("maxwyrmwind", look(keys(0, 0x2A1238), keys(0, 0xFF00FF, 0.4, 0x143EFF, 0.88, 0xFF24FF),
                HEAT, 0x30104C, 0xE850FF, SPARK, 0xFF80FF).own());
        LOOKS.put("maxmindstorm", look(keys(0, 0x00FFFF, 0.1, 0x00FFFF, 0.21, 0x44FFB0, 0.34, 0xFF50FF, 0.52, 0xFFE040), keys(0, 0xFF7F00, 0.17, 0xFFFF00, 0.34, 0xFFFF46),
                FLOW, 0xFF58C0, 0xFFE0F8, SPARK, 0xFFE0F8));
        LOOKS.put("maxrockfall", look(keys(0.05, 0x8A6A20, 0.28, 0x6A4010, 0.76, 0x3A2408), keys(0.08, 0xDE8B31, 0.29, 0x9D6924, 0.77, 0xFFB72C),
                HEAT, 0x7A5A20, 0xF0B050, SAND, 0xE0C080).own());
        LOOKS.put("maxquake", look(keys(0.08, 0xC07828, 0.29, 0x80501C, 0.77, 0x4A3008), keys(0.05, 0xE0B050, 0.28, 0xC88030, 0.76, 0xA06020),
                HEAT, 0x84541C, 0xF8B048, SAND, 0xD8B070).own());
        LOOKS.put("maxovergrowth", look(keys(0.05, 0x00FFFF, 0.33, 0x20A850, 0.79, 0x65F84F), keys(0.08, 0x5BFFCC, 0.29, 0x80F080, 0.66, 0x60E424),
                HEAT, 0x2CB020, 0xD0FF70, LEAF, 0xA0F060).own());
        LOOKS.put("maxsteelspike", look(keys(0, 0x8088A0), keys(0, 0x8DE6FF),
                HEAT, 0x70788C, 0xE8F8FF, SHARD, 0xE0E8F4).own());
    }

    /** A move's look from the table, or one made of the two colours given. */
    public static Look look(String move, int rgb, int edge) {
        Look l = LOOKS.get(move);
        return l != null ? l : look(keys(0, rgb), keys(0, edge), HEAT, rgb, edge, SPARK, edge);
    }

    private MaxMoveKit() {
    }

    /** How long the ending lasts, in seconds. */
    public static final double END = 1.5;

    /**
     * The ending every landed move finishes on, since seconds after it starts, round each target and out to reach (times kt): a
     * flash, the ground lit up, and rings of torn light with small pieces carried on them.
     */
    public static void ending(Scene s, Painter p, double since, Look look, double reach) {
        if (!s.hit || since < 0 || since > END) return;
        double left = quarter(1 - smooth((since - END + 0.35) / 0.35));
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            double k = s.kt(b), far = k * (reach + 0.6);
            double[] foot = {b.x(), b.y() + 0.02 + k * 0.002, b.z()};
            double flash = since < 0.08 ? since / 0.08 : 1 - (since - 0.08) / 0.3;
            if (flash > 0) {
                double[] mid = p.onFront(b, 0.4);
                double kept = p.kept(b.at(0.4), mid), near = p.nearFade(mid);
                p.light(mid, p.fit(mid, k * (0.7 + 0.5 * smooth(since / 0.2)) * kept), look.lightAt(0.2), flash * 0.8);
                corona(p, mid, p.fit(mid, k * (0.6 + 1.4 * outCubic(since / 0.3)) * kept), since, argb(look.lightAt(0.2), quarter(flash) * near));
            }
            if (look.floor != NONE) floor(p, foot, far * 0.78 * (0.75 + 0.25 * outCubic(since / 0.5)), 0.4, look.floor, since / END, look.floorBody, look.floorLight, quarter(left * look.show));
            for (int i = 0; i < look.rings; i++) wave(p, foot, far, since - RING_EVERY * i, look, i * 1.9 + hash(s.seed, 40 + i), quarter(left * look.show));
            flecks(s, p, foot, far, k, since, look, left);
        }
    }

    /** One of the rings, since seconds into its life, rolling out to far blocks. */
    static void wave(Painter p, double[] foot, double far, double since, Look look, double turn, double a) {
        double u = since / RING_LIFE;
        if (u < 0 || u >= 1) return;
        double r = far * keyed(ROLL, u), shown = Math.min(1, u / 0.70);
        ring(p, foot, r, far * 0.145, turn, shown, 1, argb(look.bodyAt(u), a), argb(look.lightAt(u), a * quarter(1.6 - 0.8 * shown)));
    }

    /**
     * A ring of torn light at share u of its life, its strip round times round it. It is never taller than it is wide, so it stays
     * a band as it opens, and it lies down as it goes.
     */
    static void ring(Painter p, double[] foot, double r, double wide, double turn, double u, int round, int body, int light) {
        double in = Math.min(0.42, wide / Math.max(1e-6, r)), h = r * in * (0.80 - 0.30 * u);
        double[][] wall = {{1 - in, 1}, {1 - in * 0.42, 0.70}, {1, 0}};
        int y = RINGS + 32 * (int) (Math.min(0.999, Math.max(0, u)) * RING_FRAMES);
        turn -= Math.floor(u * 60) * Math.PI / 256;
        lathe(p, wall, foot, r, h, turn, y, 16, 32, round, body, false, BOTH);
        lathe(p, wall, foot, r, h, turn, y + 16, 16, 32, round, light, false, BOTH);
    }

    /** Small pieces thrown up where the first rings pass, falling back. */
    private static void flecks(Scene s, Painter p, double[] foot, double far, double k, double since, Look look, double a) {
        for (int i = 0; i < 22; i++) {
            double born = 0.5 * hash(s.seed + 61, i), age = (since - born) / 0.7;
            if (age < 0 || age >= 1) continue;
            double az = 2 * Math.PI * (i + hash(s.seed + 62, i)) / 22, r = far * keyed(ROLL, born / RING_LIFE + 0.08) * (0.9 + 0.35 * age);
            double up = k * (0.25 + 0.6 * hash(s.seed + 63, i)) * 4 * age * (1 - age);
            p.phase = hash(s.seed + 64, i);
            p.spin(look.fleck, new double[]{foot[0] + Math.cos(az) * r, foot[1] + k * 0.06 + up, foot[2] + Math.sin(az) * r},
                    k * 0.085 * (3 - Math.floor(age * 3)) / 3 * (0.8 + 0.5 * hash(s.seed + 65, i)), Math.floor(age * 4 + 8 * hash(s.seed + 66, i)) * Math.PI / 4, argb(look.fleckColour, a), false);
        }
        p.phase = 0;
    }

    /**
     * The wind-up on the user between two times in seconds: the ground lit under it, flames standing round it, whirls climbing it
     * and sparks rising. With front, a corona also closes in on its front over and over.
     */
    public static void windup(Scene s, Painter p, double t, double from, double to, Look look, boolean front) {
        windup(s, p, t, from, to, look, front, 1);
    }

    /** The same, with flames tall times as high. */
    public static void windup(Scene s, Painter p, double t, double from, double to, Look look, boolean front, double tall) {
        if (t < from || t >= to + 0.35) return;
        Body u = s.user;
        double ku = s.ku(), in = smooth((t - from) / 0.25), left = quarter(1 - smooth((t - to) / 0.35)), out = waist(s);
        int body = look.floor == NONE ? look.bodyAt(0.3) : look.floorBody, light = look.floor == NONE ? look.lightAt(0.3) : look.floorLight;
        double[] foot = {u.x(), u.y() + 0.02, u.z()};
        // the ground spreads, burns steadily, then dies down
        double burn = t - from > 0.5 ? 0.06 * Math.sin(t * 9) : 0, life = t < to ? Math.min(0.42, 0.06 + 0.72 * (t - from)) + burn : 0.45 + 0.5 * (t - to) / 0.35;
        floor(p, foot, (out + ku * 0.55) * (0.55 + 0.45 * in), 0.2, look.floor == FLOW ? FLOW : HEAT, life, body, light, left);
        // whirls climbing it
        for (int i = 0; i < 3; i++) {
            double c = (t - from) / 0.75 - i / 3.0, k = c - Math.floor(c);
            if (c < 0 || t - k * 0.75 > to) continue;
            double r = (out * 1.15 + ku * 0.12) * (1.15 - 0.25 * k), turn = -Math.floor(t * 30) * 2 * Math.PI / 64 + i * 2.1, a = quarter(1.2 - k) * left;
            double[] at = {foot[0], foot[1] + u.h() * 0.75 * k, foot[2]};
            int f = WHIRL + 32 * (int) (k * 4);
            lathe(p, CYLINDER, at, r, ku * 0.17, turn, f, 16, 32, 1, argb(body, a), false, BOTH);
            lathe(p, CYLINDER, at, r, ku * 0.17, turn, f + 16, 16, 32, 1, argb(light, a), false, BOTH);
        }
        flames(s, p, t, from, to, body, light, 14, tall, 71);
        rising(s, p, foot, out * 1.2, u.h(), 12, 0.6, t, from, to - 0.2, SPARK, ku * 0.035, new int[]{light, 0xFFFFFF}, 73);
        if (front && t < to) {
            double[] at = s.atStart(0.12);
            double c = (t - from) / 0.4, k = c - Math.floor(c);
            corona(p, at, p.fit(at, ku * (0.50 - 0.28 * outCubic(k))), t, argb(light, quarter(0.25 + k) * in * p.nearFade(at)));
            p.glow(at, ku * 0.16 * in, light, 0.6);
        }
    }

    private static final double[][] CYLINDER = {{1.04, 1}, {1, 0}};

    /** The radius for what circles the user: its drawn half width, capped by its height. */
    static double waist(Scene s) {
        return Math.max(s.user.w() * 0.5, Math.min(s.user.half(), s.ku() * 0.6));
    }

    /** n flames standing round the user (Sword's aura), each replaced by a new one every half second. */
    static void flames(Scene s, Painter p, double t, double from, double to, int body, int light, int n, double tall, long salt) {
        Body u = s.user;
        double ku = s.ku(), out = waist(s) * 1.08 + ku * 0.04;
        for (int i = 0; i < n; i++) {
            double c = (t - from) / 0.55 - hash(s.seed + salt, i), k = c - Math.floor(c);
            if (c < 0 || t - k * 0.55 > to) continue;
            long gen = (long) Math.floor(c) * 64 + i;
            double az = 2 * Math.PI * (i + 0.8 * hash(s.seed + salt + 1, gen)) / n, h = ku * (0.55 + 0.35 * hash(s.seed + salt + 2, gen)) * tall * (0.7 + 0.3 * outCubic(k * 2));
            double[] base = {u.x() + Math.cos(az) * out, u.y() + ku * 0.25 * k, u.z() + Math.sin(az) * out};
            flame(p, base, h * 0.32, h, (int) (k * 8), argb(body, 1), argb(light, 1));
        }
    }

    /** One of those flames at frame f of 8, standing up from base and turned to the camera. */
    static void flame(Painter p, double[] base, double halfW, double h, int f, int body, int light) {
        double dx = p.eye[0] - base[0], dz = p.eye[2] - base[2], n = Math.sqrt(dx * dx + dz * dz);
        double[] mid = {base[0], base[1] + h / 2, base[2]}, c = new double[12];
        double near = quarter(p.nearFade(mid)), ax = n < 1e-6 ? p.right[0] : dz / n, az = n < 1e-6 ? p.right[2] : -dx / n;
        for (int k = 0; k < 4; k++) {
            double i = k == 1 || k == 2 ? halfW : -halfW;
            c[k * 3] = base[0] + ax * i;
            c[k * 3 + 1] = base[1] + (k >= 2 ? h : 0);
            c[k * 3 + 2] = base[2] + az * i;
        }
        p.piece(c, 32 * f, AURA, 32 * f + 32, AURA + 64, MaxMoveFx.fade(body, near), false);
        p.piece(c, 32 * f, AURA + 64, 32 * f + 32, AURA + 128, MaxMoveFx.fade(light, near), false);
    }

    /** A torn ring of light facing the camera, its tongues flickering on the clock. */
    static void corona(Painter p, double[] at, double half, double clock, int argb) {
        int step = (int) Math.floor(clock * 14);
        square(p, at, half, step * 0.19, 64 * Math.floorMod(step, 4), CORONA, 64, argb, true);
    }

    /** Reads keys {share of its life, value} at u. */
    static double keyed(double[][] keys, double u) {
        if (u <= keys[0][0]) return keys[0][1];
        for (int i = 1; i < keys.length; i++) if (u <= keys[i][0]) return lerp(keys[i - 1][1], keys[i][1], (u - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
        return keys[keys.length - 1][1];
    }

    /** Reads colour keys at u, in sixteenths of a life so the colour moves in steps. */
    static int colour(double[][] keys, double u) {
        u = Math.floor(u * 16) / 16;
        if (u <= keys[0][0]) return (int) keys[0][1];
        for (int i = 1; i < keys.length; i++)
            if (u <= keys[i][0]) return mixRgb((int) keys[i - 1][1], (int) keys[i][1], (u - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
        return (int) keys[keys.length - 1][1];
    }

    /** A square part of the atlas, n texels a side, facing the camera and turned ang. */
    static void square(Painter p, double[] at, double half, double ang, int x, int y, int n, int argb, boolean add) {
        if (half <= 0 || (argb >>> 24) < 3) return;
        double c = Math.cos(ang) * half, sn = Math.sin(ang) * half;
        double[] q = new double[12];
        for (int k = 0; k < 4; k++) {
            double i = k == 1 || k == 2 ? 1 : -1, j = k >= 2 ? 1 : -1;
            for (int d = 0; d < 3; d++) q[k * 3 + d] = at[d] + p.right[d] * (c * i - sn * j) + p.up[d] * (sn * i + c * j);
        }
        p.piece(q, x, y, x + n, y + n, argb, add);
    }

    /**
     * A strip wrapped round times about the vertical over foot. curve runs from its top down, {how far out, how high} times r and
     * h. rows is how many texels of the strip are used.
     */
    static void lathe(Painter p, double[][] curve, double[] foot, double r, double h, double turn, int y, int rows, int segs, int round, int argb, boolean add, int show) {
        if (r <= 0 || (argb >>> 24) < 3) return;
        int n = segs * round, bands = curve.length - 1;
        double wide = 256.0 / segs, deep = (double) rows / bands;
        for (int i = 0; i < n; i++) {
            double a0 = turn + 2 * Math.PI * i / n, a1 = turn + 2 * Math.PI * (i + 1) / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1), x = wide * (i % segs);
            for (int j = 0; j < bands; j++) {
                double r0 = r * curve[j][0], r1 = r * curve[j + 1][0], y0 = foot[1] + h * curve[j][1], y1 = foot[1] + h * curve[j + 1][1];
                double ex = p.eye[0] - foot[0] - (c0 + c1) * (r0 + r1) / 4, ey = p.eye[1] - (y0 + y1) / 2, ez = p.eye[2] - foot[2] - (s0 + s1) * (r0 + r1) / 4;
                if (show != BOTH) {
                    double facing = (c0 + c1) / 2 * ex + (r1 - r0) / Math.max(1e-6, y0 - y1) * ey + (s0 + s1) / 2 * ez;
                    if (facing > 0 != (show == NEAR)) continue;
                }
                double near = solid(Math.sqrt(ex * ex + ey * ey + ez * ez));
                if (near <= 0) continue;
                p.piece(new double[]{foot[0] + c0 * r1, y1, foot[2] + s0 * r1, foot[0] + c1 * r1, y1, foot[2] + s1 * r1,
                        foot[0] + c1 * r0, y0, foot[2] + s1 * r0, foot[0] + c0 * r0, y0, foot[2] + s0 * r0}, x, y + deep * j, x + wide, y + deep * (j + 1), MaxMoveFx.fade(argb, near), add);
            }
        }
    }

    /**
     * One of the shared grounds (HEAT or FLOW) round at, half across, at share u of its life. Its quarter is drawn four times
     * round.
     */
    static void floor(Painter p, double[] at, double half, double turn, int which, double u, int body, int light, double a) {
        if (half <= 0 || a <= 0 || which == NONE) return;
        int f = (int) (Math.min(0.999, Math.max(0, u)) * GROUND_FRAMES), x = 64 * (f % 4), y = GROUNDS + 256 * which + 128 * (f / 4);
        for (int layer = 0; layer < 2; layer++) {
            int argb = argb(layer == 0 ? body : light, a);
            for (int q = 0; q < 4; q++) patch(p, at, half, turn + q * Math.PI / 2, x, y + 64 * layer, 64, 0, 4, argb);
        }
    }

    /** A square of n texels lying on the ground round at, half across, in 8 x 8 pieces so it sorts behind what stands on it. */
    static void ground(Painter p, double[] at, double half, double turn, int x, int y, int n, int argb) {
        if (half > 0) patch(p, at, half, turn, x, y, n, -1, 8, argb);
    }

    private static void patch(Painter p, double[] at, double half, double turn, int x, int y, int n, double from, int parts, int argb) {
        double c = Math.cos(turn) * half, s = Math.sin(turn) * half, step = (double) n / parts, wide = (1 - from) / parts;
        for (int i = 0; i < parts; i++) {
            for (int j = 0; j < parts; j++) {
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double u = from + wide * (i + (k == 1 || k == 2 ? 1 : 0)), v = from + wide * (j + (k < 2 ? 1 : 0));
                    q[k * 3] = at[0] + u * c - v * s;
                    q[k * 3 + 1] = at[1];
                    q[k * 3 + 2] = at[2] + u * s + v * c;
                }
                p.piece(q, x + i * step, y + j * step, x + (i + 1) * step, y + (j + 1) * step, argb, false);
            }
        }
    }

    /** A tube's width at point i, for a texel along its strip (0 to LOOP) and a share g of the way round. */
    interface Wide {
        double at(int i, double texel, double g);
    }

    /**
     * A round body along the points, wrapped in the LOOP x 64 strip at row y. slide moves the strip along it in texels and turn
     * rotates it. Only its faces towards the eye, away from it, or both are drawn.
     */
    static void tube(Painter p, double[][] at, Wide w, int y, double slide, double turn, int argb, int show) {
        if ((argb >>> 24) < 3) return;
        int n = at.length - 1, round = 16;
        double first = Math.floor(slide);
        double[][] last = null;
        for (int i = 0; i <= n; i++) {
            double[] d = norm(sub(at[Math.min(n, i + 1)], at[Math.max(0, i - 1)])), start = at[i];
            double[] side = norm(cross(d, Math.abs(d[1]) > 0.95 ? new double[]{1, 0, 0} : new double[]{0, 1, 0})), up = cross(side, d);
            double texel = 8 * i - first;
            texel -= Math.floor(texel / LOOP) * LOOP;
            double[][] rim = new double[round + 1][3];
            for (int j = 0; j <= round; j++) {
                double g = turn + 2 * Math.PI * j / round, r = w.at(i, texel, (double) j / round), c = Math.cos(g) * r, sn = Math.sin(g) * r;
                for (int k = 0; k < 3; k++) rim[j][k] = start[k] + side[k] * c + up[k] * sn;
            }
            if (last != null) {
                double x = 8 * (i - 1) - first;
                x -= Math.floor(x / LOOP) * LOOP;
                double[] prev = at[i - 1];
                for (int j = 0; j < round; j++) {
                    double[] a = last[j + 1], b = rim[j + 1], c = rim[j], e = last[j];
                    double mx = (a[0] + c[0]) / 2, my = (a[1] + c[1]) / 2, mz = (a[2] + c[2]) / 2, ex = p.eye[0] - mx, ey = p.eye[1] - my, ez = p.eye[2] - mz;
                    if (show != BOTH) {
                        double facing = (mx - (start[0] + prev[0]) / 2) * ex + (my - (start[1] + prev[1]) / 2) * ey + (mz - (start[2] + prev[2]) / 2) * ez;
                        if (facing > 0 != (show == NEAR)) continue;
                    }
                    double near = solid(Math.sqrt(ex * ex + ey * ey + ez * ez));
                    if (near <= 0) continue;
                    int row = y + 8 * (j % 8);
                    p.piece(new double[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], e[0], e[1], e[2]}, x, row, x + 8, row + 8, MaxMoveFx.fade(argb, near), false);
                }
            }
            last = rim;
        }
    }

    /**
     * A doughnut round mid, r to the middle of its body and fat wide, lying square to face and turned spin about it. Its 256 x 32
     * strip at row y goes once round it and once round its body.
     */
    static void torus(Painter p, double[] mid, double r, double fat, double[] face, double spin, int y, int segs, int argb) {
        if (r <= 0 || fat <= 0 || (argb >>> 24) < 3) return;
        double[] n = norm(face), a = norm(cross(n, Math.abs(n[1]) > 0.95 ? new double[]{1, 0, 0} : new double[]{0, 1, 0})), b = cross(a, n);
        int body = 8;
        double wide = 256.0 / segs;
        double[][] last = null;
        for (int i = 0; i <= segs; i++) {
            double g = spin + 2 * Math.PI * i / segs;
            double[] out = add(mul(a, Math.cos(g)), mul(b, Math.sin(g)));
            double[][] rim = new double[body + 1][];
            for (int j = 0; j <= body; j++) {
                double m = 2 * Math.PI * j / body;
                rim[j] = add(mid, add(mul(out, r - fat * Math.cos(m)), mul(n, fat * Math.sin(m))));
            }
            if (last != null) {
                double h = g - Math.PI / segs;
                double[] way = add(mul(a, Math.cos(h)), mul(b, Math.sin(h)));
                for (int j = 0; j < body; j++) {
                    double m = 2 * Math.PI * (j + 0.5) / body;
                    double[] q0 = last[j + 1], q1 = rim[j + 1], q2 = rim[j], q3 = last[j], eye = sub(p.eye, mul(add(q0, q2), 0.5));
                    if (dot(add(mul(way, -Math.cos(m)), mul(n, Math.sin(m))), eye) <= 0) continue;
                    double near = solid(len(eye));
                    if (near <= 0) continue;
                    p.piece(new double[]{q0[0], q0[1], q0[2], q1[0], q1[1], q1[2], q2[0], q2[1], q2[2], q3[0], q3[1], q3[2]},
                            wide * (i - 1), y + 4 * j, wide * i, y + 4 * j + 4, MaxMoveFx.fade(argb, near), false);
                }
            }
            last = rim;
        }
    }

    /** How much a solid piece shows at that distance from the eye. It may come nearer than the glows do (Painter.nearFade). */
    static double solid(double far) {
        return quarter((far - 0.7) / 0.6);
    }

    /**
     * A ribbon between two lines of points, a along its strip's top and b along its foot. The strip is rows texels wide at row y,
     * and each step uses per texels of it.
     */
    static void band(Painter p, double[][] a, double[][] b, int y, int rows, double per, double slide, int argb, boolean add) {
        if ((argb >>> 24) < 3) return;
        for (int i = 0; i + 1 < a.length; i++) {
            double x = Math.floor(per * i - slide);
            x -= Math.floor(x / LOOP) * LOOP;
            double near = solid(len(sub(mul(add(a[i], b[i + 1]), 0.5), p.eye)));
            if (near <= 0) continue;
            p.piece(new double[]{b[i][0], b[i][1], b[i][2], b[i + 1][0], b[i + 1][1], b[i + 1][2], a[i + 1][0], a[i + 1][1], a[i + 1][2], a[i][0], a[i][1], a[i][2]},
                    x, y, x + Math.min(16, per), y + rows, MaxMoveFx.fade(argb, near), add);
        }
    }

    /** n + 1 points from a to b. */
    static double[][] line(double[] a, double[] b, int n) {
        double[][] out = new double[n + 1][];
        for (int i = 0; i <= n; i++) out[i] = lerp(a, b, (double) i / n);
        return out;
    }
}
