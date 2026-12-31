package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

// The model gets drawn into this instead of the screen, which gives us the shape of its pose
final class BodyShape implements VertexConsumer {
    private static final double[] VIEW_COLUMNS = {-1.15, -0.77, -0.38, 0, 0.38, 0.77, 1.15};
    private static final double[] VIEW_ROWS = {-0.65, -0.33, 0, 0.33, 0.65};

    private float[] corners = new float[4096]; // There's 4 corners on a face and 3 numbers for each corner
    private int coordCount;
    private final float[] faceU = new float[4], faceV = new float[4];
    private int uvCorner;
    private double modelArea;
    private double uvArea;

    static @Nullable BodyShape capture(PokemonEntity entity, float partialTick) {
        BodyShape shape = new BodyShape();
        if (!MegaEntranceClient.drawInto(entity, partialTick, shape) || shape.coordCount < 12) return null;
        shape.coordCount -= shape.coordCount % 12;
        return shape;
    }

    double[] getBounds() {
        double[] bounds = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < coordCount; i++) {
            bounds[i % 3] = Math.min(bounds[i % 3], corners[i]);
            bounds[3 + i % 3] = Math.max(bounds[3 + i % 3], corners[i]);
        }
        return bounds;
    }

    double getTextureWidth() {
        if (uvArea > 1.0E-9) return Math.sqrt(modelArea / uvArea);
        return 0;
    }

    boolean isBetween(Vec3 from, Vec3 to, float yaw, PartnerPlace.@Nullable Size core) {
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        for (int face = 0; face < coordCount; face += 12) {
            double hitAt = intersectFace(from, dx, dy, dz, face);
            if (hitAt >= 0.93) continue;
            if (core == null) return true;
            double hitX = from.x + dx * hitAt, hitZ = from.z + dz * hitAt;
            double forwards = hitX * ahead.x + hitZ * ahead.z;
            double sideways = Math.abs(-hitX * ahead.z + hitZ * ahead.x);
            if (forwards >= -core.back() && forwards <= core.front() && sideways <= core.side()) return true;
        }
        return false;
    }

    double getViewShare(Vec3 from, Vec3 look, Vec3 right, Vec3 up, double reach) {
        int[] nearFaces = new int[coordCount / 12];
        int nearCount = 0;
        double maxDistance = reach * 1.6;
        for (int face = 0; face < coordCount; face += 12) {
            if (!isFaceBeyond(face, from.x, maxDistance) && !isFaceBeyond(face + 1, from.y, maxDistance)
                    && !isFaceBeyond(face + 2, from.z, maxDistance)) {
                nearFaces[nearCount++] = face;
            }
        }

        if (nearCount == 0) return 0;
        int blockedSides = 0;
        for (Direction direction : Direction.values()) {
            if (findFirstHit(from, direction.getStepX() * maxDistance, direction.getStepY() * maxDistance,
                    direction.getStepZ() * maxDistance, nearFaces, nearCount) <= 1) {
                blockedSides++;
            }
        }

        if (blockedSides >= 5) return 1;
        double filled = 0;
        for (double row : VIEW_ROWS) {
            for (double column : VIEW_COLUMNS) {
                Vec3 ray = look.add(right.scale(column)).add(up.scale(row)).scale(reach);
                double hitAt = findFirstHit(from, ray.x, ray.y, ray.z, nearFaces, nearCount);
                double coverage = 0;
                if (hitAt <= 0.67) coverage = 1;
                else if (hitAt <= 1) coverage = 0.5;
                filled += coverage;
            }
        }
        return filled / (VIEW_ROWS.length * VIEW_COLUMNS.length);
    }

    private boolean isFaceBeyond(int coord, double middle, double maxDistance) {
        return Math.min(Math.min(corners[coord], corners[coord + 3]), Math.min(corners[coord + 6], corners[coord + 9])) > middle
                + maxDistance || Math.max(Math.max(corners[coord], corners[coord + 3]),
                Math.max(corners[coord + 6], corners[coord + 9])) < middle - maxDistance;
    }

    private double findFirstHit(Vec3 from, double dx, double dy, double dz, int[] faces, int faceCount) {
        double nearest = 2;
        for (int i = 0; i < faceCount; i++) nearest = Math.min(nearest, intersectFace(from, dx, dy, dz, faces[i]));
        return nearest;
    }

    // How far along the line it hits this face of the model, from 0 to 1. It's 2 if it misses
    private double intersectFace(Vec3 origin, double dx, double dy, double dz, int face) {
        double ux = corners[face + 3] - corners[face];
        double uy = corners[face + 4] - corners[face + 1];
        double uz = corners[face + 5] - corners[face + 2];
        double vx = corners[face + 9] - corners[face];
        double vy = corners[face + 10] - corners[face + 1];
        double vz = corners[face + 11] - corners[face + 2];
        double px = dy * vz - dz * vy, py = dz * vx - dx * vz, pz = dx * vy - dy * vx;
        double det = ux * px + uy * py + uz * pz;
        if (Math.abs(det) < 1.0E-10) return 2;
        double sx = origin.x - corners[face], sy = origin.y - corners[face + 1];
        double sz = origin.z - corners[face + 2];
        double u = (sx * px + sy * py + sz * pz) / det;
        if (u < 0 || u > 1) return 2;
        double qx = sy * uz - sz * uy, qy = sz * ux - sx * uz, qz = sx * uy - sy * ux;
        double v = (dx * qx + dy * qy + dz * qz) / det;
        if (v < 0 || v > 1) return 2;
        double t = (vx * qx + vy * qy + vz * qz) / det;
        return t <= 0 ? 2 : t;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (coordCount + 3 > corners.length) corners = Arrays.copyOf(corners, corners.length * 2);
        corners[coordCount++] = x;
        corners[coordCount++] = y;
        corners[coordCount++] = z;
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.faceU[uvCorner] = u;
        this.faceV[uvCorner] = v;
        if (++uvCorner < 4) return this;
        uvCorner = 0;
        int face = coordCount - 12;
        if (face < 0) return this;
        modelArea += areaOf(corners[face + 3] - corners[face], corners[face + 4] - corners[face + 1], corners[face + 5] - corners[face + 2],
                corners[face + 9] - corners[face], corners[face + 10] - corners[face + 1], corners[face + 11] - corners[face + 2]);
        uvArea += areaOf(this.faceU[1] - this.faceU[0], this.faceV[1] - this.faceV[0], 0, this.faceU[3] - this.faceU[0],
                this.faceV[3] - this.faceV[0], 0);
        return this;
    }

    private static double areaOf(double ax, double ay, double az, double bx, double by, double bz) {
        double x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx;
        return Math.sqrt(x * x + y * y + z * z);
    }

    @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { return this; }
    @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
}
