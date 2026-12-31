package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldFlutterby extends MoveFlutterby {
    private static final int[] SHARD_COLOURS = {DARK, TEAL, DARK, LIME};
    private static final int[] SLASH_COLOURS = {LIME, CYAN, YELLOW};

    OldFlutterby() {
        super(userShot(0, SWARM + 0.2, createPose(8, 1.6, 0.3, 0.55, 58), createPose(4, 1.45, 0.32, 0.6, 58)),
                targetShot(SWARM + 0.2, BIG_FLASH, createPose(26, 3.6, 0.6, 0.7, 60), createPose(22, 3.3, 0.55, 0.7, 60)),
                targetShot(BIG_FLASH, SHOCKWAVE, createPose(12, 3.0, 0.3, 0.9, 62), createPose(8, 3.4, 0.35, 1.0, 62)),
                targetShot(SHOCKWAVE, 6.3, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(scene.getTarget());
        Body user = scene.user;
        Body target = scene.getTarget();
        for (int k = 0; k < 4; k++) {
            double sinceBurst = t - SPARKLES[k][0];
            if (sinceBurst < 0 || sinceBurst > 0.6) continue;
            double[] pos = add(scene.getMoveStart(0.15),
                    new double[]{(scene.hash(701, k) - 0.5) * userSize * 0.6, (scene.hash(702, k) - 0.5) * userSize * 0.5,
                    (scene.hash(703, k) - 0.5) * userSize * 0.6});
            painter.drawTurned(FLASH, pos, userSize * 0.18 * (1 - sinceBurst / 0.6), sinceBurst * 4, argb(GLITTER[k], 0.9), true);
            drawBurst(scene, painter, pos, userSize * 1.2, 0, 10, sinceBurst, 0.6, SPARK, userSize * 0.025, GLITTER, true, 704 + k);
        }

        for (int i = 0; i < 30; i++) {
            if (t < 31 / 60.0 + 0.5 * scene.hash(711, i) || t > DOME + 0.1) continue;
            double leaveTime = SWARM + 0.4 * scene.hash(712, i);
            double arriveTime = ARRIVE + 0.4 * scene.hash(713, i);
            double angle = scene.randomAngle(714, i) + t * 2.2;
            double heightShare = scene.hash(715, i);
            double[] pos = target.pointAround(angle, (target.width() * 0.6 + targetSize * 0.5) * (1 - 0.4 * smooth((t - arriveTime) / 0.6)),
                    target.y() + targetSize * (0.2 + 0.8 * heightShare));
            if (t < leaveTime) {
                pos = user.pointAround(angle, user.width() * 0.6 + userSize * 0.25, user.y() + user.height() * (0.3 + 0.6 * heightShare));
            } else if (t < arriveTime) {
                double[] flightStart = scene.getPosInFront(0.3 + 0.6 * heightShare, 0.3, (scene.hash(716, i) - 0.5) * 1.2);
                double[] flightMiddle = add(lerp(flightStart, target.atHeight(0.5), 0.5),
                        new double[]{(scene.hash(717, i) - 0.5) * scene.distance * 0.6, scene.distance * 0.15 * scene.hash(718, i),
                        (scene.hash(719, i) - 0.5) * scene.distance * 0.6});
                pos = getCurvePoint(flightStart, flightMiddle, pos, smooth((t - leaveTime) / (arriveTime - leaveTime)));
            }
            double size = lerp(userSize * 0.06, targetSize * 0.12, smooth((t - leaveTime) / Math.max(0.01, arriveTime - leaveTime)))
                    * (1 + 0.4 * scene.hash(720, i));
            painter.drawCard(BUTTERFLY, pos, size * (0.35 + 0.65 * Math.abs(Math.sin(t * 22 + i))), size,
                    argb(GLITTER[i % 6], 0.95), false);
            painter.drawSprite(GLOW, pos, size * 1.3, argb(GLITTER[i % 6], 0.3), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double slashOpacity = fadeInOut(t, HITS, BIG_FLASH + 0.2, 0.05, 0.3);
        double sinceDome = t - DOME;
        double[] middle = body.atHeight(0.45);
        if (slashOpacity > 0) {
            for (int i = 0; i < 4; i++) {
                long id = (int) Math.floor((t - HITS) / 0.1) * 4L + i;
                double[] halfSlash = mul(scene.getUprightAxes(1, Math.PI * scene.hash(731, id))[0],
                        targetSize * (0.9 + 0.5 * scene.hash(732, id)));
                double[] slashMiddle = add(middle, new double[]{(scene.hash(733, id) - 0.5) * targetSize * 0.6,
                        (scene.hash(734, id) - 0.5) * targetSize * 0.6, 0});
                painter.drawRibbon(STREAK, sub(slashMiddle, halfSlash), add(slashMiddle, halfSlash), targetSize * 0.12,
                        argb(SLASH_COLOURS[i % 3], 0.9 * slashOpacity), true);
            }
        }

        painter.drawSprite(PUFF, middle, targetSize * 1.1 * slashOpacity, white(0.65 * slashOpacity), false);
        for (int i = 0; i < 6; i++) {
            double sinceFlash = t - (FLASHES + 0.07 * i);
            double[] offset = {(scene.hash(741, i) - 0.5) * targetSize, (scene.hash(742, i) - 0.5) * targetSize,
                    (scene.hash(743, i) - 0.5) * targetSize};
            if (sinceFlash >= 0 && sinceFlash <= 0.25) {
                painter.drawTurned(FLASH, add(middle, offset), targetSize * 0.35 * (1 - sinceFlash / 0.25), sinceFlash * 5,
                        white(0.9), true);
            }
        }

        painter.drawLightOn(body, 0.45, targetSize * 1.2, 0xE8FFE0, fadeInOut(t, BIG_FLASH, BIG_FLASH + 0.4, 0.05, 0.3));
        if (sinceDome >= 0) {
            drawDome(scene, painter, body, t, targetSize);
            drawBurst(scene, painter, middle, targetSize * 3.6, targetSize * 3, 34, sinceDome - 0.75, 1.4, SHARD, targetSize * 0.12,
                    SHARD_COLOURS, false, 751);
        }
        drawOldShock(scene, painter, t - SHOCKWAVE, LIME, GREEN, 3.6);
        if (scene.isHit && t >= SHOCKWAVE) drawShards(scene, painter, body, targetSize, t - SHOCKWAVE);
    }

    private static void drawDome(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceDome = t - DOME;
        double growth = easeOut(sinceDome / 0.3);
        double opacity = toQuarters(1 - smooth((sinceDome - 0.75) / 0.45));
        double radius = targetSize * 1.7 * growth;
        double turn = Math.floor(sinceDome * 10) * 0.05;
        double[] groundPos = body.feet(0.02);
        if (opacity <= 0) return;
        painter.drawDome(SOLID, groundPos, radius, radius * 0.85, turn, argb(LIME, 0.3 * opacity), false);
        painter.drawDome(CRACK, groundPos, radius * 1.01, radius * 0.86, -turn * 1.5, argb(LIME, 0.8 * opacity), true);
        painter.drawDome(CRACK, groundPos, radius * 0.97, radius * 0.82, turn * 2 + 0.3, argb(CYAN, 0.45 * opacity), true);
        for (int i = 0; i < 2; i++) {
            int spinWay = -1;
            int rgb = LIME;
            if (i == 0) {
                spinWay = 1;
                rgb = CYAN;
            }
            painter.drawFlat(RING, body.feet(0.05, targetSize * 0.04 * i), radius * (1.02 + 0.08 * i), sinceDome * spinWay,
                    argb(rgb, 0.8 * opacity), true);
        }

        drawRising(scene, painter, groundPos, radius * 0.95, radius * 0.9, 30, 0.6, t, DOME, DOME + 0.9, SHARD, targetSize * 0.07,
                SHARD_COLOURS, 752);
        for (int i = 0; i < 14; i++) {
            double size = 0.7 + 0.3 * scene.hash(754, i);
            painter.phase = scene.hash(755, i);
            painter.drawPillar(WISP, body.pointAround(scene.getSliceAngle(i, 1, 753, 14), radius, body.y()), targetSize * 0.12 * size,
                    targetSize * 0.4 * size * growth, argb(i % 3 == 0 ? CYAN : 0x3C9CFF, 0.85 * opacity), true);
        }
        painter.phase = 0;
    }
}
