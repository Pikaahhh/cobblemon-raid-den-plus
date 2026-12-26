package dev.raiddenplus.maxmove;

import java.util.Arrays;
import java.util.Comparator;

/** The shared building blocks for the Max Move effects, which follow the beats of Sword's effects in a Minecraft style. */
public final class MaxMoveFx {
    public static final int CELL = 32;
    public static final int CELLS = 8;
    public static final int SHARED = 32;
    public static final int ROWS = 768;
    public static final int PAGE = 128;
    public static final int SIZE = CELL * CELLS;
    public static final int BASE = 64;
    private static final int WIDTH = SIZE * ((ROWS + PAGE - 1) / PAGE);
    private static final int HEIGHT = CELL * PAGE;
    public static final int SOLID = 0;
    public static final int GLOW = 1;
    public static final int RING = 2;
    public static final int SHOCK = 3;
    public static final int FLASH = 4;
    public static final int SPARK = 5;
    public static final int PUFF = 6;
    public static final int DISC = 7;
    public static final int FIREBALL = 8;
    public static final int FLAME = 9;
    public static final int FIREPUFF = 10;
    public static final int BLOBS = 11;
    public static final int SPLASH = 12;
    public static final int SHARD = 13;
    public static final int STREAK = 14;
    public static final int CRACK = 15;
    public static final int BOLT = 16;
    public static final int BEAM = 17;
    public static final int WAVE = 18;
    public static final int DROP = 19;
    public static final int SWIRL = 20;
    public static final int WIND = 21;
    public static final int CLOUD = 22;
    public static final int HEX = 23;
    public static final int LEAF = 24;
    public static final int BUTTERFLY = 25;
    public static final int MUSHROOM = 26;
    public static final int TREE = 27;
    public static final int ROCK = 28;
    public static final int ICE = 29;
    public static final int STEEL = 30;
    public static final int BUBBLE = 31;
    public static final int STAR = 32;
    public static final int FIST = 33;
    public static final int WISP = 34;
    public static final int VORTEX = 35;
    public static final int PSY = 36;
    public static final int WING = 37;
    public static final int SPIKE = 38;
    public static final int CHAIR = 39;
    public static final int BOOT = 40;
    public static final int CUP = 41;
    public static final int POT = 42;
    public static final int POISON = 43;
    public static final int GRASS = 44;
    public static final int SAND = 45;
    public static final int HAIL = 46;
    public static final int RAYS = 47;
    public static final int SHIELD = 48;
    public static final int BURST = 49;
    public static final int STORM = 50;
    public static final int CAP = 51;
    public static final int POP = 52;
    public static final int SLUDGE = 53;
    public static final int POOL = 54;
    public static final int SPLAT = 55;
    public static final int GOO = 56;
    public static final int ICEBALL = 57;

    public static final int[][] ANIMS = {{WAVE, 8, 12}, {BEAM, 8, 15}, {BUBBLE, 8, 10}, {POP, 4, 0}, {BLOBS, 8, 8}, {SLUDGE, 8, 8},
            {POOL, 8, 10}, {POISON, 8, 10}, {SPLAT, 8, 0}, {GOO, 8, 0}, {FLAME, 8, 14}, {FIREBALL, 8, 10}, {FIREPUFF, 8, 10}, {BOLT, 4, 20},
            {SPARK, 4, 12}, {WISP, 8, 10}, {SWIRL, 8, 12}, {VORTEX, 8, 10}, {PSY, 8, 10}, {WIND, 8, 12}, {CLOUD, 8, 10}, {STORM, 8, 6},
            {HEX, 8, 8}, {SHIELD, 8, 8}, {ICE, 8, 8}, {STEEL, 8, 8}, {SPIKE, 8, 10}, {RAYS, 8, 10}, {BURST, 4, 0}};

    private static final int[] FIRST = new int[BASE];
    private static final int[] FRAMES = new int[BASE];
    private static final int[] RATE = new int[BASE];

    public static final int STILL = 1 << 16;

    static {
        int next = BASE;
        for (int[] a : ANIMS) {
            FIRST[a[0]] = next;
            FRAMES[a[0]] = a[1];
            RATE[a[0]] = a[2];
            next += a[1] - 1;
        }
        if (next > CELLS * SHARED) throw new IllegalStateException("max move atlas: " + next + " cells");
    }

    public static int frameOf(int cell, int f) {
        cell &= ~STILL;
        int n = cell < BASE ? FRAMES[cell] : 0;
        if (n <= 1) return cell | STILL;
        f = Math.floorMod(f, n);
        return (f == 0 ? cell : FIRST[cell] + f - 1) | STILL;
    }

    public interface Sink {
        void quad(double[] p, float[] uv, int argb, boolean add);
    }

    public record Body(double x, double y, double z, double h, double w, double[] reach) {
        public Body(double x, double y, double z, double h, double w) {
            this(x, y, z, h, w, null);
        }

        public double[] at(double up) {
            return new double[]{x, y + h * up, z};
        }

        public double front(double up) {
            return front(up, 0);
        }

        public double half() {
            double most = w * 0.5;
            if (reach != null) {
                for (double r : reach) {
                    if (!Double.isNaN(r)) most = Math.max(most, r);
                }
            }
            return most;
        }

        public double front(double up, double span) {
            if (reach == null || reach.length == 0) return w * 0.5;
            int n = reach.length;
            double half = Math.max(span, 1.0 / n);
            int lo = (int) Math.floor((up - half) * n);
            int hi = (int) Math.floor((up + half) * n);
            double most = Double.NEGATIVE_INFINITY;
            double all = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(reach[i])) continue;
                all = Math.max(all, reach[i]);
                if (i >= Math.max(0, lo) && i <= Math.min(n - 1, hi)) most = Math.max(most, reach[i]);
            }
            if (most == Double.NEGATIVE_INFINITY) most = all == Double.NEGATIVE_INFINITY ? w * 0.5 : all;
            return Math.max(most, w * FRONT_LEAST);
        }

        public double[] feet() {
            return new double[]{x, y, z};
        }
    }

    public static final double NEAR_EYE = 2.0;
    public static final double NEAR_FADE = 1.0;
    public static final double GLOW_MOST = 0.18;

    public static final double FRONT_LEAST = 0.35;

    public static final double MIDDLE = 0.5;
    public static final double MIDDLE_SPAN = 0.25;

    public static final class Scene {
        public final String move;
        public final Body user;
        public final Body[] targets;
        public final Body[] others;
        public final boolean hit;
        public final long seed;
        public final double[] fwd, side;
        public final double dist;

        public Scene(String move, Body user, Body[] targets, boolean hit, long seed, double userYaw) {
            this(move, user, targets, new Body[0], hit, seed, userYaw);
        }

        public Scene(String move, Body user, Body[] targets, Body[] others, boolean hit, long seed, double userYaw) {
            this.move = move;
            this.user = user;
            this.targets = targets;
            this.others = others;
            this.hit = hit;
            this.seed = seed;
            Body t = targets.length > 0 ? targets[0] : null;
            double dx = t == null ? 0 : t.x - user.x;
            double dz = t == null ? 0 : t.z - user.z;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (t == null || d < 0.5) {
                dx = -Math.sin(Math.toRadians(userYaw));
                dz = Math.cos(Math.toRadians(userYaw));
                d = t == null ? 0 : d;
                double n = Math.sqrt(dx * dx + dz * dz);
                fwd = new double[]{dx / n, 0, dz / n};
            } else {
                fwd = new double[]{dx / d, 0, dz / d};
            }
            side = new double[]{-fwd[2], 0, fwd[0]};
            dist = d;
        }

        public Body target() {
            return targets.length > 0 ? targets[0] : user;
        }

        public double ku() {
            return Math.max(1.0, user.h);
        }

        public double kt(Body b) {
            return Math.max(1.2, Math.max(b.h, user.h * 0.45));
        }

        public double kt() {
            return kt(target());
        }

        public double[] atFront(double up, double margin, double right) {
            return atFront(up, margin, right, 0);
        }

        public double[] atStart(double margin) {
            return atStart(margin, 0);
        }

        public double[] atStart(double margin, double span) {
            return atFront(MIDDLE, margin, 0, Math.max(span, MIDDLE_SPAN));
        }

        public double[] atFront(double up, double margin, double right, double span) {
            double k = ku();
            double out = user.front(up, span) + margin * k;
            return new double[]{user.x + fwd[0] * out + side[0] * right * k, user.y + user.h * up,
                    user.z + fwd[2] * out + side[2] * right * k};
        }
    }

    public static final String HIT_SOUND = "hit";
    public static final double HIT_PEAK = 0.1;

    public record Beat(String name, double at) {
    }

    public record Cue(String sound, double at, int when) {
        public static final int ALWAYS = 0;
        public static final int HIT = 1;
        public static final int MISS = -1;
    }

    public abstract static class Move {
        public final String id, name;
        public final int sword;
        public final double length;

        protected Move(String id, String name, int sword, double length) {
            this.id = id;
            this.name = name;
            this.sword = sword;
            this.length = length;
        }

        public abstract Beat[] beats();

        public abstract double launch();

        public double[] hurts() {
            double hit = -1;
            double shock = -1;
            for (Beat b : beats()) {
                if (hit < 0 && b.name().startsWith("hit:")) {
                    hit = b.at();
                } else if (hit >= 0 && shock < 0 && b.name().startsWith("shock") && b.at() > hit + 0.3) {
                    shock = b.at();
                }
            }
            return hit < 0 ? new double[0] : shock < 0 ? new double[]{hit} : new double[]{hit, shock};
        }

        public abstract Cue[] sounds();

        public final Cue[] cues() {
            Cue[] own = sounds();
            double[] h = hurts();
            if (h.length == 0) return own;
            Cue[] all = Arrays.copyOf(own, own.length + 1);
            all[own.length] = new Cue(HIT_SOUND, Math.max(0, h[0] - HIT_PEAK), Cue.HIT);
            Arrays.sort(all, Comparator.comparingDouble(Cue::at));
            return all;
        }

        public abstract MaxMoveCam.Shot[] shots();

        public abstract void draw(Scene s, double t, Painter p);

        public final void play(Scene s, double t, Painter p) {
            p.clock = t;
            p.phase = 0;
            draw(s, t, p);
        }
    }

    private MaxMoveFx() {
    }

    public static class Painter {
        public final Sink out;
        public final double[] eye, right, up;
        public double clock, phase;

        public Painter(Sink out, double[] eye, double[] right, double[] up) {
            this.out = out;
            this.eye = eye;
            this.right = right;
            this.up = up;
        }

        public int frame(int cell) {
            if ((cell & STILL) != 0 || cell >= BASE || FRAMES[cell] <= 1 || RATE[cell] <= 0) return cell;
            return frameOf(cell, (int) Math.floor(clock * RATE[cell] + phase * FRAMES[cell]));
        }

        public int once(int cell, double u) {
            int n = cell < BASE ? FRAMES[cell] : 1;
            return frameOf(cell, Math.min(n - 1, (int) Math.floor(clamp01(u) * n)));
        }

        public int still(int cell) {
            return cell | STILL;
        }

        public void sprite(int cell, double[] at, double half, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            quad(cell, at, mul(right, half), mul(up, half), argb, add);
        }

        public void spin(int cell, double[] at, double half, double ang, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            double c = Math.cos(ang);
            double s = Math.sin(ang);
            double[] a = add(mul(right, c * half), mul(up, s * half));
            double[] b = add(mul(right, -s * half), mul(up, c * half));
            quad(cell, at, a, b, argb, add);
        }

        public void card(int cell, double[] at, double halfW, double halfH, int argb, boolean add) {
            if (halfW <= 0 || halfH <= 0 || (argb >>> 24) < 3) return;
            quad(cell, at, mul(right, halfW), mul(up, halfH), argb, add);
        }

        public void flat(int cell, double[] at, double half, double ang, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            double c = Math.cos(ang);
            double s = Math.sin(ang);
            quad(cell, at, new double[]{c * half, 0, s * half}, new double[]{-s * half, 0, c * half}, argb, add);
        }

        public void pillar(int cell, double[] base, double halfW, double height, int argb, boolean add) {
            if (halfW <= 0 || height <= 0 || (argb >>> 24) < 3) return;
            double dx = eye[0] - base[0];
            double dz = eye[2] - base[2];
            double n = Math.sqrt(dx * dx + dz * dz);
            double[] across = n < 1e-6 ? right : new double[]{dz / n, 0, -dx / n};
            double[] mid = {base[0], base[1] + height / 2, base[2]};
            quad(cell, mid, mul(across, halfW), new double[]{0, height / 2, 0}, argb, add);
        }

        public void wall(int cell, double[] base, double[] way, double halfW, double height, int argb, boolean add) {
            if (halfW <= 0 || height <= 0 || (argb >>> 24) < 3) return;
            double[] across = {-way[2], 0, way[0]};
            double[] mid = {base[0], base[1] + height / 2, base[2]};
            quad(cell, mid, mul(across, halfW), new double[]{0, height / 2, 0}, argb, add);
        }

        public void plane(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
            if ((argb >>> 24) < 3) return;
            quad(cell, at, a, b, argb, add);
        }

        public void ribbon(int cell, double[] a, double[] b, double halfW, int argb, boolean add) {
            if (halfW <= 0 || (argb >>> 24) < 3) return;
            double[] d = sub(b, a);
            double len = len(d);
            if (len < 1e-6) return;
            double[] mid = mul(add(a, b), 0.5);
            double[] across = cross(d, sub(eye, mid));
            double n = len(across);
            across = n < 1e-6 ? right : mul(across, halfW / n);
            quad(cell, mid, mul(d, 0.5), across, argb, add);
        }

        public void block(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb) {
            block(cell, c, hx, hy, hz, yaw, pitch, argb, BLOCK_SHADES);
        }

        public void block(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb, double[] shades) {
            if ((argb >>> 24) < 3) return;
            double cy = Math.cos(yaw);
            double sy = Math.sin(yaw);
            double cp = Math.cos(pitch);
            double sp = Math.sin(pitch);
            double[] ax = {cy, 0, sy};
            double[] az0 = {-sy, 0, cy};
            double[] ay = add(mul(new double[]{0, 1, 0}, cp), mul(az0, sp));
            double[] az = add(mul(az0, cp), mul(new double[]{0, -1, 0}, sp));
            double[][] n = {mul(ax, hx), mul(ay, hy), mul(az, hz)};
            for (int f = 0; f < 6; f++) {
                int k = f / 2;
                double[] face = f % 2 == 0 ? n[k] : mul(n[k], -1);
                double[] at = add(c, face);
                if (dot(face, sub(eye, at)) <= 0) continue;
                double s = k == 1 ? (f % 2 == 0 ? shades[0] : shades[1]) : k == 0 ? shades[2] : shades[3];
                quad(cell, at, n[(k + 1) % 3], n[(k + 2) % 3], shade(argb, s), false);
            }
        }

        public void shell(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb) {
            if ((argb >>> 24) < 3) return;
            double cy = Math.cos(yaw);
            double sy = Math.sin(yaw);
            double cp = Math.cos(pitch);
            double sp = Math.sin(pitch);
            double[] ax = {cy, 0, sy};
            double[] az0 = {-sy, 0, cy};
            double[] ay = add(mul(new double[]{0, 1, 0}, cp), mul(az0, sp));
            double[] az = add(mul(az0, cp), mul(new double[]{0, -1, 0}, sp));
            double[][] n = {mul(ax, hx), mul(ay, hy), mul(az, hz)};
            for (int f = 0; f < 6; f++) {
                int k = f / 2;
                double[] face = f % 2 == 0 ? n[k] : mul(n[k], -1);
                double[] at = add(c, face);
                if (dot(face, sub(eye, at)) > 0) continue;
                quad(cell, at, n[(k + 1) % 3], n[(k + 2) % 3], argb, false);
            }
        }

        public void dome(int cell, double[] base, double r, double h, int around, int up, double turn, int argb, boolean add) {
            if (r <= 0 || h <= 0 || (argb >>> 24) < 3) return;
            float[] c = uv(frame(cell));
            float[] uvs = {c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]};
            for (int j = 0; j < up; j++) {
                double p0 = Math.PI / 2 * j / up;
                double p1 = Math.PI / 2 * (j + 1) / up;
                for (int i = 0; i < around; i++) {
                    double a0 = turn + 2 * Math.PI * i / around;
                    double a1 = turn + 2 * Math.PI * (i + 1) / around;
                    double[] q = new double[12];
                    double[][] pts = {{a0, p0}, {a1, p0}, {a1, p1}, {a0, p1}};
                    for (int k = 0; k < 4; k++) {
                        double rr = r * Math.cos(pts[k][1]);
                        q[k * 3] = base[0] + Math.cos(pts[k][0]) * rr;
                        q[k * 3 + 1] = base[1] + h * Math.sin(pts[k][1]);
                        q[k * 3 + 2] = base[2] + Math.sin(pts[k][0]) * rr;
                    }
                    out.quad(q, uvs, argb, add);
                }
            }
        }

        public void quad(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
            float[] c = uv(frame(cell));
            double[] p = {at[0] - a[0] - b[0], at[1] - a[1] - b[1], at[2] - a[2] - b[2], at[0] + a[0] - b[0], at[1] + a[1] - b[1],
                    at[2] + a[2] - b[2], at[0] + a[0] + b[0], at[1] + a[1] + b[1], at[2] + a[2] + b[2], at[0] - a[0] + b[0],
                    at[1] - a[1] + b[1], at[2] - a[2] + b[2]};
            out.quad(p, new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb, add);
        }

        public void piece(double[] corners, double x0, double y0, double x1, double y1, int argb, boolean add) {
            if ((argb >>> 24) < 3) return;
            double edge = Math.ceil(y0 / HEIGHT + 1e-9) * HEIGHT;
            if (edge < y1) {
                double k = (edge - y0) / (y1 - y0);
                double[] above = corners.clone();
                double[] below = corners.clone();
                for (int d = 0; d < 3; d++) {
                    above[d] = below[9 + d] = corners[9 + d] + (corners[d] - corners[9 + d]) * k;
                    above[3 + d] = below[6 + d] = corners[6 + d] + (corners[3 + d] - corners[6 + d]) * k;
                }
                piece(above, x0, y0, x1, edge, argb, add);
                piece(below, x0, edge, x1, y1, argb, add);
                return;
            }
            double e = 0.02;
            float[] c = uv(x0 + e, y0 + e, x1 - e, y1 - e);
            out.quad(corners, new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb, add);
        }

        public double nearFade(double[] at) {
            return Math.max(0, Math.min(1, (len(sub(at, eye)) - NEAR_EYE) / NEAR_FADE));
        }

        public double fit(double[] at, double half) {
            return Math.min(half, GLOW_MOST * len(sub(at, eye)));
        }

        public void glow(double[] at, double half, int rgb, double a) {
            half = fit(at, half);
            light(at, half * 0.8, rgb, a);
            MaxMoveKit.corona(this, at, half * 1.25, clock, argb(mixRgb(rgb, 0xFFFFFF, 0.3), quarter(a) * nearFade(at)));
        }

        public void lightOn(Body b, double up, double half, int rgb, double a) {
            double[] at = onFront(b, up, Math.min(0.5, half / Math.max(0.3, b.h())));
            light(at, half * kept(b.at(up), at), rgb, a);
        }

        public double kept(double[] from, double[] to) {
            return Math.min(1, len(sub(to, eye)) / Math.max(1e-3, len(sub(from, eye))));
        }

        public double[] onFront(Body b, double up) {
            return onFront(b, up, 0);
        }

        public double[] onFront(Body b, double up, double span) {
            double[] at = b.at(up);
            double[] toEye = norm(sub(eye, at));
            double reach = Math.max(b.w() * 0.5, b.front(up, span));
            return add(at, mul(toEye, reach * (Math.abs(toEye[0]) + Math.abs(toEye[2])) + 0.1));
        }

        public void light(double[] at, double half, int rgb, double a) {
            a *= nearFade(at);
            if (a <= 0.01) return;
            sprite(GLOW, at, half, argb(rgb, quarter(a) * 0.9), true);
            sprite(GLOW, at, half * 0.45, argb(mixRgb(rgb, 0xFFFFFF, 0.6), quarter(a)), true);
        }
    }

    public static final double[] BLOCK_SHADES = {1.0, 0.5, 0.6, 0.8};

    public static float[] uv(int cell) {
        cell &= ~STILL;
        double e = 0.02;
        int x = (cell % CELLS) * CELL;
        int y = (cell / CELLS) * CELL;
        return uv(x + e, y + e, x + CELL - e, y + CELL - e);
    }

    private static float[] uv(double x0, double y0, double x1, double y1) {
        double page = Math.floor(Math.min(y0, y1) / HEIGHT);
        double x = page * SIZE;
        double y = page * HEIGHT;
        return new float[]{(float) ((x + x0) / WIDTH), (float) ((y0 - y) / HEIGHT), (float) ((x + x1) / WIDTH),
                (float) ((y1 - y) / HEIGHT)};
    }

    public static void shock(Scene s, Painter p, double since, int rgb, int edge, double reach) {
        MaxMoveKit.ending(s, p, since, MaxMoveKit.look(s.move, rgb, edge), reach);
    }

    public static void shock(Scene s, Painter p, double since, MaxMoveKit.Look look, double reach) {
        MaxMoveKit.ending(s, p, since, look, reach);
    }

    public static void rising(Scene s, Painter p, double[] base, double r, double h, int n, double life, double t, double from, double to,
            int cell, double half, int[] colours, long salt) {
        rising(s, p, base, r, h, n, life, t, from, to, cell, half, colours, salt, 0.95);
    }

    public static void rising(Scene s, Painter p, double[] base, double r, double h, int n, double life, double t, double from, double to,
            int cell, double half, int[] colours, long salt, double alpha) {
        if (t < from || t > to + life) return;
        for (int i = 0; i < n; i++) {
            double born = from + (to - from) * hash(s.seed + salt, i);
            double age = (t - born) / life;
            if (age < 0 || age >= 1) continue;
            double az = 2 * Math.PI * hash(s.seed + salt + 1, i);
            double rr = r * Math.sqrt(hash(s.seed + salt + 2, i));
            double[] at = {base[0] + Math.cos(az) * rr * (1 + 0.3 * age), base[1] + h * age * (0.6 + 0.4 * hash(s.seed + salt + 3, i)),
                    base[2] + Math.sin(az) * rr * (1 + 0.3 * age)};
            p.phase = hash(s.seed + salt + 4, i);
            if (cell == BUBBLE && age >= POP_AT) {
                p.sprite(p.once(POP, (age - POP_AT) / (1 - POP_AT)), at, half * 1.15, argb(colours[i % colours.length], 0.95), true);
                continue;
            }
            double size = cell == BUBBLE ? half : half * (3 - Math.floor(age * 3)) / 3;
            p.sprite(cell, at, size, argb(colours[i % colours.length], alpha), true);
        }
        p.phase = 0;
    }

    static final double POP_AT = 0.72;

    public static void burst(Scene s, Painter p, double[] at, double speed, double g, int n, double since, double life, int cell,
            double half, int[] colours, boolean add, long salt) {
        if (since < 0 || since > life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i);
            double el = Math.asin(2 * hash(s.seed + salt + 1, i) - 1) * 0.85;
            double v = speed * (0.55 + 0.45 * hash(s.seed + salt + 2, i));
            double d = v * since * (1 - 0.35 * since / life);
            double[] q = {at[0] + Math.cos(el) * Math.cos(az) * d, at[1] + Math.abs(Math.sin(el)) * d - 0.5 * g * since * since,
                    at[2] + Math.cos(el) * Math.sin(az) * d};
            double size = half * (0.6 + 0.4 * hash(s.seed + salt + 3, i)) * (3 - Math.floor(since / life * 3)) / 3;
            p.phase = hash(s.seed + salt + 5, i);
            p.spin(cell, q, size, Math.floor((hash(s.seed + salt + 4, i) * 4 + since * 6)) * Math.PI / 2 * 0.5,
                    argb(colours[i % colours.length], add ? 0.9 : 1), add);
        }
        p.phase = 0;
    }

    public static int argb(int rgb, double a) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | (rgb & 0xFFFFFF);
    }

    public static int fade(int argb, double a) {
        int al = (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, a)));
        return al << 24 | (argb & 0xFFFFFF);
    }

    static int shade(int argb, double k) {
        int r = (int) ((argb >> 16 & 255) * k);
        int g = (int) ((argb >> 8 & 255) * k);
        int b = (int) ((argb & 255) * k);
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static int mixRgb(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }

    public static double quarter(double x) {
        return Math.ceil(Math.max(0, Math.min(1, x)) * 4 - 1e-9) / 4;
    }

    public static double window(double t, double a, double b, double fadeIn, double fadeOut) {
        if (t < a || t > b) return 0;
        double in = fadeIn <= 0 ? 1 : Math.min(1, (t - a) / fadeIn);
        double out = fadeOut <= 0 ? 1 : Math.min(1, (b - t) / fadeOut);
        return quarter(Math.min(in, out));
    }

    public static double clamp01(double x) {
        return Math.max(0, Math.min(1, x));
    }

    public static double smooth(double x) {
        x = clamp01(x);
        return x * x * (3 - 2 * x);
    }

    public static double smoother(double x) {
        x = clamp01(x);
        return x * x * x * (x * (6 * x - 15) + 10);
    }

    public static double outCubic(double x) {
        x = clamp01(x);
        double y = 1 - x;
        return 1 - y * y * y;
    }

    public static double inCubic(double x) {
        x = clamp01(x);
        return x * x * x;
    }

    public static double lerp(double a, double b, double k) {
        return a + (b - a) * k;
    }

    public static double[] lerp(double[] a, double[] b, double k) {
        return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    public static double hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    public static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    public static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    public static double[] mul(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    public static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    public static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    public static double[] norm(double[] a) {
        double n = len(a);
        return n < 1e-9 ? new double[]{0, 0, 1} : mul(a, 1 / n);
    }

    public static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    public static double[] curve(double[] a, double[] c, double[] b, double u) {
        double v = 1 - u;
        return new double[]{v * v * a[0] + 2 * v * u * c[0] + u * u * b[0], v * v * a[1] + 2 * v * u * c[1] + u * u * b[1],
                v * v * a[2] + 2 * v * u * c[2] + u * u * b[2]};
    }
}
