package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

final class MaxMoveKit {
    static final int KIT_TOP = 120 * CELL_SIZE;
    static final int HEAT_FLOOR = 0;
    static final int FLOW_FLOOR = 1;
    private static final int RINGS_TOP = KIT_TOP;
    private static final int FLOORS_TOP = KIT_TOP + 256;
    private static final int AURA_TOP = KIT_TOP + 768;
    private static final int WHIRL_TOP = KIT_TOP + 896;
    private static final int CORONA_TOP = KIT_TOP + 1024;
    private static final double[][] RING_RADIUS_KEYS = {{0, 0.086}, {0.11, 0.35}, {0.24, 0.61}, {0.44, 0.85}, {0.70, 1.0}, {1, 1.19}};
    private static final double SHOCK_SECONDS = 1.5;
    private static final double RING_SECONDS = 140 / 60.0;

    // The colours of a ring as it spreads out. Each key is how far through it is, then the colour
    record Rings(double[][] bodyKeys, double[][] lightKeys) {}

    private MaxMoveKit() {}

    static void drawShock(Scene scene, Painter painter, double since, double reach, int flashColour, int fleckCell, int fleckColour) {
        drawShock(scene, painter, since, reach, flashColour, fleckCell, fleckColour, null);
    }

    static void drawShock(Scene scene, Painter painter, double since, double reach, int flashColour, int fleckCell, int fleckColour,
            Rings rings) {
        if (!scene.isHit || since < 0 || since > SHOCK_SECONDS) return;

        double opacity = toQuarters(1 - smooth((since - SHOCK_SECONDS + 0.35) / 0.35));
        for (Body body : scene.getStruck()) {
            double targetSize = scene.getTargetSize(body);
            double shockRadius = targetSize * (reach + 0.6);
            double flashStrength = getFlashStrength(since, 0.08, 0.3);
            double[] groundPos = body.feet(0.02, targetSize * 0.002);
            double[] flashPos = painter.getPosInFront(body, 0.4);
            if (flashStrength > 0) {
                double sizeRatio = painter.getSizeRatio(body.atHeight(0.4), flashPos);
                painter.drawLight(flashPos, painter.limitGlowSize(flashPos, targetSize * (0.7 + 0.5 * smooth(since / 0.2)) * sizeRatio),
                        flashColour, flashStrength * 0.8);
                drawCorona(painter, flashPos, painter.limitGlowSize(flashPos, targetSize * (0.6 + 1.4 * easeOut(since / 0.3)) * sizeRatio),
                        since, argb(flashColour, toQuarters(flashStrength) * painter.getNearFade(flashPos)));
            }
            if (rings != null) {
                for (int i = 0; i < 3; i++) {
                    drawWave(painter, groundPos, shockRadius, since - 15 / 60.0 * i, rings, i * 1.9 + scene.hash(0, 40 + i), opacity);
                }
            }
            for (int i = 0; i < 22; i++) {
                double born = 0.5 * scene.hash(61, i);
                double age = (since - born) / 0.7;
                if (age < 0 || age >= 1) continue;
                double distance = shockRadius * interpolateKeys(RING_RADIUS_KEYS, born / RING_SECONDS + 0.08) * (0.9 + 0.35 * age);
                double hopHeight = targetSize * (0.25 + 0.6 * scene.hash(63, i)) * 4 * age * (1 - age);
                double halfSize = targetSize * 0.085 * (3 - Math.floor(age * 3)) / 3 * (0.8 + 0.5 * scene.hash(65, i));
                painter.phase = scene.hash(64, i);
                painter.drawTurned(fleckCell, pointAround(groundPos, scene.getSliceAngle(i, 1, 62, 22), distance,
                        groundPos[1] + targetSize * 0.06 + hopHeight), halfSize, Math.floor(age * 4 + 8 * scene.hash(66, i)) * Math.PI / 4,
                        argb(fleckColour, opacity), false);
            }
            painter.phase = 0;
        }
    }

    static void drawWave(Painter painter, double[] groundPos, double shockRadius, double since, Rings rings, double turn, double opacity) {
        double progress = since / RING_SECONDS;
        double openness = Math.min(1, progress / 0.70);
        if (progress < 0 || progress >= 1) return;

        double radius = shockRadius * interpolateKeys(RING_RADIUS_KEYS, progress);
        double thickness = Math.min(0.42, shockRadius * 0.145 / Math.max(1e-6, radius));
        double height = radius * thickness * (0.80 - 0.30 * openness);
        double[][] profile = {{1 - thickness, 1}, {1 - thickness * 0.42, 0.70}, {1, 0}};
        int textureY = RINGS_TOP + 32 * (int) (Math.min(0.999, openness) * 8);
        int bodyColour = getKeyedColour(rings.bodyKeys, progress);
        int lightColour = getKeyedColour(rings.lightKeys, progress);
        int combinedColour = 0;
        for (int bits = 16; bits >= 0; bits -= 8) {
            combinedColour |= Math.min(255, (bodyColour >> bits & 255) + (lightColour >> bits & 255)) << bits;
        }
        turn -= Math.floor(openness * 60) * Math.PI / 256;
        drawCurvedWall(painter, profile, groundPos, radius, height, turn, textureY, 16, 32, 1, argb(bodyColour, opacity));
        drawCurvedWall(painter, profile, groundPos, radius, height, turn, textureY + 16, 16, 32, 1,
                argb(mixRgb(combinedColour, WHITE, 0.2), opacity * toQuarters(1.6 - 0.8 * openness)));
    }

    static int getKeyedColour(double[][] keys, double progress) {
        progress = Math.floor(progress * 16) / 16;
        if (progress <= keys[0][0]) return (int) keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            if (progress <= keys[i][0]) {
                return mixRgb((int) keys[i - 1][1], (int) keys[i][1], (progress - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
            }
        }
        return (int) keys[keys.length - 1][1];
    }

    static void drawWindUp(Scene scene, Painter painter, double t, double start, double end, int floorKind, int bodyColour, int lightColour,
            boolean lightsFront, double flameHeight) {
        if (t < start || t >= end + 0.35) return;

        Body user = scene.user;
        double userSize = scene.getUserSize();
        double waistRadius = getWaistRadius(scene);
        double fadeIn = smooth((t - start) / 0.25);
        double fadeOut = toQuarters(1 - smooth((t - end) / 0.35));
        double[] groundPos = user.feet(0.02);
        double flicker = 0;
        if (t - start > 0.5) flicker = 0.06 * Math.sin(t * 9);
        double burnProgress;
        if (t < end) burnProgress = Math.min(0.42, 0.06 + 0.72 * (t - start)) + flicker;
        else burnProgress = 0.45 + 0.5 * (t - end) / 0.35;
        drawGlowingFloor(painter, groundPos, (waistRadius + userSize * 0.55) * (0.55 + 0.45 * fadeIn), 0.2, floorKind, burnProgress,
                bodyColour, lightColour, fadeOut);
        for (int i = 0; i < 3; i++) {
            double cycle = (t - start) / 0.75 - i / 3.0;
            double progress = fraction(cycle);
            if (cycle < 0 || t - progress * 0.75 > end) continue;
            double radius = (waistRadius * 1.15 + userSize * 0.12) * (1.15 - 0.25 * progress);
            double opacity = toQuarters(1.2 - progress) * fadeOut;
            double turn = -Math.floor(t * 30) * 2 * Math.PI / 64 + i * 2.1;
            double[] ringPos = add(groundPos, up(user.height() * 0.75 * progress));
            int textureY = WHIRL_TOP + 32 * (int) (progress * 4);
            double[][] profile = {{1.04, 1}, {1, 0}};
            drawCurvedWall(painter, profile, ringPos, radius, userSize * 0.17, turn, textureY, 16, 32, 1, argb(bodyColour, opacity));
            drawCurvedWall(painter, profile, ringPos, radius, userSize * 0.17, turn, textureY + 16, 16, 32, 1, argb(lightColour, opacity));
        }

        drawFlames(scene, painter, t, start, end, bodyColour, lightColour, 14, flameHeight, 71);
        drawRising(scene, painter, groundPos, waistRadius * 1.2, user.height(), 12, 0.6, t, start, end - 0.2, SPARK, userSize * 0.035,
                new int[]{lightColour, WHITE}, 73);
        if (!lightsFront || t >= end) return;
        double[] startPos = scene.getMoveStart(0.12);
        double pulse = fraction((t - start) / 0.4);
        drawCorona(painter, startPos, painter.limitGlowSize(startPos, userSize * (0.50 - 0.28 * easeOut(pulse))), t,
                argb(lightColour, toQuarters(0.25 + pulse) * fadeIn * painter.getNearFade(startPos)));
        painter.drawGlow(startPos, userSize * 0.16 * fadeIn, lightColour, 0.6);
    }

    static double getWaistRadius(Scene scene) {
        return Math.max(scene.user.width() * 0.5, Math.min(scene.user.getHalfWidth(), scene.getUserSize() * 0.6));
    }

    static void drawFlames(Scene scene, Painter painter, double t, double start, double end, int bodyColour, int lightColour, int count,
            double heightScale, long salt) {
        double userSize = scene.getUserSize();
        double radius = getWaistRadius(scene) * 1.08 + userSize * 0.04;
        for (int i = 0; i < count; i++) {
            double cycle = (t - start) / 0.55 - scene.hash(salt, i);
            double progress = fraction(cycle);
            if (cycle < 0 || t - progress * 0.55 > end) continue;
            long flameId = (long) Math.floor(cycle) * 64 + i;
            double height = userSize * (0.55 + 0.35 * scene.hash(salt + 2, flameId)) * heightScale * (0.7 + 0.3 * easeOut(progress * 2));
            drawFlame(painter, scene.user.pointAround(scene.getSliceAngle(i, 0.8, salt + 1, flameId, count), radius,
                    scene.user.y() + userSize * 0.25 * progress), height * 0.32, height, (int) (progress * 8), bodyColour, lightColour);
        }
    }

    private static void drawFlame(Painter painter, double[] base, double halfWidth, double height, int frame, int bodyColour,
            int lightColour) {
        double dx = painter.cameraPos[0] - base[0], dz = painter.cameraPos[2] - base[2];
        double distance = Math.sqrt(dx * dx + dz * dz);
        double offsetX = (distance < 1e-6 ? painter.right[0] : dz / distance) * halfWidth;
        double offsetZ = (distance < 1e-6 ? painter.right[2] : -dx / distance) * halfWidth;
        double x0 = base[0] - offsetX;
        double x1 = base[0] + offsetX;
        double z0 = base[2] - offsetZ;
        double z1 = base[2] + offsetZ;
        double y = base[1];
        double top = y + height;
        double[] corners = {x0, y, z0, x1, y, z1, x1, top, z1, x0, top, z0};
        double nearFade = toQuarters(painter.getNearFade(add(base, up(height / 2))));
        painter.drawAtlasPart(corners, 32 * frame, AURA_TOP, 32 * frame + 32, AURA_TOP + 64, argb(bodyColour, nearFade), false);
        painter.drawAtlasPart(corners, 32 * frame, AURA_TOP + 64, 32 * frame + 32, AURA_TOP + 128, argb(lightColour, nearFade), false);
    }

    static void drawCorona(Painter painter, double[] pos, double halfSize, double seconds, int argb) {
        int step = (int) Math.floor(seconds * 14);
        drawSquare(painter, pos, halfSize, step * 0.19, 64 * Math.floorMod(step, 4), CORONA_TOP, 64, argb, true);
    }

    static void drawSquare(Painter painter, double[] pos, double halfSize, double angle, int x, int y, int pictureSize, double opacity) {
        drawSquare(painter, pos, halfSize, angle, x, y, pictureSize, white(opacity), false);
    }

    static void drawSquare(Painter painter, double[] pos, double halfSize, double angle, int x, int y, int pictureSize, int argb,
            boolean isGlowing) {
        if (halfSize <= 0) return;
        double cos = Math.cos(angle) * halfSize, sin = Math.sin(angle) * halfSize;
        double[] corners = new double[12];
        for (int corner = 0; corner < 4; corner++) {
            int i = corner == 1 || corner == 2 ? 1 : -1;
            int j = corner >= 2 ? 1 : -1;
            System.arraycopy(add(add(pos, mul(painter.right, cos * i - sin * j)), mul(painter.up, sin * i + cos * j)), 0, corners,
                    corner * 3, 3);
        }
        painter.drawAtlasPart(corners, x, y, x + pictureSize, y + pictureSize, argb, isGlowing);
    }

    // The picture is only a quarter of the floor so it gets drawn four times
    static void drawGlowingFloor(Painter painter, double[] pos, double halfSize, double turn, int floorKind, double burnProgress,
            int bodyColour, int lightColour, double opacity) {
        if (halfSize <= 0 || opacity <= 0) return;
        int frame = (int) (Math.min(0.999, Math.max(0, burnProgress)) * 8);
        int textureY = FLOORS_TOP + 256 * floorKind + 128 * (frame / 4);
        for (int quarterIndex = 0; quarterIndex < 4; quarterIndex++) {
            drawPatch(painter, pos, halfSize, turn + quarterIndex * Math.PI / 2, 64 * (frame % 4), textureY, 64, 0, 4,
                    argb(bodyColour, opacity));
        }
        for (int quarterIndex = 0; quarterIndex < 4; quarterIndex++) {
            drawPatch(painter, pos, halfSize, turn + quarterIndex * Math.PI / 2, 64 * (frame % 4), textureY + 64, 64, 0, 4,
                    argb(lightColour, opacity));
        }
    }

    // Draws a mark on the floor. There's two 128 pixel frames in a row
    static void drawMark(Painter painter, double[] pos, double halfSize, double turn, int textureY, int frame, double opacity) {
        if (halfSize > 0) {
            drawPatch(painter, pos, halfSize, turn, 128 * (frame % 2), textureY + 128 * (frame / 2), 128, -1, 8, white(opacity));
        }
    }

    // Draws a flat picture on the floor. from is -1 for the whole picture and 0 for just one quarter
    private static void drawPatch(Painter painter, double[] pos, double halfSize, double turn, int x, int y, int pictureSize, double from,
            int parts, int argb) {
        double cos = Math.cos(turn) * halfSize, sin = Math.sin(turn) * halfSize;
        double partSize = (1 - from) / parts;
        double partPixels = (double) pictureSize / parts;
        drawGrid(painter, parts, parts, (i, j) -> {
            double u = from + partSize * i, v = from + partSize * j;
            return new double[]{pos[0] + u * cos - v * sin, pos[1], pos[2] + u * sin + v * cos};
        }, x, y, partPixels, partPixels, argb, false, (i, j, q) -> 1);
    }

    static void drawShockField(Painter painter, Body body, double targetSize, double progress, int x, int y, int wallY, int frames,
            double wallHeight) {
        double opacity = toQuarters((1.2 - progress) / 0.3);
        double widthScale = Math.max(1, body.width() * 0.55 / (targetSize * 0.5));
        if (progress < 0 || opacity <= 0) return;
        double halfSize = targetSize * widthScale * (1.3 + 3.9 * easeOut(progress / 0.6));
        double wallRadius = targetSize * widthScale * (0.9 + 3.3 * easeOut(progress / 0.9));
        drawFlat(painter, body.feet(0.03), halfSize, 0.9, x, y, 128, opacity);
        drawFlat(painter, body.feet(0.03, 0.014 + targetSize * 0.0015), halfSize * 0.6, 2.8, x, y, 128, opacity);
        drawWall(painter, body.feet(0.03), new double[][]{{wallRadius * 1.14, targetSize * wallHeight * (1 - 0.45 * Math.min(1, progress))},
                {wallRadius, 0}}, 1.3, wallY + 32 * Math.min(frames - 1, (int) (progress / 1.1 * frames)), 32, opacity);
    }

    static int getStep(double[] stepStarts, double since) {
        int frame = 0;
        while (frame + 1 < stepStarts.length && since >= stepStarts[frame + 1]) frame++;
        return frame;
    }

    static void drawRays(Scene scene, Painter painter, double[] from, double targetSize, double since, double opacity, double lowestPitch,
            double pitchSpan, int highlightEvery, int highlightColour, int colour, long salt) {
        if (opacity <= 0) return;
        for (int i = 0; i < 10; i++) {
            double rayLength = targetSize * (2.0 + 1.5 * scene.hash(salt + 2, i));
            double travelled = easeOut(since / 0.2);
            double[] direction = getDirection(scene.getSliceAngle(i, 1, salt, 10),
                    Math.toRadians(lowestPitch + pitchSpan * scene.hash(salt + 1, i)));
            painter.drawRibbon(STREAK, add(from, mul(direction, targetSize * 0.3 + rayLength * 0.4 * travelled)),
                    add(from, mul(direction, targetSize * 0.3 + rayLength * travelled)), targetSize * 0.06,
                    argb(i % highlightEvery == 0 ? highlightColour : colour, 0.85 * opacity), true);
        }
    }

    static void drawCrackle(Scene scene, Painter painter, Body body, double t, int count, double halfWidth, double opacity, long salt,
            int highlightColour, int colour) {
        if (opacity <= 0) return;
        double bodySize = Math.max(1, body.height());
        for (int i = 0; i < count; i++) {
            long boltId = (int) Math.floor(t / 0.07) * 31L + i;
            double[] from = body.pointAround(scene.randomAngle(salt, boltId), body.width() * 0.5 + 0.06 * bodySize,
                    body.y() + body.height() * (0.1 + 0.85 * scene.hash(salt + 1, boltId)));
            double[] direction = {(scene.hash(salt + 2, boltId) - 0.5) * 0.45 * bodySize,
                    (scene.hash(salt + 3, boltId) - 0.3) * 0.35 * bodySize, (scene.hash(salt + 4, boltId) - 0.5) * 0.45 * bodySize};
            painter.phase = scene.hash(151, i);
            painter.drawRibbon(BOLT, from, add(from, direction), halfWidth, argb(i % 3 == 0 ? highlightColour : colour, opacity), true);
        }
        painter.phase = 0;
    }

    static void drawChunks(Scene scene, Painter painter, double[] from, double speed, double upSpeed, double gravity, int count, double size,
            double since, double life, int[] colours, long salt) {
        if (since < 0 || since > life) return;
        for (int i = 0; i < count; i++) {
            double chunkSpeed = speed * (0.45 + 0.55 * scene.hash(salt + 1, i));
            double angle = scene.getSliceAngle(i, 0.6, salt, count);
            double height = upSpeed * (0.5 + 0.5 * scene.hash(salt + 2, i)) * since - 0.5 * gravity * since * since;
            if (since > 0.2 && from[1] + height < from[1] - size) continue;
            double halfSize = size * (0.45 + 0.55 * scene.hash(salt + 3, i)) * Math.min(1, (life - since) / (life * 0.25));
            double[] pos = {from[0] + Math.cos(angle) * chunkSpeed * since, from[1] + height,
                    from[2] + Math.sin(angle) * chunkSpeed * since};
            if (painter.getNearFade(pos) >= 1) {
                painter.drawBlock(ROCK, pos, halfSize, halfSize * 0.75, halfSize * 0.9, i + since * (2 + 3 * scene.hash(salt + 4, i)),
                        since * (2 + 3 * scene.hash(salt + 5, i)), argb(colours[i % colours.length], 1));
            }
        }
    }

    static void drawRocks(Scene scene, Painter painter, Body body, double since, double targetSize, int count, double size, double speed,
            int argb, long salt) {
        if (since < 0 || since > 1.7) return;
        for (int i = 0; i < count; i++) {
            double angle = scene.randomAngle(salt, i);
            double rockSpeed = targetSize * (2.2 + 1.6 * scene.hash(salt + 1, i)) * speed;
            double upSpeed = targetSize * (3.5 + 2.5 * scene.hash(salt + 2, i)) * speed;
            double height = upSpeed * since - 0.5 * (targetSize * 9 * speed * speed) * since * since;
            double halfSize = targetSize * size * (1 + scene.hash(salt + 3, i));
            if (height < -0.2 && since > 0.3) continue;
            painter.drawBlock(ROCK, new double[]{body.x() + Math.cos(angle) * rockSpeed * since * 0.6,
                    body.y() + Math.max(0, height) + targetSize * 0.1, body.z() + Math.sin(angle) * rockSpeed * since * 0.6}, halfSize,
                    halfSize * 0.8, halfSize, since * 4 + i, since * 3, argb);
        }
    }
}
