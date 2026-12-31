package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawShock;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveOvergrowth extends Move {
    static final double CHARGE = 5 / 60.0;
    static final double SEEDS = 40 / 60.0;
    static final double GROW = 160 / 60.0;
    static final double BLAST = 205 / 60.0;
    static final double SMOKE = 237 / 60.0;
    static final double SHOCKWAVE = 312 / 60.0;

    static final int GREEN = 0x58E048;
    static final int LIME = 0xC8FF50;
    static final int YELLOW = 0xFFF27A;

    private static final double WILT = 259 / 60.0;
    private static final double SEED_SIZE = 0.40;
    private static final int MINT = 0x9CFFD0;
    // The four seeds in Max Overgrowth. When each one is shot, lands, lights up and blows up
    private static final double[][] SEED_TIMES = {{40, 106, 137, 209}, {50, 123, 142, 215}, {56, 129, 142, 215}, {60, 142, 152, 212}};
    // The giant mushrooms in Max Overgrowth. Angle, distance, height, width, how thick the stem is
    private static final double[][] MUSHROOMS = {{136, 2.2, 2.0, 1.15, 0.82}, {-64, 2.5, 3.0, 1.25, 0.46}, {-122, 2.9, 2.5, 0.95, 0.5},
            {178, 3.0, 1.6, 0.8, 0.6}};
    private static final int CAPS_Y = 512 * CELL_SIZE;
    private static final int CAP_TOP_Y = CAPS_Y + 32;
    private static final int SEED_Y = CAPS_Y + 96;
    private static final int CLODS_Y = CAPS_Y + 128;
    private static final int SPLASHES_Y = CAPS_Y + 160;
    private static final int TUFTS_Y = CAPS_Y + 224;
    private static final int LIGHTS_Y = CAPS_Y + 288;
    private static final int STARS_Y = CAPS_Y + 416;
    private static final int GROUNDS_Y = CAPS_Y + 544;
    private static final int WHIRL_Y = CAPS_Y + 672;
    private static final int SMOKES_Y = CAPS_Y + 800;
    private static final int FIRES_Y = CAPS_Y + 864;
    private static final int GUSTS_Y = CAPS_Y + 928;
    private static final int NEEDLES_Y = CAPS_Y + 992;

    private static final int[] WOOD = {128, CAP_TOP_Y, 64, 64};
    private static final int[] GILLS = {64, CAP_TOP_Y, 64, 64};
    private static final int[] LIP = {128, CAPS_Y, 16, 16};
    private static final BoxPictures STEM = new BoxPictures(WOOD, WOOD, WOOD);
    private static final BoxPictures EDGE = new BoxPictures(LIP, LIP, GILLS);
    private static final BoxPictures TOP = new BoxPictures(new int[]{0, CAPS_Y, 128, 32}, new int[]{0, CAP_TOP_Y, 64, 64}, GILLS);
    private static final double[] LAYER_SIZES = {1, 0.8, 0.5};

    MoveOvergrowth() {
        this(userShot(0, 1.4, createPose(-18, 1.55, 0.3, 0.5, 64), createPose(-14, 1.65, 0.32, 0.6, 66)),
                targetShot(1.4, GROW, createPose(24, 5.0, 1.9, 0.3, 62), createPose(20, 4.6, 1.5, 0.3, 62)),
                targetShot(GROW, BLAST, createPose(18, 4.7, 0.3, 1.2, 66), createPose(14, 5.0, 0.3, 1.3, 66)),
                targetShot(BLAST, SHOCKWAVE, createPose(14, 5.2, 0.6, 1.1, 64), createPose(9, 5.6, 0.8, 1.2, 64)),
                targetShot(SHOCKWAVE, 6.6, createPose(4, 5.6, 2.1, 0.6, 62), createPose(-3, 6.8, 2.5, 0.5, 64)));
    }

    MoveOvergrowth(Shot... shots) {
        super("Max Overgrowth", 6.6, SEEDS, flinchAt(BLAST, SHOCKWAVE), shots, playOnHit("overgrowth_shock", 8 / 60.0),
                playOnMiss("overgrowth", 6 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double opacity = fadeInOut(t, CHARGE, 1.6, 0.15, 0.25);
        if (opacity <= 0) return;

        double[] front = scene.getMoveStart(0.25);
        painter.drawLight(front, painter.limitGlowSize(front, userSize * (0.25 + 0.15 * smooth(t / SEEDS))), MINT, 0.5 * opacity);
        for (int i = 0; i < 20; i++) {
            double age = getLifeProgress(t - CHARGE, 1.1 * i / 20, 0.42);
            double angle = scene.randomAngle(802, i);
            double[] pos = add(front, mul(getTurnedAxes(painter.right, painter.up, 1, angle)[0], userSize * (0.15 + 0.95 * (1 - age))));
            if (age >= 0) {
                drawSolidCard(painter, pos, userSize * (0.10 + 0.12 * scene.hash(803, i)), angle + Math.PI / 4, 0, NEEDLES_Y, 32,
                        opacity * getNearFade(painter, pos, 0.1));
            }
        }

        if (t < SEEDS + 0.5) {
            drawSolidCard(painter, front, userSize * 0.17 * (smooth((t - CHARGE) / 0.4) * opacity), 0, 64 * getLoopFrame(t, 12, 2),
                    FIRES_Y, 64, 1);
        }
        for (int i = 0; i < SEED_TIMES.length; i++) {
            double sinceShot = t - SEED_TIMES[i][0] / 60;
            double progress = sinceShot / 0.3;
            if (progress >= 0 && progress < 1) {
                drawSolidCard(painter, front, userSize * (0.34 + 0.12 * progress), i * Math.PI / 2, 64 * (int) (progress * 4), FIRES_Y, 64,
                        getNearFade(painter, front, 0.2));
            }
            drawLeaves(scene, painter, front, userSize * 0.6, 5, sinceShot, 0.8, 806 + i);
        }
    }

    private static double[] getMushroomPos(Scene scene, Body body, int i) {
        return scene.getPosBeside(body, Math.toRadians(MUSHROOMS[i][0]), scene.getTargetSize(body) * MUSHROOMS[i][1], 0.03);
    }

    private static void drawSeed(Scene scene, Painter painter, Body body, double t, int i) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double shotAt = SEED_TIMES[i][0] / 60;
        double landsAt = SEED_TIMES[i][1] / 60;
        double sinceLanding = t - landsAt;
        double sinceLit = t - SEED_TIMES[i][2] / 60;
        double mushroomGrowth = smooth((t - GROW) / 0.15);
        double[] spot = getMushroomPos(scene, body, i);
        double[] front = scene.getMoveStart(0.3);
        if (t >= shotAt && t < landsAt) {
            double progress = (t - shotAt) / (landsAt - shotAt);
            double radius = lerp(userSize * 0.24, targetSize * SEED_SIZE, smooth(progress));
            double[] above = add(lerp(front, spot, 0.5), up(Math.max(userSize, targetSize) * 2.4));
            drawFadingCard(painter, getCurvePoint(front, above, add(spot, up(radius * 0.4)), progress), radius, 0,
                    32 * ((getLoopFrame(t, 14, 8) + 3 * i) % 8), SEED_Y, 32, 1);
        }

        if (sinceLanding < 0 || t >= WILT) return;
        if (mushroomGrowth < 1) {
            drawFadingCard(painter, add(spot, up(targetSize * SEED_SIZE * (0.35 - mushroomGrowth))), targetSize * SEED_SIZE, 0, 32 * (2 + i),
                    SEED_Y, 32, 1);
        }
        for (int index = 0; index < 9; index++) {
            double halfSize = targetSize * (0.17 + 0.08 * scene.hash(814 + i, index));
            double distance = targetSize * (0.46 + MUSHROOMS[i][3] * MUSHROOMS[i][4] * 0.75 * mushroomGrowth);
            drawFadingCard(painter, pointAround(spot, scene.getSliceAngle(index, 0.3, 813 + i, 9), distance,
                    spot[1] + halfSize * (1.5 * easeOut(sinceLanding / 0.12) - 0.9)), halfSize, 0, 32 * ((index * 3 + i) % 8),
                    CLODS_Y, 32, 1);
        }

        for (int index = 0; index < 7; index++) {
            double progress = (sinceLanding - 0.02 * (index % 3)) / 0.42;
            double halfSize = targetSize * 0.46;
            if (progress >= 0 && progress < 1) {
                drawFadingCard(painter, pointAround(spot, 2 * Math.PI * (index + 0.5) / 7, targetSize * (0.4 + 0.45 * easeOut(progress)),
                        spot[1] + halfSize * 0.82), halfSize, 0, 64 * (int) (progress * 4), SPLASHES_Y, 64, 1);
            }
        }

        painter.drawLight(add(spot, up(targetSize * 0.3)), targetSize * 0.7, YELLOW, 0.5 * (1 - sinceLanding / 0.2));
        drawClods(scene, painter, add(spot, up(targetSize * 0.2)), targetSize, 9, sinceLanding, 1.0, 831 + 3 * i);
        if (sinceLit < 0) return;
        double opacity = toQuarters((0.55 - sinceLit) / 0.2);
        drawPillar(painter, spot, targetSize * 0.5 * opacity, targetSize * 3.0 * easeOut(sinceLit / 0.12),
                64 * ((getLoopFrame(t, 14, 2) + i) % 2), LIGHTS_Y, 64, 128, white(0.94));
        painter.drawLight(add(spot, up(targetSize * 0.35)), targetSize * 0.9, MINT, 0.25 * opacity);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceBlast = t - BLAST;
        for (int i = 0; i < SEED_TIMES.length; i++) drawSeed(scene, painter, body, t, i);
        drawGrass(scene, painter, body, t, targetSize);
        for (int i = 0; i < MUSHROOMS.length; i++) {
            double sinceGrow = t - GROW - 0.05 * i;
            double shrink = 1 - smooth((t - WILT + 0.05) / 0.15);
            double pixelSize = targetSize * MUSHROOMS[1][3] / 32;
            if (sinceGrow < 0 || t >= WILT + 0.1) continue;
            double growth;
            if (sinceGrow < 0.16) growth = 1.14 * easeOut(sinceGrow / 0.16);
            else growth = 1 + 0.14 * Math.cos((sinceGrow - 0.16) * 22) * Math.exp(-(sinceGrow - 0.16) * 9);
            int radius = (int) Math.round(MUSHROOMS[i][3] * targetSize / pixelSize);
            drawMushroom(painter, getMushroomPos(scene, body, i), pixelSize, (2 - growth) * Math.min(1, sinceGrow / 0.1) * shrink,
                    growth * shrink, radius, (int) Math.round(MUSHROOMS[i][2] * targetSize / pixelSize),
                    (int) Math.round(radius * MUSHROOMS[i][4] * 0.62), 0.5 + 0.4 * i);
        }

        drawLeaves(scene, painter, body.atHeight(0.6), targetSize * 1.5, 16, t - GROW, 1.1, 845);
        if (sinceBlast < 0) return;
        drawBlast(painter, painter.getPosInFront(body, 0.6, 0.5), targetSize * 2.7, sinceBlast, 0.5, 0);
        drawBeams(scene, painter, body.atHeight(0.5), targetSize, sinceBlast);
        painter.drawLightOn(body, 0.45, targetSize * 1.4, YELLOW, getFlashStrength(sinceBlast, 0.08, 0.4));
        for (int i = 0; i < SEED_TIMES.length; i++) {
            drawBlast(painter, add(getMushroomPos(scene, body, i), up(targetSize * MUSHROOMS[i][2] * 0.8)), targetSize * 1.35,
                    t - SEED_TIMES[i][3] / 60, 0.38, i + 1);
        }

        if (sinceBlast < 1.5) {
            int frame = 2;
            if (sinceBlast < 0.07) frame = 0;
            else if (sinceBlast < 0.75) frame = 1;
            drawGroundFrame(painter, body.feet(0.04), targetSize * 3.2, 0.5, GROUNDS_Y, frame, 1);
        }

        drawLeaves(scene, painter, body.atHeight(0.5), targetSize * 2.6, 40, sinceBlast, 2.2, 851);
        drawClods(scene, painter, body.atHeight(0.2), targetSize * 1.4, 16, sinceBlast, 1.3, 857);
        drawSmoke(scene, painter, body, t - SMOKE, targetSize);
        if (body == scene.getTarget()) drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0x98FFFF, LEAF, 0xA0F060);
        if (scene.isHit) drawWind(scene, painter, body, t - SHOCKWAVE, targetSize);
    }

    private static void drawBlast(Painter painter, double[] pos, double halfSize, double since, double life, int variant) {
        double progress = since / life;
        int frame = progress < 0.45 ? 0 : 1;
        if (progress >= 0 && since < life) {
            drawSolidCard(painter, pos, halfSize * (0.55 + 0.45 * easeOut(progress * 3)), 0.9 * variant + Math.PI / 2 * frame, 128 * frame,
                    STARS_Y, 128, getNearFade(painter, pos, halfSize * 0.3));
        }
    }

    private static void drawBeams(Scene scene, Painter painter, double[] from, double targetSize, double sinceBlast) {
        if (sinceBlast >= 0.5) return;
        for (int i = 0; i < 14; i++) {
            double delay = 0.1 * scene.hash(893, i);
            double progress = clamp01((sinceBlast / 0.5 - delay) / (1 - delay));
            double startDistance = targetSize * 4.2 * easeIn(progress * 1.05);
            double endDistance = targetSize * (1.2 + 3.6 * easeOut(progress * 1.6)) * (0.7 + 0.3 * scene.hash(894, i));
            if (progress <= 0 || endDistance <= startDistance) continue;
            double[] direction = getDirection(scene.getSliceAngle(i, 0.6, 891, 14), Math.toRadians(4 + 70 * scene.hash(892, i)));
            double[] start = add(from, mul(direction, startDistance)), end = add(from, mul(direction, endDistance));
            drawRibbon(painter, start, end, targetSize * 0.26 * toQuarters((1 - progress) / 0.4), 128 + 64 * (i % 2), LIGHTS_Y, 64, 128,
                    0.94 * Math.min(getNearFade(painter, start, 0.5), getNearFade(painter, end, 0.5)));
        }
    }

    private static void drawGrass(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceShockwave = t - SHOCKWAVE;
        double opacity = toQuarters((6.6 - t) / 0.25);
        double blastPush;
        if (t < BLAST) blastPush = 0;
        else blastPush = Math.max(1 - (t - BLAST) / 0.5, sinceShockwave > 0 ? 1 - sinceShockwave / 0.7 : 0);
        double push = toQuarters(blastPush);
        double[] toEye = sub(painter.cameraPos, body.feet());
        if (t < GROW || !scene.isHit && sinceShockwave > 0.3) return;
        for (int i = 0; i < 74; i++) {
            // Spreads them out evenly like the seeds of a sunflower
            double angle = 2.39996 * i + 0.5 * scene.hash(871, i);
            double distance = targetSize * (0.75 + 5.4 * Math.sqrt(i / 74.0));
            double sinceGrown = t - (distance > targetSize * 3.6 ? SHOCKWAVE + 0.8 * (distance / targetSize - 3.6) / 3.2
                    : GROW + 0.08 * distance / targetSize);
            if (distance > targetSize * (3.6 + 2.6 * easeOut(sinceShockwave / 0.8))
                    || t >= BLAST + 0.1 && sinceShockwave <= 0.2 && distance < targetSize * 1.7 || sinceGrown <= 0) {
                continue;
            }
            double towardsUser = Math.cos(angle) * -scene.forward[0] + Math.sin(angle) * -scene.forward[2];
            double towardsCamera = (Math.cos(angle) * toEye[0] + Math.sin(angle) * toEye[2])
                    / Math.max(1e-6, Math.hypot(toEye[0], toEye[2]));
            double sizeFactor = (towardsUser > 0.4 ? 0.62 : 1) * (1 - 0.7 * smooth((towardsCamera - 0.88) / 0.09));
            double growth;
            if (sinceGrown < 0.12) growth = 1.2 * easeOut(sinceGrown / 0.12);
            else growth = 1 + 0.2 * Math.max(0, 1 - (sinceGrown - 0.12) / 0.1);
            double height = targetSize * (0.60 + 0.45 * scene.hash(872, i)) * growth * sizeFactor;
            double halfSize = targetSize * (0.42 + 0.12 * scene.hash(873, i)) * sizeFactor;
            double lean = height * 0.5 * push + height * 0.10 * Math.round(Math.sin(t * 4 + distance * 2));
            double[] foot = body.pointAround(angle, distance, body.y());
            double[] bladeToEye = sub(painter.cameraPos, foot);
            double[] tip = {Math.cos(angle) * lean / 2, height / 2, Math.sin(angle) * lean / 2};
            double[] pos = add(foot, tip);
            drawPlane(painter, pos, mul(normalise(new double[]{bladeToEye[2], 0, -bladeToEye[0]}), halfSize), tip, 64 * (i % 4), TUFTS_Y, 64,
                    64, white(opacity * getNearFade(painter, pos, halfSize)));
        }
    }

    // Draws a mushroom out of boxes. It's sized in pixels to keep it blocky like a block model
    private static void drawMushroom(Painter painter, double[] base, double pixelSize, double widthScale, double heightScale, int radius,
            int height, int stemRadius, double yaw) {
        if (widthScale <= 0.02 || heightScale <= 0.02) return;

        int capHeight = (int) Math.round(radius * 0.9);
        int stemHeight = height - capHeight;
        int layerBottom = stemHeight;
        int lipInset = radius - Math.max(1, (int) Math.round(radius * 0.2)) - 1;
        double[][] axes = getAxes(yaw, 0, 0);
        axes = new double[][]{mul(axes[0], widthScale), mul(axes[1], heightScale), mul(axes[2], widthScale)};
        int[][] cap = new int[6][];
        for (int j = 0; j < 3; j++) {
            int halfSize = (int) Math.round(radius * LAYER_SIZES[j]);
            int inner = halfSize - Math.max(1, (int) Math.round(radius * (j < 2 ? 0.2 : 0.16)));
            int layerTop = height;
            if (j != 2) layerTop = stemHeight + (int) Math.round(capHeight * (j == 0 ? 0.45 : 0.78));
            cap[2 * j] = new int[]{-halfSize, layerBottom, -inner, halfSize, layerTop, inner};
            cap[2 * j + 1] = new int[]{-inner, layerBottom, -halfSize, inner, layerTop, halfSize};
            layerBottom = layerTop;
        }

        drawModel(painter, base, axes, pixelSize,
                new int[][]{{-stemRadius, 0, -stemRadius, stemRadius, stemHeight, stemRadius},
                {-stemRadius - 2, 0, -stemRadius - 2, stemRadius + 2, 5, stemRadius + 2},
                {-stemRadius - 1, stemHeight - 4, -stemRadius - 1, stemRadius + 1, stemHeight, stemRadius + 1}}, STEM, height, UNTINTED);
        drawModel(painter, base, axes, pixelSize, cap, TOP, height, UNTINTED);
        drawModel(painter, base, axes, pixelSize,
                new int[][]{{-radius - 1, stemHeight, -lipInset, radius + 1, stemHeight + 2, lipInset},
                {-lipInset, stemHeight, -radius - 1, lipInset, stemHeight + 2, radius + 1}}, EDGE, height, UNTINTED);
    }

    private static void drawSmoke(Scene scene, Painter painter, Body body, double sinceSmoke, double targetSize) {
        if (sinceSmoke < 0 || sinceSmoke > 1.75) return;

        for (int i = 0; i < 16; i++) {
            double age = sinceSmoke - 0.35 * scene.hash(861, i);
            double progress = age / 1.15;
            if (age < 0 || age >= 1.15) continue;
            double[] pos = body.pointAround(scene.getSliceAngle(i, 1, 862, 18),
                    targetSize * (0.5 + 1.7 * scene.hash(863, i)) * (0.5 + 0.5 * easeOut(progress * 1.5)),
                    body.y() + targetSize * (0.3 + 1.9 * scene.hash(865, i) * easeOut(progress * 1.2)));
            double halfSize = targetSize * (0.55 + 0.35 * scene.hash(864, i)) * Math.min(1, age / 0.1)
                    * (1 - 0.4 * smooth((progress - 0.72) / 0.28));
            drawFadingCard(painter, pos, halfSize, 0, 64 * (i % 4), SMOKES_Y, 64, 0.94 * toQuarters((1 - progress) / 0.2));
        }

        for (int i = 0; i < 22; i++) {
            double progress = (sinceSmoke - 0.4 * scene.hash(868, i)) / 1.1;
            double[] pos = body.pointAround(scene.randomAngle(866, i), targetSize * (0.4 + 2.4 * scene.hash(867, i)),
                    body.y() + targetSize * (0.2 + 2.2 * progress * scene.hash(869, i)));
            if (progress >= 0 && progress < 1) {
                drawSolidCard(painter, pos, targetSize * 0.13 * toQuarters((1 - progress) / 0.3), 0, 128 + 32 * (i % 4), NEEDLES_Y, 32,
                        getNearFade(painter, pos, 0.1));
            }
        }
    }

    private static void drawWind(Scene scene, Painter painter, Body body, double sinceShockwave, double targetSize) {
        double progress = sinceShockwave / 1.3;
        double opacity = toQuarters((1 - progress) / 0.25);
        double radius = targetSize * (1.5 + 3.6 * easeOut(progress * 1.3));
        double spin = -Math.floor(sinceShockwave * 20) / 20 * 2.2;
        if (sinceShockwave < 0 || sinceShockwave >= 1.3) return;
        drawFlat(painter, body.feet(0.04), radius, spin, 128, WHIRL_Y, 128, opacity);
        drawFlat(painter, body.feet(0.04, 0.03 * targetSize), radius * 0.56, spin * 1.7 + 1, 128, WHIRL_Y, 128, opacity);
        for (int i = 0; i < 6; i++) {
            double angle = 2 * Math.PI * i / 6 + spin * 2.4;
            double distance = radius * (0.34 + 0.07 * (i % 3));
            drawPlane(painter, body.pointAround(angle, distance, body.y() + targetSize * (0.15 + 0.22 * i)),
                    new double[]{Math.sin(angle) * distance * 0.95, 0, -Math.cos(angle) * distance * 0.95},
                    mul(getDirection(angle, 0), distance * 0.5), 128 * (i % 2), GUSTS_Y, 128, 64, white(opacity));
        }

        for (int i = 0; i < 34; i++) {
            double leafProgress = clamp01(sinceShockwave - 0.25 * scene.hash(881, i));
            if (leafProgress > 0 && leafProgress < 1) {
                drawLeaf(painter, body.pointAround(scene.randomAngle(882, i) + leafProgress * 3.4,
                        radius * (0.35 + 0.6 * scene.hash(883, i)), body.y() + targetSize * (0.1 + 1.9 * leafProgress * scene.hash(884, i))),
                        targetSize * 0.17, i, sinceShockwave, opacity);
            }
        }
    }

    private static void drawLeaf(Painter painter, double[] pos, double halfSize, int i, double t, double alpha) {
        int kind = i % 7 != 0 ? i % 3 : 3;
        drawFadingCard(painter, pos, halfSize, Math.PI / 4 * getLoopFrame(t * 7 + i * 1.7, 1, 8), 192 + 32 * (kind % 2),
                CAP_TOP_Y + 32 * (kind / 2), 32, alpha);
    }

    private static void drawLeaves(Scene scene, Painter painter, double[] from, double size, int count, double since, double life,
            long salt) {
        double progress = since / life;
        if (since >= 0 && since < life) {
            for (int i = 0; i < count; i++) {
                double angle = scene.getSliceAngle(i, 1, salt, count);
                double distance = size * (0.25 + scene.hash(salt + 1, i)) * easeOut(progress * 1.6);
                double[] pos = {from[0] + Math.cos(angle) * distance + 0.07 * size * Math.sin(since * 5 + i),
                        from[1] + size * (0.9 * scene.hash(salt + 2, i) * easeOut(progress * 2) - 0.55 * progress * progress),
                        from[2] + Math.sin(angle) * distance};
                drawLeaf(painter, pos, Math.min(0.22, 0.10 + 0.02 * size) * Math.max(1, size * 0.55) * toQuarters((1 - progress) / 0.2),
                        i, since, 1);
            }
        }
    }

    private static void drawClods(Scene scene, Painter painter, double[] from, double size, int count, double since, double life,
            long salt) {
        for (int i = 0; i < count && since >= 0 && since < life; i++) {
            double angle = scene.randomAngle(salt, i);
            double speed = size * (0.8 + 1.8 * scene.hash(salt + 1, i));
            double y = size * (2.4 + 2.8 * scene.hash(salt + 2, i)) * since - 0.5 * size * 8 * since * since;
            double[] pos = {from[0] + Math.cos(angle) * speed * since, from[1] + y, from[2] + Math.sin(angle) * speed * since};
            if (y >= -0.3 * size) {
                drawFadingCard(painter, pos, size * (0.07 + 0.09 * scene.hash(salt + 1, i + 50)), Math.PI / 4 * Math.floor(since * 8 + i),
                        32 * (i % 8), CLODS_Y, 32, 1);
            }
        }
    }
}
