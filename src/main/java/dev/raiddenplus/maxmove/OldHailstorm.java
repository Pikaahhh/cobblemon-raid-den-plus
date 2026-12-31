package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldHailstorm extends MoveHailstorm {
    private static final int BLUE = 0x4A9CFF;
    private static final int CRYSTAL = 0x78BEF4;
    private static final int CHUNK = 0x6CC4F4;
    private static final double CLOUD_HEIGHT = 3.3;
    private static final double[] CLOUD_SHADES = {1.0, 0.72, 0.84, 0.9};
    private static final double[] BALL_FALL_TIMES = {BALL1, BALL2, BALL3};

    OldHailstorm() {
        super(userShot(0, 1.15, createPose(-14, 1.05, 0.2, 0.7, 60), createPose(-8, 0.95, 0.2, 0.78, 58)),
                userShot(1.15, BALL1 + 0.15, createPose(-40, 1.25, 0.25, 1.9, 68), createPose(-30, 1.25, 0.25, 2.3, 68)),
                targetShot(BALL1 + 0.15, CRYSTALS, createPose(22, 4.2, 0.8, 1.5, 60), createPose(18, 3.8, 0.7, 1.1, 60)),
                targetShot(CRYSTALS, SHOCKWAVE, createPose(12, 2.8, 0.45, 1.2, 60), createPose(8, 3.3, 0.55, 1.5, 62)),
                targetShot(SHOCKWAVE, 7.0, createPose(-95, 2.4, 4.0, 0, 64), createPose(-100, 2.8, 4.4, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double whirlOpacity = fadeInOut(t, 0, BALL1, 0.2, 0.4);
        double cloudOpacity = fadeInOut(t, CLOUDS, SHOCKWAVE + 0.25, 0.6, 0.4);
        Body user = scene.user;
        Body target = scene.getTarget();
        if (whirlOpacity > 0) {
            for (int i = 0; i < 8; i++) {
                double angle = t * 3.2 + i * Math.PI / 4;
                double radius = user.width() * 0.6 + 0.15 * userSize;
                double y = user.y() + user.height() * (0.2 + 0.1 * i);
                painter.drawRibbon(WIND, user.pointAround(angle, radius, y), user.pointAround(angle + 0.8, radius, y + 0.1 * userSize),
                        userSize * 0.06, argb(PALE, 0.7 * whirlOpacity), true);
            }
        }

        if (whirlOpacity > 0) {
            drawRising(scene, painter, user.feet(), user.width() * 0.8, user.height() * 1.4, 30, 0.9, t, 0, BALL1, HAIL, 0.025 * userSize,
                    new int[]{WHITE, ICY}, 401);
        }
        double targetSize = scene.getTargetSize(target);
        double cloudSpan = Math.max(scene.distance * 0.6, targetSize * 2.5);
        double spread = 1 + 0.7 * (1 - easeOut(t - CLOUDS));
        double[] stormCentre = {(user.x() + target.x()) / 2,
                Math.max(user.y() + user.height() * 1.5, target.y() + targetSize * CLOUD_HEIGHT), (user.z() + target.z()) / 2};
        if (cloudOpacity <= 0) return;
        for (int i = 0; i < 7; i++) {
            double angle = scene.getSliceAngle(i, 0.35, 411, 7) + t * 0.3;
            double distance = cloudSpan * (i == 0 ? 0.08 : 0.3 + 0.45 * scene.hash(412, i)) * spread;
            drawCloud(scene, painter, pointAround(stormCentre, angle, distance,
                    stormCentre[1] + cloudSpan * 0.1 * (scene.hash(413, i) - 0.5)), cloudSpan * (0.2 + 0.08 * scene.hash(414, i)),
                    angle + Math.PI / 2, cloudOpacity, i);
        }
    }

    private static void drawCloud(Scene scene, Painter painter, double[] pos, double halfWidth, double yaw, double opacity, int i) {
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        double baseOffset = (scene.hash(418, i) - 0.5) * halfWidth;
        painter.drawBlock(STORM, pos, halfWidth, halfWidth * 0.26, halfWidth * 0.72, yaw, 0, white(opacity), CLOUD_SHADES);
        for (int k = 0; k < 3; k++) {
            double offsetX = (scene.hash(415, i * 7 + k) - 0.5) * halfWidth * 1.1;
            double offsetZ = (scene.hash(416, i * 7 + k) - 0.5) * halfWidth * 0.7;
            double puffHalfWidth = halfWidth * (0.3 + 0.18 * scene.hash(417, i * 7 + k));
            painter.drawBlock(STORM, new double[]{pos[0] + cos * offsetX - sin * offsetZ, pos[1] + halfWidth * 0.26 + puffHalfWidth * 0.4,
                    pos[2] + sin * offsetX + cos * offsetZ}, puffHalfWidth, puffHalfWidth * 0.42, puffHalfWidth * 0.75, yaw, 0,
                    white(opacity), CLOUD_SHADES);
        }

        painter.drawBlock(STORM, pointAround(pos, yaw, baseOffset, pos[1] - halfWidth * 0.36), halfWidth * 0.5, halfWidth * 0.14,
                halfWidth * 0.45, yaw, 0, white(opacity), CLOUD_SHADES);
        for (int k = 0; k < 2; k++) {
            double[] streakTop = pointAround(pos, yaw, (scene.hash(419, i * 3 + k) - 0.5) * halfWidth * 1.4, pos[1] - halfWidth * 0.3);
            painter.drawRibbon(STREAK, streakTop, add(streakTop, up(-halfWidth * (0.8 + 0.6 * scene.hash(420, i * 3 + k)))),
                    halfWidth * 0.07, argb(PALE, 0.35 * opacity), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double hailOpacity = fadeInOut(t, HAIL_AT, 7.0, 0.4, 0.4);
        double sinceShock = t - SHOCKWAVE;
        if (hailOpacity > 0) {
            for (int i = 0; i < 40; i++) {
                painter.drawSprite(HAIL, getHailPos(scene, body, targetSize, t, i, CLOUD_HEIGHT), targetSize * 0.07,
                        argb(i % 3 == 0 ? WHITE : ICY, 0.9 * hailOpacity), false);
            }
        }

        for (int k = 0; k < 3; k++) {
            double sinceLanding = t - (BALL_FALL_TIMES[k] + 0.45);
            double[] landingPos = body.pointAround(2 * Math.PI * (k * 0.37 + 0.1), targetSize * (k == 2 ? 0.2 : 1.2), body.y());
            if (t >= BALL_FALL_TIMES[k] && sinceLanding < 0) {
                double fallProgress = (t - BALL_FALL_TIMES[k]) / 0.45;
                double ballRadius = targetSize * (k == 2 ? 1.1 : 0.75);
                double[] pos = {landingPos[0] - targetSize * 1.2 * (1 - fallProgress),
                        landingPos[1] + targetSize * 4.5 * (1 - fallProgress * fallProgress) + ballRadius * 0.8, landingPos[2]};
                painter.drawTurned(ICEBALL, pos, ballRadius, t * 2, argb(ICY, 1), false);
                painter.drawSprite(GLOW, pos, ballRadius * 1.4, argb(PALE, 0.3), true);
            }
            if (sinceLanding < 0) continue;
            painter.drawFlat(SHOCK, add(landingPos, up(0.05)), targetSize * (0.4 + 1.2 * easeOut(sinceLanding / 0.4)), 0,
                    argb(PALE, 0.7 * toQuarters(1 - sinceLanding)), true);
            drawBurst(scene, painter, add(landingPos, up(targetSize * 0.3)), targetSize * 2.4, targetSize * 4, 14, sinceLanding, 0.9, PUFF,
                    targetSize * 0.3, new int[]{WHITE, PALE}, false, 431 + k);
            drawBurst(scene, painter, add(landingPos, up(targetSize * 0.3)), targetSize * 3, targetSize * 6, 12, sinceLanding, 0.9, SHARD,
                    targetSize * 0.1, new int[]{CHUNK, ICY}, false, 441 + k);
        }

        if (t >= CRYSTALS) drawCrystals(scene, painter, body, t, targetSize);
        drawOldShock(scene, painter, sinceShock, ICY, WHITE, 3.8);
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double iceOpacity = toQuarters(1 - smooth((sinceShock - 0.9) / 0.6));
        if (!scene.isHit || sinceShock < 0 || iceOpacity <= 0) return;
        for (int i = 0; i < 36; i++) {
            double angle = scene.randomAngle(481, i);
            painter.phase = scene.hash(484, i);
            painter.drawFlat(ICE, body.pointAround(angle, shockRadius * (0.3 + 0.7 * scene.hash(482, i)), body.y() + 0.06),
                    targetSize * (0.18 + 0.14 * scene.hash(483, i)), angle + Math.PI / 2,
                    argb(i % 2 == 0 ? PALE : ICY, 0.85 * iceOpacity), true);
        }

        for (int i = 0; i < 3; i++) {
            painter.drawFlat(SWIRL, body.feet(0.05), targetSize * (0.8 + 0.6 * i) * easeOut(sinceShock / 0.6), -sinceShock * (2 + i),
                    white(0.4 * iceOpacity), true);
        }
    }

    private static void drawCrystals(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceCrystals = t - CRYSTALS;
        double opacity = toQuarters(1 - smooth((t - SHOCKWAVE + 0.2) / 0.4));
        double sinceBreak = t - BREAK;
        painter.drawLightOn(body, 0.4, targetSize * 1.1, PALE, getFlashStrength(sinceCrystals, 0.06, 0.3));
        if (opacity > 0) {
            for (int i = 0; i < 9; i++) {
                double[] base = body.pointAround(scene.getSliceAngle(i, 0.4, 451, 9),
                        targetSize * (0.25 + 0.55 * scene.hash(452, i)), body.y());
                double height = targetSize * (1.2 + 1.4 * scene.hash(453, i)) * easeOut(sinceCrystals / 0.3);
                painter.phase = scene.hash(455, i);
                painter.drawPillar(ICE, base, targetSize * (0.25 + 0.12 * scene.hash(454, i)), height,
                        argb(i % 2 == 0 ? ICY : CRYSTAL, 0.95 * opacity), false);
                painter.drawPillar(ICE, base, targetSize * 0.3, height, argb(BLUE, 0.25 * opacity), true);
            }
        }

        if (sinceBreak >= 0 && sinceBreak < 1.4) {
            for (int i = 0; i < 12; i++) {
                double angle = scene.randomAngle(461, i);
                double speed = targetSize * (1.6 + 1.6 * scene.hash(462, i));
                double halfSize = targetSize * (0.12 + 0.1 * scene.hash(464, i));
                double y = targetSize * (3 + 2 * scene.hash(463, i)) * sinceBreak - 0.5 * targetSize * 9 * sinceBreak * sinceBreak;
                if (y < -0.2 && sinceBreak > 0.3) continue;
                double[] pos = {body.x() + Math.cos(angle) * speed * sinceBreak * 0.7, body.y() + Math.max(0, y) + targetSize * 0.1,
                        body.z() + Math.sin(angle) * speed * sinceBreak * 0.7};
                painter.drawBlock(ICE, pos, halfSize, halfSize, halfSize, sinceBreak * 4 + i, sinceBreak * 3, 0xFF9CD2F4);
            }
        }
        drawBurst(scene, painter, body.atHeight(0.2), targetSize * 3.2, targetSize * 3, 20, sinceBreak, 1.2, PUFF, targetSize * 0.35,
                new int[]{WHITE, PALE, 0xC8D6E8}, false, 471);
    }
}
