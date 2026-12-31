package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveSteelspike extends Move {
    static final double AURA = 6 / 60.0;
    static final double FEET = 33 / 60.0;
    static final double LINE = 87 / 60.0;
    static final double CROSS = 165 / 60.0;
    static final double GREAT_SPIKES = 200 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int GREY = 0xD8DCE6;
    static final int BLUEISH = 0xA8C0E0;
    static final int DARKSTEEL = 0x6A7084;
    private static final int[] DASH_COLOURS = {WHITE, 0xC8FFF0, WHITE, 0xFFF4B0, WHITE, 0xD8D0FF};
    private static final int[] BIT_COLOURS = {WHITE, GREY, DARKSTEEL};

    private static final int SPIKES_Y = 313 * CELL_SIZE;
    private static final int POOLS_Y = SPIKES_Y + 64;
    private static final int GROUND_Y = SPIKES_Y + 128;
    private static final int RINGS_Y = SPIKES_Y + 384;
    private static final int SMALL_SPRITES_Y = SPIKES_Y + 480;

    private static final double[][] SPIKE_HEIGHT_KEYS = {{0, 0.02}, {0.15, 0.62}, {0.45, 0.93}, {0.6, 1.04}, {1, 1}};
    private static final double[][] GREAT_HEIGHT_KEYS = {{0, 0.1}, {0.15, 0.84}, {0.45, 1.02}, {1, 1}};
    private static final double[][] RING_RADIUS_KEYS = {{0, 1}, {0.19, 2.81}, {0.48, 4.6}, {0.7, 5.36}, {0.84, 5.73}, {1, 6}};
    private static final double[][] RING_HEIGHT_KEYS = {{0, 0.59}, {0.19, 1.3}, {0.48, 3.07}, {0.7, 3.58}, {0.84, 3.05},
            {0.93, 2.02}, {1, 0}};
    private static final double[][] GLINT_SIZE_KEYS = {{0, 1.98}, {0.2, 0.56}, {0.38, 1.23}, {0.46, 0.86}, {0.59, 0.08}, {0.78, 0.86},
            {0.93, 0.34}, {1, 0.56}};
    private static final int[] SPARK_COLOURS = {BLUEISH, 0xC8F4FF, WHITE};

    MoveSteelspike() {
        this(userShot(0, LINE, createPose(27, 1.9, 0.45, 0.6, 58), createPose(22, 2.1, 0.5, 0.45, 60)),
                userShot(LINE, LINE + 0.6, createPose(-72, 1.9, 0.35, 0.3, 64, 0.22), createPose(-84, 2.1, 0.5, 0.3, 64, 0.55)),
                targetShot(LINE + 0.6, CROSS, createPose(32, 4.4, 0.45, 0.5, 60), createPose(25, 4.0, 0.45, 0.65, 60)),
                targetShot(CROSS, GREAT_SPIKES, createPose(24, 3.9, 0.45, 0.7, 60), createPose(18, 4.0, 0.5, 0.75, 60)),
                targetShot(GREAT_SPIKES, SHOCKWAVE, createPose(14, 4.1, 0.75, 1.0, 64), createPose(4, 5.0, 1.25, 0.85, 64)),
                targetShot(SHOCKWAVE, 6.0, createPose(8, 5.0, 1.6, 0.5, 62), createPose(2, 6.0, 1.9, 0.4, 64)));
    }

    MoveSteelspike(Shot... shots) {
        super("Max Steelspike", 6.0, FEET, flinchAt(CROSS, SHOCKWAVE), shots, playAlways("steelspike", 16 / 60.0),
                playOnHit("steelspike_shock", 271 / 60.0));
    }

    private static void drawSteelSpike(Painter painter, double[] pos, double fullHeight, double leanX, double leanZ, double t, double bornAt,
            double sinksAt, long seed, boolean withPool) {
        double since = t - bornAt;
        double rise = interpolateKeys(SPIKE_HEIGHT_KEYS, Math.min(1, since / 0.18)) * (t < sinksAt ? 1 : 1 - smooth((t - sinksAt) / 0.22));
        double height = fullHeight * rise;
        double width = fullHeight * (0.21 + 0.05 * hash(seed, 1));
        double progress = since / 0.34;
        double angle = 2 * Math.PI * hash(seed, 6);
        if (since < 0 || rise <= 0.02) return;
        double[] ground = {pos[0], pos[1] + 0.006 + fullHeight * 0.002 + 0.004 * hash(seed, 4), pos[2]};
        double puddleSize = width * 2.5 * easeOut(since / 0.2) * Math.min(1, rise * 2);
        if (withPool) {
            drawFlat(painter, ground, puddleSize, 2 * Math.PI * hash(seed, 2), 0, 0, 128 + 64 * (int) (2 * hash(seed, 3)), POOLS_Y, 64,
                    2, UNTINTED);
        }

        drawFins(painter, add(pos, up(-fullHeight * 0.02)), new double[]{leanX * height, height, leanZ * height}, width,
                128 + 64 * (int) (2 * hash(seed, 5)), 32, 64, 2, Math.PI / 4);
        if (progress >= 1) return;
        for (int i = 0; i < 2; i++) {
            drawFadingPillar(painter, add(pos, mul(mul(getDirection(angle + i * 2.6, 0), width), 1.3)), width,
                    fullHeight * 0.42 * Math.sin(Math.PI * (0.25 + 0.75 * progress)), 128 + 32 * (int) (progress * 4), SMALL_SPRITES_Y + 32,
                    32, 32, UNTINTED);
        }
    }

    private static void drawFins(Painter painter, double[] base, double[] axis, double width, int x, int w, int height, int pieces,
            double turn) {
        double[] direction = normalise(axis);
        double[] sideways = cross(direction, up(1));
        sideways = lengthOf(sideways) < 1e-6 ? new double[]{1, 0, 0} : normalise(sideways);
        double[] up = cross(direction, sideways);
        double halfSize = width * w / (w - 2);
        double pieceHeight = (double) height / pieces;
        for (int i = 0; i < 4; i++) {
            double angle = turn + Math.PI / 2 * (i + 1);
            double pictureX = i < 2 ? x + w / 2.0 : x;
            double[] side = mul(add(mul(sideways, Math.cos(angle)), mul(up, Math.sin(angle))), halfSize);
            for (int j = 0; j < pieces; j++) {
                double[] bottom = add(base, mul(axis, (double) j / pieces)), top = add(base, mul(axis, (j + 1.0) / pieces));
                double[] bottomEdge = add(bottom, side);
                double[] topEdge = add(top, side);
                double y = SPIKES_Y + height - pieceHeight * (j + 1);
                painter.drawAtlasPart(i < 2 ? createQuad(bottom, bottomEdge, topEdge, top) : createQuad(bottomEdge, bottom, top, topEdge),
                        pictureX, y, pictureX + w / 2.0, y + pieceHeight,
                        white(getNearFade(painter, mul(add(bottom, topEdge), 0.5))), false);
            }
        }
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t < LINE + 0.1) {
            if (t >= AURA) drawAura(scene, painter, scene.user, t);
            drawFeetSpikes(scene, painter, scene.user, t);
        }
        if (t >= LINE && t < SHOCKWAVE + 0.4) drawSpikeLine(scene, painter, scene.getTarget(), t);
    }

    private static void drawAura(Scene scene, Painter painter, Body user, double t) {
        double userSize = scene.getUserSize();
        double size = Math.max(userSize, user.width());
        double firstProgress = (t - AURA) / 0.83;
        double secondProgress = (t - AURA - 0.42) / 0.83;
        double[] mid = user.atHeight(0.5);
        drawSprite(painter, mid, size * (0.62 + 0.42 * easeOut(firstProgress)), 0, 0, SMALL_SPRITES_Y, 64,
                white(toQuarters((1 - firstProgress) / 0.4)));
        if (secondProgress > 0) {
            drawSprite(painter, mid, size * (0.60 + 0.5 * easeOut(secondProgress)), 0.4, 64, SMALL_SPRITES_Y, 64,
                    white(toQuarters((1 - secondProgress) / 0.4)));
        }

        for (int i = 0; i < 300; i++) {
            double age = getLifeProgress(t, AURA + 0.95 * scene.hash(1204, i), 0.26 + 0.16 * scene.hash(1205, i));
            if (age < 0) continue;
            double[] outward = getTurnedAxes(painter.right, painter.up, 1, scene.randomAngle(1206, i))[0];
            double[] pos = add(mid, mul(outward, size * (0.58 + 0.35 * scene.hash(1207, i) + 0.95 * age)));
            double length = size * (0.09 + 0.13 * scene.hash(1208, i)) * Math.sin(Math.PI * Math.min(1, age * 1.4));
            if (pos[1] >= user.y()) {
                painter.drawRibbon(SOLID, pos, add(pos, mul(outward, length)), size * 0.011,
                        argb(DASH_COLOURS[i % DASH_COLOURS.length], toQuarters((1 - age) / 0.4)), false);
            }
        }

        for (int i = 0; i < 7; i++) {
            double age = getLifeProgress(t, AURA + 0.13 + 0.12 * i, 0.5);
            double[] pos = add(painter.getPosInFront(user, 0.2 + 0.75 * scene.hash(1201, i)),
                    mul(painter.right, user.width() * 1.3 * (scene.hash(1202, i) - 0.5)));
            if (age >= 0) {
                drawSprite(painter, pos, painter.limitGlowSize(pos, userSize * 0.15 * interpolateKeys(GLINT_SIZE_KEYS, age)), i * 0.3, 128,
                        SMALL_SPRITES_Y, 32, UNTINTED);
            }
        }
    }

    private static void drawFeetSpikes(Scene scene, Painter painter, Body user, double t) {
        double userSize = scene.getUserSize();
        for (int i = 0; i < 13; i++) {
            double angle = scene.getSliceAngle(i, 0.35, 1211, 13);
            double ahead = Math.cos(angle);
            double radius = Math.max(user.width() * 0.62, userSize * 0.42) + userSize * 0.28 * scene.hash(1212, i);
            double height = userSize * (ahead > 0.35 ? 0.26 + 0.12 * scene.hash(1213, i) : 0.5 + 0.4 * scene.hash(1213, i));
            double[] direction = add(mul(scene.forward, ahead), mul(scene.sideways, Math.sin(angle)));
            drawSteelSpike(painter, add(user.feet(), mul(direction, radius)), height, direction[0] * 0.16, direction[2] * 0.16, t,
                    FEET + 0.018 * i, 1e9, scene.seed * 31 + 1220 + i, true);
        }
    }

    private static void drawSpikeLine(Scene scene, Painter painter, Body body, double t) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double from = Math.max(scene.user.width() * 0.6, userSize * 0.5);
        double to = scene.distance - body.width() * 0.5 - targetSize * 0.75;
        if (to <= from) return;
        for (int i = 0; i < 22; i++) {
            double progress = (i + 0.5) / 22;
            double size = lerp(userSize, Math.min(targetSize, userSize * 4), progress);
            double height = size * (i % 3 == 0 ? 0.75 : 0.42) * (0.75 + 0.5 * scene.hash(1232, i));
            double[] pos = add(add(scene.user.feet(), mul(scene.forward, lerp(from, to, progress))),
                    mul(scene.sideways, (scene.hash(1231, i) - 0.5) * size * 0.8));
            pos[1] = body.y();
            drawSteelSpike(painter, pos, height, scene.forward[0] * 0.10, scene.forward[2] * 0.10, t, LINE - 0.03 + 1.2 * progress,
                    SHOCKWAVE, scene.seed * 31 + 1240 + i, true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < CROSS) return;
        double targetSize = scene.getTargetSize(body);
        double sinceShockwave = t - SHOCKWAVE;
        if (sinceShockwave < 0.3) drawThicket(scene, painter, body, t, targetSize);
        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.6, WHITE, SHARD, 0xE0E8F4);
        if (!scene.isHit || sinceShockwave < 0) return;
        drawShockField(painter, body, targetSize, sinceShockwave, 0, GROUND_Y + 128, RINGS_Y, 3, 0.45);
        double opacity = 1 - smooth((sinceShockwave - 0.75) / 0.4);
        if (opacity <= 0) return;
        for (int i = 0; i < 26; i++) {
            double angle = scene.getSliceAngle(i, 1, 1271, 26);
            double distance = targetSize * (1.0 + 2.6 * easeOut(sinceShockwave / 0.8)) * (0.94 + 0.12 * scene.hash(1272, i));
            drawSteelSpike(painter, body.pointAround(angle, distance, body.y()), targetSize * (0.3 + 0.3 * scene.hash(1273, i)) * opacity,
                    Math.cos(angle) * 0.2, Math.sin(angle) * 0.2, 1, 0, 1e9, scene.seed * 31 + 1280 + i, false);
        }
    }

    private void drawThicket(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double[] right = MaxMoveCam.getScreenSideways(shots, scene, scene.getTarget(), GREAT_SPIKES + 0.6);
        double[] away = {right[2], 0, -right[0]};
        double[] feet = body.feet(0.02);
        double bodyRadius = Math.max(body.width() * 0.5, targetSize * 0.4);
        double sink = 1 - smooth((t - SHOCKWAVE) / 0.3);
        double sinceCross = t - CROSS;
        double width = targetSize * (t < GREAT_SPIKES ? 2.1 : 2.1 + 0.9 * easeOut((t - GREAT_SPIKES) / 0.3));
        double halfSize = width * (sinceCross < 0.07 ? 0.75 : 1) * Math.max(1, bodyRadius / (targetSize * 0.8)) * (0.4 + 0.6 * sink);
        int frame = 3;
        if (t < CROSS + 0.07) frame = 0;
        else if (t < GREAT_SPIKES) frame = 1;
        else if (t < SHOCKWAVE - 0.2) frame = 2;
        drawGroundFrame(painter, feet, halfSize, 0.5, GROUND_Y, frame, toQuarters(sink * 1.5));
        for (int i = 0; i < 17; i++) {
            double angle = 2 * Math.PI * (i * 0.381966 + 0.06);
            double backShare = Math.cos(angle);
            double radius = bodyRadius * 0.75 + targetSize * (0.25 + Math.sqrt((i + 0.5) / 17)) * 0.85;
            double heightShare;
            if (backShare < -0.45) heightShare = 0.38;
            else heightShare = 0.62 + 0.55 * scene.hash(1251, i);
            double sinking;
            if (t < GREAT_SPIKES) sinking = 1;
            else sinking = 1 - 0.4 * smooth((t - GREAT_SPIKES) / 0.1);
            double height = targetSize * heightShare * sinking;
            double[] direction = add(mul(away, backShare), mul(right, Math.sin(angle)));
            drawSteelSpike(painter, add(body.feet(), mul(direction, radius)), height, direction[0] * 0.2, direction[2] * 0.2, t,
                    CROSS + 0.22 * scene.hash(1252, i), SHOCKWAVE, scene.seed * 31 + 1260 + i, i % 2 == 0);
        }

        painter.drawLightOn(body, 0.3, targetSize * 0.7, 0xF0F4FF, 1 - sinceCross / 0.12);
        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 3.6, targetSize * 3, 22, sinceCross, 0.7, SHARD, targetSize * 0.08,
                BIT_COLOURS, false, 1253);
        if (t >= GREAT_SPIKES) drawGreatSpikes(scene, painter, body, t, targetSize, bodyRadius, feet, sink, right, away);
        if (sinceCross <= 0.15) return;
        for (int i = 0; i < 4; i++) {
            double cycles = t * 1.9 + i * 0.25;
            double age = fraction(cycles);
            long cycleId = (long) Math.floor(cycles) * 4 + i;
            double[] pos = body.pointAround(scene.randomAngle(1255, cycleId),
                    bodyRadius + targetSize * (0.2 + 0.7 * scene.hash(1256, cycleId)),
                    body.y() + targetSize * (0.5 + 1.1 * scene.hash(1257, cycleId)));
            if (age < 0.9) {
                drawSprite(painter, pos, painter.limitGlowSize(pos, targetSize * 0.16 * interpolateKeys(GLINT_SIZE_KEYS, age)), 0.785, 128,
                        SMALL_SPRITES_Y, 32, 0xFFE8F4FF);
            }
        }
    }

    private static void drawGreatSpikes(Scene scene, Painter painter, Body body, double t, double targetSize, double bodyRadius,
            double[] feet, double sink, double[] right, double[] away) {
        double sinceGreat = t - GREAT_SPIKES;
        double rise = interpolateKeys(GREAT_HEIGHT_KEYS, Math.min(1, sinceGreat / 0.3)) * sink;
        double fullHeight = targetSize * 2.75 + bodyRadius;
        double flashStrength = 1 - sinceGreat / 0.14;
        if (rise > 0.02) {
            for (int i = 0; i < 2; i++) {
                double side = -1;
                double depth = 0.7;
                double heightShare = 0.96;
                double sideShare = 0.66;
                double upShare = 0.80;
                if (i == 0) {
                    side = 1;
                    depth = -0.95;
                    heightShare = 1.06;
                    sideShare = 0.80;
                    upShare = 0.72;
                }
                double height = fullHeight * rise * heightShare;
                double[] pos = add(feet, add(mul(right, side * (bodyRadius * 0.5 + targetSize * 0.35)),
                        mul(away, depth * (bodyRadius + targetSize * 0.22))));
                double[] axis = add(mul(right, -side * height * sideShare), up(height * upShare));
                drawFins(painter, add(pos, up(-targetSize * 0.15)), axis, targetSize * 0.40 + bodyRadius * 0.3, 64 * i, 48, 128, 4, 0);
            }
        }

        double[] front = painter.getPosInFront(body, 0.5);
        painter.drawLightOn(body, 0.5, targetSize * 0.9, 0xB8D8FF, flashStrength);
        painter.drawTurned(FLASH, front, painter.limitGlowSize(front, targetSize * 1.3), 0, white(toQuarters(flashStrength)), true);
        drawBurst(scene, painter, body.atHeight(0.4), targetSize * 4.4, targetSize * 4, 26, sinceGreat, 0.8, SHARD, targetSize * 0.1,
                BIT_COLOURS, false, 1261);
        if (sink >= 1) {
            for (int i = 0; i < 4; i++) {
                double age = getLifeProgress(t, GREAT_SPIKES + 0.04 + 0.32 * i, 0.95);
                double radius = bodyRadius * 0.6 + targetSize * 0.56 * interpolateKeys(RING_RADIUS_KEYS, age);
                if (age >= 0) {
                    drawWall(painter, feet, new double[][]{{radius * 1.06, targetSize * 0.155 * interpolateKeys(RING_HEIGHT_KEYS, age)},
                            {radius, 0}}, i * 1.3, RINGS_Y + 32 * (int) (age * 3), 32, 1);
                }
            }
        }

        for (int i = 0; i < 110; i++) {
            double age = getLifeProgress(t, GREAT_SPIKES + 0.08 + 1.25 * scene.hash(1291, i), 0.45);
            if (age < 0) continue;
            double height = targetSize * (0.3 + 0.5 * scene.hash(1294, i)) * Math.sin(Math.PI * Math.min(1, age * 1.3));
            double[] pos = body.pointAround(scene.randomAngle(1292, i), bodyRadius + targetSize * (0.5 + 2.1 * scene.hash(1293, i)),
                    body.y() + targetSize * (0.1 + 1.5 * age));
            painter.drawRibbon(SOLID, pos, add(pos, up(height)), targetSize * 0.016,
                    argb(SPARK_COLOURS[i % 3], toQuarters((1 - age) / 0.4)), false);
        }
    }
}
