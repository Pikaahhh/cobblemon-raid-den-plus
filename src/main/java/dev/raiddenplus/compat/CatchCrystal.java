package dev.raiddenplus.compat;

import dev.raiddenplus.mega.TeraRim;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.compat.TeraCatchPlan.in;

/**
 * The Tera crystal round the ball in the Tera Raid catch. It is made from the ball's own quads, each cube grown by SKIN, so
 * it fits every ball and follows its animations. It uses the Terastallized Pokémon's crystal shader
 * (mega.TeraCrystal.ballType) and outline (mega.TeraRim).
 * <p>The crystal grows over the ball in patches as small blocks fly in, shines as the ball hangs in the air, then bursts
 * into plates and chunks.
 */
final class CatchCrystal {
    /**
     * A flat quad in the world: corners, texture coordinates and normal. s and t are each corner's place on its side of the
     * ball in ball pixels and side is which side that is, or null and 0 for the plain ball.
     */
    record Quad(Vec3[] p, float[] u, float[] v, Vec3 n, float[] s, float[] t, int side) {
        Quad(Vec3[] p, float[] u, float[] v, Vec3 n) {
            this(p, u, v, n, null, null, 0);
        }

        Vec3 middle() {
            return p[0].add(p[1]).add(p[2]).add(p[3]).scale(0.25);
        }

        double across() {
            return p[0].distanceTo(p[3]);
        }

        double down() {
            return p[0].distanceTo(p[1]);
        }

        /** Corner k's place on its side packed into a vertex colour for the shader (Mode 7), in sixteenths of a pixel. */
        int place(int k) {
            return s == null || t == null ? -1 : 0xFF000000 | sixteenths(s[k]) << 16 | sixteenths(t[k]) << 8 | side * 32;
        }

        private static int sixteenths(float v) {
            return Math.clamp(Math.round(v * 16), 0, 255);
        }
    }

    /** Receives the quads: the crystal body, its outline, its glow (strength 0 to 255) and everything else. */
    interface Out {
        void crystal(Quad q);

        void line(Quad q);

        void light(Quad q, int strength);

        void paint(String texture, Quad q, int argb);
    }

    /** The size of a ball pixel in blocks, and how many pixels each cube grows by. */
    static final double PX = TeraCatchPlan.BALL / 4, SKIN = 0.5;
    /** The middle of a side in Quad.s and t. */
    private static final int MID = 8;
    /** The pixel size for the outline and glow, 1.5 times a Pokémon's, to match a raid boss's larger scale. */
    private static final double LINE = 1.5 / 16;
    private static final String DOT = "tera_catch/dot";
    /** The thickness of a plate in ball pixels. */
    private static final double THICK = 0.8;
    /** How many bits of crystal fly in, and how many frames each takes. */
    private static final int BITS = 30, IN_LIFE = 46;

    private CatchCrystal() {
    }

    /** What each of the ball's quads is, worked out from the closed ball so it holds however the ball moves. */
    static final class Shape {
        private final int n;
        /**
         * Whether a bigger face covers the quad, whether it is an inner face where the halves meet, and whether it is a
         * small face on a bigger one.
         */
        private final boolean[] covered, inner, small;
        private final int[] side;
        private final float[][] s, t;
        /** How far behind the front each corner is, in ball pixels. */
        private final float[][] back;
        /** An opaque spot on the texture, for the loose pieces. */
        private float u, v;

        /** Takes the quads of the closed ball and the way its button faces. */
        Shape(List<Quad> ball, Vec3 front) {
            n = ball.size();
            covered = new boolean[n];
            inner = new boolean[n];
            small = new boolean[n];
            side = new int[n];
            s = new float[n][];
            t = new float[n][];
            back = new float[n][];
            Vec3 mid = Vec3.ZERO;
            int big = 0;
            for (Quad q : ball) {
                if (Math.min(q.across(), q.down()) < 7 * PX) continue;
                mid = mid.add(q.middle());
                big++;
            }
            mid = big == 0 ? ball.getFirst().middle() : mid.scale(1.0 / big);
            for (int i = 0; i < n; i++) {
                Quad q = ball.get(i);
                Vec3 a = q.p[3].subtract(q.p[0]).normalize(), b = q.p[1].subtract(q.p[0]).normalize(), o = q.middle().subtract(mid).scale(1 / PX);
                inner[i] = Math.min(q.across(), q.down()) > 7 * PX && o.length() < 1.5;
                small[i] = Math.max(q.across(), q.down()) < 5 * PX;
                covered[i] = covered(ball, q);
                side[i] = small[i] && !covered[i] ? 6 + i % 2 : q.n.y > 0.7 ? 0 : q.n.y < -0.7 ? 1 : q.n.dot(front) > 0.7 ? 2 : q.n.dot(front) < -0.7 ? 3 : q.n.cross(front).y > 0 ? 4 : 5;
                // whole pixels, so overlapping layers are cut into the same facets
                double w = Math.round(q.across() / PX) / 2.0, h = Math.round(q.down() / PX) / 2.0, x = MID + Math.round(o.dot(a) * 2) / 2.0, y = MID + Math.round(o.dot(b) * 2) / 2.0;
                s[i] = new float[]{(float) (x - w), (float) (x - w), (float) (x + w), (float) (x + w)};
                t[i] = new float[]{(float) (y - h), (float) (y + h), (float) (y + h), (float) (y - h)};
                back[i] = new float[4];
                for (int k = 0; k < 4; k++) back[i][k] = (float) (4.75 - q.p[k].subtract(mid).dot(front) / PX);
                if (side[i] == 0 && !inner[i] && covered[i]) {
                    u = (q.u[0] + q.u[2]) / 2;
                    v = (q.v[0] + q.v[2]) / 2;
                }
            }
        }

        private static boolean covered(List<Quad> all, Quad q) {
            Vec3 m = q.middle();
            double size = q.across() * q.down();
            for (Quad o : all) {
                if (o == q || o.n.dot(q.n) < 0.99 || o.across() * o.down() <= size) continue;
                Vec3 to = m.subtract(o.middle());
                double up = -to.dot(q.n);
                if (up < -0.1 * PX || up > 2.5 * PX) continue;
                Vec3 s = o.p[3].subtract(o.p[0]).normalize(), t = o.p[1].subtract(o.p[0]).normalize();
                if (Math.abs(to.dot(s)) < o.across() / 2 - 0.5 * PX && Math.abs(to.dot(t)) < o.down() / 2 - 0.5 * PX) return true;
            }
            return false;
        }
    }

    /** Draws the crystal at frame f. broken holds the ball's quads from just before the burst. */
    static void draw(TeraCatchPlan plan, double f, Shape shape, List<Quad> ball, List<Quad> broken, Vec3 cam, int type, Out out) {
        bits(plan, f, shape, cam, out);
        if (f < TeraCatchPlan.GATHER) return;
        if (f >= TeraCatchPlan.BURST) {
            double age = f - TeraCatchPlan.BURST;
            plates(shape, skin(shape, broken), age, plan.ground().y, out);
            chunks(shape, plan.ball(TeraCatchPlan.BURST).at(), plan.fwd(), age, plan.ground().y, out);
            return;
        }
        if (ball.size() != shape.n) return;
        Quad[] skin = skin(shape, ball);
        if (f < TeraCatchPlan.CRYSTAL) {
            grow(shape, skin, f, type, out);
            return;
        }
        for (Quad q : skin) {
            if (q == null) continue;
            out.crystal(q);
            edge(q, LINE, cam, TeraCatchPlan.swell(f), out);
        }
        glint(shape, skin, in(f, TeraCatchPlan.HOVER + 8, TeraCatchPlan.HOVER + 22), out);
    }

    /**
     * The ball's quads grown evenly, or null for the inner faces. Each is slightly further out than the last to avoid
     * z-fighting.
     */
    private static Quad[] skin(Shape shape, List<Quad> ball) {
        Quad[] skin = new Quad[ball.size()];
        for (int i = 0; i < skin.length; i++) {
            if (shape.inner[i]) continue;
            Quad q = grow(ball.get(i), (SKIN + 0.0015 * i) * PX);
            skin[i] = new Quad(q.p, q.u, q.v, q.n, shape.s[i], shape.t[i], shape.side[i]);
        }
        return skin;
    }

    /** Grows a cube's face by d outwards and along both edges. */
    private static Quad grow(Quad q, double d) {
        Vec3[] p = new Vec3[4];
        for (int k = 0; k < 4; k++) {
            Vec3 a = q.p[k].subtract(q.p[(k + 1) % 4]), b = q.p[k].subtract(q.p[(k + 3) % 4]);
            p[k] = q.p[k].add(q.n.scale(d)).add(a.normalize().scale(d)).add(b.normalize().scale(d));
        }
        return new Quad(p, q.u, q.v, q.n, q.s, q.t, q.side);
    }

    private static Quad lifted(Quad q, double by) {
        Vec3 d = q.n.scale(by * PX);
        return new Quad(new Vec3[]{q.p[0].add(d), q.p[1].add(d), q.p[2].add(d), q.p[3].add(d)}, q.u, q.v, q.n, q.s, q.t, q.side);
    }

    /** Cuts out the part of a face between two fractions across and down. */
    private static Quad cut(Quad q, double s0, double s1, double t0, double t1) {
        double[][] at = {{s0, t0}, {s0, t1}, {s1, t1}, {s1, t0}};
        Vec3[] p = new Vec3[4];
        float[][] c = new float[4][4];
        for (int k = 0; k < 4; k++) {
            double s = at[k][0], t = at[k][1];
            p[k] = q.p[0].scale((1 - s) * (1 - t)).add(q.p[1].scale((1 - s) * t)).add(q.p[2].scale(s * t)).add(q.p[3].scale(s * (1 - t)));
            c[0][k] = part(q.u, s, t);
            c[1][k] = part(q.v, s, t);
            c[2][k] = part(q.s, s, t);
            c[3][k] = part(q.t, s, t);
        }
        return new Quad(p, c[0], c[1], q.n, c[2], c[3], q.side);
    }

    private static float part(float[] at, double s, double t) {
        return (float) (at[0] + (at[3] - at[0]) * s + (at[1] - at[0]) * t);
    }

    /**
     * The outline and glow: back faces grown a little, as TeraRim does round a Pokémon. swell (0 to 1) is how far the glow
     * has spread.
     */
    static void edge(Quad q, double px, Vec3 cam, double swell, Out out) {
        Vec3 from = q.middle().subtract(cam);
        if (q.n.dot(from) <= 0) return;
        double d = Math.max(TeraRim.WIDTH * px, TeraRim.FAR * from.length());
        out.line(grow(q, d));
        for (int i = 0; i < TeraRim.OUT.length; i++) out.light(grow(q, d * TeraRim.OUT[i] * (1 + 0.15 * swell)), (int) Math.min(255, TeraRim.BRIGHT[i] * (1 + 1.3 * swell)));
    }

    /** How many ball pixels a face spans. */
    private static int pixels(float[] at, int far) {
        return Math.max(1, Math.round(Math.abs(at[far] - at[0])));
    }

    /** How much of the ball the crystal covers at frame f (0 to 1). */
    private static double on(double f) {
        return 0.16 * in(f, TeraCatchPlan.GATHER, TeraCatchPlan.GALAXY) + 0.64 * in(f, TeraCatchPlan.GALAXY, TeraCatchPlan.LIGHT) + 0.2 * in(f, TeraCatchPlan.LIGHT, TeraCatchPlan.LIGHT + 12);
    }

    /** The crystal growing over the ball in patches, with the newest ones lit. */
    private static void grow(Shape shape, Quad[] skin, double f, int type, Out out) {
        double on = on(f);
        int lit = TeraCatchFx.mix(type, 0xFFFFFF, 0.75) | 0xFF000000;
        for (int i = 0; i < skin.length; i++) {
            Quad q = skin[i];
            if (q == null) continue;
            int across = pixels(q.s, 3), down = pixels(q.t, 1);
            boolean shown = !shape.small[i] && !shape.covered[i];
            for (int x = 0; x < across; x++) {
                for (int y = 0; y < down; y++) {
                    Quad c = cut(q, x / (double) across, (x + 1.0) / across, y / (double) down, (y + 1.0) / down);
                    int s = (int) Math.floor((c.s[0] + c.s[2]) / 2), t = (int) Math.floor((c.t[0] + c.t[2]) / 2), side = shape.small[i] ? 2 : q.side;
                    // two by two, with the odd pixel early or late
                    double at = 0.92 * rnd((s + t / 2 % 2) / 2 + 9 * (t / 2), 60 + side) + 0.08 * rnd(s + 17 * t, 68 + side);
                    if (at > on) continue;
                    out.crystal(c);
                    if (shown && at > on - 0.022) out.paint(DOT, lifted(c, 0.06), lit);
                }
            }
        }
    }

    /** Small blocks of crystal flying in to the ball, first from beside it and then along the galaxy's arms. */
    private static void bits(TeraCatchPlan plan, double f, Shape shape, Vec3 cam, Out out) {
        if (f < TeraCatchPlan.THROWN || f >= TeraCatchPlan.LIGHT + 12) return;
        Vec3[] disc = plan.disc();
        Vec3 ball = plan.ball(f).at();
        for (int i = 0; i < BITS; i++) {
            double life = IN_LIFE * (i < 8 ? 0.75 : 1.35), end = TeraCatchPlan.GATHER + 6 + 9.6 * i, u = 1 - (end - f) / life;
            if (u <= 0 || u >= 1) continue;
            double r = 0.2 + (i < 8 ? 1.1 : 2.3) * (1 - u) * (1 - 0.3 * u), a = i * 2.39996 - 2.6 * u;
            Vec3 at = ball.add(disc[0].scale(Math.cos(a) * r)).add(disc[1].scale(Math.sin(a) * r)).add(disc[2].scale((rnd(i, 80) - 0.5) * 0.9 * r));
            if (at.distanceTo(cam) < 0.85 * ball.distanceTo(cam)) continue;   // keeps them out of the camera's way
            bit(shape, at, disc[1], i, f * 0.09 + i, (1.7 + 1.3 * rnd(i, 81)) * Math.min(1, u * 5) * (1 - 0.3 * u), out);
        }
    }

    /** Draws one block of crystal, size in ball pixels. */
    private static void bit(Shape shape, Vec3 at, Vec3 way, int i, double turn, double size, Out out) {
        Vec3 axis = new Vec3(rnd(i, 83) - 0.5, 0.6, rnd(i, 84) - 0.5).normalize();
        Vec3 x = about(way, axis, turn), y = about(way.cross(new Vec3(0, 1, 0)).normalize(), axis, turn), z = x.cross(y);
        double h = size * PX / 2;
        double[] long0 = {1, i % 3 == 1 ? 1.7 : 1, i % 3 == 2 ? 0.6 : 1};   // a cube, a bar or a slab
        int[][] axes = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}, {0, 2, 1}, {1, 0, 2}, {2, 1, 0}};
        Vec3[][] faces = {{x, y, z}, {y, z, x}, {z, x, y}, {x.scale(-1), z, y}, {y.scale(-1), x, z}, {z.scale(-1), y, x}};
        float[] u = {shape.u, shape.u, shape.u, shape.u}, v = {shape.v, shape.v, shape.v, shape.v};
        for (int k = 0; k < 6; k++) {
            // wound to be seen from outside
            Vec3 n = faces[k][0], a = faces[k][1].scale(h * long0[axes[k][1]]), b = faces[k][2].scale(h * long0[axes[k][2]]), c = at.add(n.scale(h * long0[axes[k][0]]));
            float s = 3 + (i * 5 + k) % 8, t = 3 + (i * 3 + k * 2) % 8;
            out.crystal(new Quad(new Vec3[]{c.subtract(a).add(b), c.subtract(a).subtract(b), c.add(a).subtract(b), c.add(a).add(b)}, u, v, n, new float[]{s, s, s + 3, s + 3}, new float[]{t, t + 3, t + 3, t}, k));
        }
    }

    /** A slanted line of light, two pixels wide, crossing the crystal as u goes from 0 to 1. */
    private static void glint(Shape shape, Quad[] skin, double u, Out out) {
        if (u <= 0 || u >= 1) return;
        double at = Math.floor(-7 + 15 * u);
        for (int i = 0; i < skin.length; i++) {
            Quad q = skin[i];
            if (q == null || shape.small[i] || shape.covered[i] || q.side == 1) continue;
            int across = pixels(q.s, 3), down = pixels(q.t, 1);
            for (int x = 0; x < across; x++) {
                for (int y = 0; y < down; y++) {
                    Quad c = cut(q, x / (double) across, (x + 1.0) / across, y / (double) down, (y + 1.0) / down);
                    double s = Math.floor((c.s[0] + c.s[2]) / 2) - MID, slant = Math.floor(s * 0.5) + (q.side == 0 ? -5 : Math.floor((c.t[0] + c.t[2]) / 2) - MID + 1);
                    if (slant >= at && slant < at + 2) out.paint(DOT, lifted(c, 0.06), 0xFFFFFFFF);
                }
            }
        }
    }

    /** Small blocks thrown out by the burst. */
    private static void chunks(Shape shape, Vec3 mid, Vec3 way, double age, double floor, Out out) {
        double left = 1 - in(age, 62, 118), s = age / 60;
        for (int i = 0; i < 30 && left > 0; i++) {
            Vec3 d = SvRaidFxRenderer.fib((i * 13) % 30, 30);
            double go = (0.9 + 3.4 * rnd(i, 76)) * (1 - Math.exp(-age / 17)), y = mid.y + (d.y + 0.25) * go - 1.1 * s * s, size = (1.6 + 3.2 * Math.pow(rnd(i, 77), 2)) * left;
            Vec3 at = new Vec3(mid.x + d.x * go, Math.max(floor + 0.05, y), mid.z + d.z * go);
            bit(shape, at, way, i, i + (1 - Math.exp(-age / 40)) * (6 + 6 * rnd(i, 78)), size, out);
        }
    }

    /** The crystal broken into thin plates that turn and fade over half a second. */
    private static void plates(Shape shape, Quad[] skin, double age, double floor, Out out) {
        double left = 1 - in(age, 20, 32), s = age / 60;
        if (left <= 0 || skin.length != shape.n) return;
        Vec3 mid = Vec3.ZERO;
        int sides = 0;
        for (int i = 0; i < skin.length; i++) {
            if (skin[i] == null || shape.small[i] || shape.covered[i] || skin[i].side > 1) continue;
            mid = mid.add(skin[i].middle());
            sides++;
        }
        mid = mid.scale(1.0 / Math.max(1, sides));
        int n = 0;
        for (int i = 0; i < skin.length; i++) {
            Quad q = skin[i];
            if (q == null || shape.small[i] || shape.covered[i] || q.side == 1 || Math.max(q.across(), q.down()) < 7 * PX) continue;
            boolean square = Math.min(q.across(), q.down()) > 7 * PX, wide = q.across() >= q.down();
            List<Quad> layers = new ArrayList<>();
            for (Quad o : skin) if (o != null && o.n.dot(q.n) > 0.99 && o.across() > 0.8 * q.across() && o.down() > 0.8 * q.down() && o.middle().distanceTo(q.middle()) < 1.5 * PX) layers.add(o);
            for (int part = 0; part < (square ? 4 : 2); part++, n++) {
                if (n % 4 == 3) continue;
                double split = n % 3 == 0 ? 0.375 : 0.625, other = square ? 0.5 : 1;
                double a0 = (part & 1) == 0 ? 0 : split, a1 = (part & 1) == 0 ? split : 1, b0 = part < 2 ? 0 : other, b1 = part < 2 ? other : 1;
                double[] cut = wide ? new double[]{a0, a1, b0, b1} : new double[]{b0, b1, a0, a1};
                plate(layers, cut, mid, s, left, floor, n, out);
            }
        }
    }

    private static void plate(List<Quad> layers, double[] cut, Vec3 mid, double s, double left, double floor, int n, Out out) {
        Quad under = layers.getFirst();
        for (Quad q : layers) if (q.middle().subtract(under.middle()).dot(q.n) < 0) under = q;
        Vec3 from = cut(under, cut[0], cut[1], cut[2], cut[3]).middle(), off = from.subtract(mid).normalize();
        double fly = (1.1 + 0.7 * rnd(n, 71)) * (1 - Math.exp(-4 * s)) / 4 * 1.6;
        double y = from.y + off.y * fly + (0.5 + 0.8 * rnd(n, 72)) * s - 4.5 * s * s;
        boolean down = y < floor + 0.02;
        Vec3 to = new Vec3(from.x + off.x * fly, Math.max(floor + 0.02, y), from.z + off.z * fly);
        Vec3 axis = new Vec3(rnd(n, 73) - 0.5, 0.4, rnd(n, 74) - 0.5).normalize();
        double turn = (n % 2 == 0 ? 1 : -1) * (5 + 5 * rnd(n, 75)) * (down ? Math.min(s, 0.3) : s);
        for (Quad q : layers) out.crystal(placed(cut(q, cut[0], cut[1], cut[2], cut[3]), from, to, axis, turn, left));
        // the back and sides use the layer underneath, which has no holes
        Quad front = cut(under, cut[0], cut[1], cut[2], cut[3]);
        Vec3 deep = front.n.scale(-THICK * PX);
        Vec3[] p = front.p, b = {p[0].add(deep), p[1].add(deep), p[2].add(deep), p[3].add(deep)};
        out.crystal(placed(strip(front, new Vec3[]{b[0], b[3], b[2], b[1]}, new int[]{0, 3, 2, 1}, front.n.scale(-1), 0), from, to, axis, turn, left));
        for (int k = 0; k < 4; k++) {
            int j = (k + 1) % 4;
            Vec3 way = p[j].subtract(p[k]).normalize().cross(front.n);
            out.crystal(placed(strip(front, new Vec3[]{p[j], p[k], b[k], b[j]}, new int[]{j, k, k, j}, way, 0.25f), from, to, axis, turn, left));
        }
    }

    /** One side of a plate, textured from the edge of its front. */
    private static Quad strip(Quad front, Vec3[] p, int[] of, Vec3 n, float in) {
        float[][] from = {front.u, front.v, front.s, front.t}, c = new float[4][4];
        for (int a = 0; a < 4; a++) for (int k = 0; k < 4; k++) c[a][k] = from[a][of[k]] + (k < 2 ? 0 : in) * ((from[a][0] + from[a][2]) / 2 - from[a][of[k]]);
        return new Quad(p, c[0], c[1], n, c[2], c[3], front.side);
    }

    private static Quad placed(Quad q, Vec3 from, Vec3 to, Vec3 axis, double turn, double size) {
        Vec3[] p = new Vec3[4];
        for (int k = 0; k < 4; k++) p[k] = to.add(about(q.p[k].subtract(from), axis, turn).scale(size));
        return new Quad(p, q.u, q.v, about(q.n, axis, turn), q.s, q.t, q.side);
    }

    /** Rotates v about the unit axis. */
    private static Vec3 about(Vec3 v, Vec3 axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    private static double rnd(int i, int salt) {
        return SvRaidFxRenderer.rnd(i, salt);
    }
}
