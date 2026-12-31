package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveLightning extends Move {
    static final double SHOUT = 30 / 60.0;
    static final double CLOUD_AT = 70 / 60.0;
    static final double WIND_AT = 150 / 60.0;
    static final double BOLT_AT = 160 / 60.0;
    static final double STRIKE = 195 / 60.0;
    static final double SHOCKWAVE = 285 / 60.0;

    static final int YELLOW = 0xFFE83C;
    static final int PALE = 0xFFFAC8;
    static final int ORANGE = 0xFFB030;
    static final int[] SPARKS = {YELLOW, PALE, WHITE};

    private static final int CLOUDS_Y = 421 * CELL_SIZE;
    private static final int BALLS_Y = CLOUDS_Y + 128;
    private static final int BOLTS_Y = CLOUDS_Y + 256;
    private static final int CRACKLES_Y = CLOUDS_Y + 384;
    private static final int GROUNDS_Y = CLOUDS_Y + 416;
    private static final int RINGS_Y = CLOUDS_Y + 672;
    private static final int WINDS_Y = CLOUDS_Y + 928;
    private static final int TONGUES_Y = CLOUDS_Y + 1056;
    private static final int DOMES_Y = CLOUDS_Y + 1184;
    private static final int DOME_TOPS_Y = CLOUDS_Y + 1216;
    private static final double[] RING_FILL = {0.56, 0.82, 0.95, 0.98};

    MoveLightning() {
        this(userShot(0, CLOUD_AT, createPose(14, 2.2, 0.35, 0.55, 58), createPose(8, 1.9, 0.35, 0.6, 56)),
                targetShot(CLOUD_AT, WIND_AT, createPose(28, 2.4, 0.2, 2.4, 62), createPose(22, 2.9, 0.22, 2.2, 62)),
                targetShot(WIND_AT, STRIKE, createPose(20, 4.8, 0.5, 1.75, 62), createPose(17, 5.2, 0.55, 1.65, 62)),
                targetShot(STRIKE, SHOCKWAVE, createPose(14, 4.6, 0.9, 1.5, 62), createPose(8, 5.2, 1.0, 1.7, 64)),
                targetShot(SHOCKWAVE, 6.1, createPose(4, 5.6, 2.1, 0.7, 62), createPose(-2, 6.6, 2.4, 0.6, 64)));
    }

    MoveLightning(Shot... shots) {
        super("Max Lightning", 6.1, SHOUT, flinchAt(STRIKE, SHOCKWAVE), shots, playAlways("lightning", 6 / 60.0),
                playOnHit("lightning_shock", 248 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double opacity = fadeInOut(t, 0, CLOUD_AT + 0.3, 0.2, 0.3);
        double pulse = 0.75 + 0.25 * (Math.floor(t * 15) % 2);
        if (opacity <= 0) return;

        Body user = scene.user;
        painter.drawPillar(RAYS, user.feet(), Math.max(user.width() * 0.6, userSize * 0.3), userSize * 2.1,
                argb(YELLOW, 0.4 * opacity * pulse), true);
        drawWall(painter, user.feet(0.03), user.getHalfWidth() + userSize * 0.1, 1.15, userSize * 0.4 * opacity, 0, 1,
                TONGUES_Y + 32 * getLoopFrame(t, 15, 4), UNTINTED, BOTH_SIDES);
        painter.drawPillar(SOLID, user.atHeight(0.9), userSize * (0.035 + 0.015 * pulse), userSize * 1.5, argb(PALE, 0.8 * opacity), true);
        painter.drawPillar(SOLID, user.atHeight(0.9), userSize * 0.1, userSize * 1.3, argb(YELLOW, 0.35 * opacity * pulse), true);
        double[] front = scene.getMoveStart(0.05, 0.3);
        painter.drawSprite(GLOW, front, painter.limitGlowSize(front, userSize * 0.4),
                argb(YELLOW, 0.25 * opacity * getNearFade(painter, front, 0.3)), true);
        for (int i = 0; i < 6; i++) {
            double cycles = t / 0.4 + i / 6.0 + 0.4;
            long id = (long) Math.floor(cycles) * 6 + i;
            double[] pos = user.pointAround(scene.randomAngle(201, id), user.width() * 0.5 + 0.12 * userSize,
                    user.y() + user.height() * (0.15 + 0.8 * scene.hash(203, id)));
            drawSpark(painter, pos, userSize * 0.17, fraction(cycles), id, opacity);
        }

        drawRising(scene, painter, user.feet(), user.width() * 0.7, user.height(), 20, 0.6, t, 0, CLOUD_AT, GLOW, 0.035 * userSize,
                SPARKS, 202);
        double roarProgress = (t - SHOUT) / 0.5;
        if (roarProgress > 0 && roarProgress < 1) {
            drawRing(painter, user.feet(0.04), userSize * (0.5 + 0.9 * easeOut(roarProgress)), roarProgress, 0);
        }
    }

    private static void drawSpark(Painter painter, double[] pos, double halfSize, double age, long id, double alpha) {
        drawFadingCard(painter, pos, halfSize, Math.PI / 2 * (id & 3), 32 * (1 + (int) (age * 6)), CRACKLES_Y, 32, alpha);
    }

    private static void drawRing(Painter painter, double[] pos, double radius, double progress, double turn) {
        int frame = Math.min(3, (int) (progress * 4));
        drawGroundFrame(painter, pos, radius / RING_FILL[frame], turn, RINGS_Y, frame, progress > 0.9 ? 0.5 : 1);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < CLOUD_AT) return;

        double targetSize = scene.getTargetSize(body);
        double[] cloudPos = body.feet(targetSize * 3.5);
        double[] feet = body.feet(0.04);
        drawCloud(scene, painter, t, targetSize, cloudPos);
        for (int i = 0; i < 3; i++) {
            double progress = (t - WIND_AT - i * 0.11) / 0.62;
            if (progress > 0 && progress < 1) {
                drawWall(painter, feet, targetSize * lerp(0.9, 3.4, easeOut(progress)), 1.35, targetSize * lerp(0.6, 1.1, progress),
                        i * 1.7 + 0.3 * progress, 1, WINDS_Y + 32 * (int) (progress * 4), white(toQuarters((1 - progress) / 0.3)),
                        progress < 0.25 ? BOTH_SIDES : FAR_SIDE);
            }
        }

        if (t >= BOLT_AT && t < STRIKE + 0.08) {
            double progress = (t - BOLT_AT) / (STRIKE - BOLT_AT);
            double growth;
            if (progress < 0.12) growth = lerp(0.1, 0.3, progress / 0.12);
            else if (progress < 0.45) growth = lerp(0.3, 0.78, (progress - 0.12) / 0.33);
            else growth = lerp(0.78, 1, (progress - 0.45) / 0.55);
            double radius = targetSize * 1.15 * growth;
            painter.drawRibbon(STREAK, cloudPos, feet, targetSize * 0.06, white(0.95), true);
            drawFlat(painter, body.feet(radius * 1.05, targetSize * 0.25), targetSize * 0.62, Math.floor(t * 20) * Math.PI / 8, 64,
                    DOME_TOPS_Y, 64, 1);
            if (progress < 1) {
                painter.drawSprite(GLOW, body.atHeight(0.1), radius * 1.7, argb(YELLOW, 0.3), true);
                drawShell(painter, feet, radius, radius, 0, DOMES_Y, 0, DOME_TOPS_Y, UNTINTED, NEAR_SIDE);
            }
            for (int i = 0; i < 8; i++) {
                double cycles = t / 0.22 + i / 8.0;
                long id = (long) Math.floor(cycles) * 8 + i;
                double[] direction = mul(getDirection(scene.randomAngle(216, id), 1.2 * scene.hash(217, id)), radius * 1.12);
                drawSpark(painter, add(add(body.feet(), direction), up(0.1 * targetSize)), targetSize * 0.36, fraction(cycles), id, 1);
            }
        }

        if (t >= STRIKE) drawStrike(scene, painter, body, t, targetSize, cloudPos, feet);
        drawShock(scene, painter, t - SHOCKWAVE, 3.8, 0xFFFF39, SPARK, 0xFFF46A);
        double sinceShockwave = t - SHOCKWAVE;
        if (!scene.isHit || sinceShockwave < 0) return;
        for (int i = 0; i < 2; i++) {
            double progress = sinceShockwave - 0.18 * i;
            double radius = targetSize * (1.0 + 3.6 * easeOut(progress)) * (1 - 0.35 * i);
            if (progress <= 0 || progress >= 1) continue;
            drawRing(painter, add(feet, up(targetSize * 0.02 * i)), radius, progress, i * 1.3);
            drawWall(painter, feet, radius * 0.6, 1.25, targetSize * (0.75 - 0.45 * progress), i * 2.1 + progress, 1,
                    TONGUES_Y + 32 * getLoopFrame(t, 15, 4), white(toQuarters((1 - progress) / 0.2)), BOTH_SIDES);
        }

        for (int i = 0; i < 2; i++) {
            drawPillar(painter, body.pointAround(i * Math.PI + 0.8 + 2.2 * sinceShockwave,
                    targetSize * (1.2 + 1.6 * easeOut(sinceShockwave)), body.y()), targetSize * 0.55, targetSize * 4,
                    64 * (int) ((long) Math.floor(t * 20) + i & 3), BOLTS_Y, 64, 128,
                    white(fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 1.15, 0, 0.2)));
        }
        drawRising(scene, painter, feet, targetSize * 2.8, targetSize * 1.8, 26, 0.6, t, SHOCKWAVE, SHOCKWAVE + 0.7, GLOW, targetSize * 0.07,
                SPARKS, 241);
    }

    private static void drawCloud(Scene scene, Painter painter, double t, double targetSize, double[] cloudPos) {
        double opacity = fadeInOut(t, CLOUD_AT, SHOCKWAVE + 0.25, 0.3, 0.25);
        double charge = smooth((t - CLOUD_AT - 0.6) / 0.5);
        if (opacity <= 0) return;

        double halfSize = targetSize * (1.5 + 1.1 * easeOut((t - CLOUD_AT) / 0.9));
        double turn = Math.floor(t * 12) / 12 * 0.5;
        drawFlat(painter, add(cloudPos, up(targetSize * 0.55)), halfSize * 1.18, turn * 0.7 + 1.3, targetSize * 0.5, 0, 0, CLOUDS_Y, 128, 8,
                argb(0xC8CAD4, opacity));
        drawFlat(painter, add(cloudPos, up(targetSize * 0.12)), halfSize, turn, targetSize * 0.45, 0, 0, CLOUDS_Y, 128, 8, white(opacity));
        drawFlat(painter, cloudPos, halfSize * 0.52, -turn * 1.8, targetSize * 0.12, 0, 128, CLOUDS_Y, 128, 8, white(opacity));
        if (charge > 0) {
            int frame = getLoopFrame(t, 15, 8);
            double radius = targetSize * 0.55 * charge * (t > STRIKE ? 1.25 : 1);
            painter.drawLight(cloudPos, radius * 1.9, YELLOW, 0.5 * opacity);
            drawSolidCard(painter, cloudPos, radius, 0, 64 * (frame % 4), BALLS_Y + 64 * (frame / 4), 64, opacity);
        }

        for (int i = 0; i < 4; i++) {
            double cycles = t / 0.35 + i * 0.25;
            long id = (long) Math.floor(cycles) * 4 + i;
            drawSpark(painter, pointAround(cloudPos, scene.randomAngle(214, id), targetSize * (0.6 + 1.1 * scene.hash(215, id)),
                    cloudPos[1] - targetSize * 0.05), targetSize * 0.3, fraction(cycles), id, opacity);
        }
    }

    private static void drawStrike(Scene scene, Painter painter, Body body, double t, double targetSize, double[] cloudPos, double[] feet) {
        double sinceStrike = t - STRIKE;
        double opacity = fadeInOut(t, STRIKE, SHOCKWAVE + 0.2, 0, 0.2);
        painter.drawLightOn(body, 0.4, targetSize * 1.4, PALE, getFlashStrength(sinceStrike, 0.05, 0.25));
        drawRays(scene, painter, body.atHeight(0.2), targetSize, sinceStrike, fadeInOut(t, STRIKE, STRIKE + 0.45, 0.02, 0.3), 10, 55, 2,
                YELLOW, ORANGE, 225);
        drawGroundFrame(painter, feet, targetSize * 2.7, 0.4, GROUNDS_Y, getStep(new double[]{0, 0.05, 0.28, 0.95}, sinceStrike),
                toQuarters((SHOCKWAVE + 0.5 - t) / 0.25));
        drawChunks(scene, painter, body.atHeight(0.15), targetSize * 2.6, targetSize * 5.5, targetSize * 7, 14, targetSize * 0.15,
                sinceStrike, 1.5, new int[]{0x6A6450, 0x46422E, 0x5A5648}, 141);
        if (opacity <= 0) return;
        long boltStep = (long) Math.floor(t * 20);
        double groundY = body.y() - targetSize * 0.1;
        double height = cloudPos[1] - groundY;
        double boltWidth = height / 4 * (sinceStrike < 0.1 ? 0.6 + 4 * sinceStrike : 1);
        painter.drawSprite(GLOW, body.atHeight(0.6), targetSize * 2.0, argb(YELLOW, 0.22 * opacity), true);
        drawPillar(painter, body.feet(-targetSize * 0.1), boltWidth * 128 / 84, height, 64 * (int) (boltStep & 3),
                BOLTS_Y + (int) (44 * scene.hash(220, boltStep)), 64, 84, white(opacity));
        for (int i = 0; i < 2; i++) {
            long id = boltStep / 2 * 2 + i;
            if (scene.hash(221, id) < 0.55) continue;
            double angle = scene.randomAngle(222, id);
            double distance = targetSize * (0.7 + 0.8 * scene.hash(223, id));
            drawRibbon(painter, body.pointAround(angle, distance, groundY),
                    add(cloudPos, new double[]{Math.cos(angle) * distance * 0.3, 0, Math.sin(angle) * distance * 0.3}), boltWidth * 0.4,
                    64 * (int) (id + 1 & 3), BOLTS_Y, 64, 128, opacity);
        }

        for (int i = 0; i < 7; i++) {
            double cycles = t / 0.3 + i / 7.0;
            long id = (long) Math.floor(cycles) * 7 + i;
            double sparkY = body.y() + targetSize * (0.2 + 2.2 * scene.hash(233, id) * scene.hash(234, id));
            drawSpark(painter, body.pointAround(scene.randomAngle(231, id), targetSize * (0.7 + 1.2 * scene.hash(232, id)), sparkY),
                    targetSize * 0.36, fraction(cycles), id, opacity);
        }
    }
}
