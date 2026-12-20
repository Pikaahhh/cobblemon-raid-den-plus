package dev.raiddenplus.compat;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;

import static dev.raiddenplus.compat.TeraCatchPlan.in;
import static dev.raiddenplus.compat.TeraCatchPlan.lerp;
import static dev.raiddenplus.compat.TeraCatchPlan.smooth;

/**
 * Draws the Tera Raid catch's effects, each on the frames of its emitter in the game's scene (TeraCatchPlan). The ball is
 * CatchBall's and its crystal CatchCrystal's.
 * <p>Everything has its own place in the world. Lines, rings and discs are drawn as square pixels on flat sheets (Sheet)
 * in three flat tones, sparks as flat squares and solid pieces as boxes. The quads go to a Sink in world coordinates.
 */
final class TeraCatchFx {
    /**
     * Receives the quads. texture is a path under textures/ without .png, with a minecraft: prefix for vanilla's. glow
     * draws it additively. The corners are at (u0, v0), (u0, v1), (u1, v1) and (u1, v0).
     */
    interface Sink {
        void quad(String texture, boolean glow, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb);
    }

    /** Receives the plain quads of the space's dark background. */
    interface Dark {
        void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d);
    }

    /** The background's colour, and how far away it is drawn, in blocks. */
    static final int DARK = 0xFF04040E;
    private static final double EDGE = 46;

    /**
     * Draws the space's dark background at frame f. While it comes and goes its edge is made of square pixels, with a
     * streak of light along each strip (veil).
     */
    static void dark(TeraCatchPlan plan, double f, TeraCatchPlan.Cam cam, Dark out) {
        if (!TeraCatchPlan.space(f)) return;
        if (TeraCatchPlan.closed(f)) {   // a box round the camera
            Vec3[] a = {new Vec3(EDGE, 0, 0), new Vec3(0, EDGE, 0), new Vec3(0, 0, EDGE)};
            for (int k = 0; k < 6; k++) {
                Vec3 m = cam.at().add(a[k / 2].scale(k % 2 == 0 ? 1 : -1)), s = a[(k / 2 + 1) % 3], t = a[(k / 2 + 2) % 3];
                out.quad(m.subtract(s).add(t), m.subtract(s).subtract(t), m.add(s).subtract(t), m.add(s).add(t));
            }
            return;
        }
        cells(plan, f, cam, (a, b, c, d, strip, part) -> out.quad(a, b, c, d), false);
    }

    /** Receives a run of screen pixels: its corners at EDGE, its strip, and which part of the streak it is (0 to 3). */
    private interface Run {
        void cells(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int strip, int part);
    }

    /** Pixels from the middle of the picture to its top, and to the sides of the widest one. */
    private static final int HIGH = 46, WIDE = 164;

    /** The length of each part of a strip's streak, in degrees. */
    private static double[] parts(int j, boolean comes) {
        return comes ? new double[]{27 + 20 * rnd(j, 242), 10, 12, 16} : new double[]{18 + 10 * rnd(j, 242), 7, 9, 14};
    }

    /** The background's pixels as it comes and goes, or the streaks' when light is set. */
    private static void cells(TeraCatchPlan plan, double f, TeraCatchPlan.Cam cam, Run out, boolean light) {
        boolean comes = f < TeraCatchPlan.CLOSED_IN;
        double[][] reach = new double[TeraCatchPlan.STRIPS][], part = new double[TeraCatchPlan.STRIPS][];
        for (int j = 0; j < reach.length; j++) {
            reach[j] = TeraCatchPlan.dark(j, f);
            part[j] = parts(j, comes);
        }
        Vec3 right = cam.right(), up = cam.up();
        double cell = Math.tan(Math.toRadians(cam.lens()) / 2) / (HIGH - 1);
        for (int y = -HIGH; y < HIGH; y++) {
            int from = 0, was = -1;
            for (int x = -WIDE; x <= WIDE; x++) {
                int now = -1;
                if (x < WIDE) {
                    double[] at = plan.strip(cam.way().add(right.scale((x + 0.5) * cell)).add(up.scale((y + 0.5) * cell)));
                    int j = (int) at[0];
                    double[] r = reach[j];
                    if (r != null && at[1] >= r[0] && at[1] <= r[1]) {
                        if (!light) now = 0;
                        else if (comes ? r[1] < 180 : r[0] > 0) {
                            double in = comes ? r[1] - at[1] : at[1] - r[0];
                            for (int k = 0; k < 4 && now < 0; k++) if ((in -= part[j][k]) < 0) now = j * 4 + k;
                        }
                    }
                }
                if (now == was) continue;
                if (was >= 0) out.cells(corner(cam, right, up, cell, from, y + 1), corner(cam, right, up, cell, from, y), corner(cam, right, up, cell, x, y), corner(cam, right, up, cell, x, y + 1), was / 4, was % 4);
                from = x;
                was = now;
            }
        }
    }

    private static Vec3 corner(TeraCatchPlan.Cam cam, Vec3 right, Vec3 up, double cell, int x, int y) {
        return cam.at().add(cam.way().add(right.scale(x * cell)).add(up.scale(y * cell)).scale(EDGE));
    }

    private static final String OWN = "tera_catch/", SHARD = OWN + "shard", DOT = OWN + "dot", SPARKLE = "minecraft:particle/glitter_";
    private static final int WHITE = 0xFFFFFF, CYAN = 0x8FEBFF, BLUE = 0x3C78FF, VIOLET = 0x9A66FF, PINK = 0xFF9ADF, GOLD = 0xFFE9A8, SOLID = 0xFF000000;
    /** The size of a pixel in the lines, in blocks. */
    private static final double PIXEL = 1 / 16.0;

    private final TeraCatchPlan p;
    private final double f;
    private final TeraCatchPlan.Cam cam;
    private final Sink out;
    private final int type, light;
    /** The three tones used for pixel drawings: the middle, the lit side and the other side. */
    private final int[] tones;
    private final Vec3 right, up;

    private TeraCatchFx(TeraCatchPlan plan, double frame, int type, TeraCatchPlan.Cam cam, Sink out) {
        this.p = plan;
        this.f = frame;
        this.type = type;
        this.light = mix(type, WHITE, 0.5);
        this.tones = new int[]{WHITE, mix(mix(CYAN, type, 0.4), WHITE, 0.25), mix(BLUE, type, 0.55)};
        this.cam = cam;
        this.out = out;
        right = cam.right();
        up = cam.up();
    }

    /** Draws the effects at frame f as seen from cam. type is the boss's Tera colour (rgb). */
    static void draw(TeraCatchPlan plan, double f, int type, TeraCatchPlan.Cam cam, Sink out) {
        TeraCatchFx x = new TeraCatchFx(plan, f, type, cam, out);
        if (f >= TeraCatchPlan.RELEASE + 3 && f < TeraCatchPlan.CLOSED_IN + 4) x.launch();
        if (TeraCatchPlan.space(f)) {
            x.space();
            if (!TeraCatchPlan.closed(f)) x.veil();
        }
        if (f < TeraCatchPlan.THROWN) {
            x.thrown();
            return;
        }
        x.curtains();
        if (f >= TeraCatchPlan.QUICKENS && f < TeraCatchPlan.ARRIVE + 6) x.dash();
        if (f < TeraCatchPlan.GALAXY + 50) x.flight();
        if (f >= TeraCatchPlan.GALAXY && f < TeraCatchPlan.CRYSTAL + 10) x.galaxy();
        if (f >= TeraCatchPlan.LIGHT - 10 && f < TeraCatchPlan.ARRIVE) x.light();
        if (f >= TeraCatchPlan.PULL && f < TeraCatchPlan.HOVER + 10) x.drawnIn();
        if (f >= TeraCatchPlan.HOVER && f < TeraCatchPlan.BURST) x.hangs();
        if (f >= TeraCatchPlan.BURST && f < TeraCatchPlan.LAND + 60) x.burst();
    }

    // ------------------------------------------------------------------ the throw
    /**
     * The throw: motes in the air, the button's twinkle (62), a ring round the player as they coil (atk_trail_00, 122), the
     * ball's trail (ball_trail, 235) and its streak as it leaves the hand.
     */
    private void thrown() {
        TeraCatchPlan.Ball b = p.ball(f);
        for (int i = 0; i < 22; i++) {
            double life = (f / 150 + rnd(i, 1)) % 1, a = i * 2.39996, r = 1.0 + 2.4 * rnd(i, 2);
            Vec3 q = p.player.add(Math.cos(a) * r, 0.2 + 2.4 * rnd(i, 3) + 0.5 * life, Math.sin(a) * r);
            if (q.subtract(cam.at()).dot(cam.way()) > 1.6) sparkle(q, PIXEL * 0.75, 1, life, i % 3 == 0 ? light : WHITE);
        }
        if (f < 126) sparkle(b.at().add(p.front.scale(b.r() * 1.15)), b.r() / 5, 3, in(f, 62, 92), WHITE);
        double life = f - 122;
        if (life > 10 && life < 66) {   // starts at the cut
            Vec3 mid = p.player.add(0, 0.98, 0).add(p.front.scale(0.1)), a = p.across, c = p.front.add(0, -0.34, 0).normalize();
            double run = smooth(life / 16) * 2 * Math.PI * 0.95, thin = 1 - in(life, 30, 66);
            Sheet ring = new Sheet(mid, PIXEL, in(life, 24, 66));
            ring.stroke(u -> mid.add(a.scale(Math.cos(2.7 - run * u) * 1.22)).add(c.scale(Math.sin(2.7 - run * u) * 1.22)), u -> (0.7 + 1.5 * u) * (0.5 + 0.5 * thin), 1.22 * run);
            ring.done(1);
        }
        if (f >= 232 && f < TeraCatchPlan.RELEASE) {
            int n = 14;
            Vec3[] q = new Vec3[n + 1];
            for (int i = 0; i <= n; i++) q[i] = p.hand(f - i);
            double grown = in(f, 232, 240);
            Sheet trail = new Sheet(b.at(), PIXEL, 0);
            trail.stroke(u -> lerp(q[(int) Math.min(n - 1, u * n)], q[(int) Math.min(n - 1, u * n) + 1], u * n - Math.min(n - 1, (int) (u * n))), u -> (2.1 - 1.7 * u) * grown, 2.4);
            trail.done(1);
        }
        if (f >= TeraCatchPlan.RELEASE) {
            double u = in(f, TeraCatchPlan.RELEASE, TeraCatchPlan.THROWN);
            Vec3 from = p.hand(TeraCatchPlan.RELEASE - 0.5), end = b.at(), line = end.subtract(from);
            if (line.lengthSqr() < 1e-4) return;
            Sheet streak = new Sheet(lerp(from, end, 0.5), PIXEL, 0);
            streak.stroke(s -> from.add(line.scale(s)), s -> 0.8 + 2.4 * s, line.length());
            streak.done(1);
            for (int i = 0; i < 8; i++) {
                double th = i * 2.39996;
                Vec3 d = right.scale(Math.cos(th)).add(up.scale(Math.sin(th))).add(line.normalize().scale(0.4));
                cube(from.add(d.scale(0.25 + (0.7 + 0.6 * rnd(i, 4)) * u)), PIXEL * 0.6, i, f * 9, hue(i));
            }
        }
    }

    // ------------------------------------------------------------------ the flight
    /**
     * The flight through space (290 to 480): streams of light rushing past the ball (ball_field_00 and _01), rings turning
     * round it (ball_spin_slow and _fast), stars left behind it and shafts of light. As it slows the streams bend into the
     * galaxy's arms.
     */
    private void flight() {
        TeraCatchPlan.Ball b = p.ball(f);
        double shown = in(f, TeraCatchPlan.THROWN, 303) * (1 - in(f, 388, 430)), s = (f - TeraCatchPlan.THROWN) / 60, toBall = b.at().distanceTo(cam.at());
        double streams = in(f, TeraCatchPlan.THROWN, 303) * (1 - smooth(in(f, 428, 478)));
        Vec3 ahead = p.comes(), across = ahead.cross(new Vec3(0, 1, 0)), ball = b.at().subtract(cam.at()).normalize();
        for (int i = 0; i < 28 && streams > 0; i++) {
            double run = 7 + 8 * rnd(i, 82), r = 2.6 + 8 * rnd(i, 81), th = i * 2.39996, x = wrapped(rnd(i, 84) * 34 - TeraCatchPlan.drift(f) * (1.1 + 0.9 * rnd(i, 83)), 34);
            Vec3 m = b.at().add(ahead.scale(x)).add(across.scale(Math.cos(th) * r)).add(0, Math.sin(th) * r * 0.8, 0);
            if (m.subtract(cam.at()).dot(cam.way()) < toBall + 0.8 && m.subtract(cam.at()).normalize().dot(ball) > 0.3) continue;
            int low = new int[]{0x1B3CF0, 0x0FA0F0, 0x6A3CF0, 0x12C8D8}[i % 4], top = mix(new int[]{0x2A7CFF, 0x18D0E0, 0xA050F0, 0x2A60FF}[i % 4], type, 0.12);
            stream(m, ahead, run, 0.9 + 2.2 * rnd(i, 85), i, low, top, 1.3 * streams * (1 - Math.abs(x) / 17), b.at());
        }
        for (int i = 0; i < 30; i++) {
            double run = 1.4 + 2.6 * rnd(i, 72), r = 1.0 + 5 * rnd(i, 71), th = i * 2.39996 + 1, x = wrapped(rnd(i, 74) * 26 - s * (16 + 12 * rnd(i, 73)), 26);
            Vec3 m = b.at().add(ahead.scale(x)).add(across.scale(Math.cos(th) * r)).add(0, Math.sin(th) * r * 0.8, 0), from = m.subtract(ahead.scale(run / 2)), to = m.add(ahead.scale(run / 2));
            if (Math.min(from.subtract(cam.at()).dot(cam.way()), to.subtract(cam.at()).dot(cam.way())) < 0.8 || m.distanceTo(cam.at()) < toBall + 0.3 && m.subtract(cam.at()).normalize().dot(ball) > 0.86) continue;
            streak(from, to, 0.035, i, new int[]{i % 4 == 0 ? PINK : WHITE, WHITE}, 0.9 * shown);
        }
        glows(b, in(f, TeraCatchPlan.THROWN, 302) * (1 - 0.35 * in(f, 400, 440)) * (1 - in(f, 452, 480)));
        for (int i = 0; i < 26; i++) {   // a rush of white as the camera turns after the ball
            double u = in(f, 359 + 0.5 * i, 375 + 0.5 * i);
            if (u <= 0 || u >= 1) continue;
            double th = i * 2.39996, r = 0.7 + 2.6 * rnd(i, 153);
            Vec3 m = b.at().add(ahead.scale(7 - 12 * u)).add(across.scale(Math.cos(th) * r)).add(0, Math.sin(th) * r, 0), from = m.subtract(ahead.scale(2.6)), to = m.add(ahead.scale(2.6));
            if (Math.min(from.subtract(cam.at()).dot(cam.way()), to.subtract(cam.at()).dot(cam.way())) < 0.8 || m.distanceTo(cam.at()) < toBall + 0.4 && m.subtract(cam.at()).normalize().dot(ball) > 0.80) continue;
            streak(from, to, 0.10 + 0.42 * rnd(i, 155), 90 + i, new int[]{WHITE, CYAN}, 1);
        }
        rings(b, in(f, TeraCatchPlan.THROWN - 4, 303) * (1 - in(f, 420, 452)));
        double going = in(f, TeraCatchPlan.THROWN, TeraCatchPlan.THROWN + 14);
        if (going < 1) {   // the rest of the throw's streak
            Vec3 head = b.at(), tail = lerp(p.hand(TeraCatchPlan.RELEASE - 0.5), head, 0.3 + 0.7 * going), line = head.subtract(tail);
            Sheet streak = new Sheet(head, PIXEL, 0);
            streak.stroke(u -> tail.add(line.scale(u)), u -> (0.8 + 2.4 * u) * (1 - 0.6 * going), line.length());
            streak.done(1);
        }
        // small stars left behind the ball, which stay where they were and fade
        for (int i = 0; i < 240; i++) {
            double life = 40 + 46 * rnd(i, 86), born = TeraCatchPlan.THROWN + (i + rnd(i, 87)) * 0.62, age = (f - born) / life;
            if (age <= 0 || age >= 1) continue;
            double th = i * 2.39996, r = (0.12 + 1.5 * Math.pow(age, 0.7)) * rnd(i, 88);
            Vec3 q = p.left(born, f).subtract(ahead.scale(0.25)).add(across.scale(Math.cos(th) * r)).add(0, Math.sin(th) * r, 0);
            if (q.distanceTo(cam.at()) < 0.8) continue;
            if (i % 7 == 0) sparkle(q, PIXEL * (0.25 + 0.3 * rnd(i, 90)), 3, age, i % 3 == 0 ? CYAN : WHITE);
            else spark(q, PIXEL * (0.18 + 0.28 * rnd(i, 89)) * (1 - 0.5 * age), pick(i));
        }
        shafts();
    }

    /** The ball's glow, in three flat steps behind it. */
    private void glows(TeraCatchPlan.Ball b, double strength) {
        if (strength <= 0) return;
        Vec3 behind = b.at().add(cam.way().scale(b.r() * 1.4));
        Sheet halo = new Sheet(behind, b.r() / 5, 0);
        halo.disc(behind, b.r() * 2.15, mix(BLUE, type, 0.15));
        halo.disc(behind, b.r() * 1.85, mix(0x3AA8FF, type, 0.2));
        halo.disc(behind, b.r() * 1.55, mix(CYAN, WHITE, 0.35));
        halo.glow(0.6 * strength);
    }

    /** Wraps x to within half a length of 0. */
    private static double wrapped(double x, double length) {
        return x - length * Math.floor(x / length + 0.5);
    }

    /** Bends q towards the galaxy: round the ball, more the nearer it is, and down into the disc. */
    private Vec3 curled(Vec3 q, Vec3 ball) {
        double c = smooth(in(f, 392, 462));
        if (c <= 0) return q;
        Vec3[] d = p.disc();
        Vec3 o = q.subtract(ball);
        double x = o.dot(d[0]), y = o.dot(d[1]), z = o.dot(d[2]), r = Math.hypot(x, y), th = Math.atan2(y, x) - c * 2.6 * Math.exp(-r / 9), k = r * (1 - 0.45 * c);
        return ball.add(d[0].scale(Math.cos(th) * k)).add(d[1].scale(Math.sin(th) * k)).add(d[2].scale(z * (1 - 0.82 * c)));
    }

    /**
     * A wide, soft stream of light centred on m: rows of flat pieces facing the camera that fade towards the edges and ends
     * in steps. low and top are the colours of its two sides.
     */
    private void stream(Vec3 m, Vec3 way, double run, double wide, int seed, int low, int top, double strength, Vec3 ball) {
        if (strength <= 0.02) return;
        int rows = 7, cols = 14;
        wide *= 1 - 0.5 * smooth(in(f, 392, 462));
        double high = wide / rows;
        Vec3 last = null, lastSide = null;
        for (int i = 0; i <= cols; i++) {
            double u = (double) i / cols - 0.5;
            Vec3 q = curled(m.add(way.scale(u * run)), ball), on = curled(m.add(way.scale(u * run + 0.1)), ball), d = q.subtract(cam.at()), side = on.subtract(q).cross(d);
            boolean there = side.lengthSqr() > 1e-8 && d.dot(cam.way()) > 0.6 && p.dark(d, f);
            side = side.normalize();
            if (there && last != null) {
                double end = Math.cos(Math.PI * (u - 0.5 / cols) * 0.94), wave = high * Math.round(2.2 * Math.sin(seed * 2.1 + i * 0.36 + f * 0.05)) / 2;
                for (int j = 0; j < rows; j++) {
                    double off = Math.abs(2.0 * j / (rows - 1) - 1), y0 = (j - rows / 2.0) * high + wave, y1 = y0 + high;
                    int c = lit(mix(low, top, j / (rows - 1.0)), strength * end * (1 - off * off) * (0.75 + 0.25 * rnd(seed * 17 + i / 2 * 3 + j, 77)) + 0.02);
                    if (c != 0) out.quad(DOT, true, last.add(lastSide.scale(y1)), last.add(lastSide.scale(y0)), q.add(side.scale(y0)), q.add(side.scale(y1)), 0, 0, 1, 1, c);
                }
            }
            last = there ? q : null;
            lastSide = side;
        }
    }

    /** The launch (ball_shoot, 287 to 307): white streaks bursting out round the ball's path. */
    private void launch() {
        Vec3 hand = p.hand(TeraCatchPlan.RELEASE - 0.5), way = p.ball(TeraCatchPlan.THROWN).at().subtract(hand).normalize(), a = way.cross(new Vec3(0, 1, 0)).normalize(), c = a.cross(way), ball = p.ball(f).at().subtract(cam.at());
        double toBall = ball.length();
        for (int i = 0; i < 84; i++) {
            double born = 287 + 4 * rnd(i, 171), u = in(f, born, born + 9 + 7 * rnd(i, 172));
            if (u <= 0 || u >= 1) continue;
            double th = i * 2.39996, lean = 0.16 + 0.62 * rnd(i, 173), head = 0.5 + 8 * Math.pow(u, 0.8), tail = 0.4 + 8 * u * u;
            Vec3 d = way.add(a.scale(Math.cos(th) * lean)).add(c.scale(Math.sin(th) * lean)).normalize(), from = hand.add(d.scale(tail)), to = hand.add(d.scale(head));
            Vec3 x = from.subtract(cam.at()), y = to.subtract(cam.at()), m = x.add(y).scale(0.5);
            if (Math.min(x.dot(cam.way()), y.dot(cam.way())) < 0.7 || m.length() < toBall + 0.3 && m.normalize().dot(ball.scale(1 / toBall)) > 0.9) continue;
            streak(from, to, 0.10 + 0.40 * rnd(i, 174), i, new int[]{WHITE, i % 3 == 0 ? CYAN : 0xD8F4FF}, 1);
        }
    }

    /**
     * The streaks of light along the edge of the dark background as it comes and goes. Each strip has its own depth and
     * goes from white to cyan to blue.
     */
    private void veil() {
        boolean in = f < TeraCatchPlan.CLOSED_IN;
        double toBall = p.ball(f).at().distanceTo(cam.at());
        int[] hue = in ? new int[]{WHITE, CYAN, 0x3A9CFF, 0x2A48F0} : new int[]{mix(CYAN, WHITE, 0.7), mix(CYAN, type, 0.25), mix(0x2A9CFF, type, 0.25), 0x2A48F0};
        double[] shine = {1, 0.9, 0.6, 0.35};
        cells(p, f, cam, (a, b, c, d, j, k) -> {
            double near = (toBall + 3 + 18 * rnd(j, 241)) / EDGE;
            out.quad(DOT, k > 0, lerp(cam.at(), a, near), lerp(cam.at(), b, near), lerp(cam.at(), c, near), lerp(cam.at(), d, near), 0, 0, 1, 1, k == 0 ? SOLID | hue[0] : lit(hue[k], shine[k]));
        }, true);
    }

    /** The dash at the Pokémon (668 to 734): light behind the ball and fine lines past it. */
    private void dash() {
        Vec3 o = p.way(f), ahead = p.heading(0.99);
        double fast = Math.min(1, o.distanceTo(p.way(f - 3)) / 0.35);
        if (fast < 0.1) return;
        Vec3 tail = p.way(f - 9), line = o.subtract(tail);
        if (line.length() > 0.15) {
            Sheet streak = new Sheet(o, PIXEL * 0.75, 0);
            streak.stroke(u -> tail.add(line.scale(u)), u -> (0.4 + 3.2 * u) * fast, line.length());
            streak.glow(0.75 * fast);
        }
        Vec3 a = ahead.cross(new Vec3(0, 1, 0)).normalize(), c = a.cross(ahead);
        for (int i = 0; i < 22; i++) {
            double th = i * 2.39996, r = 0.35 + 1.3 * rnd(i, 181), back = 0.2 + 2.2 * ((rnd(i, 182) + f * 0.05) % 1);
            Vec3 to = o.subtract(ahead.scale(back)).add(a.scale(Math.cos(th) * r)).add(c.scale(Math.sin(th) * r)), from = to.subtract(ahead.scale(1.5 * fast));
            if (Math.min(from.subtract(cam.at()).dot(cam.way()), to.subtract(cam.at()).dot(cam.way())) > 0.6) streak(from, to, 0.03, i, new int[]{WHITE, WHITE}, 0.7 * fast);
        }
    }

    // ------------------------------------------------------------------ the space
    /**
     * The space's contents, streaming past the ball at their own depths: stars, dust, ribbons of light, shooting stars and
     * flares. Only shown where the background is dark.
     */
    private void space() {
        Vec3 o = p.way(f), ahead = p.comes(), across = ahead.cross(new Vec3(0, 1, 0));
        double gone = TeraCatchPlan.drift(f), speed = TeraCatchPlan.drift(f + 1) - gone, toBall = o.distanceTo(cam.at());
        Vec3 ball = o.subtract(cam.at()).normalize();
        for (int i = 0; i < 2600; i++) {
            boolean dust = i % 5 == 0;
            double wide = dust ? 7 : 28, x = wrapped(rnd(i, 191) * 2 * wide - gone, 2 * wide), r = wide * Math.sqrt(rnd(i, 192)), th = 2 * Math.PI * rnd(i, 193);
            Vec3 q = o.add(ahead.scale(x)).add(across.scale(Math.cos(th) * r)).add(0, Math.sin(th) * r, 0), d = q.subtract(cam.at());
            double z = d.dot(cam.way()), away = d.length(), end = Math.min(1, (wide - Math.abs(x)) / (0.15 * wide));
            if (z < 0.7 || end <= 0.1 || away < toBall * 1.1 && d.dot(ball) > away * 0.985 || !p.dark(d, f)) continue;
            double wink = 0.5 + 0.5 * Math.sin(f * (0.06 + 0.10 * rnd(i, 194)) + i * 1.7);
            int rgb = new int[]{WHITE, WHITE, 0xBFE0FF, CYAN, 0x9AB4FF, PINK, 0xFFE0C8}[i % 7];
            if (i % 47 == 3) {
                sparkle(q, z * 0.0030 + PIXEL * 0.10, 3, 0.35 + 0.3 * wink, rgb);
                continue;
            }
            double size = (z * (0.0024 + 0.0036 * Math.pow(rnd(i, 195), 3)) + (dust ? PIXEL * 0.14 : 0)) * end * (0.6 + 0.4 * wink);
            if (dust && speed * 3 > size * 1.6) {   // stretched by its speed
                Vec3 s = ahead.cross(d).normalize().scale(size / 2), back = q.subtract(ahead.scale(speed * 3));
                if (back.subtract(cam.at()).dot(cam.way()) > 0.5) out.quad(DOT, true, back.add(s), back.subtract(s), q.subtract(s), q.add(s), 0, 0, 1, 1, lit(rgb, 0.8));
            } else spark(q, size, mix(0x101838, rgb, 0.35 + 0.65 * wink));
        }
        ribbons(o);
        if (f >= 384) shooting(o);
    }

    /** How a ribbon's light is spread across it. */
    private static final double[] ACROSS = {0.08, 0.22, 0.40, 0.52, 0.44, 0.32, 0.22, 0.14, 0.08, 0.04};

    /** Ribbons of coloured light on every side, each a waving band of flat pieces. */
    private void ribbons(Vec3 o) {
        double shown = 0.45 + 0.55 * in(f, 400, 450), t = f / 60, gone = TeraCatchPlan.drift(f) - TeraCatchPlan.drift(500), late = 0.6 * smooth(in(f, 540, 600)) * (1 - smooth(in(f, 640, 676)));
        int many = 26, cols = 38;
        int[] low = {0x18C8F0, 0x2A58F0, 0x6A34E8, 0x16D0C0, 0x2090F0}, top = {0x2048E0, 0x6A30E0, 0xB83CA8, 0x1C64F0, 0x1C38D8};
        for (int i = 0; i < many; i++) {
            Vec3 n = fib(i, many), a = n.cross(new Vec3(rnd(i, 201) - 0.5, 1.2 * (rnd(i, 202) - 0.5) + 0.3, rnd(i, 203) - 0.5)).normalize(), c = n.cross(a);
            double far = 11 + 13 * rnd(i, 204), run = far * (0.8 + 0.5 * rnd(i, 205)), high = far * (0.026 + 0.026 * rnd(i, 206)), phase = i * 1.9;
            Vec3 mid = o.add(n.scale(far)).subtract(p.comes().scale(0.22 * gone));
            int lo = mix(mix(low[i % 5], type, 0.10), 0xA02CE8, late), hi = mix(mix(top[i % 5], type, 0.10), 0xC02C8C, late);
            Vec3 half = a.scale(run / cols / 2);
            double tall = high * 1.1;
            for (int j = 0; j < cols; j++) {   // level pieces, so the band steps up and down
                double u = (j + 0.5) / cols - 0.5, fold = 0.14 * far * Math.sin(u * 5.5 + phase + t * 0.7) + 0.06 * far * Math.sin(u * 13 - t * 1.1 + 2 * phase);
                Vec3 q = mid.add(a.scale(u * run)).add(c.scale(Math.round(fold / tall * 2) * tall / 2)), d = q.subtract(cam.at());
                if (d.dot(cam.way()) < 0.45 * d.length() || !p.dark(d, f)) continue;
                double end = Math.cos(Math.PI * u * 0.96), pulse = 0.65 + 0.35 * Math.sin(j * 0.28 + t * 1.5 + phase);
                for (int k = 0; k < ACROSS.length; k++) {
                    int rgb = lit(mix(lo, hi, k / (ACROSS.length - 1.0)), 1.9 * ACROSS[k] * end * pulse * shown);
                    if (rgb == 0) continue;
                    Vec3 y0 = q.add(c.scale((k - ACROSS.length / 2.0) * tall)), y1 = y0.add(c.scale(tall));
                    out.quad(DOT, true, y1.subtract(half), y0.subtract(half), y0.add(half), y1.add(half), 0, 0, 1, 1, rgb);
                }
            }
        }
    }

    /** Stars shooting across the space one after another, and a few that flare in a cross. */
    private void shooting(Vec3 o) {
        Vec3 look = TeraCatchPlan.turned(p.comes(), 50), side0 = look.cross(new Vec3(0, 1, 0));   // along the camera's view, but without following it
        for (int i = 0; i < 26; i++) {
            double born = 384 + i * 11.5, u = (f - born) / (18 + 16 * rnd(i, 211));
            if (u <= 0 || u >= 1) continue;
            double far = 4 + 10 * rnd(i, 212), th = 2 * Math.PI * rnd(i, 213), side = 2 * rnd(i, 214) - 1;
            Vec3 from = o.add(look.scale(far)).add(side0.scale(side * far * 0.9 + 1.5)).add(0, (rnd(i, 215) - 0.5) * far * 0.8, 0);
            Vec3 way = side0.scale(Math.cos(th)).add(0, Math.sin(th), 0).add(look.scale(0.5 * (rnd(i, 216) - 0.5))).normalize(), head = from.add(way.scale(0.55 * far * u)), tail = head.subtract(way.scale(0.45 * far * Math.sin(Math.PI * u)));
            if (p.dark(head.subtract(cam.at()), f)) streak(tail, head, 0.016 * far + 0.02, i, new int[]{i % 4 == 1 ? 0xFFD8E8 : WHITE, CYAN}, 1);
        }
        double[][] flare = {{462, 30, 2.6, 0.5, 3.5}, {534, 26, -4.6, 2.2, 5}, {594, 28, -2.2, -1.2, 2.5}};   // start, length, then the position across, up and past the ball
        for (double[] k : flare) {
            double u = (f - k[0]) / k[1];
            if (u <= 0 || u >= 1) continue;
            Vec3 at = o.add(side0.scale(k[2])).add(0, k[3], 0).add(look.scale(k[4])), d = at.subtract(cam.at());
            double size = 0.20 * d.length() * Math.sin(Math.PI * u), w = 0.007 * d.length();
            for (int j = 0; j < 2; j++) {
                Vec3 way = right.scale(0.74).add(up.scale(j == 0 ? 0.67 : -0.67));
                streak(at.subtract(way.scale(size)), at.add(way.scale(size)), w * 1.4, j, new int[]{WHITE, 0xC8B8FF}, 1);
            }
            Sheet core = new Sheet(at, w * 0.8, 0);
            core.disc(at, w * 4 * Math.sin(Math.PI * u), WHITE);
            core.done(1);
        }
    }

    /** Three open rings turning round the ball, each in its own plane. */
    private void rings(TeraCatchPlan.Ball b, double shown) {
        if (shown <= 0) return;
        double turn = (f - TeraCatchPlan.THROWN) * 0.13 + Math.max(0, f - TeraCatchPlan.AFTER) * 0.10;
        double[][] ring = {{0.36, 0.11, 0.30, 0.10}, {0.43, 0.0, -0.14, 0.26}, {0.33, -0.13, 0.12, -0.22}};
        for (int i = 0; i < 3; i++) {
            Vec3 n = new Vec3(ring[i][2], 1, ring[i][3]).normalize(), a = n.cross(new Vec3(0, 0, 1)).normalize(), c = a.cross(n), o = b.at().add(n.scale(ring[i][1]));
            Sheet flat = new Sheet(b.at(), TeraCatchPlan.BALL / 8, 0);
            double from = turn * (1 - 0.15 * i) + 2.1 * i, r = ring[i][0];
            flat.stroke(u -> o.add(a.scale(Math.cos(from + 4.9 * u) * r)).add(c.scale(Math.sin(from + 4.9 * u) * r)), u -> shown * (0.3 + 0.75 * u), 4.9 * r, new int[]{WHITE, WHITE, CYAN});
            flat.done(1);
        }
    }

    /** Light coming down from a point over the ball (374 to 450). */
    private void shafts() {
        double shown = in(f, 374, 392) * (1 - in(f, 426, 450));
        if (shown <= 0) return;
        Vec3 by = p.left(392, f), over = by.add(0, 1.7, 0).add(p.comes().scale(0.8)), ahead = p.comes(), side = ahead.cross(new Vec3(0, 1, 0));
        for (int i = 0; i < 9; i++) {
            double th = 2 * Math.PI * i / 9 + 0.4 * rnd(i, 90);
            Vec3 foot = over.add(side.scale(Math.cos(th) * (2.2 + 1.6 * rnd(i, 91)))).add(ahead.scale(Math.sin(th) * (2.2 + 1.6 * rnd(i, 93)))).add(0, -7.5, 0);
            double w = 0.30 + 0.35 * rnd(i, 92);
            int hue = i % 2 == 0 ? mix(VIOLET, type, 0.1) : mix(0x2A9CFF, type, 0.3);
            bar(over, foot, 0.03, w * 1.9, hue, 0.26 * shown);
            bar(over, foot, 0.015, w * 0.9, mix(hue, WHITE, 0.3), 0.22 * shown);
        }
        if (over.subtract(cam.at()).dot(cam.way()) < 0.8) return;
        Sheet lamp = new Sheet(over, PIXEL / 2, 0);
        lamp.disc(over, 0.42, mix(VIOLET, BLUE, 0.4));
        lamp.disc(over, 0.28, mix(VIOLET, WHITE, 0.5));
        lamp.disc(over, 0.17, WHITE);
        lamp.glow(0.8 * shown);
    }

    // ------------------------------------------------------------------ the galaxy
    /** The galaxy's arms: start angle in radians, length and width. The sparks lie on the first three. */
    private static final double[][] ARM = {{0, 1, 1}, {2.2, 0.88, 0.8}, {4.1, 0.96, 0.9}, {1.1, 0.62, 0.4}, {3.2, 0.74, 0.35}, {5.2, 0.70, 0.45}};

    /** Which arm each grain of dust lies on. */
    private static final int[] DUSTY = {0, 1, 2, 0, 1, 2, 3, 5};

    /** How many frames the ends of the arms lag behind the ball. */
    private static final double LAG = 20;

    /**
     * The galaxy (432 to 653): arms of light turning in a tilted disc round the ball (ball_field_02), with square sparks
     * over and under them. It travels with the ball, shedding sparks, and from 548 is drawn in to a swarm of glitter
     * (ball_powder_spin).
     */
    private void galaxy() {
        Vec3[] d = p.disc();
        Vec3 ball = p.ball(f).at(), a = d[0], c = d[1], n = d[2];
        DoubleFunction<Vec3> mid = q -> p.left(f - LAG * Math.min(1, q) * Math.min(1, q), f);
        glows(p.ball(f), 0.65 * in(f, 452, 480) * (1 - in(f, 600, 620)));
        double in = smooth(in(f, TeraCatchPlan.DRAWN, 620)), open = smooth(in(f, TeraCatchPlan.GALAXY, 470)), reach = 5.2 * (0.3 + 0.7 * open) * Math.pow(1 - in, 0.8);
        double spin = -(f - TeraCatchPlan.GALAXY) / 60 * 0.85 - in * 3.4;
        if (in < 0.985) {
            Sheet glow = new Sheet(ball, a, c, PIXEL * 1.5, 0), arms = new Sheet(ball, a, c, PIXEL * 0.75, 0);
            for (int k = 0; k < ARM.length; k++) {
                double at = ARM[k][0] + spin, out = ARM[k][1] * reach, thick = ARM[k][2] * Math.min(1, reach / 2);
                int hue = k % 3 == 0 ? mix(CYAN, WHITE, 0.35) : k % 3 == 1 ? light : mix(0x74C8FF, type, 0.2);
                DoubleFunction<Vec3> line = u -> {
                    double q = 0.085 + 0.915 * u, th = at - 3.0 * Math.log(q + 0.06);
                    return mid.apply(out * q / 5.2).add(a.scale(Math.cos(th) * out * q)).add(c.scale(Math.sin(th) * out * q));
                };
                arms.fade(u -> 1 - open * (0.80 - 0.80 * Math.max(0, Math.min(1, (u - 0.08) / 0.42))));
                arms.stroke(line, u -> thick * (0.45 + 0.85 * Math.sin(Math.PI * Math.min(1, u * 1.25))), out * 3.4, new int[]{mix(hue, WHITE, 0.7), hue, mix(hue, BLUE, 0.5)});
                glow.fade(u -> Math.max(0, (u - 0.45) / 0.3));
                glow.stroke(line, u -> thick * (0.4 + 2.2 * Math.sin(Math.PI * Math.min(1, u * 1.7)) * (0.4 + u)), out * 3.4, new int[]{mix(0x2A9CFF, type, 0.15), k == 1 ? mix(VIOLET, type, 0.1) : 0x3C64FF, k == 1 ? mix(VIOLET, type, 0.1) : 0x3C64FF});
            }
            glow.glow(0.60 * open * (1 - in));
            arms.done(1);
        }
        if (in > 0.2) {   // what is drawn in lights up the ball
            Vec3 behind = ball.add(cam.way().scale(0.3));
            Sheet halo = new Sheet(behind, PIXEL * 0.75, 0);
            halo.disc(behind, 0.62 * in, mix(BLUE, type, 0.2));
            halo.disc(behind, 0.46 * in, mix(CYAN, type, 0.2));
            halo.glow(0.55 * in);
        }
        // the sparks on the arms, then swarming round the ball
        double gone = in(f, TeraCatchPlan.LIGHT, 634);
        int many = 4400;
        for (int i = 0; i < many; i++) {
            if (rnd(i, 97) > open * 1.2 || rnd(i, 98) < gone) continue;
            double q = 0.10 + 0.95 * Math.pow(rnd(i, 92), 0.8), th = ARM[DUSTY[i % 8]][0] + spin - 3.0 * Math.log(q + 0.06) + (0.08 + 0.22 * q) * (rnd(i, 93) + rnd(i, 99) - 1), r = reach * q;
            double wait = 0.5 * (1 - rnd(i, 96)) * q, late = smooth(in(in * 1.5, wait, wait + 0.9));
            Vec3 flat = mid.apply(r / 5.2).add(a.scale(Math.cos(th) * r)).add(c.scale(Math.sin(th) * r)).add(n.scale((rnd(i, 94) + rnd(i, 100) - 1) * (0.10 + 0.16 * r)));
            Vec3 round = ball.add(TeraCatchPlan.turned(fib(i, many), f * (2 + 2 * rnd(i, 101))).scale(0.44 * (0.72 + 0.65 * rnd(i, 95) * rnd(i, 102))));
            double size = PIXEL * (0.24 + 0.50 * Math.pow(rnd(i, 103), 4)) * (1 + 0.3 * late), wink = Math.sin(f * 0.16 + i * 1.7);
            if (wink < -0.75) continue;
            Vec3 w = lerp(flat, round, late);
            double near = Math.min(1, w.distanceTo(cam.at()) / 4 + 0.35 * late);   // keep those near the camera small
            if (i % 131 == 0) sparkle(w, Math.min(PIXEL * (0.8 - 0.4 * late), 0.0035 * w.distanceTo(cam.at())), 3, 0.5 + 0.45 * wink, WHITE);
            else spark(w, size * near, pick(i));
        }
        for (int i = 0; i < 110; i++) {   // shed on the way, staying behind and sinking
            double born = 425 + i * 1.9, age = (f - born) / (60 + 40 * rnd(i, 161));
            if (age <= 0 || age >= 1) continue;
            double th = i * 2.39996, r = 0.25 + 1.5 * rnd(i, 162);
            Vec3 q = p.left(born, f).add(a.scale(Math.cos(th) * r)).add(c.scale(Math.sin(th) * r)).add(0, 0.5 * (rnd(i, 163) - 0.5) - 0.7 * age * age, 0);
            if (q.subtract(cam.at()).dot(cam.way()) < 1.5) continue;
            if (i % 10 == 0) sparkle(q, Math.min(PIXEL * 0.6, 0.003 * q.distanceTo(cam.at())), 3, age, WHITE);
            else spark(q, PIXEL * (0.5 + 0.4 * rnd(i, 164)) * (1 - 0.8 * age), pick(i));
        }
    }

    /**
     * The white light on the ball (ball_perfectlight, 622): a flat disc of pixels, then rays, a ring and sparks as it
     * clears from the crystal.
     */
    private void light() {
        Vec3 o = p.way(f), before = o.subtract(cam.way().scale(TeraCatchPlan.BALL * 2.2));
        double far = o.distanceTo(cam.at()), tv = Math.tan(Math.toRadians(cam.lens()) / 2) * far;
        double disc = f < 640 ? smooth(in(f, TeraCatchPlan.LIGHT - 10, 637)) : 1 - smooth(in(f, 640, 655));
        if (disc > 0) {
            Sheet halo = new Sheet(before, PIXEL * 0.75, 0);
            halo.disc(before, 0.46 * tv * disc * 1.75, mix(BLUE, type, 0.3));
            halo.disc(before, 0.46 * tv * disc * 1.35, mix(CYAN, type, 0.1));
            halo.glow(0.55);
            Sheet white = new Sheet(before, PIXEL * 0.75, 0);
            white.disc(before, 0.46 * tv * disc, mix(CYAN, WHITE, 0.65));
            white.disc(before, 0.42 * tv * disc, WHITE);
            white.done(1);
        }
        double burst = in(f, 644, 649) * (1 - in(f, 656, 670));
        double lit = in(f, 644, 649) * (1 - in(f, 664, 694)), wider = 0.5 + 0.5 * lit;
        if (lit > 0) {
            double[][] ray = {{0.55, 0.70}, {1.85, 0.34}, {3.02, 0.66}, {4.25, 0.36}, {5.66, 0.74}};   // angle, and width at the edge
            Vec3 behind = o.add(cam.way().scale(0.5));   // so the ball stays in front of it
            Sheet halo = new Sheet(behind, PIXEL * 0.75, 0);
            halo.disc(behind, 1.35 * tv * wider, mix(0x2A50C0, type, 0.2));
            halo.disc(behind, 0.95 * tv * wider, mix(BLUE, type, 0.35));
            halo.disc(behind, 0.74 * tv * wider, mix(CYAN, type, 0.4));
            halo.disc(behind, 0.54 * tv * wider, mix(CYAN, WHITE, 0.5));
            halo.glow(0.50 * lit);
            for (int i = 0; i < ray.length && burst > 0; i++) {   // flat, widening rays reaching past the picture's edge
                double th = ray[i][0] + (f - 640) * 0.0015, run = tv * 2.6 * in(f, 642, 652), w = tv * ray[i][1] * (0.25 + 0.75 * burst);
                Vec3 way = right.scale(Math.cos(th)).add(up.scale(Math.sin(th)));
                DoubleFunction<Vec3> line = u -> behind.add(way.scale(0.42 * tv + run * u));
                Sheet soft = new Sheet(behind, PIXEL * 0.75, 0).world(), core = new Sheet(behind, PIXEL * 0.75, 0).world();
                soft.stroke(line, u -> w * (0.10 + 0.90 * u), run, new int[]{mix(CYAN, light, 0.4), mix(CYAN, light, 0.4), mix(BLUE, type, 0.3)});
                core.stroke(line, u -> w * (0.08 + 0.45 * u), run, new int[]{WHITE, WHITE, WHITE});
                soft.glow(0.5);
                core.glow(1);
            }
        }
        double wide = in(f, 646, 682);
        if (wide > 0 && wide < 1) circle(new Sheet(o, PIXEL * 0.5, smooth(in(wide, 0.6, 1))), right, up, tv * (0.55 + 1.5 * (1 - (1 - wide) * (1 - wide))), 1.6 * (1 - 0.4 * wide), CYAN);
        double second = in(f, 649, 690);
        if (second > 0 && second < 1) circle(new Sheet(o, PIXEL * 0.5, smooth(in(second, 0.5, 1))), right, up, tv * (0.25 + 1.0 * (1 - (1 - second) * (1 - second))), 0.9, CYAN);
        // sparkles round the crystal, left behind as it darts
        double there = in(f, 650, 664) * (1 - in(f, 684, 706));
        Vec3 round = p.left(Math.min(f, TeraCatchPlan.QUICKENS), f);
        for (int i = 0; i < 900 && there > 0; i++) {
            if (rnd(i, 221) > there) continue;
            Vec3 q = round.add(fib((i * 89) % 900, 900).scale(0.5 + 3.4 * rnd(i, 222) * (0.6 + 0.4 * in(f, 650, 690)))), d = q.subtract(cam.at());
            double z = d.dot(cam.way()), wink = 0.5 + 0.5 * Math.sin(f * 0.22 + i * 1.3);
            if (z < 0.8 || z < far && d.normalize().dot(o.subtract(cam.at()).normalize()) > 0.985) continue;
            if (i % 14 == 0) sparkle(q, z * 0.0055, 3, 0.3 + 0.4 * wink, i % 28 == 0 ? WHITE : GOLD);
            else spark(q, z * (0.0062 + 0.012 * Math.pow(rnd(i, 223), 3)) * (0.5 + 0.5 * wink), i % 5 == 0 ? CYAN : WHITE);
        }
        Vec3 from = p.left(650, f);
        double age = in(f, 644, 703), out = 1 - Math.pow(1 - age, 2.2);
        for (int i = 0; i < 110 && age > 0 && age < 1; i++) {
            Vec3 q = from.add(fib((i * 47) % 110, 110).scale(0.35 + (0.5 + 1.5 * rnd(i, 99)) * out)).add(0, -0.25 * age * age, 0);
            if (q.subtract(cam.at()).dot(cam.way()) < (i % 12 == 0 ? 0.7 * far : 0.35)) continue;
            if (i % 12 == 0) sparkle(q, PIXEL * 0.35, 3, 0.15 + 0.85 * age, i % 24 == 0 ? GOLD : WHITE);
            else spark(q, PIXEL * (0.22 + 0.30 * rnd(i, 100)) * (1 - 0.8 * age), pick(i));
        }
    }

    /** A full ring on a sheet, r in blocks and half its width in pixels. */
    private void circle(Sheet sheet, Vec3 a, Vec3 c, double r, double half, int edge) {
        sheet.stroke(u -> sheet.at.add(a.scale(Math.cos(2 * Math.PI * u) * r)).add(c.scale(Math.sin(2 * Math.PI * u) * r)), u -> half, 2 * Math.PI * r, new int[]{WHITE, WHITE, edge});
        sheet.done(1);
    }

    // ------------------------------------------------------------------ taken in
    /** Strokes of light circling the Pokémon and closing in as Cobblemon's beam takes it in (ball_suikomi). */
    private void drawnIn() {
        Vec3 mid = p.middle(), fwd = p.fwd(), side = p.side();
        double size = Math.max(p.height, p.width) * 0.5 + 0.35 + 0.1 * p.height, shut = smooth(in(f, TeraCatchPlan.SUCK - 2, TeraCatchPlan.BACK)), cell = PIXEL * Math.max(1, Math.round(size / 1.1 * 2) / 2.0);
        Sheet thin = new Sheet(mid, cell, 0), band = new Sheet(mid, cell, 0);
        for (int i = 0; i < 8; i++) {
            boolean wide = i % 4 == 1;
            double born = TeraCatchPlan.PULL + i * 4.5, on = in(f, born, born + 12) * (1 - in(f, TeraCatchPlan.BACK - 6 + i % 4 * 2, TeraCatchPlan.BACK + 4 + i % 4 * 2));
            if (on <= 0) continue;
            // tilted towards the camera, each a little differently, and clear of the ground
            Vec3 n = new Vec3(0, 1, 0).add(fwd.scale(0.65 + 0.35 * (rnd(i, 116) - 0.5))).add(side.scale(0.7 * (rnd(i, 118) - 0.5))).normalize(), a = n.cross(fwd).normalize(), c = a.cross(n);
            double r = size * (0.95 + 1.15 * rnd(i, 111)) * (1 - 0.8 * shut), span = (wide ? 2.2 : 3.2 + 1.6 * rnd(i, 113)) * on;
            double turn = -(f - TeraCatchPlan.PULL) * (0.075 + 0.05 * rnd(i, 112)) * (1 + 0.8 * shut) + i * 2.39996, w = (wide ? 3.0 : i % 3 == 0 ? 1.3 : 0.7) * (1 - 0.35 * shut);
            Vec3 m = lerp(mid.add(0, 0.25 * size * (1 - shut), 0), p.drawn(f), shut).add(a.scale(0.25 * size * (rnd(i, 114) - 0.5) * (1 - shut)));
            (wide ? band : thin).stroke(u -> m.add(a.scale(Math.cos(turn + span * u) * r)).add(c.scale(Math.sin(turn + span * u) * r)), u -> w * Math.min(1, 0.2 + 2.2 * Math.sin(Math.PI * u)), span * r,
                    wide ? new int[]{mix(0x30E4FF, type, 0.15), mix(0x30E4FF, WHITE, 0.45), mix(BLUE, type, 0.2)} : new int[]{WHITE, WHITE, i % 2 == 0 ? CYAN : light});
        }
        band.done(0.85);
        thin.done(1);
    }

    // ------------------------------------------------------------------ the crystal, whole and broken
    /** A few sparks drifting to the crystal ball as its light grows (826 to 918). */
    private void hangs() {
        Vec3 at = p.ball(f).at();
        double lit = TeraCatchPlan.swell(f);
        for (int i = 0; i < 34; i++) {
            double u = (rnd(i, 141) + (f - TeraCatchPlan.HOVER) / 75 * (0.6 + 0.6 * rnd(i, 142))) % 1, r = 0.42 + 1.5 * (1 - u) * (0.4 + 0.6 * rnd(i, 143));
            if (rnd(i, 144) > in(f, TeraCatchPlan.HOVER, 856)) continue;
            Vec3 q = at.add(TeraCatchPlan.turned(fib(i, 34), 40 * u).scale(r));
            if (q.subtract(cam.at()).dot(cam.way()) < 0.5) continue;
            if (i % 8 == 0) sparkle(q, PIXEL * 0.4, 3, u, WHITE);
            else spark(q, PIXEL * 0.35 * Math.min(1, 5 * Math.min(u, 1 - u)) * (0.7 + 0.5 * lit), pick(i));
        }
    }

    /**
     * The crystal breaking (ball_closelight, 918) and its afterglow (948): a flash, rings and lines, then glitter hanging
     * in the air and falling.
     */
    private void burst() {
        Vec3 at = p.ball(TeraCatchPlan.BURST).at();
        double age = f - TeraCatchPlan.BURST, far = at.distanceTo(cam.at()), tv = Math.tan(Math.toRadians(cam.lens()) / 2) * far, cell = PIXEL * Math.max(0.5, Math.min(1.5, far / 4));
        double flash = 1 - in(age, 5, 20);
        if (flash > 0) {
            Vec3 q = at.subtract(cam.way().scale(0.4));
            double r = Math.min(0.46 * tv, 0.22 + age * 0.10) * (0.35 + 0.65 * flash);
            Sheet halo = new Sheet(q, cell, 0), white = new Sheet(q, cell, 0);
            halo.disc(q, r * 1.7, mix(BLUE, type, 0.3));
            halo.disc(q, r * 1.3, mix(CYAN, type, 0.3));
            halo.glow(0.55 * flash);
            white.disc(q, r, mix(CYAN, WHITE, 0.6));
            white.disc(q, r * 0.86, WHITE);
            white.done(1);
        }
        double run = 1 - Math.exp(-age / 15), fade = 1 - in(age, 22, 48);
        if (fade > 0) {
            for (int i = 0; i < 64; i++) {
                Vec3 d = fib((i * 25) % 64, 64);
                double v = 1.8 + 4.6 * rnd(i, 121), head = v * run, tail = Math.min(v * (0.10 + 0.60 * Math.exp(-age / 12)), Math.max(0, head - 0.3));
                Vec3 z = at.add(d.scale(Math.max(0.3, head))), y = z.subtract(d.scale(tail));
                if (z.subtract(cam.at()).dot(cam.way()) < 0.8 || y.subtract(cam.at()).dot(cam.way()) < 0.4) continue;
                boolean soft = i % 5 == 0;
                streak(y, z, soft ? 0.19 : 0.05, i, soft ? new int[]{WHITE, light} : new int[]{i % 3 == 0 ? pick(i) : WHITE, WHITE}, (soft ? 0.7 : 0.95) * fade);
            }
        }
        for (int i = 0; i < 2; i++) {
            double u = in(age, 1 + 8 * i, 42 + 10 * i);
            if (u <= 0 || u >= 1) continue;
            Vec3 n = p.fwd().add(0, 0.25 - 0.5 * i, 0).normalize(), a = n.cross(new Vec3(0, 1, 0)).normalize(), c = a.cross(n);
            circle(new Sheet(at, a, c, PIXEL, smooth(in(u, 0.55, 1))), a, c, 0.3 + 2.9 * (1 - Math.pow(1 - u, 2.2)), 1.2 - 0.5 * u, i == 0 ? CYAN : light);
        }
        // the glitter: out with the burst, then hanging and falling
        double left = 1 - in(age, 96, 172), s = age / 60;
        for (int i = 0; i < 420; i++) {
            if (rnd(i, 122) > left) continue;
            Vec3 d = fib((i * 89) % 420, 420);
            double v = 0.8 + 4.2 * Math.sqrt(rnd(i, 123)), wink = Math.sin(f * 0.13 * (0.6 + rnd(i, 125)) + i * 1.9);
            Vec3 q = at.add(d.x * v * run, (d.y * 0.62 + 0.28) * v * run - (0.30 + 0.35 * rnd(i, 124)) * Math.max(0, s - 0.3), d.z * v * run);
            if (wink < -0.55 || q.y < p.ground().y - 1 || q.subtract(cam.at()).dot(cam.way()) < 0.8) continue;
            if (i % 11 == 0 && q.distanceTo(cam.at()) > 4) sparkle(q, PIXEL * 0.8, 3, 0.5 + 0.45 * wink, i % 22 == 0 ? GOLD : WHITE);
            else spark(q, PIXEL * (0.40 + 0.60 * rnd(i, 126)) * Math.min(1, q.distanceTo(cam.at()) / 4), pick(i));
        }
    }

    // ------------------------------------------------------------------ the den's light
    /**
     * Where each curtain of light stands: its angle from the camera's view and distance from the Pokémon, its width in
     * degrees, the height of its foot and its own height.
     */
    private static final double[][] CURTAIN = {{-30, 8.5, 44, 0.2, 5.2}, {23, 12, 34, 0.8, 7.5}, {-3, 18, 32, 1.5, 10}, {-42, 21, 34, 1.5, 11}, {48, 17, 36, 1.0, 9}};
    /** The brightness of each step up a curtain. */
    private static final double[] STEPS = {0.22, 0.34, 0.26, 0.18, 0.09};

    /** Thin curtains of light standing on the den's floor round the Pokémon, in columns a quarter of a block wide. */
    private void curtains() {
        double shown = f < TeraCatchPlan.HOVER ? 0 : in(f, TeraCatchPlan.HOVER, 856) * (1 - in(f, 1040, 1150));
        if (shown <= 0) return;
        double t = f / 60;
        Vec3 ahead = p.fwd().scale(-1);
        int[] hues = {0x22D8E8, 0x2A58F0, VIOLET, 0x2AA0F0, 0xB050F0};
        for (int i = 0; i < CURTAIN.length; i++) {
            double[] k = CURTAIN[i];
            int n = (int) (Math.toRadians(k[2]) * k[1] / 0.25), low = mix(hues[i], type, 0.3), top = mix(hues[(i + 2) % 5], type, 0.12);
            Vec3 last = null;
            for (int j = 0; j <= n; j++) {
                double a = k[0] + k[2] * (j / (double) n - 0.5), fold = 0.9 * Math.sin(j * 0.16 + t * 0.9 + i) + 0.4 * Math.sin(j * 0.39 - t * 1.3 + 2 * i);
                Vec3 foot = p.feet.add(TeraCatchPlan.turned(ahead, a).scale(k[1] + Math.round(fold * 8) / 8.0)), was = last;
                last = foot;
                if (was == null) continue;
                double edge = Math.min(1, Math.min(j, n - j) / (0.22 * n)), lit = 0.55 + 0.45 * Math.sin(j * 0.23 + t * 1.6 + 3 * i);
                double high = k[4] * smooth(shown) * (0.55 + 0.45 * Math.sin(j * 0.11 + i * 2 - t * 0.5)) * edge + 0.5, from = k[3] + 0.35 * Math.sin(j * 0.27 + i + t);
                for (int s = 0; s < STEPS.length; s++) {
                    double y0 = from + Math.round(high * s / STEPS.length * 8) / 8.0, y1 = from + Math.round(high * (s + 1) / STEPS.length * 8) / 8.0;
                    int c = lit(mix(low, top, s / (STEPS.length - 1.0)), STEPS[s] * edge * shown * lit * 2.0);
                    if (c != 0 && y1 > y0) out.quad(DOT, true, was.add(0, y1, 0), was.add(0, y0, 0), foot.add(0, y0, 0), foot.add(0, y1, 0), 0, 0, 1, 1, c);
                }
            }
        }
    }

    // ------------------------------------------------------------------ drawing
    /** The colour of crystal piece i. */
    private int hue(int i) {
        return new int[]{mix(type, CYAN, 0.35), 0x74E6FF, mix(CYAN, WHITE, 0.6), 0x93A4FF}[i % 4];
    }

    /**
     * A flat sheet of square pixels centred on at, either facing the camera or lying in the world. gaps is the share of its
     * pixels left out (0 to 1).
     */
    private final class Sheet {
        private record Dot(double from, double far, int rgb) {
        }

        private static final int WIDE = 8192;
        final Vec3 at;
        private final Vec3 a, c;
        private final double cell, far, x0, y0, gaps;
        private final Int2ObjectOpenHashMap<Dot> dots = new Int2ObjectOpenHashMap<>();
        /** Whether stroke widths are in blocks instead of pixels. */
        private boolean blocks;
        private DoubleUnaryOperator fade = u -> 0;

        /** Faces the camera. */
        Sheet(Vec3 at, double cell, double gaps) {
            this(at, null, null, cell, gaps);
        }

        /** Lies across a and c. */
        Sheet(Vec3 at, Vec3 a, Vec3 c, double cell, double gaps) {
            Vec3 d = at.subtract(cam.at());
            this.at = at;
            this.a = a;
            this.c = c;
            this.cell = cell;
            this.gaps = gaps;
            far = Math.max(0.05, d.dot(cam.way()));
            x0 = d.dot(right);
            y0 = d.dot(up);
        }

        Sheet world() {
            blocks = true;
            return this;
        }

        /** Sets the share of pixels left out along the next strokes. */
        void fade(DoubleUnaryOperator fade) {
            this.fade = fade;
        }

        private void put(int x, int y, double from, double z, int rgb, double gaps) {
            if (Math.abs(x) >= WIDE / 2 || Math.abs(y) >= WIDE / 2 || gaps > 0 && rnd(x * 31 + y * 57 + 9000, 61) < gaps) return;
            int key = (y + WIDE / 2) * WIDE + x + WIDE / 2;
            Dot was = dots.get(key);
            if (was == null || from < was.from) dots.put(key, new Dot(from, z, rgb));
        }

        void stroke(DoubleFunction<Vec3> line, DoubleUnaryOperator half, double length) {
            stroke(line, half, length, tones);
        }

        /**
         * Draws a line about length blocks long, half its width in pixels (or a full width in blocks after world()). hue
         * holds the colours of its middle, its lit upper left side and its other side.
         */
        void stroke(DoubleFunction<Vec3> line, DoubleUnaryOperator half, double length, int[] hue) {
            int n = (int) Math.max(1, Math.min(600, Math.ceil(length / cell * 1.6)));
            double gone = 0, lastX = Double.NaN, lastY = 0;   // pixels covered since the last step drawn
            for (int i = 0; i <= n; i++) {
                double u = i / (double) n, h = half.applyAsDouble(u), x, y, z = 0;
                Vec3 q = line.apply(u);
                if (a != null) {
                    Vec3 d = q.subtract(at);
                    x = d.dot(a) / cell;
                    y = d.dot(c) / cell;
                } else {
                    Vec3 d = q.subtract(cam.at());
                    z = d.dot(cam.way());
                    if (z < 0.1) continue;
                    x = (d.dot(right) * far / z - x0) / cell;
                    y = (d.dot(up) * far / z - y0) / cell;
                    if (blocks) h *= 0.5 * far / z / cell;
                }
                if (h < 0.25) continue;
                boolean first = Double.isNaN(lastX);
                if (!first) gone += Math.hypot(x - lastX, y - lastY);
                lastX = x;
                lastY = y;
                if (!first && i < n && gone < h * 0.4) continue;   // a wide line needs fewer steps
                gone = 0;
                double missing = Math.max(gaps, fade.applyAsDouble(u));
                if (h < 0.75) {
                    put((int) Math.floor(x), (int) Math.floor(y), 0.5, z, hue[1], missing);
                    continue;
                }
                h = Math.min(h, 400);
                for (int py = (int) Math.floor(y - h); py <= y + h; py++) {
                    for (int px = (int) Math.floor(x - h); px <= x + h; px++) {
                        double dx = px + 0.5 - x, dy = py + 0.5 - y, from = Math.sqrt(dx * dx + dy * dy) / h;
                        if (from <= 1) put(px, py, from, z, from < 0.5 ? hue[0] : dy - dx > 0 ? hue[1] : hue[2], missing);
                    }
                }
            }
        }

        /** A flat disc of one colour, r in blocks. */
        void disc(Vec3 mid, double r, int rgb) {
            Vec3 d = mid.subtract(cam.at());
            double z = d.dot(cam.way()), h = Math.min(400, r * far / z / cell), x = (d.dot(right) * far / z - x0) / cell, y = (d.dot(up) * far / z - y0) / cell;
            if (z < 0.1) return;
            for (int py = (int) Math.floor(y - h); py <= y + h; py++) {
                for (int px = (int) Math.floor(x - h); px <= x + h; px++) {
                    double dx = px + 0.5 - x, dy = py + 0.5 - y;
                    if (dx * dx + dy * dy <= h * h) dots.put((py + WIDE / 2) * WIDE + px + WIDE / 2, new Dot(0, z, rgb));
                }
            }
        }

        void done(double alpha) {
            send(false, (int) Math.round(alpha * 255) << 24, 1);
        }

        /** Draws the sheet as light of this strength (0 to 1, in steps). */
        void glow(double strength) {
            double s = step(strength);
            if (s > 0) send(true, SOLID, s);
        }

        /** Sends the pixels off, merging runs of one colour into one quad. */
        private void send(boolean glow, int alpha, double strength) {
            int[] keys = dots.keySet().toIntArray();
            Arrays.sort(keys);
            List<double[]> last = new ArrayList<>(), row = new ArrayList<>();   // x from, x to, y from, y to, z at either end, colour
            int at = Integer.MIN_VALUE;
            double[] run = null;
            double near = a != null ? 1 : 3 * cell;
            for (int key : keys) {
                int x = key % WIDE - WIDE / 2, y = key / WIDE - WIDE / 2;
                Dot d = dots.get(key);
                if (y != at) {
                    last = join(last, row, glow, alpha, strength, near);
                    row = new ArrayList<>();
                    run = null;
                    at = y;
                }
                if (run != null && run[1] == x && run[6] == d.rgb && Math.abs(run[5] - d.far) < near) {
                    run[1] = x + 1;
                    run[5] = d.far;
                } else row.add(run = new double[]{x, x + 1, y, y + 1, d.far, d.far, d.rgb});
            }
            for (double[] q : join(last, row, glow, alpha, strength, near)) send(q, glow, alpha, strength);
        }

        /**
         * Merges runs that continue from the row below into taller ones and sends the rest of that row. Both lists run left
         * to right.
         */
        private List<double[]> join(List<double[]> under, List<double[]> row, boolean glow, int alpha, double strength, double near) {
            int i = 0;
            for (double[] q : under) {
                while (i < row.size() && row.get(i)[0] < q[0]) i++;
                double[] w = i < row.size() ? row.get(i) : null;
                if (w != null && w[0] == q[0] && w[1] == q[1] && w[2] == q[3] && w[6] == q[6] && Math.abs(w[4] - q[4]) < near && Math.abs(w[5] - q[5]) < near) w[2] = q[2];
                else send(q, glow, alpha, strength);
            }
            return row;
        }

        private void send(double[] q, boolean glow, int alpha, double strength) {
            out.quad(DOT, glow, corner(q[0], q[3], q[4]), corner(q[0], q[2], q[4]), corner(q[1], q[2], q[5]), corner(q[1], q[3], q[5]), 0, 0, 1, 1, alpha | mix(0, (int) q[6], strength));
        }

        private Vec3 corner(double x, double y, double z) {
            if (a != null) return at.add(a.scale(x * cell)).add(c.scale(y * cell));
            return cam.at().add(cam.way().scale(z)).add(right.scale((x0 + x * cell) * z / far)).add(up.scale((y0 + y * cell) * z / far));
        }
    }

    /**
     * A small box of crystal, three to six pixels a side, textured from the shard and shaded by side like a block. spin is
     * in degrees.
     */
    private void cube(Vec3 at, double pixel, int i, double spin, int rgb) {
        if (pixel < 0.0005) return;
        int[] size = new int[][]{{4, 4, 4}, {3, 6, 3}, {5, 2, 4}, {3, 3, 3}, {2, 5, 2}, {4, 3, 5}}[i % 6];
        double a = Math.toRadians(i * 67.5 + spin), b = Math.toRadians(i * 45 + 22.5 + spin * 0.6);
        Vec3 x = new Vec3(Math.cos(a), 0, -Math.sin(a)), z0 = new Vec3(Math.sin(a), 0, Math.cos(a)), y = new Vec3(0, Math.cos(b), 0).add(z0.scale(Math.sin(b))), z = x.cross(y);
        Vec3[] axis = {x, y, z};
        for (int k = 0; k < 6; k++) {
            int u = (k / 2 + 1) % 3, v = (k / 2 + 2) % 3;
            Vec3 n = axis[k / 2].scale(k % 2 == 0 ? 1 : -1), mid = at.add(n.scale(size[k / 2] * pixel / 2));
            if (n.dot(cam.at().subtract(mid)) <= 0) continue;
            Vec3 s = axis[u].scale(size[u] * pixel / 2), t = axis[v].scale(size[v] * pixel / 2);
            float u0 = ((i * 5 + k * 3) % 11) / 16f, v0 = ((i * 3 + k * 7) % 11) / 16f;
            double shade = n.y * n.y * (n.y > 0 ? 1 : 0.7) + n.x * n.x * 0.8 + n.z * n.z * 0.9;
            out.quad(SHARD, false, mid.subtract(s).add(t), mid.subtract(s).subtract(t), mid.add(s).subtract(t), mid.add(s).add(t), u0, v0, u0 + size[u] / 16f, v0 + size[v] / 16f,
                    SOLID | mix(0, rgb, shade));
        }
    }

    /** A square tube of light from a (w0 wide) to b (w1 wide), like a beacon's. */
    private void bar(Vec3 a, Vec3 b, double w0, double w1, int rgb, double strength) {
        Vec3 line = b.subtract(a);
        int c = lit(rgb, strength);
        if (c == 0 || line.lengthSqr() < 1e-8) return;
        Vec3 n = line.normalize(), x = (Math.abs(n.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).cross(n).normalize(), y = n.cross(x);
        Vec3[] d = {x.add(y), y.subtract(x), x.add(y).scale(-1), x.subtract(y)};
        for (int i = 0; i < 4; i++) {
            Vec3 s = d[i].scale(0.5), t = d[(i + 1) % 4].scale(0.5), side = s.add(t);
            if (side.dot(cam.at().subtract(a.add(side.scale(w0 / 2)))) <= 0) continue;
            out.quad(DOT, true, a.add(s.scale(w0)), b.add(s.scale(w1)), b.add(t.scale(w1)), a.add(t.scale(w0)), 0, 0, 1, 1, c);
        }
    }

    /**
     * A ribbon of light from a to b facing the camera, w wide, in rows of pixels that are longest and brightest in the
     * middle. hue holds the colours of its middle and edges.
     */
    private void streak(Vec3 a, Vec3 b, double w, int seed, int[] hue, double strength) {
        Vec3 line = b.subtract(a), s = line.cross(a.add(b).scale(0.5).subtract(cam.at()));
        double long0 = line.length();
        if (long0 < 0.05 || s.lengthSqr() < 1e-10) return;
        int rows = Math.max(1, 2 * (int) Math.round((w / PIXEL - 1) / 2) + 1);
        double high = w / rows, cell = Math.min(2 * PIXEL, long0 / 8);
        Vec3 way = line.scale(1 / long0);
        s = s.normalize();
        for (int j = 0; j < rows; j++) {
            double off = rows == 1 ? 0 : Math.abs(2.0 * j / (rows - 1) - 1);   // 0 in the middle, 1 at the edges
            double back = long0 * (0.30 * off * off + 0.12 * rnd(seed * 13 + j, 151)), front = long0 * (1 - 0.22 * off * off - 0.08 * rnd(seed * 13 + j, 152));
            back = Math.round(back / cell) * cell;
            front = Math.max(back + 2 * cell, Math.round(front / cell) * cell);
            double dim = Math.max(1, Math.round((front - back) * 0.22 / cell)) * cell, shine = strength * (1 - 0.5 * off);
            int rgb = off < 0.4 ? hue[0] : hue[1];
            Vec3 low = a.add(s.scale((j - rows / 2.0) * high)), up = s.scale(high);
            piece(low, up, way, back, back + dim * 0.5, rgb, shine * 0.35);
            piece(low, up, way, back + dim * 0.5, back + dim, rgb, shine * 0.65);
            piece(low, up, way, back + dim, front - dim * 0.5, rgb, shine);
            piece(low, up, way, front - dim * 0.5, front, rgb, shine * 0.55);
        }
    }

    private void piece(Vec3 low, Vec3 up, Vec3 way, double from, double to, int rgb, double strength) {
        int c = lit(rgb, strength);
        if (c == 0 || to <= from) return;
        Vec3 a = low.add(way.scale(from)), b = low.add(way.scale(to));
        out.quad(DOT, true, a.add(up), a, b, b.add(up), 0, 0, 1, 1, c);
    }

    /** The vanilla sparkle frames used, small to big. */
    private static final int[] GROWN = {0, 1, 3, 5};

    /**
     * One of vanilla's end rod sparkles, growing to GROWN[most] and shrinking again over its life (0 to 1). pixel is the
     * size of one of its pixels.
     */
    private void sparkle(Vec3 at, double pixel, int most, double life, int rgb) {
        if (life <= 0 || life >= 1) return;
        Vec3 x = right.scale(4 * pixel), y = up.scale(4 * pixel);   // the picture's middle is half a pixel right and down
        plate(SPARKLE + GROWN[Math.min(most, (int) (Math.sin(Math.PI * life) * (most + 1)))], at.subtract(x.scale(0.125)).add(y.scale(0.125)), x, y, SOLID | rgb);
    }

    /** A flat square of light, size in blocks. */
    private void spark(Vec3 at, double size, int rgb) {
        if (size < PIXEL * 0.1) return;
        plate(DOT, at, right.scale(size / 2), up.scale(size / 2), SOLID | rgb);
    }

    private void plate(String texture, Vec3 at, Vec3 x, Vec3 y, int argb) {
        out.quad(texture, false, at.subtract(x).add(y), at.subtract(x).subtract(y), at.add(x).subtract(y), at.add(x).add(y), 0, 0, 1, 1, argb);
    }

    // ------------------------------------------------------------------ helpers
    /** The glitter's colours, including the type's own. */
    private int pick(int i) {
        return i % 7 == 3 ? type : i % 7 == 5 ? light : new int[]{WHITE, WHITE, CYAN, 0xCFE0FF, PINK, GOLD}[i % 6];
    }

    /** A colour for light of this strength, in steps, or 0 for none. */
    private static int lit(int rgb, double strength) {
        double s = step(strength);
        return s <= 0 ? 0 : SOLID | mix(0, rgb, s);
    }

    private static double step(double x) {
        return Math.round(Math.max(0, Math.min(1, x)) * 20) / 20.0;
    }

    static int mix(int a, int b, double u) {
        int r = (int) Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * u), g = (int) Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * u),
                l = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * u);
        return r << 16 | g << 8 | l;
    }

    /** The i-th of n evenly spread directions. */
    private static Vec3 fib(int i, int n) {
        return SvRaidFxRenderer.fib(i, n);
    }

    static double rnd(int i, int salt) {
        return SvRaidFxRenderer.rnd(i, salt);
    }
}
