package dev.raiddenplus.arena;

import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.arena.TransformStreaks.*;

record FxPen(Sink sink, Vec3 cameraPos, Vec3 right, Vec3 up) {
    void drawQuad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] uv, int argb) {
        sink.quad(new double[]{a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z}, uv, argb);
    }

    void drawSprite(int cell, Vec3 pos, double halfSize, int argb) {
        Vec3 across = right.scale(halfSize);
        Vec3 upward = up.scale(halfSize);
        drawQuad(pos.subtract(across).subtract(upward), pos.add(across).subtract(upward), pos.add(across).add(upward),
                pos.subtract(across).add(upward), getFacingUv(cell), argb);
    }

    void drawStrip(Vec3 start, Vec3 sideA, Vec3 end, Vec3 sideB, float[] uv, int argb) {
        drawQuad(start.subtract(sideA), start.add(sideA), end.add(sideB), end.subtract(sideB), uv, argb);
    }

    Vec3 getSideways(Vec3 along, Vec3 toEye) {
        Vec3 side = along.cross(toEye);
        double length = side.length();
        if (length < 1e-6) return right;
        return side.scale(1 / length);
    }

    void drawHalo(Vec3 pos, double pixelSize, int radius, int[] rings, double strength) {
        for (int y = -radius; y < radius; y++) {
            int startX = -radius;
            int ring = getRing(-radius, y, radius, rings.length);
            for (int x = 1 - radius; x <= radius; x++) {
                int nextRing = x < radius ? getRing(x, y, radius, rings.length) : -2;
                if (nextRing == ring) continue;
                if (ring >= 0) {
                    Vec3 leftEdge = right.scale(startX * pixelSize);
                    Vec3 rightEdge = right.scale(x * pixelSize);
                    Vec3 bottomEdge = up.scale(y * pixelSize);
                    Vec3 topEdge = up.scale((y + 1) * pixelSize);
                    drawQuad(pos.add(leftEdge.add(bottomEdge)), pos.add(rightEdge.add(bottomEdge)), pos.add(rightEdge.add(topEdge)),
                            pos.add(leftEdge.add(topEdge)), getFacingUv(SOLID), multiplyAlpha(rings[ring], strength));
                }
                startX = x;
                ring = nextRing;
            }
        }
    }

    private static int getRing(int x, int y, int radius, int ringCount) {
        double dx = Math.abs(x + 0.5), dy = Math.abs(y + 0.5);
        double distance = Math.max(Math.max(dx, dy), (dx + dy) * 0.7);
        if (distance >= radius) return -1;
        return (int) (distance / radius * ringCount);
    }
}
