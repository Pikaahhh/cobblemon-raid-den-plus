package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MovePhantasm extends Move {
    static final double FOLLOW = 43 / 60.0;
    static final double BOMB = 169 / 60.0;
    static final double TOWERS = 193 / 60.0;
    static final double DRAWN = 209 / 60.0;
    static final double SHOCKWAVE = 282 / 60.0;

    static final int MAGENTA = 0xFF3CE6;
    static final int PURPLE = 0x8C3CFF;
    static final int PINKISH = 0xFFC8F0;

    private static final int TOWER_Y = 354 * CELL_SIZE;
    private static final int UNDER_Y = TOWER_Y + 256;
    private static final int SMOKE_Y = TOWER_Y + 320;
    private static final int HAUNTED_THINGS_Y = TOWER_Y + 416;
    private static final int TONGUE_Y = TOWER_Y + 544;
    private static final int FIRE_Y = TOWER_Y + 608;
    private static final int BITS_Y = TOWER_Y + 640;
    private static final int GROUND_Y = TOWER_Y + 672;
    private static final int CORE_Y = TOWER_Y + 800;
    private static final double[][][] FLAME_PROFILES = {{{1.5, 4.2}, {0.78, 2.9}, {0.55, 1.5}, {0.6, 0}},
            {{2.3, 3.4}, {1.15, 2.3}, {0.78, 1.1}, {0.9, 0}}};
    private static final double[][] DOME_SIZE_KEYS = {{0, 0.18}, {0.16, 0.95}, {0.5, 1.02}, {1, 1.06}};
    private static final double[][] TOWER_WIDTH_KEYS = {{0, 0.10}, {0.06, 0.2}, {0.18, 0.95}, {0.3, 1.05}, {0.45, 1},
            {0.85, 0.94}, {1, 0.1}};
    private static final int[] DOME_COLOURS = {0x0C0412, 0x6C20F0, 0x2C14D8};

    MovePhantasm() {
        this(userShot(0, 1.2, createPose(24, 3.6, 0.35, 0.6, 38), createPose(20, 3.4, 0.4, 0.6, 38)),
                targetShot(1.2, BOMB, createPose(36, 4.0, 0.35, 0.85, 62), createPose(30, 3.7, 0.3, 0.8, 62)),
                targetShot(BOMB, SHOCKWAVE, createPose(28, 4.6, 0.85, 1.05, 64), createPose(18, 5.4, 1.1, 1.5, 64)),
                targetShot(SHOCKWAVE, 6.0, createPose(12, 5.2, 1.7, 0.5, 62), createPose(6, 6.0, 2.0, 0.4, 64)));
    }

    MovePhantasm(Shot... shots) {
        super("Max Phantasm", 6.0, FOLLOW, flinchAt(BOMB, SHOCKWAVE), shots, playAlways("phantasm", 6 / 60.0),
                playOnHit("phantasm_shock", 242 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        Body user = scene.user;
        for (int i = 0; i < 34 && t < 1.6; i++) {
            double age = getLifeProgress(t, 1.1 * scene.hash(1202, i), 0.55 + 0.3 * scene.hash(1201, i));
            double[] pos = user.pointAround(scene.randomAngle(1203, i), user.width() * 0.5 + userSize * (0.04 + 0.12 * scene.hash(1204, i)),
                    user.y() + user.height() * (0.05 + 0.85 * scene.hash(1205, i)) + userSize * 0.35 * age);
            if (age >= 0) {
                drawSprite(painter, pos, userSize * (0.10 + 0.09 * scene.hash(1206, i)), 0, 32 * (int) (age * 8), FIRE_Y, 32,
                        white(toQuarters((1 - age) / 0.3)));
            }
        }
        painter.drawGlow(user.atHeight(0.5), userSize * 0.8, MAGENTA, 0.6 * fadeInOut(t, FOLLOW - 0.12, FOLLOW + 0.35, 0.1, 0.3));
        if (t >= BOMB + 0.05) return;
        for (int i = 0; i < 11; i++) drawHauntedThing(scene, painter, scene.getTarget(), t, i);
    }

    private static void drawHauntedThing(Scene scene, Painter painter, Body body, double t, int i) {
        Body user = scene.user;
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double bornAt = 0.03 + 0.03 * i;
        double leavesAt = FOLLOW + 0.12 + 0.05 * i;
        double arrivesAt = 1.65 + 0.06 * i;
        double angle = 2 * Math.PI * i / 11 + 0.5;
        double rise = easeOut((t - bornAt) / 0.45);
        double bob = 0.04 * Math.sin(t * 5 + i * 2);
        double size = userSize * (0.17 + 0.07 * scene.hash(1214, i));
        double tilt = 0.5 * Math.sin(t * 2.6 + i);
        if (t < bornAt) return;
        double[] pos = user.pointAround(angle + 0.5 * t, user.width() * 0.55 + userSize * (0.5 + 0.15 * scene.hash(1210, i)),
                user.y() + userSize * (-0.25 + (0.5 + 0.85 * scene.hash(1211, i)) * rise + bob));
        if (t < leavesAt) {
            size *= 0.5 + 0.5 * rise;
        } else {
            double progress = smooth((t - leavesAt) / (arrivesAt - leavesAt));
            double pullIn = easeIn((t - BOMB + 0.28) / 0.28);
            double[] startPos = pos;
            double[] endPos = body.pointAround(angle + 0.9 * t, body.width() * 0.55 + targetSize * (0.85 + 0.35 * scene.hash(1212, i)),
                    body.y() + targetSize * (0.45 + 1.05 * scene.hash(1213, i) + bob));
            double[] above = add(lerp(startPos, endPos, 0.5), up(scene.distance * 0.22 + targetSize * 0.4));
            pos = lerp(getCurvePoint(startPos, above, endPos, progress), body.atHeight(0.5), 0.85 * pullIn);
            size = lerp(size, targetSize * (0.38 + 0.16 * scene.hash(1214, i)), progress) * (1 - 0.35 * pullIn);
            tilt += 2 * Math.PI * progress * (i % 2 == 0 ? 1 : -1);
            for (int j = 0; j < 4 && progress < 1 && progress - 0.05 * (j + 1) > 0; j++) {
                double[] trailPos = getCurvePoint(startPos, above, endPos, progress - 0.05 * (j + 1));
                drawSprite(painter, trailPos, painter.limitGlowSize(trailPos, size * (0.95 - 0.18 * j)), 0,
                        32 * ((int) (t * 14 + i + j) % 8), FIRE_Y, 32, white(toQuarters(1 - 0.2 * j)));
            }
        }

        if (pos[1] < (t < leavesAt ? user.y() : body.y()) - size) return;
        double nearFade = toQuarters(painter.getNearFade(pos));
        size = painter.limitGlowSize(pos, size);
        if (t > FOLLOW) {
            painter.drawGlow(add(pos, mul(normalise(sub(pos, painter.cameraPos)), size * 1.2)), size * 1.6, MAGENTA, 0.25 * nearFade);
        }
        drawSprite(painter, pos, size, Math.round(tilt * 8) / 8.0, 64 * (i % 4), HAUNTED_THINGS_Y + 64 * (i / 4 % 2), 64, white(nearFade));
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < BOMB) return;

        double targetSize = scene.getTargetSize(body);
        double widthScale = Math.max(1, body.width() * 0.55 / (targetSize * 0.5));
        double sinceBomb = t - BOMB;
        double sinceShockwave = t - SHOCKWAVE;
        double opacity = toQuarters(1 - sinceShockwave / 0.25);
        double flashStrength = getFlashStrength(sinceBomb, 0.05, 0.22);
        double halfSize = targetSize * widthScale * (1.4 + 1.5 * easeOut(sinceBomb / 0.4) + 0.9 * easeOut((t - TOWERS) / 0.35));
        double[] feet = body.feet(0.02);
        painter.drawLightOn(body, 0.45, targetSize * 1.2, PINKISH, flashStrength);
        for (int i = 0; i < 12; i++) {
            double[] outward = getDirection(scene.getSliceAngle(i, 0.5, 1221, 12), 0.15 + 1.1 * scene.hash(1222, i));
            painter.drawRibbon(STREAK, add(body.atHeight(0.3), mul(outward, targetSize * 0.4)),
                    add(body.atHeight(0.3), mul(outward, targetSize * (1.2 + 2.2 * easeOut(sinceBomb / 0.16)))), targetSize * 0.16,
                    argb(i % 2 == 0 ? WHITE : MAGENTA, toQuarters(flashStrength)), true);
        }

        drawGroundFrame(painter, feet, halfSize, 0.5, GROUND_Y, t < TOWERS ? 0 : 1, opacity);
        drawGroundFrame(painter, body.feet(0.02, 0.014 + targetSize * 0.0015), halfSize * 0.62, 2.4, GROUND_Y,
                getLoopFrame(t, 10, 2), opacity);
        if (opacity > 0) {
            for (int i = 0; i < 3; i++) {
                double progress = getLifeProgress(t, (i < 2 ? BOMB + 0.2 : TOWERS) + 0.14 * i, 1.0);
                double radius = targetSize * widthScale * (1.0 + 3.0 * easeOut(progress));
                if (progress >= 0) {
                    drawWall(painter, feet, new double[][]{{radius * 1.15, targetSize * (0.34 + 0.16 * progress)}, {radius, 0}},
                            i * 2.1 + 0.4 * t, SMOKE_Y + 32 * (int) (progress * 3), 32, toQuarters((1 - progress) / 0.3));
                }
            }
        }

        if (sinceBomb >= 0.06 && t <= TOWERS + 0.14) drawDome(scene, painter, body, t, targetSize, widthScale, feet);
        if (t >= TOWERS && opacity > 0) drawTower(scene, painter, body, t, targetSize, widthScale, feet, opacity);
        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.6, 0xFF55FF, SPARK, 0xFF8CF4);
        if (!scene.isHit || sinceShockwave < 0) return;
        drawShockField(painter, body, targetSize, sinceShockwave, 128, GROUND_Y, SMOKE_Y, 3, 0.6);
        drawTongues(scene, painter, body, t, SHOCKWAVE, 1.0, targetSize, 16, 3.0, false, 1261);
    }

    private static void drawDome(Scene scene, Painter painter, Body body, double t, double targetSize, double widthScale, double[] feet) {
        double sinceDome = t - BOMB - 0.06;
        double opacity = toQuarters((TOWERS + 0.14 - t) / 0.14);
        double radius = targetSize * Math.max(1.65, widthScale * 1.25) * interpolateKeys(DOME_SIZE_KEYS, Math.min(1, sinceDome / 0.5));
        double height = Math.max(radius * 0.95, body.height() * 1.15);
        double[][] profile = {{radius * 0.05, height}, {radius * 0.52, height * 0.86}, {radius * 0.87, height * 0.5}, {radius, 0}};
        double[][] rimProfile = {{radius * 1.07, targetSize * 0.06}, {radius * 1.07, 0}};
        drawWall(painter, feet, profile, 0, CORE_Y, 32, white(opacity), FAR_SIDE);
        drawWall(painter, feet, profile, 0.6 * t, UNDER_Y + 32 * getLoopFrame(t, 9, 2), 32, opacity);
        drawWall(painter, feet, rimProfile, 0, 32, 0, 0, 8, 8, 16, 16, argb(MAGENTA, opacity), BOTH_SIDES);
        drawHalo(painter, feet, radius * 1.05, height * 1.05, MAGENTA, opacity);
        painter.drawFlat(RING, body.feet(0.02, 0.04), radius * 1.14, t, argb(MAGENTA, opacity), true);
        for (int i = 0; i < 44; i++) {
            double angle = scene.randomAngle(1271, i) + 3.2 * sinceDome;
            double distance = radius * (1.2 + 0.9 * scene.hash(1272, i));
            double y = body.y() + height * (0.08 + 0.95 * scene.hash(1273, i));
            int colour = argb(DOME_COLOURS[i % 3], opacity * toQuarters(sinceDome / 0.12));
            double[] from = body.pointAround(angle, distance, y);
            if (y > body.y() + height * 0.15 && lengthOf(sub(from, painter.cameraPos)) < lengthOf(sub(feet, painter.cameraPos))
                    - radius * 0.4) continue;
            for (int j = 1; j < 5; j++) {
                double[] to = body.pointAround(angle - 0.16 * j, distance, y - height * 0.02 * j);
                painter.drawRibbon(SOLID, to, from, painter.limitGlowSize(from, height * (0.30 + 0.3 * scene.hash(1274, i)))
                        * (0.115 - 0.022 * j), colour, false);
                from = to;
            }
        }
    }

    private static void drawTower(Scene scene, Painter painter, Body body, double t, double targetSize, double widthScale, double[] feet,
            double opacity) {
        double sinceTowers = t - TOWERS;
        double width = targetSize * widthScale * interpolateKeys(TOWER_WIDTH_KEYS, Math.min(1, sinceTowers / (SHOCKWAVE + 0.1 - TOWERS)));
        double height = targetSize * easeOut(sinceTowers / 0.16) * (0.55 + 0.45 * widthScale);
        int tint = 0xC890D0;
        if (toQuarters(1 - 0.45 * smooth((t - DRAWN - 0.7) / 0.3)) > 0.8) tint = WHITE;
        drawWall(painter, feet, new double[][]{{width * 0.42, height * 4.6}, {width * 0.34, height * 2.2}, {width * 0.42, 0}}, 0.4 * t,
                CORE_Y, 32, 1);
        for (int i = 0; i < 2; i++) {
            double[][] profile = new double[4][];
            for (int j = 0; j < 4; j++) profile[j] = new double[]{FLAME_PROFILES[i][j][0] * width, FLAME_PROFILES[i][j][1] * height};
            drawWall(painter, feet, profile, i * 1.9 + (i == 0 ? 0.5 : -0.4) * t, TOWER_Y + 64 * ((getLoopFrame(t, 12, 4) + i * 2) % 4), 64,
                    argb(tint, opacity), BOTH_SIDES);
        }

        painter.drawLightOn(body, 0.4, targetSize * 0.9, MAGENTA, 0.6 * toQuarters(1 - sinceTowers / 0.5));
        for (int i = 0; i < 64; i++) {
            double progress = getLifeProgress(t, TOWERS + 0.04 + 1.1 * scene.hash(1231, i), 0.42);
            double pullProgress = t > DRAWN + 0.5 ? 1 - progress : progress;
            double bottom = 0.3 + 2.2 * scene.hash(1233, i);
            if (progress < 0) continue;
            double[][] points = new double[5][];
            for (int j = 0; j < 5; j++) {
                double pointProgress = clamp01(pullProgress - 0.10 * j);
                points[j] = body.pointAround(scene.randomAngle(1232, i) + 1.3 * pointProgress,
                        targetSize * widthScale * (0.7 + 2.3 * pointProgress),
                        body.y() + targetSize * (bottom + 1.5 * pointProgress * pointProgress));
            }
            int rgb = 0xF01CF0;
            if (i % 5 == 0) rgb = 0xFF9CFF;
            else if (i % 3 == 0) rgb = 0x6C20F0;
            int colour = argb(rgb, toQuarters((1 - progress) / 0.3));
            for (int j = 0; j < 4; j++) {
                painter.drawRibbon(SOLID, points[j + 1], points[j], targetSize * (0.035 + 0.03 * scene.hash(1234, i)) * (1 - 0.2 * j),
                        colour, false);
            }
        }

        drawTongues(scene, painter, body, t, TOWERS, 1.2, targetSize * widthScale, 12, 1.7, true, 1241);
        for (int i = 0; i < 40; i++) {
            double progress = getLifeProgress(t, TOWERS + 0.35 * scene.hash(1251, i), 1.0 + 0.4 * scene.hash(1252, i));
            double[] pos = body.pointAround(scene.randomAngle(1253, i),
                    targetSize * widthScale * (0.5 + 2.4 * scene.hash(1254, i) * easeOut(progress)),
                    body.y() + targetSize * (0.2 + 2.6 * scene.hash(1256, i) * easeOut(progress)));
            if (progress >= 0) {
                drawSprite(painter, pos, targetSize * (0.10 + 0.14 * scene.hash(1255, i)), Math.floor(scene.hash(1257, i) * 8) * Math.PI / 4,
                        32 * (int) (progress * 4), BITS_Y, 32, UNTINTED);
            }
        }
    }

    private static void drawTongues(Scene scene, Painter painter, Body body, double t, double startsAt, double span, double size, int count,
            double reach, boolean withBlack, long salt) {
        for (int i = 0; i < count; i++) {
            double progress = getLifeProgress(t, startsAt + span * 0.7 * scene.hash(salt, i), 0.45);
            double height = size * (0.5 + 0.45 * scene.hash(salt + 3, i));
            if (progress >= 0) {
                drawFadingPillar(painter, body.pointAround(scene.getSliceAngle(i, 0.7, salt + 1, count),
                        size * (1.0 + (reach - 1) * scene.hash(salt + 2, i)), body.y() - height * 0.15), height * 0.5, height,
                        64 * (int) (progress * 4), TONGUE_Y, 64, 64, withBlack && i % 3 != 0 ? 0xFF000000 : UNTINTED);
            }
        }
    }
}
