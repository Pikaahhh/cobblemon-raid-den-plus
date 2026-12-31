package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

record PlainPen(VertexConsumer buffer, Vec3 camera) {
    private static final float UV = 0.5f / 64;

    void drawQuad(double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz, int argb) {
        x -= camera.x;
        y -= camera.y;
        z -= camera.z;
        addCorner(x - ax - bx, y - ay - by, z - az - bz, argb);
        addCorner(x - ax + bx, y - ay + by, z - az + bz, argb);
        addCorner(x + ax + bx, y + ay + by, z + az + bz, argb);
        addCorner(x + ax - bx, y + ay - by, z + az - bz, argb);
    }

    void drawQuad(double x, double y, double z, Vec3 right, double halfWidth, Vec3 up, double halfHeight, int argb) {
        drawQuad(x, y, z, right.x * halfWidth, right.y * halfWidth, right.z * halfWidth, up.x * halfHeight, up.y * halfHeight,
                up.z * halfHeight, argb);
    }

    void drawSquare(Vec3 pos, Vec3 right, Vec3 up, double halfSize, int rgb, int alpha) {
        if (alpha >= 4) drawQuad(pos.x, pos.y, pos.z, right, halfSize, up, halfSize, Math.min(255, alpha) << 24 | rgb);
    }

    void drawRound(Vec3 pos, double radius, double pixelSize, Vec3 right, Vec3 up, int rgb, int alpha) {
        int rows = (int) Math.round(radius / pixelSize);
        if (alpha < 4) return;
        for (int row = -rows; row < rows; row++) {
            double heightShare = (row + 0.5) / rows;
            double offset = (row + 0.5) * pixelSize;
            double halfWidth = Math.round(Math.sqrt(1 - heightShare * heightShare) * rows) * pixelSize;
            if (halfWidth > 0) {
                drawQuad(pos.x + up.x * offset, pos.y + up.y * offset, pos.z + up.z * offset, right, halfWidth, up, pixelSize / 2,
                        Math.min(255, alpha) << 24 | rgb);
            }
        }
    }

    private void addCorner(double x, double y, double z, int argb) {
        buffer.addVertex((float) x, (float) y, (float) z).setUv(UV, UV).setColor(argb);
    }
}
