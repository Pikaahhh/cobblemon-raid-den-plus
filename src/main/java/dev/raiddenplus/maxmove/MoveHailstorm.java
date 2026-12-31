package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveHailstorm extends Move {
    static final double CLOUDS = 15 / 60.0;
    static final double HAIL_AT = 25 / 60.0;
    static final double BALL1 = 100 / 60.0;
    static final double BALL2 = 140 / 60.0;
    static final double BALL3 = 165 / 60.0;
    static final double CRYSTALS = 205 / 60.0;
    static final double BREAK = 238 / 60.0;
    static final double SHOCKWAVE = 320 / 60.0;

    static final int ICY = 0x9CE4FF;
    static final int PALE = 0xE4F8FF;
    private static final int BALLS_Y = 462 * CELL_SIZE;
    private static final int SPLASHES_Y = BALLS_Y + 128;
    private static final int SHARDS_Y = BALLS_Y + 192;
    private static final int BITS_Y = BALLS_Y + 256;
    private static final int FROSTS_Y = BALLS_Y + 288;
    private static final int GROUNDS_Y = BALLS_Y + 416;
    private static final int RINGS_Y = BALLS_Y + 672;
    private static final int COLDS_Y = BALLS_Y + 800;
    private static final int GUSTS_Y = BALLS_Y + 864;
    private static final int MOUNDS_Y = BALLS_Y + 928;
    private static final int MOUND_TOP_Y = BALLS_Y + 960;
    private static final double BALL_FALL_TIME = 0.42;

    MoveHailstorm() {
        this(userShot(0, 0.7, createPose(-14, 1.9, 0.4, 0.6, 60), createPose(-10, 1.9, 0.35, 0.75, 60)),
                userShot(0.7, BALL1, createPose(-22, 2.0, 0.25, 1.1, 66), createPose(-18, 2.1, 0.22, 1.35, 68)),
                targetShot(BALL1, BALL3 + 0.1, createPose(22, 5.4, 0.7, 1.5, 62), createPose(19, 5.2, 0.7, 1.4, 62)),
                targetShot(BALL3 + 0.1, SHOCKWAVE, createPose(14, 5.2, 0.75, 1.9, 62), createPose(8, 5.6, 1.1, 1.2, 62)),
                targetShot(SHOCKWAVE, 7.0, createPose(4, 5.6, 2.1, 0.6, 62), createPose(-3, 6.8, 2.5, 0.5, 64)));
    }

    MoveHailstorm(Shot... shots) {
        super("Max Hailstorm", 7.0, CLOUDS, flinchAt(CRYSTALS, SHOCKWAVE), shots, playOnHit("hailstorm_shock", 6 / 60.0),
                playOnMiss("hailstorm", 6 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t < BALL1) drawWhirl(scene, painter, t);
        drawClouds(scene, painter, t);
        double opacity = fadeInOut(t, HAIL_AT, 7.0, 0.4, 0.4);
        for (Body body : scene.getStruck()) {
            double targetSize = scene.getTargetSize(body);
            if (opacity > 0) {
                for (int i = 0; i < 44; i++) {
                    double[] pos = getHailPos(scene, body, targetSize, t, i, 3.9);
                    if (i % 5 == 0) drawIceBit(painter, pos, targetSize * 0.1, i, t, opacity);
                    else painter.drawSprite(HAIL, pos, targetSize * 0.06, argb(i % 3 == 0 ? WHITE : ICY, 0.95 * opacity), false);
                }
            }
        }
    }

    static double[] getHailPos(Scene scene, Body body, double targetSize, double t, int i, double startHeight) {
        double angle = scene.randomAngle(421, i);
        double distance = targetSize * 3.5 * Math.sqrt(scene.hash(422, i));
        double fallProgress = (t * 1.5 + scene.hash(423, i)) % 1;
        return new double[]{body.x() + Math.cos(angle) * distance + targetSize * 0.6 * fallProgress,
                body.y() + targetSize * startHeight * (1 - fallProgress), body.z() + Math.sin(angle) * distance};
    }

    private static void drawWhirl(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double opacity = toQuarters((BALL1 - t) / 0.2);
        double cloudGrowth = smooth((t - CLOUDS) / 0.6);
        Body user = scene.user;
        drawWall(painter, user.feet(0.03), user.getHalfWidth() + userSize * 0.15, 1.2, userSize * 0.4 * smooth(t / 0.3), 0, 1,
                FROSTS_Y + 32 * getLoopFrame(t, 10, 4), white(opacity), BOTH_SIDES);
        for (int i = 0; i < 9; i++) {
            double cycles = t / 0.9 + i / 9.0 - 0.35;
            double age = fraction(cycles);
            if (cycles < 0) continue;
            long id = (long) Math.floor(cycles) * 9 + i;
            double[] pos = user.pointAround(scene.randomAngle(401, id) + age * 2, (user.getHalfWidth() + 0.25 * userSize) * (1 - 0.5 * age),
                    user.y() + user.height() * (0.1 + 1.6 * age));
            drawIceBit(painter, pos, userSize * 0.07, id, t, opacity * toQuarters((1 - age) / 0.2));
        }

        for (int i = 0; i < 7 && cloudGrowth > 0; i++) {
            double height = user.y() + user.height() * 1.2 + userSize * (0.15 + 0.35 * scene.hash(405, i)) * cloudGrowth;
            double halfSize = userSize * (0.16 + 0.14 * scene.hash(406, i)) * cloudGrowth;
            drawFadingCard(painter, user.pointAround(i * 2.4 + t * 0.8, userSize * (0.15 + 0.35 * scene.hash(404, i)), height), halfSize, 0,
                    64 * (i % 4), COLDS_Y, 64, opacity);
        }

        double[] abovePos = user.feet(user.height() * 1.2, userSize * 0.3);
        painter.drawLight(abovePos, painter.limitGlowSize(abovePos, userSize * 0.5), ICY, 0.3 * cloudGrowth * opacity);
        for (int i = 0; i < 4; i++) {
            double gustProgress = (t - 0.15 - 0.34 * i) / 0.42;
            double halfSize = userSize * (0.8 + 0.12 * i);
            double angle = (i % 2 == 0 ? 1 : -1) * (Math.floor(gustProgress * 10) / 10 - 0.5) * 2.2;
            if (gustProgress <= 0 || gustProgress >= 1) continue;
            double[] pos = add(user.atHeight(0.75), add(mul(painter.right, -Math.sin(angle) * halfSize * 0.35),
                    mul(painter.up, Math.cos(angle) * halfSize * 0.35)));
            pos = add(pos, mul(normalise(sub(painter.cameraPos, pos)), user.getHalfWidth() + 0.1 * userSize));
            drawCard(painter, pos, halfSize, halfSize * 0.5, angle, gustProgress < 0.6 ? 0 : 128, GUSTS_Y, 128, 64,
                    white(getNearFade(painter, pos, 0.3) * toQuarters((1 - gustProgress) / 0.25)));
        }
    }

    private static void drawClouds(Scene scene, Painter painter, double t) {
        Body user = scene.user;
        Body body = scene.getTarget();
        double targetSize = scene.getTargetSize(body);
        double opacity = fadeInOut(t, CLOUDS, SHOCKWAVE + 0.25, 0.5, 0.3);
        double cloudHeight = Math.max(user.y() + user.height() * 1.9, body.y() + targetSize * 3.9);
        double spread = 1 + 0.7 * (1 - easeOut(t - CLOUDS));
        if (opacity <= 0) return;
        for (int i = 0; i < 14; i++) {
            double distance = targetSize * (i % 3 == 0 ? 0.7 : 1.5 + 1.6 * scene.hash(412, i)) * spread;
            double halfSize = targetSize * (0.7 + 0.45 * scene.hash(414, i));
            double[] pos = body.pointAround(scene.getSliceAngle(i, 0.5, 411, 14) + t * 0.25, distance,
                    cloudHeight + targetSize * 0.5 * scene.hash(413, i));
            drawFadingCard(painter, pos, halfSize, 0, 64 * (i % 4), COLDS_Y, 64, opacity);
        }
    }

    private static void drawIceBit(Painter painter, double[] pos, double halfSize, long id, double t, double alpha) {
        drawFadingCard(painter, pos, halfSize, Math.PI / 4 * Math.floor(t * 8 + id), 32 * (int) Math.floorMod(id, 8L), BITS_Y, 32, alpha);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < BALL1) return;

        double targetSize = scene.getTargetSize(body);
        double sinceCrystals = t - CRYSTALS;
        double[] feet = body.feet(0.04);
        for (int ball = 0; ball < 2; ball++) {
            double startsAt = BALL2;
            double side = 1;
            if (ball == 0) {
                startsAt = BALL1;
                side = -1;
            }
            double radius = targetSize * 0.75 * (ball == 0 ? 0.9 : 1.1);
            double landsAt = startsAt + BALL_FALL_TIME;
            double[] spot = add(feet, add(mul(scene.forward, side * targetSize * 2.1),
                    mul(scene.sideways, -targetSize * (0.6 - 0.5 * ball))));
            if (t < startsAt || t >= BREAK) continue;
            if (t < landsAt) {
                double progress = (t - startsAt) / BALL_FALL_TIME;
                drawIceBall(painter, new double[]{spot[0] + scene.forward[0] * side * targetSize * (1 - progress),
                        spot[1] + radius * 0.35 + targetSize * 4.4 * (1 - progress * progress),
                        spot[2] + scene.forward[2] * side * targetSize * (1 - progress)}, radius, t);
                continue;
            }
            if (t < CRYSTALS + 0.1) drawIceBall(painter, add(spot, up(radius * 0.3)), radius, landsAt + 0.2 * ball);
            drawLanding(scene, painter, spot, targetSize * 0.75, t - landsAt, 431 + 10 * ball);
            painter.drawFlat(SHOCK, spot, targetSize * (0.5 + 1.2 * easeOut((t - landsAt) / 0.5)), 0,
                    argb(PALE, 0.5 * toQuarters(1 - (t - landsAt) / 0.9)), true);
        }

        if (t >= BALL3 && sinceCrystals < 0) {
            double progress = (t - BALL3) / (CRYSTALS - BALL3);
            double radius = targetSize * 1.55;
            double[] pos = {body.x() - scene.forward[0] * targetSize * 0.8 * (1 - progress),
                    body.y() + radius * 0.2 + targetSize * 5.5 * (1 - progress * progress),
                    body.z() - scene.forward[2] * targetSize * 0.8 * (1 - progress)};
            painter.drawSprite(GLOW, pos, radius * 1.5, argb(ICY, 0.25), true);
            drawIceBall(painter, pos, radius, t * 0.6);
        }

        if (sinceCrystals < 0) return;
        drawCrystals(scene, painter, body, t, targetSize, feet);
        double sinceShockwave = t - SHOCKWAVE;
        double progress = sinceShockwave / 1.45;
        double opacity = toQuarters((1 - progress) / 0.25);
        double radius = targetSize * (1.6 + 3.4 * easeOut(progress * 1.3));
        drawShock(scene, painter, sinceShockwave, 3.8, WHITE, HAIL, 0xF0FCFF);
        if (!scene.isHit || sinceShockwave < 0 || progress >= 1) return;
        drawFlat(painter, feet, radius, 0.2 + 0.25 * progress, progress < 0.3 ? 0 : 128, RINGS_Y, 128, opacity);
        drawFlat(painter, add(feet, up(0.02 * targetSize)), radius * 0.62, 1.1 - 0.4 * progress, 128, RINGS_Y, 128, opacity);
        for (int i = 0; i < 5; i++) {
            double angle = 2 * Math.PI * i / 5 - Math.floor(sinceShockwave * 20) / 20 * 5;
            double distance = radius * (0.34 + 0.06 * (i % 3));
            drawPlane(painter, body.pointAround(angle, distance, body.y() + targetSize * (0.12 + 0.13 * i)),
                    new double[]{-Math.sin(angle) * distance * 0.95, 0, Math.cos(angle) * distance * 0.95},
                    mul(getDirection(angle, 0), distance * 0.5), 128 * (i % 2), GUSTS_Y, 128, 64, white(opacity));
        }
        drawIceBits(scene, painter, body.atHeight(0.1), targetSize * 1.1, 24, sinceShockwave, 1.2, 481);
    }

    private static void drawCrystals(Scene scene, Painter painter, Body body, double t, double targetSize, double[] feet) {
        double sinceCrystals = t - CRYSTALS;
        double sinceBreak = t - BREAK;
        double flyTime = Math.max(0, sinceBreak);
        double opacity = toQuarters((SHOCKWAVE + 0.1 - t) / 0.2);
        painter.drawLightOn(body, 0.5, targetSize * 1.5, PALE, getFlashStrength(sinceCrystals, 0.05, 0.25));
        drawGroundFrame(painter, feet, targetSize * 3.1, 0.9, GROUNDS_Y, getStep(new double[]{0, 0.07, 0.2, 1.45}, sinceCrystals), opacity);
        double frostHeight = targetSize * 1.35 * (easeOut(sinceCrystals / 0.2) * (1 - smooth((sinceCrystals - 0.9) / 0.9)));
        drawWall(painter, feet, targetSize * (1.45 + 0.5 * easeOut(sinceCrystals / 0.5)), 1.2, frostHeight, 0, 1,
                FROSTS_Y + 32 * getLoopFrame(t, 10, 4), white(opacity), BOTH_SIDES);
        if (sinceBreak < 0.06) {
            double shake = 1;
            if (sinceCrystals < 0.12) shake = 1 + 0.06 * (1 - sinceCrystals / 0.12);
            drawShell(painter, feet, targetSize * 1.45 * shake, targetSize * 1.5 / shake, 0.5, MOUNDS_Y, 0, MOUND_TOP_Y, UNTINTED,
                    NEAR_SIDE);
        }

        for (int i = 0; i < 6; i++) {
            drawSplash(painter, add(body.feet(), mul(mul(getDirection(2 * Math.PI * (i + 0.3) / 6, 0), targetSize), 1.5)), targetSize * 0.95,
                    (sinceCrystals - 0.04 * (i % 3)) / 0.7);
        }
        for (int i = 0; i < 18 && opacity > 0; i++) {
            double[] dir = getDirection(scene.getSliceAngle(i, 0.5, 451, 18), Math.toRadians(8 + 62 * scene.hash(452, i)));
            double growth = easeOut((sinceCrystals - 0.05 - 0.2 * scene.hash(453, i)) / 0.2);
            double distance = targetSize * 1.45 + targetSize * (flyTime * (3.6 + 2.6 * scene.hash(454, i)) * (1 - 0.22 * flyTime)) * 0.6;
            double height = dir[1] * distance + targetSize * (0.12 + 1.5 * flyTime - 2.6 * flyTime * flyTime);
            if (growth <= 0 || flyTime > 0.15 && height < 0.1 * targetSize) continue;
            drawFadingCard(painter, new double[]{body.x() + dir[0] * distance, body.y() + height, body.z() + dir[2] * distance},
                    targetSize * (0.5 + 0.5 * scene.hash(455, i)) * growth,
                    (scene.hash(456, i) - 0.5) * 0.9 + Math.floor(flyTime * 10) * 0.25 * (i % 2 == 0 ? 1 : -1), 64 * (i % 4), SHARDS_Y,
                    64, opacity);
        }

        if (sinceBreak < 0) return;
        for (int i = 0; i < 12 && sinceBreak < 1.3; i++) {
            double progress = easeOut(sinceBreak / 1.3);
            double distance = targetSize * (0.5 + 1.9 * progress * (0.6 + 0.4 * scene.hash(462, i)));
            drawFadingCard(painter, body.pointAround(scene.getSliceAngle(i, 1, 461, 12), distance,
                    body.y() + targetSize * (0.35 + 1.1 * scene.hash(463, i) * progress)),
                    targetSize * (0.5 + 0.2 * scene.hash(464, i)) * (1 - 0.6 * smooth((sinceBreak - 0.6) / 0.7)), 0, 64 * (i % 4), COLDS_Y,
                    64, toQuarters((1.3 - sinceBreak) / 0.35));
        }
        drawIceBits(scene, painter, body.atHeight(0.4), targetSize, 34, sinceBreak, 1.35, 471);
    }

    private static void drawIceBall(Painter painter, double[] pos, double radius, double t) {
        int frame = getLoopFrame(t, 12, 8);
        drawSolidCard(painter, pos, radius * 1.06, 0, 64 * (frame % 4), BALLS_Y + 64 * (frame / 4), 64, getNearFade(painter, pos, radius));
    }

    private static void drawSplash(Painter painter, double[] foot, double halfSize, double progress) {
        int frame = (int) (progress * 7);
        if (progress >= 0 && progress < 1) {
            int column = frame >= 4 ? frame - 3 : frame;
            int pictureY = frame < 4 ? SPLASHES_Y : MOUND_TOP_Y;
            drawFadingCard(painter, add(foot, up(halfSize * 0.85)), halfSize, 0, 64 * column, pictureY, 64, 1);
        }
    }

    private static void drawLanding(Scene scene, Painter painter, double[] spot, double size, double since, long salt) {
        for (int i = 0; i < 5; i++) {
            drawSplash(painter, add(spot, mul(mul(getDirection(scene.getSliceAngle(i, 1, salt, 5), 0), size), 0.9)), size * 0.75,
                    (since - 0.03 * i) / 0.5);
        }
        drawWall(painter, spot, size * (1.0 + 0.6 * easeOut(since / 0.4)), 1.2, size * 0.9 * (1 - smooth(since / 0.8)), 0, 1,
                FROSTS_Y + 32 * getLoopFrame(since, 10, 4), UNTINTED, BOTH_SIDES);
        drawIceBits(scene, painter, add(spot, up(size * 0.3)), size, 14, since, 1.1, salt + 3);
    }

    private static void drawIceBits(Scene scene, Painter painter, double[] from, double size, int count, double since, double life,
            long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < count; i++) {
            double angle = scene.randomAngle(salt, i);
            double speed = size * (1.2 + 2.6 * scene.hash(salt + 1, i));
            double y = size * (2.2 + 3.6 * scene.hash(salt + 2, i)) * since - 0.5 * size * 7.5 * since * since;
            if (from[1] + y >= from[1] - size * 0.5) {
                drawIceBit(painter, new double[]{from[0] + Math.cos(angle) * speed * since, from[1] + y,
                        from[2] + Math.sin(angle) * speed * since}, size * (0.07 + 0.12 * scene.hash(salt + 3, i)), i, since,
                        toQuarters((life - since) / 0.2));
            }
        }
    }
}
