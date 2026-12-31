package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawShock;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveOoze extends Move {
    static final double BUBBLES = 6 / 60.0;
    static final double POOL = 31 / 60.0;
    static final double POOL1 = 97 / 60.0;
    static final double PILLAR1 = 112 / 60.0;
    static final double PILLAR2 = 127 / 60.0;
    static final double SPIRE = 167 / 60.0;
    static final double BURST = 186 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    private static final int BLUSH = 0xF0C4FF;
    private static final int SPIKES_Y = 608 * CELL_SIZE;
    private static final int CROWNS_Y = SPIKES_Y + 224;
    private static final int DROPS_Y = SPIKES_Y + 272;
    private static final int BUBBLES_Y = SPIKES_Y + 280;
    private static final int POOLS_Y = SPIKES_Y + 304;
    private static final int PUDDLES_Y = SPIKES_Y + 368;
    private static final int SPLATS_Y = SPIKES_Y + 464;
    private static final int FIELD_Y = SPIKES_Y + 496;
    private static final int[][] SMALL_SPIKE_PICTURES = {{192, 0}, {192, 112}, {0, 224}, {64, 224}};
    private static final double PIXEL_SIZE = 1 / 20.0;
    // The pools of poison around the target in Max Ooze. Angle, distance, when it opens, when the spike comes up
    private static final double[][] SPOTS = {{-58, 2.6, POOL1, PILLAR1}, {170, 4.2, 107 / 60.0, PILLAR2},
            {-112, 3.0, 117 / 60.0, PILLAR2 + 0.06}};

    MoveOoze() {
        this(userShot(0, 0.75, createPose(-14, 1.55, 0.3, 0.5, 62), createPose(-18, 1.6, 0.4, 0.5, 62)),
                userShot(0.75, POOL1, createPose(-30, 1.7, 0.6, 0.3, 66), createPose(-38, 1.9, 0.8, 0.28, 66)),
                targetShot(POOL1, SPIRE - 0.1, createPose(25, 5.4, 0.9, 0.8, 64), createPose(22, 5.2, 0.8, 0.9, 64)),
                targetShot(SPIRE - 0.1, SHOCKWAVE, createPose(18, 5.0, 0.8, 1.2, 66), createPose(12, 5.6, 1.1, 1.4, 66)),
                targetShot(SHOCKWAVE, 5.9, createPose(4, 5.6, 2.1, 0.6, 62), createPose(-3, 6.8, 2.5, 0.5, 64)));
    }

    MoveOoze(Shot... shots) {
        super("Max Ooze", 5.9, POOL, flinchAt(SPIRE, SHOCKWAVE), shots, playAlways("ooze", 28 / 60.0), playOnHit("ooze_shock", 260 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double opacity = toQuarters((SPIRE + 0.1 - t) / 0.3);
        double sincePool = t - POOL;
        double radius = scene.user.getHalfWidth() + userSize * 0.7;
        double[] feet = scene.user.feet(0.03);
        if (t < BUBBLES || opacity <= 0) return;
        drawBubbles(scene, painter, feet, scene.user.getHalfWidth() + userSize * 0.35, scene.user.height() * 1.15, userSize * 0.5, 16, t,
                BUBBLES, POOL1, opacity, 501);
        if (sincePool < 0) return;
        drawPool(painter, feet, radius * 1.25 * easeOut(sincePool / 0.7), 0.3, sincePool, t, opacity);
        drawSplashes(scene, painter, feet, radius * 0.95, userSize * 0.45, 11, sincePool, 0.5, opacity, 505);
        drawSplashes(scene, painter, feet, radius * 1.1, userSize * 0.4, 9, sincePool - 0.42, 0.5, opacity, 509);
        drawVapour(scene, painter, feet, radius, userSize * 0.6, 6, sincePool, opacity, 513);
        drawDrops(scene, painter, feet, radius, userSize * 1.2, userSize * 0.5, 16, sincePool, 1.4, 517);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < POOL1) return;

        double targetSize = scene.getTargetSize(body);
        double sinceShockwave = t - SHOCKWAVE;
        double opacity = toQuarters(1 - sinceShockwave / 0.5);
        double sinceSpire = t - SPIRE;
        double sincePuddle = t - 117 / 60.0;
        double[] feet = body.feet(0.04);
        if (opacity > 0) {
            for (int index = 0; index < SPOTS.length; index++) {
                double[] spot = SPOTS[index];
                double angle = Math.toRadians(spot[0]);
                double sinceOpen = t - spot[2];
                double sinceSpike = t - spot[3];
                if (sinceOpen < 0) continue;
                double[] pos = add(add(body.feet(0.03, 0.005 * index), mul(scene.forward, -Math.cos(angle) * targetSize * spot[1])),
                        mul(scene.sideways, Math.sin(angle) * targetSize * spot[1]));
                drawPool(painter, pos, targetSize * 1.6 * easeOut(sinceOpen / 0.35), 1.1 * index, sinceOpen, t, opacity);
                int[] picture = SMALL_SPIKE_PICTURES[(getLoopFrame(t, 10, 4) + index) % 4];
                drawSpike(painter, pos, targetSize, picture[0], SPIKES_Y + picture[1], 64, 80, sinceSpike, sinceShockwave);
                drawSplashes(scene, painter, pos, targetSize * 0.75, targetSize, 6, sinceSpike, 0.45, opacity, 531 + 20 * index);
                drawDrops(scene, painter, pos, targetSize * 0.5, targetSize * 1.6, targetSize, 8, sinceSpike, 1.2, 535 + 20 * index);
            }
        }

        double puddleSize = targetSize * (easeOut(sincePuddle / 0.4) + 1.4 * easeOut((sinceSpire + 0.1) / 0.4));
        if (sincePuddle >= 0) drawFlat(painter, add(feet, up(0.02)), puddleSize, 0.6, 96 * getLoopFrame(t, 5, 2), PUDDLES_Y, 96, opacity);
        painter.drawLightOn(body, 0.1, targetSize * (0.5 + 0.5 * smooth((sinceSpire + 0.4) / 0.4)), BLUSH,
                0.8 * fadeInOut(t, SPIRE - 0.4, SPIRE + 0.05, 0.25, 0.1));
        double crownProgress = (sinceSpire + 0.15) / 0.36;
        if (crownProgress > 0 && crownProgress < 1) {
            drawRising(painter, add(feet, mul(getDirectionToEye(painter, feet), -0.6 * targetSize)), targetSize,
                    128 + 64 * getLoopFrame(t, 12, 2), CROWNS_Y, 64, 48,
                    easeOut(crownProgress * 2.2) * (1 - smooth((crownProgress - 0.6) / 0.4)));
        }

        if (sinceSpire >= 0) {
            int frame = getLoopFrame(t, 10, 4);
            painter.drawLightOn(body, 0.3, targetSize * 1.3, BLUSH, getFlashStrength(sinceSpire, 0.06, 0.3));
            drawSpike(painter, add(feet, mul(scene.forward, targetSize * 1.35)), targetSize, 96 * (frame % 2), SPIKES_Y + 112 * (frame / 2),
                    96, 112, sinceSpire, sinceShockwave);
            drawSplashes(scene, painter, feet, targetSize * 1.7, targetSize, 9, sinceSpire, 0.5, opacity, 621);
            drawDrops(scene, painter, add(feet, mul(scene.forward, targetSize * 1.1)), targetSize * 0.8, targetSize * 2.4, targetSize, 20,
                    sinceSpire, 1.8, 629);
        }

        for (int index = 0; index < 4; index++) {
            double sinceBurst = t - BURST - 0.45 * index;
            if (sinceBurst < 0) continue;
            drawSplashes(scene, painter, feet, targetSize * (1.9 + 0.2 * (index % 2)), targetSize, index == 0 ? 11 : 6, sinceBurst, 0.55,
                    opacity, 641 + 7 * index);
            drawSplats(scene, painter, body, targetSize, index == 0 ? 10 : 4, sinceBurst, 671 + 7 * index);
        }

        drawBubbles(scene, painter, feet, targetSize * 2.1, targetSize * 2.2, targetSize, 9, t, SPIRE, SHOCKWAVE - 0.2, opacity, 625);
        drawVapour(scene, painter, feet, targetSize * 2.4, targetSize, 7, t - BURST, opacity, 701);
        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.6, WHITE, BUBBLE, 0xFFB0FF);
        double progress = sinceShockwave / 1.07;
        double fade = toQuarters((1 - progress) / 0.25);
        double radius = targetSize * (1.5 + 3.7 * easeOut(progress * 1.25));
        if (!scene.isHit || sinceShockwave < 0 || progress >= 1) return;
        drawFlat(painter, add(feet, up(0.03)), radius, 0.5 - Math.floor(sinceShockwave * 12) / 12 * 0.5, 0, FIELD_Y, 256, fade);
        for (int index = 0; index < 3; index++) {
            double distance = targetSize * (1.5 + 3.7 * easeOut((progress < 0.18 * index ? 0 : 0.18 * index + 0.1) * 1.25)) * 0.95;
            drawSplashes(scene, painter, feet, distance, targetSize * 1.15, 10 + 2 * index, sinceShockwave - 0.19 * index, 0.5, fade,
                    711 + 3 * index);
        }
        drawDrops(scene, painter, feet, radius * 0.8, targetSize * 1.9, targetSize, 24, sinceShockwave, 1.0, 725);
        drawBubbles(scene, painter, feet, radius * 0.75, targetSize * 1.2, targetSize, 12, t, SHOCKWAVE, SHOCKWAVE + 0.8, fade, 731);
    }

    private static void drawPool(Painter painter, double[] pos, double halfSize, double turn, double since, double t, double alpha) {
        drawFlat(painter, pos, halfSize, turn, 64 * (since < 0.14 ? 0 : 1 + getLoopFrame(t, 5, 2)), POOLS_Y, 64, alpha);
    }

    private static void drawSpike(Painter painter, double[] foot, double size, int x, int y, int w, int height, double since,
            double sinceShockwave) {
        if (since >= 0 && sinceShockwave <= 0.4) {
            drawRising(painter, foot, size, x, y, w, height,
                    easeOut(since / 0.26) * (sinceShockwave > 0 ? 1 - easeIn(sinceShockwave / 0.4) : 1));
        }
    }

    private static void drawRising(Painter painter, double[] foot, double size, int x, int y, int w, int height, double visibleAmount) {
        int shownRows = (int) Math.round(height * Math.min(1, visibleAmount));
        double pixelSize = size * PIXEL_SIZE;
        double alpha = getNearFade(painter, add(foot, up(Math.min(shownRows * pixelSize, Math.max(0, painter.cameraPos[1] - foot[1])))),
                w * pixelSize * 0.3);
        for (int row = 0; row < shownRows; row += 16) {
            int pieceRows = Math.min(16, shownRows - row);
            drawPillar(painter, add(foot, up((shownRows - row - pieceRows) * pixelSize)), w * pixelSize / 2, pieceRows * pixelSize, x,
                    y + row, w, pieceRows, white(alpha));
        }
    }

    private static void drawSplashes(Scene scene, Painter painter, double[] feet, double radius, double size, int count, double since,
            double life, double alpha, long salt) {
        double halfSize = size * PIXEL_SIZE * 16;
        for (int i = 0; i < count; i++) {
            double progress = (since - 0.03 * (i % 4)) / life;
            double angle = scene.getSliceAngle(i, 0.6, salt, count);
            if (progress < 0 || progress >= 1 || dot(getDirection(angle, 0), getDirectionToEye(painter, feet)) > 0.3) continue;
            int frame = (int) (progress * 4);
            int pictureX;
            if (i % 3 == 0) pictureX = 32 * frame;
            else pictureX = 192 + 32 * (frame % 2);
            int pictureY = SPLATS_Y;
            if (i % 3 != 0) pictureY = PUDDLES_Y + 32 * (frame / 2);
            drawFadingCard(painter, pointAround(feet, angle, radius * (1 + 0.18 * easeOut(progress)), feet[1] + halfSize * 0.96), halfSize,
                    0, pictureX, pictureY, 32, alpha);
        }
    }

    private static void drawSplats(Scene scene, Painter painter, Body body, double targetSize, int count, double since, long salt) {
        if (since >= 0.85) return;
        for (int i = 0; i < count; i++) {
            double angle = scene.getSliceAngle(i, 0.7, salt, count);
            double speed = targetSize * (1.6 + 1.6 * scene.hash(salt + 1, i));
            double y = targetSize * (2.6 + 2.2 * scene.hash(salt + 3, i)) * since - 0.5 * targetSize * 7 * since * since;
            if (y > -targetSize * 0.2 && dot(getDirection(angle, 0), getDirectionToEye(painter, body.feet())) < 0.3) {
                drawFadingCard(painter, body.pointAround(angle, targetSize * 1.3 + speed * since, body.y() + targetSize * 0.3 + y),
                        targetSize * PIXEL_SIZE * 16 * 0.75, 0, 32 * (1 + (int) (since / 0.85 * 3)), SPLATS_Y, 32, 1);
            }
        }
    }

    private static void drawDrops(Scene scene, Painter painter, double[] feet, double radius, double throwHeight, double size, int count,
            double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < count; i++) {
            double sinceThrown = since - 0.5 * life * scene.hash(salt, i);
            double distance = radius * (0.6 + 0.6 * scene.hash(salt + 2, i)) + throwHeight * 0.25 * sinceThrown;
            double y = throwHeight * (0.9 + 1.5 * scene.hash(salt + 3, i)) * sinceThrown
                    - 0.5 * throwHeight * 3 * sinceThrown * sinceThrown;
            if (sinceThrown >= 0 && y >= 0) {
                drawFadingCard(painter, pointAround(feet, scene.randomAngle(salt + 1, i), distance, feet[1] + y), size * PIXEL_SIZE * 4, 0,
                        128 + 8 * (i % 8), DROPS_Y, 8, 1);
            }
        }
    }

    private static void drawBubbles(Scene scene, Painter painter, double[] feet, double radius, double height, double size, int count,
            double t, double startsAt, double endsAt, double alpha, long salt) {
        for (int i = 0; i < count; i++) {
            double life = 1.0 + 0.5 * scene.hash(salt, i);
            double cycles = (t - startsAt) / life + scene.hash(salt + 1, i) - 1;
            double age = fraction(cycles);
            if (cycles < 0 || t - age * life > endsAt) continue;
            long id = (long) Math.floor(cycles) * count + i;
            double angle = scene.randomAngle(salt + 2, id);
            double distance = radius * (0.45 + 0.6 * scene.hash(salt + 3, id));
            double halfSize = size * PIXEL_SIZE * 8 * (i % 3 == 0 ? 0.5 : 1) * Math.min(1, 0.4 + age * 2.4);
            double[] pos = {feet[0] + Math.cos(angle) * distance + 0.5 * halfSize * Math.sin(age * 9 + i),
                    feet[1] + height * age * (0.5 + 0.5 * scene.hash(salt + 5, id)), feet[2] + Math.sin(angle) * distance};
            int frame;
            if (age > 0.84) frame = 4 + Math.min(3, (int) ((age - 0.84) / 0.04));
            else frame = (getLoopFrame(t, 8, 4) + i) % 4;
            drawFadingCard(painter, pos, halfSize, 0, 128 + 16 * frame, BUBBLES_Y, 16, alpha);
        }
    }

    private static void drawVapour(Scene scene, Painter painter, double[] feet, double radius, double size, int count, double since,
            double alpha, long salt) {
        if (since < 0) return;
        for (int i = 0; i < count; i++) {
            double cycles = since / 1.3 - i / (double) count;
            double age = fraction(cycles);
            double halfSize = size * PIXEL_SIZE * 16 * (0.5 + 0.4 * easeOut(age));
            double[] direction = getDirection(scene.randomAngle(salt, (long) Math.floor(cycles) * count + i), 0);
            if (cycles < 0 || dot(direction, getDirectionToEye(painter, feet)) > 0.4) continue;
            double[] pos = add(feet, mul(mul(direction, radius), 0.8 + 0.3 * age));
            pos[1] = feet[1] + halfSize * 0.75 + size * 0.4 * age;
            drawFadingCard(painter, pos, halfSize, 0, 192 + 32 * (i % 2), POOLS_Y + 32 * (i / 2 % 2), 32,
                    0.75 * alpha * toQuarters((1 - age) / 0.35));
        }
    }
}
