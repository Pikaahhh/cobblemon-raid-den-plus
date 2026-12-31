package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawShock;
import static dev.raiddenplus.maxmove.MoveQuake.drawCurtain;
import static dev.raiddenplus.maxmove.MoveQuake.drawDust;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveRockfall extends Move {
    static final double BREAK = 1.0;
    static final double HEAVE = 1.25;
    static final double RISE = 2.2;
    static final double SHADOW = 169 / 60.0;
    static final double CRASH = 229 / 60.0;
    static final double SHOCKWAVE = 319 / 60.0;
    private static final double LIFT = 21 / 60.0;
    private static final double DUST_AT = 38 / 60.0;
    private static final double ROCK_RADIUS_PER_HEIGHT = 0.38;
    private static final double[] SPIKE_TIMES = {251 / 60.0, 263 / 60.0, 271 / 60.0, 283 / 60.0, 295 / 60.0, 305 / 60.0};
    private static final int GOLD = 0xFFC848;

    private static final int STONE_Y = 576 * CELL_SIZE;
    private static final int STONE_TOP_Y = STONE_Y + 128;
    private static final int RUBBLES_Y = STONE_Y + 192;
    private static final int BITS_Y = STONE_Y + 256;
    private static final int SPLASHES_Y = STONE_Y + 288;
    private static final int SPIKES_Y = STONE_Y + 352;
    private static final int BURSTS_Y = STONE_Y + 416;
    private static final int GROUNDS_Y = STONE_Y + 544;
    private static final int SHADE_Y = STONE_Y + 672;
    private static final int GUSTS_Y = STONE_Y + 800;
    private static final int SMALL_SPRITES_Y = STONE_Y + 992;
    static final int SAND_WALLS_Y = STONE_Y + 864;
    private static final int[][] ROCK_BOXES = {{-18, 0, -14, 18, 51, 14}, {-24, 0, -19, 21, 11, 18}, {18, 14, -9, 27, 41, 12},
            {-27, 9, -11, -18, 36, 8}, {-14, 0, 14, 9, 29, 24}, {-2, 29, 14, 14, 44, 20}, {-18, 51, -14, 9, 60, 11},
            {-16, 60, -10, -1, 64, 7}, {9, 51, -10, 15, 56, 10}, {-11, 11, -24, 13, 42, -14}, {-23, 36, -8, -18, 48, 7},
            {18, 41, -5, 22, 48, 9}, {9, 0, 18, 22, 17, 23}, {21, 0, -11, 29, 7, 9}, {-22, 11, 8, -14, 22, 20}};
    private static final int[] ROCK_SIDES = {0, STONE_Y, 256, 64};
    private static final BoxPictures ROCK_SKIN = new BoxPictures(ROCK_SIDES, new int[]{0, STONE_TOP_Y, 64, 64}, ROCK_SIDES);

    MoveRockfall() {
        this(userShot(0, BREAK, createPose(-14, 1.5, 0.3, 0.5, 64), createPose(-18, 1.6, 0.3, 0.55, 64)),
                userShot(BREAK, 2.65, createPose(-40, 2.3, 0.2, 0.7, 68, 0.12), createPose(-46, 2.5, 0.2, 1.25, 68, 0.12)),
                targetShot(2.65, SHADOW + 0.45, createPose(22, 3.2, 3.4, 0.1, 62), createPose(20, 3.3, 3.2, 0.2, 62)),
                targetShot(SHADOW + 0.45, CRASH, createPose(26, 5.2, 0.35, 2.2, 68), createPose(22, 5.4, 0.35, 1.6, 68)),
                targetShot(CRASH, SHOCKWAVE, createPose(18, 5.2, 0.9, 1.35, 66), createPose(12, 5.7, 1.1, 1.35, 66)),
                targetShot(SHOCKWAVE, 6.8, createPose(4, 5.6, 2.1, 0.6, 62), createPose(-3, 6.8, 2.5, 0.5, 64)));
    }

    MoveRockfall(Shot... shots) {
        super("Max Rockfall", 6.8, BREAK, flinchAt(CRASH, SHOCKWAVE), shots, playAlways("rockfall", 2 / 60.0),
                playOnHit("rockfall_shock", 310 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t < LIFT || t >= SHADOW + 0.1) return;

        Body user = scene.user;
        double userSize = scene.getUserSize();
        double height = userSize * 1.75;
        double radius = height * ROCK_RADIUS_PER_HEIGHT;
        double opacity = toQuarters((SHADOW + 0.1 - t) / 0.2);
        double sinceDust = t - DUST_AT;
        double sinceBreak = t - BREAK;
        double[] spot = scene.getPosInFront(0, 0.25 + 1.75 * ROCK_RADIUS_PER_HEIGHT, 0);
        spot[1] = user.y() + 0.03;
        if (sinceBreak <= 0.5) {
            for (int i = 0; i < 18; i++) {
                double cycles = (t - LIFT) / 0.8 + scene.hash(1101, i) - 0.5;
                double age = fraction(cycles);
                if (cycles >= 0) {
                    drawBit(painter, user.pointAround(scene.randomAngle(1102, i),
                            user.getHalfWidth() + userSize * (0.1 + 0.6 * scene.hash(1103, i)),
                            user.y() + 0.03 + userSize * (0.04 + 0.75 * age)),
                            userSize * (0.05 + 0.06 * scene.hash(1104, i)) * toQuarters((1 - age) / 0.25), i, t, opacity);
                }
            }
        }

        if (sinceDust < 0) return;
        drawGroundFrame(painter, spot, radius * 2.3 * easeOut(sinceDust / 0.3), 0.4, GROUNDS_Y, 2, opacity);
        drawDust(scene, painter, spot, radius * 0.8, userSize * 0.5, sinceDust, 1.1, 2, 1105);
        drawBits(scene, painter, spot, radius * 0.8, userSize * 0.7, 14, sinceDust, 1.1, 1110);
        if (sinceBreak < 0) return;
        double rise = 1.06 * easeOut(sinceBreak / (HEAVE - BREAK + 0.35));
        double flyAway = easeIn((t - RISE + 0.25) / 0.75);
        double shake = 0;
        if (sinceBreak < 0.5) shake = userSize * 0.02 * Math.sin(sinceBreak * 90);
        if (flyAway < 1) {
            drawGreatRock(scene, painter, add(spot, new double[]{shake, height * (rise - 1.08) + userSize * 5.5 * flyAway, 0}), height,
                    0.05, WHITE);
        }

        for (int i = 0; i < 5; i++) {
            double angle = 2 * Math.PI * (i + 0.3) / 5;
            double[] foot = add(spot, new double[]{Math.cos(angle) * radius * 1.05, 0, Math.sin(angle) * radius * 0.9});
            if (dot(sub(foot, spot), sub(painter.cameraPos, spot)) < 0.35 * radius * lengthOf(sub(painter.cameraPos, spot))) {
                drawCurtain(painter, foot, radius * 0.42, height * (0.34 + 0.3 * scene.hash(1115, i)) * Math.min(1, rise),
                        (sinceBreak - 0.04 * i) / 1.3, t, i);
            }
        }

        drawRubble(scene, painter, spot, radius * 1.3, userSize * 0.24, 10, sinceBreak / 0.2, 1 - smooth((t - RISE - 0.3) / 0.3),
                opacity, 1116);
        drawDust(scene, painter, spot, radius, userSize * 0.75, sinceBreak, 1.5, 2, 1120);
        drawBits(scene, painter, spot, radius, userSize, 26, sinceBreak, 1.5, 1125);
        drawBits(scene, painter, spot, radius, userSize, 14, t - RISE, 1.0, 1130);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double height = targetSize * 4.0;
        double radius = height * ROCK_RADIUS_PER_HEIGHT;
        double sinceCrash = t - CRASH;
        double sinceShockwave = t - SHOCKWAVE;
        double opacity = toQuarters(1 - sinceShockwave / 0.35);
        double[] feet = body.feet(0.04);
        double[] foot = add(feet, mul(scene.forward, targetSize * 1.35));
        drawFlat(painter, add(feet, mul(scene.forward, targetSize * 0.35)), targetSize * (0.9 + 2.0 * smooth((t - SHADOW + 0.15) / 0.95)),
                0.3, 128, SHADE_Y, 128, fadeInOut(t, SHADOW - 0.15, CRASH + 0.04, 0.3, 0.04));
        if (t >= SHADOW + 0.3 && sinceCrash < 0) {
            double progress = (t - SHADOW - 0.3) / (CRASH - SHADOW - 0.3);
            double fallHeight = targetSize * 8.5 * (1 - progress * progress);
            drawGreatRock(scene, painter, add(foot, up(-height * 0.10 + fallHeight)), height, 0.17, WHITE);
            for (int i = 0; i < 10; i++) {
                double angle = scene.randomAngle(1141, i);
                double[] offset = {Math.cos(angle) * radius * 1.2, fallHeight + height * (scene.hash(1142, i) + 0.5 * progress),
                        Math.sin(angle) * radius * 1.2};
                drawBit(painter, add(foot, offset), targetSize * 0.12, i, t, 1);
            }
        }

        if (sinceCrash < 0) return;
        int frame = 2;
        if (sinceCrash < 0.08) frame = 0;
        else if (sinceCrash < 0.5 || t >= SPIKE_TIMES[2]) frame = 1;
        drawGroundFrame(painter, add(feet, mul(scene.forward, targetSize * 0.3)), targetSize * 2.9 * (frame == 0 ? 0.85 : 1), 0.9, GROUNDS_Y,
                frame, opacity);
        painter.drawLightOn(body, 0.2, targetSize * 1.4, 0xFFE8AC, getFlashStrength(sinceCrash, 0.05, 0.3));
        drawGlare(painter, painter.getPosInFront(body, 0.4, 0.5), targetSize * 2.7, sinceCrash, 0.42, 0.3);
        if (sinceShockwave < 0.08) {
            double jolt = 0;
            if (sinceCrash < 0.25) jolt = targetSize * 0.05 * Math.sin(sinceCrash * 70) * (1 - sinceCrash / 0.25);
            drawGreatRock(scene, painter, add(foot, new double[]{jolt, -height * 0.10, 0}), height, 0.17,
                    mixRgb(WHITE, 0xFFE0D0, smooth((t - SPIKE_TIMES[3]) / 0.4)));
        }

        drawRubble(scene, painter, feet, targetSize * 1.55, targetSize * 0.46, 15, sinceCrash / 0.16, 1,
                1 - smooth((sinceShockwave - 0.9) / 0.3), 1151);
        drawSplashes(scene, painter, feet, targetSize * 1.35, targetSize * 0.85, 9, sinceCrash, 0.55, 1155);
        drawSplashes(scene, painter, feet, targetSize * 1.9, targetSize * 0.6, 8, sinceCrash - 0.14, 0.5, 1159);
        drawDust(scene, painter, foot, radius, targetSize * 0.9, sinceCrash, 1.4, 2, 1163);
        drawBoulders(scene, painter, body, targetSize, 13, sinceCrash, 1.6, 1167);
        drawBits(scene, painter, feet, targetSize * 1.1, targetSize * 1.35, 34, sinceCrash, 1.5, 1171);
        for (int spikeWave = 0; spikeWave < SPIKE_TIMES.length; spikeWave++) {
            double sinceSpikes = t - SPIKE_TIMES[spikeWave];
            if (sinceShockwave < 0) {
                for (int i = 0; i < 4 + spikeWave; i++) {
                    double angle = scene.getSliceAngle(i, 1, 1175 + spikeWave, 4 + spikeWave);
                    double progress = (sinceSpikes - 0.02 * i) / 0.28;
                    double halfSize = targetSize * (0.42 + 0.09 * spikeWave) * (0.8 + 0.4 * scene.hash(1181 + spikeWave, i));
                    double[] pos = {foot[0] + Math.cos(angle) * radius * 1.25, body.y(), foot[2] + Math.sin(angle) * radius * 1.15};
                    if (progress >= 0 && progress < 1) {
                        drawPillar(painter, pos, halfSize, halfSize * 2, 64 * (int) (progress * 4), SPIKES_Y, 64, 64,
                                white(getNearFade(painter, pos, halfSize)));
                    }
                }
            }
            if (sinceSpikes >= 0) {
                painter.drawLight(add(foot, up(targetSize * 0.2)), targetSize * (0.7 + 0.12 * spikeWave), GOLD,
                        0.45 * (1 - sinceSpikes / 0.2));
            }
        }

        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.8, 0xFFD566, SAND, 0xE0C080);
        if (sinceShockwave < 0) return;
        painter.drawLightOn(body, 0.4, targetSize * 1.5, GOLD, 1 - sinceShockwave / 0.4);
        drawGlare(painter, add(foot, up(height * 0.4)), targetSize * 2.3, sinceShockwave, 0.4, 1.1);
        drawBoulders(scene, painter, body, targetSize, 12, sinceShockwave, 1.4, 1187);
        drawBits(scene, painter, feet, targetSize * 0.8, targetSize * 1.5, 30, sinceShockwave, 1.4, 1191);
        if (scene.isHit) drawSandstorm(scene, painter, body, feet, targetSize, sinceShockwave);
    }

    private static void drawSandstorm(Scene scene, Painter painter, Body body, double[] feet, double targetSize, double sinceShockwave) {
        double opacity = toQuarters((6.8 - SHOCKWAVE - sinceShockwave) / 0.3);
        for (int layer = 0; layer < 3; layer++) {
            double progress = (sinceShockwave - 0.12 * layer) / 1.3;
            double height = targetSize * (1.1 - 0.12 * layer) * Math.min(1, progress / 0.12) * (1 - 0.45 * smooth((progress - 0.5) / 0.5));
            if (progress > 0 && progress < 1) {
                drawWall(painter, feet, targetSize * (1.1 + (3.9 - 0.7 * layer) * easeOut(progress * 1.2)), 1.06, height,
                        0.7 * layer + (layer % 2 == 0 ? 0.25 : -0.25) * sinceShockwave, 1,
                        SAND_WALLS_Y + 32 * ((getLoopFrame(sinceShockwave, 10, 4) + layer) % 4),
                        white(opacity * toQuarters((1 - progress) / 0.2)), BOTH_SIDES);
            }
        }

        for (int i = 0; i < 12; i++) {
            double angle = 2 * Math.PI * i / 12 + sinceShockwave * (1.5 + 0.4 * (i % 3));
            double appearOpacity = toQuarters((sinceShockwave - 0.04 * i) / 0.2) * opacity;
            double[] pos = body.pointAround(angle, targetSize * (1.5 + 0.8 * (i % 4)) * easeOut(sinceShockwave / 0.5),
                    body.y() + targetSize * (0.35 + 0.28 * (i % 5)));
            drawPlane(painter, pos, new double[]{-Math.sin(angle) * targetSize * 1.05, 0, Math.cos(angle) * targetSize * 1.05},
                    up(targetSize * 0.5), 128 * (i % 2), GUSTS_Y, 128, 64,
                    white(0.94 * appearOpacity * getNearFade(painter, pos, targetSize)));
        }

        for (int i = 0; i < 46; i++) {
            double[] pos = body.pointAround(scene.randomAngle(1195, i) + sinceShockwave * 2.2,
                    targetSize * 3.8 * Math.sqrt(scene.hash(1196, i)) * easeOut(sinceShockwave / 0.5),
                    body.y() + targetSize * (0.1 + 1.7 * scene.hash(1197, i)));
            drawSolidCard(painter, pos, targetSize * 0.26, 0, 32 * (i % 4), SMALL_SPRITES_Y, 32,
                    opacity * toQuarters((sinceShockwave - 0.2) / 0.2) * getNearFade(painter, pos, 0.2));
        }
    }

    private static void drawGreatRock(Scene scene, Painter painter, double[] base, double height, double lean, int rgb) {
        drawModel(painter, base, getAxes(Math.atan2(scene.forward[2], scene.forward[0]) + 4.3, 0, -lean), height / 64, ROCK_BOXES, ROCK_SKIN,
                64, argb(rgb, 1));
    }

    private static void drawGlare(Painter painter, double[] pos, double halfSize, double since, double life, double angle) {
        double progress = since / life;
        if (since >= 0 && since < life) {
            drawSolidCard(painter, pos, halfSize * (0.6 + 0.4 * easeOut(progress * 2.5)), angle, progress < 0.4 ? 0 : 128, BURSTS_Y, 128,
                    getNearFade(painter, pos, halfSize * 0.3));
        }
    }

    private static void drawRubble(Scene scene, Painter painter, double[] feet, double radius, double size, int count, double progress,
            double visibleAmount, double opacity, long salt) {
        double pop = 1;
        if (progress < 1) pop = easeOut(progress) * (1 + 1.1 * Math.sin(Math.PI * Math.min(1, progress)));
        if (progress > 0 && visibleAmount > 0) {
            for (int i = 0; i < count; i++) {
                double angle = scene.getSliceAngle(i, 0.5, salt, count);
                double halfSize = size * (0.65 + 0.6 * scene.hash(salt + 1, i))
                        * (1 - 0.4 * smooth((getFacing(painter, feet, angle) - 0.6) / 0.35));
                int kind = (int) (scene.hash(salt + 3, i) * 7);
                int column = kind < 3 ? kind + 1 : kind - 3;
                int pictureY = kind < 3 ? STONE_TOP_Y : RUBBLES_Y;
                drawFadingCard(painter, pointAround(feet, angle, radius * (0.9 + 0.35 * scene.hash(salt + 2, i)),
                        feet[1] + halfSize * (0.62 * pop - 1.5 * (1 - visibleAmount))), halfSize, 0, 64 * column, pictureY, 64,
                        toQuarters(opacity));
            }
        }
    }

    private static void drawSplashes(Scene scene, Painter painter, double[] feet, double radius, double halfSize, int count, double since,
            double life, long salt) {
        for (int i = 0; i < count; i++) {
            double progress = (since - 0.03 * (i % 3)) / life;
            if (progress >= 0 && progress < 1) {
                drawFadingCard(painter, pointAround(feet, scene.getSliceAngle(i, 0.5, salt, count), radius * (1 + 0.25 * easeOut(progress)),
                        feet[1] + halfSize * 0.82), halfSize, 0, 64 * (int) (progress * 4), SPLASHES_Y, 64, 1);
            }
        }
    }

    private static void drawBoulders(Scene scene, Painter painter, Body body, double targetSize, int count, double since, double life,
            long salt) {
        for (int i = 0; i < count && since >= 0 && since < life; i++) {
            double halfSize = targetSize * (0.16 + 0.26 * scene.hash(salt + 1, i));
            double speed = targetSize * (1.3 + 1.9 * scene.hash(salt + 2, i));
            double y = targetSize * (2.4 + 2.6 * scene.hash(salt + 3, i)) * since - 0.5 * targetSize * 4.6 * since * since;
            if (y >= -halfSize) {
                drawFadingCard(painter, body.pointAround(scene.getSliceAngle(i, 0.8, salt, count), targetSize * 0.9 + speed * since,
                        body.y() + targetSize * 0.1 + y), halfSize, Math.PI / 4 * Math.floor(since * (4 + 4 * scene.hash(salt + 4, i)) + i),
                        64 * (i % 4), RUBBLES_Y, 64, 1);
            }
        }
    }

    private static void drawBit(Painter painter, double[] pos, double halfSize, int i, double t, double alpha) {
        drawFadingCard(painter, pos, halfSize, Math.PI / 4 * ((getLoopFrame(t, 8, 8) + i) % 8), 32 * (i % 8), BITS_Y, 32, alpha);
    }

    private static void drawBits(Scene scene, Painter painter, double[] feet, double radius, double size, int count, double since,
            double life, long salt) {
        for (int i = 0; i < count && since >= 0 && since < life; i++) {
            double y = size * (1.6 + 2.6 * scene.hash(salt + 2, i)) * since - 0.5 * size * 5 * since * since;
            if (y >= 0) {
                drawBit(painter, pointAround(feet, scene.randomAngle(salt, i), radius + size * (0.2 + 1.2 * scene.hash(salt + 1, i)) * since,
                        feet[1] + y), size * (0.05 + 0.09 * scene.hash(salt + 1, i + 40)), i, since, 1);
            }
        }
    }
}
