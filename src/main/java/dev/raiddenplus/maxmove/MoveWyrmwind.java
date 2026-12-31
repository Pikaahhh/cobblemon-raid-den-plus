package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveWyrmwind extends Move {
    static final double CRACKLE = 6 / 60.0;
    static final double AURA = 11 / 60.0;
    static final double LET_GO = 46 / 60.0;
    static final double WHIRL = 97 / 60.0;
    static final double WINGS = 137 / 60.0;
    static final double STORM = 147 / 60.0;
    static final double BURST = 190 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int MAGENTA = 0xFF30C8;
    static final int VIOLET = 0xB43CFF;
    static final int BLUE = 0x3C8CFF;
    static final int ICEBLUE = 0x8CE0FF;
    static final int BLACK = 0x14081C;
    static final int YELLOW = 0xFFE070;
    private static final int PALE = 0xFFB0F0;

    private static final int TOWER_Y = 250 * CELL_SIZE;
    private static final int GUSTS_Y = TOWER_Y + 320;
    private static final int BANDS_Y = TOWER_Y + 448;
    private static final int FEATHERS_Y = TOWER_Y + 544;
    private static final int ROCKS_Y = TOWER_Y + 608;
    private static final int GROUND_Y = TOWER_Y + 640;
    private static final int WAVES_Y = TOWER_Y + 896;
    private static final int FLAMES_Y = TOWER_Y + 1024;
    private static final double[][] WING_HEIGHT_KEYS = {{0, 0}, {0.04, 0.47}, {0.08, 1.5}, {0.12, 1.42}, {0.16, 1.0}, {0.21, 0.95},
            {0.26, 1.0}, {1, 1.3}};
    private static final double[][] WHIRL_RADIUS_KEYS = {{0, 1}, {0.5, 0.89}, {0.75, 0.6}, {1, 0.12}};
    private static final double[][] FLAME_SIZE_KEYS = {{0, 0.3}, {0.27, 0.85}, {1, 1.2}};
    private static final double[][] WAVE_RADIUS_KEYS = {{0, 0.52}, {0.33, 1.16}, {0.62, 1.88}, {0.86, 2.6}, {1, 2.9}};

    MoveWyrmwind() {
        this(userShot(0, LET_GO + 0.4, createPose(27, 2.0, 0.35, 0.55, 60), createPose(22, 1.75, 0.4, 0.55, 60)),
                targetShot(LET_GO + 0.4, STORM + 0.15, createPose(28, 4.6, 0.4, 0.75, 60), createPose(22, 4.2, 0.35, 0.9, 60)),
                targetShot(STORM + 0.15, SHOCKWAVE, createPose(34, 4.1, 0.35, 1.15, 64), createPose(48, 4.9, 0.6, 1.2, 64)),
                targetShot(SHOCKWAVE, 6.1, createPose(44, 5.0, 1.6, 0.5, 62), createPose(36, 6.0, 1.9, 0.4, 64)));
    }

    MoveWyrmwind(Shot... shots) {
        super("Max Wyrmwind", 6.1, LET_GO, flinchAt(WINGS, SHOCKWAVE), shots, playAlways("wyrmwind", 6 / 60.0),
                playOnHit("wyrmwind_shock", 254 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t >= LET_GO + 0.9) return;

        Body user = scene.user;
        double userSize = scene.getUserSize();
        double thickness = Math.max(user.width() * 0.55, userSize * 0.32);
        double blown = smooth((t - LET_GO) / 0.5);
        drawCrackle(scene, painter, user, t, 3, userSize * 0.03, 0.9 * fadeInOut(t, CRACKLE, LET_GO + 0.5, 0.1, 0.3), 1401, WHITE, MAGENTA);
        if (t <= LET_GO + 0.7) {
            for (int i = 0; i < 18; i++) {
                double age = getLifeProgress(t, AURA + 0.045 * i, 0.62);
                double growth = interpolateKeys(FLAME_SIZE_KEYS, age);
                if (age >= 0) {
                    drawFadingPillar(painter, user.pointAround(scene.randomAngle(1402, i), thickness * (1.05 + 0.3 * scene.hash(1403, i)),
                            user.y() + user.height() * (0.5 * scene.hash(1404, i) + 0.25 * age)), userSize * 0.13 * growth,
                            userSize * 0.46 * growth, 48 * (int) (age * 4), FLAMES_Y, 48, 64, white(0.9));
                }
            }
        }

        double clearDistance = 0.5 * Math.hypot(painter.cameraPos[0] - user.x(), painter.cameraPos[2] - user.z());
        for (int i = 0; i < 8; i++) {
            double age = getLifeProgress(t, AURA + 5 * i / 60.0, 0.75);
            double angle = scene.randomAngle(1406, i);
            double lean = 0.10 + 0.16 * scene.hash(1407, i);
            double radius = Math.min(Math.max(thickness * 1.2, clearDistance + userSize * blown),
                    thickness * 1.15 + userSize * (0.1 + 0.55 * easeOut(age) + 0.5 * blown));
            double ringHeight = user.height() * (0.2 + 0.68 * (i * 5 % 8 / 7.0)) + userSize * 0.1 * blown;
            double height = userSize * 0.17 * Math.min(1, 0.35 + age * 3) * toQuarters((1 - age) / 0.35);
            if (age >= 0) {
                drawHoop(painter, user.feet(ringHeight), radius, height, angle - t * (9 - 4 * age), Math.cos(angle) * lean,
                        Math.sin(angle) * lean, BANDS_Y + 16 * (i % 2), 1);
            }
        }

        for (int i = 0; i < 2; i++) {
            double age = getLifeProgress(t, LET_GO - 0.1 + 0.08 * i, 0.8);
            if (age >= 0) {
                drawHoop(painter, user.feet(userSize * (0.06 + 0.08 * i)), thickness + userSize * (0.25 + 0.7 * age), userSize * 0.1,
                        i * 2.5 - t * 10, 0.05, 0, BANDS_Y + 64 + 16 * i, toQuarters((1 - age) / 0.4));
            }
        }
        drawRising(scene, painter, user.feet(), thickness * 2, user.height() * 1.1, 26, 0.7, t, AURA, LET_GO + 0.2, SPARK, userSize * 0.025,
                new int[]{MAGENTA, PALE, VIOLET}, 1409);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceWings = t - WINGS + 0.03;
        double frames = sinceWings * 60;
        double blowAway = Math.max(0, (t - SHOCKWAVE) / 0.35);
        double opacity = toQuarters(1 - blowAway);
        if (t >= WHIRL && t < WINGS + 0.12) drawWhirl(scene, painter, body, t, targetSize);
        if (sinceWings >= 0 && t < SHOCKWAVE + 0.35) {
            int groundFrame;
            if (frames < 12) groundFrame = 0;
            else groundFrame = 1 + getStep(new double[]{0, BURST, BURST + 0.75}, t);
            double halfSize = targetSize * 3.6 * (frames < 12 ? 0.55 + 0.45 * easeOut(frames / 10) : 1 + 0.22 * easeOut((t - BURST) / 0.9));
            for (int i = 0; i < 2; i++) {
                drawGroundFrame(painter, body.feet(0.02, (0.012 + targetSize * 0.0015) * i), halfSize * (1 - 0.3 * i),
                        -Math.floor(sinceWings * 20) * 2 * Math.PI / 160 + 2.1 * i, GROUND_Y, groundFrame, opacity);
            }
            if (t >= WINGS) {
                drawWings(scene, painter, body, t, targetSize, opacity);
                drawRubble(scene, painter, body, t, targetSize);
                painter.drawLightOn(body, 0.25, targetSize * 0.8, MAGENTA, (1 - (t - WINGS) / 0.12) * 0.75);
                if (t < WINGS + 0.4) {
                    drawBurst(scene, painter, body.atHeight(0.1), targetSize * 5, 0, 16, t - WINGS, 0.4, STREAK, targetSize * 0.16,
                            new int[]{MAGENTA, PALE, VIOLET}, true, 1412);
                }
            }
            if (t >= STORM) drawStorm(scene, painter, body, t, targetSize, blowAway, opacity);
        }

        if (t < SHOCKWAVE) return;
        if (scene.isHit) painter.drawLightOn(body, 0.3, targetSize * 1.4, YELLOW, fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 0.4, 0.04, 0.3));
        if (body == scene.getTarget()) drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0xC959FF, SPARK, 0xFF80FF);
        if (!scene.isHit) return;
        drawShockField(painter, body, targetSize, t - SHOCKWAVE, 0, GROUND_Y + 128, WAVES_Y, 4, 0.5);
        drawSparks(scene, painter, body, targetSize, t - SHOCKWAVE);
        painter.phase = 0;
    }

    static void drawSparks(Scene scene, Painter painter, Body body, double targetSize, double sinceShockwave) {
        double reach = targetSize * (0.8 + 3.0 * easeOut(sinceShockwave / 0.9));
        double opacity = 1 - smooth((sinceShockwave - 0.8) / 0.5);
        if (opacity <= 0) return;
        for (int i = 0; i < 40; i++) {
            painter.phase = scene.hash(1444, i);
            painter.drawPillar(BOLT, body.pointAround(scene.getSliceAngle(i, 1, 1441, 40), reach * (0.95 + 0.1 * scene.hash(1442, i)),
                    body.y()), targetSize * 0.06, targetSize * (0.25 + 0.35 * scene.hash(1443, i)),
                    argb(i % 2 == 0 ? BLUE : ICEBLUE, opacity), true);
        }
    }

    private static void drawWhirl(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double progress = (t - WHIRL) / (WINGS + 0.08 - WHIRL);
        double opacity = fadeInOut(t, WHIRL, WINGS + 0.1, 0.12, 0.1);
        double[] feet = body.feet(0.03);
        painter.drawFlat(DISC, feet, targetSize * 2.6 * interpolateKeys(WHIRL_RADIUS_KEYS, progress), 0,
                argb(MAGENTA, 0.3 * opacity), true);
        painter.drawFlat(GLOW, feet, targetSize * 1.8, 0, argb(PALE, 0.5 * toQuarters(progress) * opacity), true);
        for (int i = 0; i < 9; i++) {
            double bornAt = WHIRL + 0.02 * i;
            double age = clamp01((t - bornAt) / (WINGS + 0.1 - bornAt));
            double level = (i + 0.5) / 9;
            double radiusFactor = interpolateKeys(WHIRL_RADIUS_KEYS, age);
            double angle = scene.randomAngle(1414, i);
            double lean = 0.07 + 0.11 * scene.hash(1415, i);
            double radius = Math.max(body.width() * 0.55, targetSize * (0.75 + 1.75 * level) * radiusFactor);
            int kind = i % 3 == 2 ? 4 + i / 3 % 2 : 2 + i % 2;
            double height = targetSize * (kind < 4 ? 0.26 : 0.16) * Math.min(1, age * 5 + 0.2);
            if (t >= bornAt) {
                drawHoop(painter, body.feet(targetSize * (0.12 + 1.15 * level * (0.4 + 0.6 * radiusFactor))), radius, height,
                        angle - t * (6 + 3 * age), Math.cos(angle) * lean, Math.sin(angle) * lean, BANDS_Y + 16 * kind, opacity);
            }
        }
        drawRising(scene, painter, feet, targetSize * 1.4, targetSize * 0.45, 18, 0.5, t, WHIRL, WINGS - 0.2, SPARK, targetSize * 0.045,
                new int[]{ICEBLUE, 0x5CF0FF}, 1413);
    }

    private void drawWings(Scene scene, Painter painter, Body body, double t, double targetSize, double opacity) {
        double height = targetSize * 2.1 * interpolateKeys(WING_HEIGHT_KEYS, Math.min(1, (t - WINGS) / 2.5));
        double spin = Math.max(0, t - STORM - 0.1);
        double root = Math.max(body.width() * 0.5, targetSize * 0.36) + targetSize * 0.72 * smooth(spin / 0.45);
        double[] right = MaxMoveCam.getScreenSideways(shots, scene, scene.getTarget(), WINGS);
        int x = t < WINGS + 0.5 ? 0 : 64;
        if (height <= 0) return;
        for (int wing = 0; wing < 2; wing++) {
            double angle = Math.atan2(right[2], right[0]) + -spin * spin / (0.25 + spin) * 2.6 + wing * Math.PI;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            Corner corner = (i, j) -> {
                double heightShare = j / 6.0;
                double distance = root + targetSize * 1.5 * (i / 4.0) - targetSize * 0.1;
                double bend = -targetSize * 0.28 * heightShare * heightShare;
                return new double[]{body.x() + cos * distance - sin * bend, body.y() + height * heightShare,
                        body.z() + sin * distance + cos * bend};
            };
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 6; j++) {
                    painter.drawAtlasPart(createQuad(corner.getPos(i + 1, j), corner.getPos(i, j), corner.getPos(i, j + 1),
                            corner.getPos(i + 1, j + 1)), x + 48 - 16 * i, FEATHERS_Y + 16 * (5 - j), x + 64 - 16 * i,
                            FEATHERS_Y + 16 * (6 - j), white(opacity), false);
                }
            }
        }
    }

    private static void drawRubble(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceWings = t - WINGS;
        double bodyRadius = Math.max(body.width() * 0.5, targetSize * 0.4);
        double sinking = clamp01((t - SHOCKWAVE + 0.1) / 0.35);
        for (int i = 0; i < 26; i++) {
            double rise = easeOut((t - (WINGS + (i < 16 ? 0.004 * i : 0.1 + 0.03 * i))) / 0.16);
            double radius = bodyRadius + targetSize * (0.25 + 0.55 * scene.hash(1422, i)) * (0.4 + 0.6 * easeOut(sinceWings / 0.5))
                    + targetSize * 0.35 * smooth((t - STORM) / 0.3);
            double halfSize = targetSize * (0.17 + 0.15 * scene.hash(1423, i)) * rise * (1 - sinking) * (t < STORM ? 1.2 : 1);
            drawSprite(painter, body.pointAround(2 * Math.PI * (i * 0.381966 + 0.1) - Math.max(0, t - STORM) * 1.4, radius,
                    body.y() + halfSize * 0.75), halfSize, 0, 128 + 32 * (i % 4), ROCKS_Y, 32, UNTINTED);
        }

        if (sinceWings >= 1.1) return;
        for (int i = 0; i < 16; i++) {
            double angle = scene.randomAngle(1425, i);
            double size = targetSize * (0.04 + 0.05 * scene.hash(1428, i));
            double height = targetSize * (2.4 + 2.6 * scene.hash(1427, i)) * sinceWings - 0.5 * targetSize * 7.5 * sinceWings * sinceWings;
            if (height >= 0) {
                painter.drawBlock(ROCK, body.pointAround(angle,
                        bodyRadius * 0.5 + targetSize * (1.2 + 2.2 * scene.hash(1426, i)) * sinceWings, body.y() + height + size), size,
                        size, size, angle + sinceWings * 6, sinceWings * 5, 0xFF4A3C4A);
            }
        }
    }

    private static void drawStorm(Scene scene, Painter painter, Body body, double t, double targetSize, double blowAway, double opacity) {
        double sinceStorm = t - STORM;
        double growth = 1 + 0.16 * sinceStorm / (SHOCKWAVE - STORM) + 0.5 * blowAway;
        double heightScale = 1 + 0.10 * sinceStorm / (SHOCKWAVE - STORM);
        double widthScale = Math.max(1, (body.width() * 0.55) / (targetSize * 0.8));
        double gustGrowth = easeOut((sinceStorm - 0.2) / 0.25) * growth * widthScale;
        for (int i = 0; i < 5; i++) {
            double appearProgress = easeOut((sinceStorm - 0.1 - 0.05 * i) / 0.22);
            double footRadius = targetSize * (1.05 + 0.22 * i) * growth * widthScale * (0.25 + 0.75 * appearProgress);
            double height = targetSize * 0.55 * heightScale * appearProgress;
            double turn = i * 1.3 - Math.floor(t * (46 - 4 * i)) * 2 * Math.PI / 64;
            if (appearProgress <= 0) continue;
            double[] pos = {body.x() + Math.sin(t * 2.6 + i * 0.8) * targetSize * 0.035 * i, body.y() + targetSize * 0.55 * i * heightScale,
                    body.z() + Math.cos(t * 2.1 + i * 0.8) * targetSize * 0.035 * i};
            double[][] profile = {{footRadius + targetSize * 0.08, height}, {footRadius + targetSize * 0.13, height * 0.75},
                    {footRadius + targetSize * 0.12, height * 0.5}, {footRadius + targetSize * 0.06, height * 0.25}, {footRadius, 0}};
            int y = TOWER_Y + (getLoopFrame(t, 10, 4) * 5 + 4 - i) * 16;
            drawWall(painter, pos, profile, turn, y, 16, white(opacity), NEAR_SIDE);
            if (i > 0) {
                drawWall(painter, pos, new double[][]{{footRadius, 0}, {footRadius - targetSize * 0.17, 0.004 * targetSize}}, turn, y, 1,
                        white(opacity), NEAR_SIDE);
            }
        }

        if (gustGrowth > 0) {
            double[][] profile = {{targetSize * 2.3 * gustGrowth, targetSize * 2.75 * heightScale},
                    {targetSize * 2.15 * gustGrowth, targetSize * 1.85 * heightScale},
                    {targetSize * 1.85 * gustGrowth, targetSize * 0.95 * heightScale}, {targetSize * 1.45 * gustGrowth, targetSize * 0.1}};
            drawWall(painter, body.feet(), profile, -t * 8.5, GUSTS_Y + 64 * getLoopFrame(t, 8, 2), 64, opacity);
            for (int i = 0; i < 3; i++) {
                double angle = i * 2.1 + Math.floor(t * 1.5 + i * 0.3) * 1.7;
                double lean = 0.16 + 0.06 * i;
                drawHoop(painter, body.feet(targetSize * (0.5 + 0.75 * i)), targetSize * (1.75 + 0.3 * i) * gustGrowth, targetSize * 0.17,
                        angle - t * 7, Math.cos(angle) * lean, Math.sin(angle) * lean, BANDS_Y + 64 + 16 * (i % 2), opacity);
            }
        }

        if (blowAway > 0) return;
        for (int i = 0; i < 2; i++) {
            double cycles = t * 4.5 + 0.5 * i;
            double angle = Math.atan2(painter.cameraPos[2] - body.z(), painter.cameraPos[0] - body.x());
            long cycleId = (long) Math.floor(cycles) * 2 + i;
            if (fraction(cycles) <= 0.55 && sinceStorm >= 0.15) {
                drawFadingPillar(painter, body.pointAround(angle + (scene.hash(1431, cycleId) - 0.5) * 3.4,
                        targetSize * (1.45 + 0.3 * scene.hash(1432, cycleId)) * widthScale, body.y()), targetSize * 0.34,
                        targetSize * (0.9 + 0.6 * scene.hash(1433, cycleId)), 192 + 32 * (cycleId & 1), FLAMES_Y, 32, 64, UNTINTED);
            }
        }

        for (int i = 0; i < 18; i++) {
            double cycles = t / 0.36 + scene.hash(1435, i);
            double age = fraction(cycles);
            double pop = easeOut(age / 0.3) * (age > 0.75 ? toQuarters((1 - age) / 0.25) : 1);
            long cycleId = (long) Math.floor(cycles) * 18 + i;
            double[] pos = body.pointAround(scene.getSliceAngle(i, 1, 1436, cycleId, 18),
                    targetSize * (1.2 + 0.55 * scene.hash(1437, cycleId)) * growth * widthScale * (t < BURST ? 1 : 1.12),
                    body.y() - targetSize * 0.02);
            drawFadingPillar(painter, pos, targetSize * 0.15,
                    targetSize * (t < BURST ? 0.5 : 1.25) * (0.55 + 0.45 * scene.hash(1438, cycleId)) * pop, 128 + 32 * (cycleId & 3),
                    FEATHERS_Y, 32, 64, UNTINTED);
        }

        for (int i = 0; i < 16; i++) {
            double angle = -t * 5 + i * 2 * Math.PI / 16;
            painter.drawTurned(SHARD, body.pointAround(angle, targetSize * (1.7 + 0.5 * scene.hash(1441, i)) * widthScale,
                    body.y() + targetSize * 2.4 * scene.hash(1442, i)), targetSize * 0.07, Math.floor(angle * 4) / 2,
                    argb(BLACK, 1), false);
        }

        for (int i = 0; i < 4; i++) {
            double age = getLifeProgress(t, BURST + 0.28 * i, 0.95);
            double radius = targetSize * 1.25 * interpolateKeys(WAVE_RADIUS_KEYS, age) * widthScale;
            double height = targetSize * 0.55 * (0.6 + 0.5 * age);
            if (age >= 0) {
                drawWall(painter, body.feet(), new double[][]{{radius * 1.07, height}, {radius * 1.02, height * 0.5}, {radius, 0}},
                        i * 1.9 - Math.floor(age * 40) * 2 * Math.PI / 256, WAVES_Y + 32 * (int) (age * 4), 32,
                        toQuarters((1 - age) / 0.25));
            }
        }
    }
}
