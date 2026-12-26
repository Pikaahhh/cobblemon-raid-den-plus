package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/** A Pokémon's model as it's posed and drawn right now. */
final class BodyShape {
    private float[] at = new float[4096];
    private int n;
    private double across;

    static @Nullable BodyShape of(PokemonEntity e, float partial) {
        BodyShape shape = new BodyShape();
        Corners corners = new Corners(shape);
        if (!MegaEntranceClient.draw(e, partial, corners) || shape.n < 12) return null;
        shape.n -= shape.n % 12;
        shape.across = corners.map > 1.0E-9 ? Math.sqrt(corners.area / corners.map) : 0;
        return shape;
    }

    double[] bounds() {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < n; i++) {
            b[i % 3] = Math.min(b[i % 3], at[i]);
            b[3 + i % 3] = Math.max(b[3 + i % 3], at[i]);
        }
        return b;
    }

    double across() {
        return across;
    }

    boolean between(Vec3 from, Vec3 to, float yaw, PartnerPlace.@Nullable Size core) {
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        for (int q = 0; q < n; q += 12) {
            double t = Math.min(meets(from, dx, dy, dz, q, q + 3, q + 6), meets(from, dx, dy, dz, q, q + 6, q + 9));
            if (t >= 0.93) continue;
            if (core == null) return true;
            double x = from.x + dx * t;
            double z = from.z + dz * t;
            double on = x * ahead.x + z * ahead.z;
            double off = Math.abs(-x * ahead.z + z * ahead.x);
            if (on >= -core.back() && on <= core.front() && off <= core.side()) return true;
        }
        return false;
    }

    private static final double[] OVER = {-1.15, -0.77, -0.38, 0, 0.38, 0.77, 1.15};
    private static final double[] UP = {-0.65, -0.33, 0, 0.33, 0.65};

    double fills(Vec3 from, Vec3 look, Vec3 right, Vec3 up, double reach) {
        int[] near = new int[64];
        int many = 0;
        double r = reach * 1.6;
        for (int q = 0; q < n; q += 12) {
            if (Math.min(Math.min(at[q], at[q + 3]), Math.min(at[q + 6], at[q + 9])) > from.x + r
                    || Math.max(Math.max(at[q], at[q + 3]), Math.max(at[q + 6], at[q + 9])) < from.x - r
                    || Math.min(Math.min(at[q + 1], at[q + 4]), Math.min(at[q + 7], at[q + 10])) > from.y + r
                    || Math.max(Math.max(at[q + 1], at[q + 4]), Math.max(at[q + 7], at[q + 10])) < from.y - r
                    || Math.min(Math.min(at[q + 2], at[q + 5]), Math.min(at[q + 8], at[q + 11])) > from.z + r
                    || Math.max(Math.max(at[q + 2], at[q + 5]), Math.max(at[q + 8], at[q + 11])) < from.z - r)
                continue;
            if (many == near.length) near = Arrays.copyOf(near, many * 2);
            near[many++] = q;
        }
        if (many == 0) return 0;
        int round = 0;
        for (int i = 0; i < 6; i++) {
            double s = i % 2 == 0 ? r : -r;
            if (first(from, i < 2 ? s : 0, i / 2 == 1 ? s : 0, i > 3 ? s : 0, near, many) <= 1) round++;
        }
        if (round >= 5) return 1;
        double sum = 0;
        for (double u : UP) {
            for (double o : OVER) {
                Vec3 way = look.add(right.scale(o)).add(up.scale(u)).scale(reach);
                double t = first(from, way.x, way.y, way.z, near, many);
                sum += t <= 0.67 ? 1 : t <= 1 ? 0.5 : 0;
            }
        }
        return sum / (UP.length * OVER.length);
    }

    private double first(Vec3 from, double dx, double dy, double dz, int[] faces, int many) {
        double least = 2;
        for (int i = 0; i < many; i++) {
            int q = faces[i];
            least = Math.min(least, Math.min(meets(from, dx, dy, dz, q, q + 3, q + 6), meets(from, dx, dy, dz, q, q + 6, q + 9)));
        }
        return least;
    }

    private double meets(Vec3 o, double dx, double dy, double dz, int a, int b, int c) {
        double ux = at[b] - at[a];
        double uy = at[b + 1] - at[a + 1];
        double uz = at[b + 2] - at[a + 2];
        double vx = at[c] - at[a];
        double vy = at[c + 1] - at[a + 1];
        double vz = at[c + 2] - at[a + 2];
        double px = dy * vz - dz * vy;
        double py = dz * vx - dx * vz;
        double pz = dx * vy - dy * vx;
        double det = ux * px + uy * py + uz * pz;
        if (Math.abs(det) < 1.0E-10) return 2;
        double sx = o.x - at[a];
        double sy = o.y - at[a + 1];
        double sz = o.z - at[a + 2];
        double u = (sx * px + sy * py + sz * pz) / det;
        if (u < 0 || u > 1) return 2;
        double qx = sy * uz - sz * uy;
        double qy = sz * ux - sx * uz;
        double qz = sx * uy - sy * ux;
        double v = (dx * qx + dy * qy + dz * qz) / det;
        if (v < 0 || u + v > 1) return 2;
        double t = (vx * qx + vy * qy + vz * qz) / det;
        return t <= 0 ? 2 : t;
    }

    private static final class Corners implements VertexConsumer {
        private final BodyShape shape;
        private final float[] u = new float[4];
        private final float[] v = new float[4];
        private int uv;
        double area, map;

        Corners(BodyShape shape) {
            this.shape = shape;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (shape.n + 3 > shape.at.length) shape.at = Arrays.copyOf(shape.at, shape.at.length * 2);
            shape.at[shape.n++] = x;
            shape.at[shape.n++] = y;
            shape.at[shape.n++] = z;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u[uv] = u;
            this.v[uv] = v;
            if (++uv < 4) return this;
            uv = 0;
            int q = shape.n - 12;
            if (q < 0) return this;
            area += size(shape.at[q + 3] - shape.at[q], shape.at[q + 4] - shape.at[q + 1], shape.at[q + 5] - shape.at[q + 2],
                    shape.at[q + 9] - shape.at[q], shape.at[q + 10] - shape.at[q + 1], shape.at[q + 11] - shape.at[q + 2]);
            map += size(this.u[1] - this.u[0], this.v[1] - this.v[0], 0, this.u[3] - this.u[0], this.v[3] - this.v[0], 0);
            return this;
        }

        private static double size(double ax, double ay, double az, double bx, double by, double bz) {
            double x = ay * bz - az * by;
            double y = az * bx - ax * bz;
            double z = ax * by - ay * bx;
            return Math.sqrt(x * x + y * y + z * z);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
