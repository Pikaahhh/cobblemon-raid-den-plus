package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldRockfall extends MoveRockfall {
    private static final int DUST = 0xA88C5C;
    private static final int DARK_DUST = 0x5A4A36;
    private static final int PALE = 0xFFE0A8;
    private static final int DARK_ROCK = 0xFF5E4C38;
    private static final double[] LAYER_WIDTHS = {1.0, 0.95, 0.88, 0.8, 0.68, 0.5};

    OldRockfall() {
        super(userShot(0, BREAK, createPose(0, 1.5, 0.3, 0.6, 58), createPose(0, 1.4, 0.3, 0.62, 58)),
                userShot(BREAK, 2.6, createPose(-32, 1.9, 0.12, 0.55, 64, 0.12), createPose(-36, 2.0, 0.12, 1.35, 64, 0.12)),
                targetShot(2.6, SHADOW + 0.3, createPose(20, 1.0, 4.6, 0, 62), createPose(20, 0.9, 4.2, 0, 62)),
                targetShot(SHADOW + 0.3, CRASH, createPose(30, 2.6, 0.2, 2.6, 66), createPose(28, 2.6, 0.2, 1.2, 66)),
                targetShot(CRASH, SHOCKWAVE, createPose(16, 3.6, 0.6, 1.0, 62), createPose(12, 3.9, 0.65, 1.1, 62)),
                targetShot(SHOCKWAVE, 6.8, createPose(-95, 2.5, 3.9, 0, 64), createPose(-100, 2.9, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double arcsOpacity = fadeInOut(t, 0, BREAK + 0.2, 0.15, 0.3);
        double sinceBreak = t - BREAK;
        double pillarHalfWidth = userSize * 0.26;
        double pillarHeight = userSize * 1.35;
        Body user = scene.user;
        double[] pillarPos = scene.getPosInFront(0, 0.35, 0);
        pillarPos[1] = user.y();
        for (int i = 0; i < 2; i++) {
            painter.drawPlane(RING, user.atHeight(0.45), scene.getUprightAxes(Math.max(user.height(), user.width()) * (0.8 + 0.12 * i), 0),
                    argb(i == 0 ? WHITE : 0xFFB0D8, 0.2 * arcsOpacity), true);
        }

        if (sinceBreak < 0 || t >= RISE + 0.5) return;
        double riseProgress = easeOut(sinceBreak / (HEAVE - BREAK + 0.5));
        double flyProgress = easeIn((t - RISE + 0.2) / 0.7);
        drawPillar(scene, painter, add(pillarPos, up(-pillarHeight * 1.05 * (1 - riseProgress) + userSize * 5 * flyProgress)),
                pillarHalfWidth, pillarHeight, 0.08);
        if (flyProgress < 0.5) {
            drawBurst(scene, painter, add(pillarPos, up(pillarHalfWidth * 0.3)), userSize * 1.4, -userSize * 0.2, 22, t - HEAVE, 1.4, PUFF,
                    userSize * 0.16, new int[]{DUST, DARK_DUST}, false, 1001);
        }

        if (sinceBreak >= 1.2) return;
        for (int i = 0; i < 8; i++) {
            double age = sinceBreak - 0.08 * i;
            double angle = scene.randomAngle(1002, i);
            double size = pillarHalfWidth * 0.25;
            double[] pos = {pillarPos[0] + Math.cos(angle) * pillarHalfWidth * (1.2 + age),
                    pillarPos[1] + Math.max(0, pillarHalfWidth * 3 * age - userSize * 3 * age * age) + size,
                    pillarPos[2] + Math.sin(angle) * pillarHalfWidth * (1.2 + age)};
            if (age >= 0) painter.drawBlock(ROCK, pos, size, size, size, age * 4, age * 3, DARK_ROCK);
        }
    }

    private static void drawPillar(Scene scene, Painter painter, double[] base, double halfWidth, double height, double lean) {
        double yaw = Math.atan2(scene.forward[2], scene.forward[0]) + 0.3;
        double layerHeight = height / LAYER_WIDTHS.length;
        for (int i = 0; i < LAYER_WIDTHS.length; i++) {
            double widthRatio = LAYER_WIDTHS[i];
            double y = layerHeight * (i + 0.5);
            painter.drawBlock(ROCK, pointAround(base, yaw, lean * y, base[1] + y), halfWidth * widthRatio, layerHeight * 0.5 + 0.01,
                    halfWidth * widthRatio * 0.85, yaw + 0.06 * (i % 3 - 1), 0, i % 2 == 0 ? 0xFFCCBC64 : 0xFFB0A052);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double pillarHalfWidth = targetSize * 0.78;
        double pillarHeight = targetSize * 3.0;
        double sinceCrash = t - CRASH;
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        painter.drawFlat(DISC, groundPos, pillarHalfWidth * 2.6 * smooth(t - SHADOW + 0.2), 0,
                argb(0x14100C, 0.7 * fadeInOut(t, SHADOW - 0.2, CRASH + 0.1, 0.3, 0.05)), false);
        if (t >= SHADOW && sinceCrash < 0) {
            double fallProgress = (t - SHADOW) / (CRASH - SHADOW);
            drawPillar(scene, painter, body.feet(-pillarHeight * 0.2,
                    targetSize * 7 * (1 - (easeIn(fallProgress) * 0.8 + fallProgress * 0.2))), pillarHalfWidth, pillarHeight, 0.14);
        }

        if (sinceCrash >= 0) drawCrash(scene, painter, body, t, targetSize, pillarHalfWidth, pillarHeight);
        if (scene.isHit) painter.drawLightOn(body, 0.4, targetSize * 1.6, 0xFFA040, fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 0.5, 0.04, 0.4));
        drawOldShock(scene, painter, sinceShock, DUST, PALE, 3.8);
        double shockRadius = targetSize * (0.6 + 3.6 * easeOut(sinceShock / 1.1));
        double opacity = toQuarters(1 - smooth((sinceShock - 0.9) / 0.5));
        if (!scene.isHit || sinceShock < 0) return;
        if (opacity > 0) {
            for (int i = 0; i < 30; i++) {
                double angle = scene.getSliceAngle(i, 1, 1021, 30);
                painter.drawTurned(PUFF, body.pointAround(angle, shockRadius, body.y() + targetSize * (0.15 + 0.2 * scene.hash(1022, i))),
                        targetSize * 0.4, angle + sinceShock, argb(i % 2 == 0 ? DARK_DUST : DUST, 0.85 * opacity), false);
            }
        }

        for (int i = 0; i < 40; i++) {
            painter.drawSprite(SAND, body.pointAround(scene.randomAngle(1023, i) + sinceShock * 1.5,
                    targetSize * 3.5 * Math.sqrt(scene.hash(1024, i)), body.y() + targetSize * 1.5 * scene.hash(1025, i)), targetSize * 0.12,
                    argb(DUST, 0.8 * fadeInOut(t, SHOCKWAVE + 0.3, 6.8, 0.3, 0.4)), false);
        }
    }

    private static void drawCrash(Scene scene, Painter painter, Body body, double t, double targetSize, double pillarHalfWidth,
            double pillarHeight) {
        double sinceCrash = t - CRASH;
        double sinkProgress = smooth((t - SHOCKWAVE) / 0.45);
        double goldOpacity = fadeInOut(t, CRASH, CRASH + 0.45, 0.02, 0.3);
        if (sinkProgress < 1) {
            drawPillar(scene, painter, body.feet(-pillarHeight * (0.2 + 0.9 * sinkProgress)), pillarHalfWidth, pillarHeight, 0.14);
        }
        painter.drawLightOn(body, 0.15, targetSize * 1.5, PALE, getFlashStrength(sinceCrash, 0.05, 0.3));
        if (sinkProgress < 1) {
            for (int i = 0; i < 12; i++) {
                double angle = scene.getSliceAngle(i, 0.4, 1031, 12);
                double popHeight = Math.max(0, Math.sin(Math.min(1, sinceCrash / 0.35) * Math.PI)) * targetSize * 0.3;
                double size = pillarHalfWidth * (0.22 + 0.16 * scene.hash(1033, i));
                painter.drawBlock(ROCK, body.pointAround(angle, pillarHalfWidth * (1.25 + 0.5 * scene.hash(1032, i)),
                        body.y() + size * 0.5 + popHeight - size * 1.6 * sinkProgress), size, size, size, angle + i,
                        0.35 * (scene.hash(1034, i) - 0.5), i % 2 == 0 ? 0xFF806A4C : DARK_ROCK);
            }
        }

        for (int i = 0; i < 3; i++) {
            painter.drawTurned(BURST, add(body.feet(targetSize * 0.2),
                    mul(mul(getDirection(2 * Math.PI * (i + 0.3) / 3 + 0.5, 0), pillarHalfWidth), 1.1)),
                    targetSize * (0.3 + 0.5 * easeOut(sinceCrash / 0.15)), i * 0.7, white(0.9 * goldOpacity), false);
        }
        drawBurst(scene, painter, body.feet(targetSize * 0.2), targetSize * 3, -targetSize * 0.3, 26, sinceCrash, 1.8, PUFF,
                targetSize * 0.4, new int[]{0xD8C490, DUST}, false, 1011);
        for (int i = 0; i < 14 && sinceCrash < 1.5; i++) {
            double angle = scene.randomAngle(1012, i);
            double speed = targetSize * (1.4 + scene.hash(1013, i));
            double size = targetSize * (0.07 + 0.06 * scene.hash(1015, i));
            double y = targetSize * (2 + 2 * scene.hash(1014, i)) * sinceCrash - 0.5 * targetSize * 8 * sinceCrash * sinceCrash;
            if (y >= -0.2 || sinceCrash <= 0.3) {
                painter.drawBlock(ROCK, new double[]{body.x() + Math.cos(angle) * speed * sinceCrash, body.y() + Math.max(0, y) + size,
                        body.z() + Math.sin(angle) * speed * sinceCrash}, size, size, size, sinceCrash * 4 + i, sinceCrash * 3, DARK_ROCK);
            }
        }
        painter.drawFlat(SHOCK, body.feet(0.05), targetSize * (0.6 + 2 * easeOut(sinceCrash / 0.7)), 0,
                argb(DUST, 0.7 * (1 - sinceCrash / 0.7)), true);
    }
}
