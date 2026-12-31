package dev.raiddenplus.compat;

import dev.raiddenplus.mega.TeraRim;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static dev.raiddenplus.compat.SvRaidFxRenderer.getSpreadDirection;
import static dev.raiddenplus.compat.SvRaidFxRenderer.pseudoRandom;
import static dev.raiddenplus.compat.TeraCatchPlan.*;

final class CatchCrystal {
    static final double PIXEL = BALL_RADIUS / 4;
    private static final double SKIN_PIXELS = 0.5;
    private static final double OUTLINE_WIDTH = 1.5 / 16;
    private static final double PLATE_PIXELS = 0.8;
    private static final int TEXTURE_MIDDLE = 8;
    private static final int BIT_COUNT = 30;
    private static final int BIT_FRAMES = 46;
    private static final int[][] FACE_AXES = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}, {0, 2, 1}, {1, 0, 2}, {2, 1, 0}};

    record Quad(Vec3[] corners, float[] u, float[] v, Vec3 normal, float[] textureX, float[] textureY, int side) {
        Quad(Vec3[] corners, float[] u, float[] v, Vec3 normal) {
            this(corners, u, v, normal, null, null, 0);
        }

        Quad withCorners(Vec3[] p, Vec3 n) { return new Quad(p, u, v, n, textureX, textureY, side); }
        Vec3 getMiddle() { return corners[0].add(corners[1]).add(corners[2]).add(corners[3]).scale(0.25); }
        double getWidth() { return corners[0].distanceTo(corners[3]); }
        double getHeight() { return corners[0].distanceTo(corners[1]); }
        double getLongestSide() { return Math.max(getWidth(), getHeight()); }
        double getShortestSide() { return Math.min(getWidth(), getHeight()); }

        int packTexturePos(int k) {
            if (textureX == null || textureY == null) return -1;
            return 0xFF000000 | toSixteenths(textureX[k]) << 16 | toSixteenths(textureY[k]) << 8 | side * 32;
        }

        private static int toSixteenths(float v) { return Math.clamp(Math.round(v * 16), 0, 255); }
    }

    record Tinted(Quad quad, int argb) {}

    record Layers(List<Quad> crystalQuads, List<Quad> outlineQuads, List<Tinted> glowQuads, List<Tinted> dotQuads) {
        Layers() { this(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()); }
    }

    private record Part(boolean isInner, boolean isSmall, boolean isCovered, int side, float[] textureX, float[] textureY) {
        boolean isOutside() { return !isSmall && !isCovered; }
    }

    static final class Shape {
        private final List<Part> parts = new ArrayList<>();
        private float bitU, bitV;

        Shape(List<Quad> ball, Vec3 front) {
            Vec3 middle = Vec3.ZERO;
            int bigQuads = 0;
            for (Quad quad : ball) {
                if (quad.getShortestSide() < 7 * PIXEL) continue;
                middle = middle.add(quad.getMiddle());
                bigQuads++;
            }

            middle = bigQuads == 0 ? ball.getFirst().getMiddle() : middle.scale(1.0 / bigQuads);
            for (int i = 0; i < ball.size(); i++) {
                Quad quad = ball.get(i);
                Vec3 offset = quad.getMiddle().subtract(middle).scale(1 / PIXEL);
                boolean isInner = quad.getShortestSide() > 7 * PIXEL && offset.length() < 1.5;
                boolean isSmall = quad.getLongestSide() < 5 * PIXEL;
                boolean isCovered = isCovered(ball, quad);
                int side;
                if (isSmall && !isCovered) side = 6 + i % 2;
                else side = getSide(quad.normal, front);
                double halfWidth = Math.round(quad.getWidth() / PIXEL) / 2.0;
                double halfHeight = Math.round(quad.getHeight() / PIXEL) / 2.0;
                double x = TEXTURE_MIDDLE + Math.round(offset.dot(quad.corners[3].subtract(quad.corners[0]).normalize()) * 2) / 2.0;
                double y = TEXTURE_MIDDLE + Math.round(offset.dot(quad.corners[1].subtract(quad.corners[0]).normalize()) * 2) / 2.0;
                parts.add(new Part(isInner, isSmall, isCovered, side,
                        new float[]{(float) (x - halfWidth), (float) (x - halfWidth), (float) (x + halfWidth), (float) (x + halfWidth)},
                        new float[]{(float) (y - halfHeight), (float) (y + halfHeight), (float) (y + halfHeight),
                        (float) (y - halfHeight)}));
                if (side == 0 && !isInner && isCovered) {
                    bitU = (quad.u[0] + quad.u[2]) / 2;
                    bitV = (quad.v[0] + quad.v[2]) / 2;
                }
            }
        }

        private static int getSide(Vec3 normal, Vec3 front) {
            if (Math.abs(normal.y) > 0.7) {
                return normal.y > 0 ? 0 : 1;
            }
            if (Math.abs(normal.dot(front)) > 0.7) {
                return normal.dot(front) > 0 ? 2 : 3;
            }
            return normal.cross(front).y > 0 ? 4 : 5;
        }

        private static boolean isCovered(List<Quad> quads, Quad quad) {
            double size = quad.getWidth() * quad.getHeight();
            for (Quad other : quads) {
                if (other == quad || other.normal.dot(quad.normal) < 0.99 || other.getWidth() * other.getHeight() <= size) continue;
                Vec3 offset = quad.getMiddle().subtract(other.getMiddle());
                double depth = -offset.dot(quad.normal);
                if (depth < -0.1 * PIXEL || depth > 2.5 * PIXEL) continue;
                Vec3 across = other.corners[3].subtract(other.corners[0]).normalize();
                Vec3 down = other.corners[1].subtract(other.corners[0]).normalize();
                if (Math.abs(offset.dot(across)) < other.getWidth() / 2 - 0.5 * PIXEL
                        && Math.abs(offset.dot(down)) < other.getHeight() / 2 - 0.5 * PIXEL) {
                    return true;
                }
            }
            return false;
        }
    }

    static void draw(TeraCatchPlan plan, double frame, Shape shape, List<Quad> ball, List<Quad> brokenBall, Vec3 camera, int teraColour,
            Layers layers) {
        drawBits(plan, frame, shape, camera, layers);
        if (frame < GATHER_START) return;

        if (frame >= CRYSTAL_BURSTS) {
            drawPlates(shape, createSkin(shape, brokenBall), frame - CRYSTAL_BURSTS, plan.getLandingPos().y, layers);
            drawChunks(shape, plan.getBall(CRYSTAL_BURSTS).pos(), plan.getForward(), frame - CRYSTAL_BURSTS,
                    plan.getLandingPos().y, layers);
            return;
        }

        if (ball.size() != shape.parts.size()) return;
        Quad[] skin = createSkin(shape, ball);
        if (frame < CRYSTAL_START) {
            drawGrowing(shape, skin, frame, teraColour, layers);
            return;
        }
        for (Quad quad : skin) {
            if (quad == null) continue;
            layers.crystalQuads.add(quad);
            addOutline(quad, camera, getSwell(frame), layers);
        }
        drawGlint(shape, skin, progress(frame, HOVER_START + 8, HOVER_START + 22), layers);
    }

    private static Quad[] createSkin(Shape shape, List<Quad> ball) {
        Quad[] skinQuads = new Quad[ball.size()];
        for (int i = 0; i < skinQuads.length; i++) {
            Part part = shape.parts.get(i);
            if (part.isInner) continue;
            // Each one is a tiny bit bigger than the last or they'd flicker where they overlap
            Quad quad = enlarge(ball.get(i), (SKIN_PIXELS + 0.0015 * i) * PIXEL);
            skinQuads[i] = new Quad(quad.corners, quad.u, quad.v, quad.normal, part.textureX, part.textureY, part.side);
        }
        return skinQuads;
    }

    private static Quad enlarge(Quad quad, double amount) {
        Vec3[] corners = new Vec3[4];
        for (int k = 0; k < 4; k++) {
            Vec3 firstEdge = quad.corners[k].subtract(quad.corners[(k + 1) % 4]);
            Vec3 secondEdge = quad.corners[k].subtract(quad.corners[(k + 3) % 4]);
            corners[k] = quad.corners[k].add(quad.normal.scale(amount)).add(firstEdge.normalize().scale(amount))
                    .add(secondEdge.normalize().scale(amount));
        }
        return quad.withCorners(corners, quad.normal);
    }

    private static Vec3[] shiftCorners(Vec3[] corners, Vec3 offset) {
        return new Vec3[]{corners[0].add(offset), corners[1].add(offset), corners[2].add(offset), corners[3].add(offset)};
    }

    private static Quad cutPart(Quad quad, double... bounds) {
        Vec3[] corners = new Vec3[4];
        float[][] textures = new float[4][4];
        for (int k = 0; k < 4; k++) {
            double partX = bounds[k < 2 ? 0 : 1];
            double partY = bounds[k == 1 || k == 2 ? 3 : 2];
            corners[k] = quad.corners[0].scale((1 - partX) * (1 - partY)).add(quad.corners[1].scale((1 - partX) * partY))
                    .add(quad.corners[2].scale(partX * partY)).add(quad.corners[3].scale(partX * (1 - partY)));
            float[][] oldTextures = {quad.u, quad.v, quad.textureX, quad.textureY};
            for (int j = 0; j < 4; j++) {
                textures[j][k] = (float) (oldTextures[j][0] + (oldTextures[j][3] - oldTextures[j][0]) * partX
                        + (oldTextures[j][1] - oldTextures[j][0]) * partY);
            }
        }
        return new Quad(corners, textures[0], textures[1], quad.normal, textures[2], textures[3], quad.side);
    }

    private static void forEachPixel(Quad quad, Consumer<Quad> action) {
        int across = Math.max(1, Math.round(Math.abs(quad.textureX[3] - quad.textureX[0])));
        int down = Math.max(1, Math.round(Math.abs(quad.textureY[1] - quad.textureY[0])));
        for (int x = 0; x < across; x++) {
            for (int y = 0; y < down; y++) {
                action.accept(cutPart(quad, x / (double) across, (x + 1.0) / across, y / (double) down, (y + 1.0) / down));
            }
        }
    }

    private static double getPixel(float[] textureEdges) {
        return Math.floor((textureEdges[0] + textureEdges[2]) / 2);
    }

    private static Tinted createDot(Quad quad, int argb) {
        return new Tinted(quad.withCorners(shiftCorners(quad.corners, quad.normal.scale(0.06 * PIXEL)), quad.normal), argb);
    }

    private static void addOutline(Quad quad, Vec3 camera, double swelling, Layers layers) {
        Vec3 fromCamera = quad.getMiddle().subtract(camera);
        if (quad.normal.dot(fromCamera) <= 0) return;
        double width = Math.max(TeraRim.WIDTH * OUTLINE_WIDTH, TeraRim.WIDTH_PER_DISTANCE * fromCamera.length());
        layers.outlineQuads.add(enlarge(quad, width));
        for (int i = 0; i < TeraRim.HALO_SCALES.length; i++) {
            int brightness = (int) Math.min(255, TeraRim.HALO_BRIGHTNESS[i] * (1 + 1.3 * swelling));
            layers.glowQuads.add(new Tinted(enlarge(quad, width * TeraRim.HALO_SCALES[i] * (1 + 0.15 * swelling)),
                    0xFF000000 | brightness * 0x10101));
        }
    }

    private static void drawGrowing(Shape shape, Quad[] skin, double frame, int teraColour, Layers layers) {
        double grownPart = 0.16 * progress(frame, GATHER_START, GALAXY_START) + 0.64 * progress(frame, GALAXY_START, LIGHT_START)
                + 0.2 * progress(frame, LIGHT_START, LIGHT_START + 12);
        int newColour = TeraCatchFx.mix(teraColour, 0xFFFFFF, 0.75) | 0xFF000000;
        for (int i = 0; i < skin.length; i++) {
            if (skin[i] == null) continue;
            Part part = shape.parts.get(i);
            int side = part.isSmall ? 2 : part.side;
            forEachPixel(skin[i], pixel -> {
                int pixelX = (int) getPixel(pixel.textureX);
                int pixelY = (int) getPixel(pixel.textureY);
                double appearsAt = 0.92 * pseudoRandom((pixelX + pixelY / 2 % 2) / 2 + 9 * (pixelY / 2), 60 + side)
                        + 0.08 * pseudoRandom(pixelX + 17 * pixelY, 68 + side);
                if (appearsAt > grownPart) return;
                layers.crystalQuads.add(pixel);
                if (part.isOutside() && appearsAt > grownPart - 0.022) layers.dotQuads.add(createDot(pixel, newColour));
            });
        }
    }

    private static void drawBits(TeraCatchPlan plan, double frame, Shape shape, Vec3 camera, Layers layers) {
        if (frame < FLIGHT_START || frame >= LIGHT_START + 12) return;
        Vec3[] disc = plan.getGalaxyAxes();
        Vec3 ball = plan.getBall(frame).pos();
        for (int i = 0; i < BIT_COUNT; i++) {
            double progress = 1 - (GATHER_START + 6 + 9.6 * i - frame) / (BIT_FRAMES * (i < 8 ? 0.75 : 1.35));
            if (progress <= 0 || progress >= 1) continue;
            double radius = 0.2 + (i < 8 ? 1.1 : 2.3) * (1 - progress) * (1 - 0.3 * progress);
            double angle = i * 2.39996 - 2.6 * progress;
            Vec3 pos = ball.add(disc[0].scale(Math.cos(angle) * radius)).add(disc[1].scale(Math.sin(angle) * radius))
                    .add(disc[2].scale((pseudoRandom(i, 80) - 0.5) * 0.9 * radius));
            if (pos.distanceTo(camera) < 0.85 * ball.distanceTo(camera)) continue;
            addBit(shape, pos, disc[1], i, frame * 0.09 + i,
                    (1.7 + 1.3 * pseudoRandom(i, 81)) * Math.min(1, progress * 5) * (1 - 0.3 * progress), layers);
        }
    }

    private static void addBit(Shape shape, Vec3 pos, Vec3 forward, int seed, double turn, double size, Layers layers) {
        Vec3 axis = new Vec3(pseudoRandom(seed, 83) - 0.5, 0.6, pseudoRandom(seed, 84) - 0.5).normalize();
        Vec3 x = rotateAround(forward, axis, turn);
        Vec3 y = rotateAround(forward.cross(UP).normalize(), axis, turn);
        Vec3[] axes = {x, y, x.cross(y)};
        double stretchY = seed % 3 == 1 ? 1.7 : 1;
        double stretchZ = seed % 3 == 2 ? 0.6 : 1;
        double[] halfSizes = {1, stretchY, stretchZ};
        for (int k = 0; k < 3; k++) halfSizes[k] *= size * PIXEL / 2;
        float[] u = {shape.bitU, shape.bitU, shape.bitU, shape.bitU};
        float[] v = {shape.bitV, shape.bitV, shape.bitV, shape.bitV};
        for (int k = 0; k < 6; k++) {
            int[] axisOrder = FACE_AXES[k];
            Vec3 normal = axes[axisOrder[0]].scale(k < 3 ? 1 : -1);
            Vec3 edgeX = axes[axisOrder[1]].scale(halfSizes[axisOrder[1]]);
            Vec3 edgeY = axes[axisOrder[2]].scale(halfSizes[axisOrder[2]]);
            Vec3 centre = pos.add(normal.scale(halfSizes[axisOrder[0]]));
            float textureX = 3 + (seed * 5 + k) % 8, textureY = 3 + (seed * 3 + k * 2) % 8;
            layers.crystalQuads.add(new Quad(new Vec3[]{centre.subtract(edgeX).add(edgeY), centre.subtract(edgeX).subtract(edgeY),
                    centre.add(edgeX).subtract(edgeY), centre.add(edgeX).add(edgeY)}, u, v, normal,
                    new float[]{textureX, textureX, textureX + 3, textureX + 3},
                    new float[]{textureY, textureY + 3, textureY + 3, textureY}, k));
        }
    }

    private static void drawGlint(Shape shape, Quad[] skin, double progress, Layers layers) {
        if (progress <= 0 || progress >= 1) return;
        double glintPos = Math.floor(-7 + 15 * progress);
        for (int i = 0; i < skin.length; i++) {
            Quad quad = skin[i];
            if (quad == null || !shape.parts.get(i).isOutside() || quad.side == 1) continue;
            forEachPixel(quad, pixel -> {
                double slant = Math.floor((getPixel(pixel.textureX) - TEXTURE_MIDDLE) * 0.5)
                        + (quad.side == 0 ? -5 : getPixel(pixel.textureY) - TEXTURE_MIDDLE + 1);
                if (slant >= glintPos && slant < glintPos + 2) layers.dotQuads.add(createDot(pixel, 0xFFFFFFFF));
            });
        }
    }

    private static void drawChunks(Shape shape, Vec3 middle, Vec3 forward, double age, double floor, Layers layers) {
        double remaining = 1 - progress(age, 62, 118);
        double seconds = age / 60;
        if (remaining <= 0) return;
        for (int i = 0; i < 30; i++) {
            Vec3 direction = getSpreadDirection((i * 13) % 30, 30);
            double distance = (0.9 + 3.4 * pseudoRandom(i, 76)) * (1 - Math.exp(-age / 17));
            double y = middle.y + (direction.y + 0.25) * distance - 1.1 * seconds * seconds;
            Vec3 pos = new Vec3(middle.x + direction.x * distance, Math.max(floor + 0.05, y), middle.z + direction.z * distance);
            addBit(shape, pos, forward, i, i + (1 - Math.exp(-age / 40)) * (6 + 6 * pseudoRandom(i, 78)),
                    (1.6 + 3.2 * Math.pow(pseudoRandom(i, 77), 2)) * remaining, layers);
        }
    }

    private static void drawPlates(Shape shape, Quad[] skin, double age, double floor, Layers layers) {
        double remaining = 1 - progress(age, 20, 32);
        if (remaining <= 0 || skin.length != shape.parts.size()) return;

        Vec3 middle = Vec3.ZERO;
        int sides = 0;
        for (int i = 0; i < skin.length; i++) {
            if (skin[i] == null || !shape.parts.get(i).isOutside() || skin[i].side > 1) continue;
            middle = middle.add(skin[i].getMiddle());
            sides++;
        }

        middle = middle.scale(1.0 / Math.max(1, sides));
        int plateIndex = 0;
        for (int i = 0; i < skin.length; i++) {
            Quad quad = skin[i];
            if (quad == null || !shape.parts.get(i).isOutside() || quad.side == 1 || quad.getLongestSide() < 7 * PIXEL) continue;
            boolean isSquare = quad.getShortestSide() > 7 * PIXEL;
            List<Quad> stackedQuads = new ArrayList<>();
            for (Quad other : skin) {
                if (other != null && other.normal.dot(quad.normal) > 0.99 && other.getWidth() > 0.8 * quad.getWidth()
                        && other.getHeight() > 0.8 * quad.getHeight() && other.getMiddle().distanceTo(quad.getMiddle()) < 1.5 * PIXEL) {
                    stackedQuads.add(other);
                }
            }
            for (int piece = 0; piece < (isSquare ? 4 : 2); piece++, plateIndex++) {
                if (plateIndex % 4 == 3) continue;
                double split = plateIndex % 3 == 0 ? 0.375 : 0.625;
                double shortSplit = isSquare ? 0.5 : 1;
                double[] longSide = (piece & 1) == 0 ? new double[]{0, split} : new double[]{split, 1};
                double[] shortSide = piece < 2 ? new double[]{0, shortSplit} : new double[]{shortSplit, 1};
                double[] bounds;
                if (quad.getWidth() >= quad.getHeight()) bounds = new double[]{longSide[0], longSide[1], shortSide[0], shortSide[1]};
                else bounds = new double[]{shortSide[0], shortSide[1], longSide[0], longSide[1]};
                drawPlate(stackedQuads, bounds, middle, age / 60, remaining, floor, plateIndex, layers);
            }
        }
    }

    private static void drawPlate(List<Quad> stackedQuads, double[] bounds, Vec3 middle, double seconds, double remaining, double floor,
            int seed, Layers layers) {
        Quad bottomQuad = stackedQuads.getFirst();
        for (Quad quad : stackedQuads) if (quad.getMiddle().subtract(bottomQuad.getMiddle()).dot(quad.normal) < 0) bottomQuad = quad;
        Quad front = cutPart(bottomQuad, bounds);
        Vec3 startPos = front.getMiddle();
        Vec3 direction = startPos.subtract(middle).normalize();
        double distance = (1.1 + 0.7 * pseudoRandom(seed, 71)) * (1 - Math.exp(-4 * seconds)) / 4 * 1.6;
        double y = startPos.y + direction.y * distance + (0.5 + 0.8 * pseudoRandom(seed, 72)) * seconds - 4.5 * seconds * seconds;
        Vec3 currentPos = new Vec3(startPos.x + direction.x * distance, Math.max(floor + 0.02, y), startPos.z + direction.z * distance);
        Vec3 axis = new Vec3(pseudoRandom(seed, 73) - 0.5, 0.4, pseudoRandom(seed, 74) - 0.5).normalize();
        int side = seed % 2 == 0 ? 1 : -1;
        double spinSeconds = y < floor + 0.02 ? Math.min(seconds, 0.3) : seconds;
        double angle = side * (5 + 5 * pseudoRandom(seed, 75)) * spinSeconds;

        UnaryOperator<Quad> moveQuad = quad -> {
            Vec3[] corners = new Vec3[4];
            for (int k = 0; k < 4; k++) {
                corners[k] = currentPos.add(rotateAround(quad.corners[k].subtract(startPos), axis, angle).scale(remaining));
            }
            return quad.withCorners(corners, rotateAround(quad.normal, axis, angle));
        };
        for (Quad quad : stackedQuads) layers.crystalQuads.add(moveQuad.apply(cutPart(quad, bounds)));
        Vec3[] corners = front.corners;
        Vec3[] backCorners = shiftCorners(corners, front.normal.scale(-PLATE_PIXELS * PIXEL));
        layers.crystalQuads.add(moveQuad.apply(createStrip(front, new Vec3[]{backCorners[0], backCorners[3], backCorners[2], backCorners[1]},
                new int[]{0, 3, 2, 1}, front.normal.scale(-1), 0)));
        for (int k = 0; k < 4; k++) {
            int j = (k + 1) % 4;
            Vec3 sideNormal = corners[j].subtract(corners[k]).normalize().cross(front.normal);
            layers.crystalQuads.add(moveQuad.apply(createStrip(front, new Vec3[]{corners[j], corners[k], backCorners[k], backCorners[j]},
                    new int[]{j, k, k, j}, sideNormal, 0.25f)));
        }
    }

    private static Quad createStrip(Quad front, Vec3[] corners, int[] textureCorners, Vec3 normal, float inset) {
        float[][] oldTextures = {front.u, front.v, front.textureX, front.textureY};
        float[][] textures = new float[4][4];
        for (int a = 0; a < 4; a++) {
            for (int k = 0; k < 4; k++) {
                textures[a][k] = oldTextures[a][textureCorners[k]]
                        + (k < 2 ? 0 : inset) * ((oldTextures[a][0] + oldTextures[a][2]) / 2 - oldTextures[a][textureCorners[k]]);
            }
        }
        return new Quad(corners, textures[0], textures[1], normal, textures[2], textures[3], front.side);
    }

    private static Vec3 rotateAround(Vec3 vector, Vec3 axis, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return vector.scale(cos).add(axis.cross(vector).scale(sin)).add(axis.scale(axis.dot(vector) * (1 - cos)));
    }
}
