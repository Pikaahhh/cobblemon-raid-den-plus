package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveFlutterby extends Move {
    static final double SWARM = 51 / 60.0;
    static final double ARRIVE = 97 / 60.0;
    static final double HITS = 119 / 60.0;
    static final double FLASHES = 156 / 60.0;
    static final double BIG_FLASH = 181 / 60.0;
    static final double DOME = 213 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int LIME = 0xA8F03C;
    static final int GREEN = 0x3CD878;
    static final int TEAL = 0x2CC8C0;
    static final int CYAN = 0x6AE8FF;
    static final int YELLOW = 0xFFF070;
    static final int PALE = 0xEAFFF4;
    static final int DARK = 0x0E3A3A;
    static final int[] GLITTER = {YELLOW, CYAN, LIME, PALE, GREEN, TEAL};
    static final double[][] SPARKLES = {{6 / 60.0, 0.78, 0.74}, {11 / 60.0, -0.82, 0.30}, {16 / 60.0, 0.70, 0.16},
            {26 / 60.0, -0.66, 0.86}};
    private static final int DOMES_Y = 284 * CELL_SIZE;
    private static final int DOME_TOPS_Y = DOMES_Y + 256;
    private static final int FLAMES_Y = DOMES_Y + 384;
    private static final int RIPPLE_Y = DOMES_Y + 480;
    private static final int MASS_Y = DOMES_Y + 512;
    private static final int STARS_Y = DOMES_Y + 576;
    private static final int SMALL_SPRITES_Y = DOMES_Y + 640;
    private static final int GROUND_Y = DOMES_Y + 672;
    private static final double[][] DOME_SIZE_KEYS = {{0, 0.24}, {0.05, 0.86}, {0.11, 1.1}, {0.28, 1.31}, {0.57, 1.45}, {1, 1.54}};
    private static final double[][] LUMP_SIZE_KEYS = {{0, 0.13}, {0.08, 0.74}, {0.22, 1}, {0.42, 1.16}, {1, 1.26}};
    private static final int[] DUST_COLOURS = {LIME, TEAL, GREEN};

    MoveFlutterby() {
        this(userShot(0, SWARM + 0.25, createPose(27, 1.9, 0.4, 0.52, 60), createPose(22, 1.75, 0.45, 0.55, 60)),
                targetShot(SWARM + 0.25, DOME, createPose(28, 4.4, 0.9, 0.6, 60), createPose(20, 4.0, 1.15, 0.6, 60)),
                targetShot(DOME, SHOCKWAVE, createPose(14, 4.0, 0.6, 0.85, 62), createPose(6, 4.5, 0.85, 0.85, 62)),
                targetShot(SHOCKWAVE, 6.3, createPose(14, 5.0, 1.6, 0.5, 62), createPose(6, 6.0, 1.9, 0.4, 64)));
    }

    MoveFlutterby(Shot... shots) {
        super("Max Flutterby", 6.3, SWARM, flinchAt(HITS, SHOCKWAVE), shots, playOnHit("flutterby_shock", 12 / 60.0),
                playOnMiss("flutterby", 12 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        for (int sparkle = 0; sparkle < SPARKLES.length; sparkle++) {
            double since = t - SPARKLES[sparkle][0];
            double popProgress = (since - 0.46) / 0.39;
            if (since < 0 || since > 0.85) continue;
            double[] pos = getSparklePos(scene, sparkle);
            double nearFade = painter.getNearFade(pos);
            double size = painter.limitGlowSize(pos, userSize * 0.34);
            int step = (int) (since * 15);
            if (popProgress < 0) {
                double growth = (since < 0.1 ? 0.5 + 5 * since : 1) * (0.86 + 0.22 * scene.hash(701 + sparkle, step));
                drawSprite(painter, pos, size * growth, Math.floor(8 * scene.hash(702 + sparkle, step)) * Math.PI / 4 + 0.2, 128, STARS_Y,
                        64, UNTINTED);
                if (step < 2) painter.drawSprite(RING, pos, size * (0.6 + 3 * since), argb(PALE, 0.9 * nearFade), true);
            } else {
                for (int i = 0; i < 2; i++) {
                    drawSprite(painter, pos, size * (0.7 + (0.95 + 0.4 * i) * easeOut(popProgress)), 0.35 + i * 0.22, 192, STARS_Y, 64,
                            white(toQuarters((1 - popProgress) / 0.5)));
                }
                painter.drawSprite(FLASH, pos, size * 0.9 * (1 - popProgress), argb(PALE, 0.9 * nearFade), true);
            }
            drawBurst(scene, painter, pos, userSize * 1.5, 0, 12, since, 0.5, SPARK, userSize * 0.03, GLITTER, true, 704 + sparkle);
            drawBurst(scene, painter, pos, userSize * 1.9, 0, 14, since - 0.46, 0.4, SPARK, userSize * 0.035, GLITTER, true, 714 + sparkle);
        }
        if (t > SHOCKWAVE + 0.3) return;
        for (int i = 0; i < 34; i++) drawButterfly(scene, painter, scene.getTarget(), t, i);
    }

    private static double[] getSparklePos(Scene scene, int sparkle) {
        return scene.getPosInFront(SPARKLES[sparkle][2], 0.1,
                SPARKLES[sparkle][1] * Math.max(1, scene.user.width() * 0.75 / scene.getUserSize()));
    }

    private static void drawButterfly(Scene scene, Painter painter, Body body, double t, int i) {
        Body user = scene.user;
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double bornAt = 33 / 60.0 + 0.35 * scene.hash(711, i);
        double leavesAt = SWARM + 0.35 * scene.hash(712, i);
        double arrivesAt = ARRIVE + 0.45 * scene.hash(713, i);
        double hitsAt = HITS + 0.8 * scene.hash(715, i);
        double heightShare = 0.25 + 0.7 * scene.hash(716, i);
        double angle = scene.randomAngle(714, i) + t * (1.6 + scene.hash(720, i));
        double size = targetSize * 0.15;
        double radius = body.width() * 0.55 + targetSize * (0.55 + 0.5 * scene.hash(717, i));
        boolean stays = i % 3 == 0;
        if (t < bornAt || !stays && t > hitsAt) return;
        if (stays && t > HITS) radius += targetSize * 1.1 * smooth((t - HITS) / 0.5) + targetSize * 0.9 * smooth((t - DOME) / 0.4);
        else radius *= 1 - 0.75 * smooth((t - arrivesAt) / Math.max(0.1, hitsAt - arrivesAt));
        double[] pos = body.pointAround(angle, radius,
                body.y() + targetSize * (heightShare + 0.8 * smooth((t - DOME) / 0.4) + 0.06 * Math.sin(t * 5 + i)));
        if (t < leavesAt) {
            double appearProgress = easeOut((t - bornAt) / 0.3);
            pos = lerp(getSparklePos(scene, i % 4), user.pointAround(angle,
                    Math.max(user.width() * 0.62, userSize * 0.4) + userSize * 0.2 * scene.hash(717, i),
                    user.y() + user.height() * heightShare), appearProgress);
            size = userSize * 0.07 * (0.4 + 0.6 * appearProgress);
        } else if (t < arrivesAt) {
            double flightProgress = smooth((t - leavesAt) / (arrivesAt - leavesAt));
            double[] from = {user.x() + scene.forward[0] * user.width() * 0.7 + Math.cos(angle) * userSize * 0.4,
                    user.y() + user.height() * heightShare, user.z() + scene.forward[2] * user.width() * 0.7
                    + Math.sin(angle) * userSize * 0.4};
            double[] bend = {(scene.hash(718, i) - 0.5) * scene.distance * 0.5, scene.distance * (0.04 + 0.16 * scene.hash(719, i)),
                    (scene.hash(721, i) - 0.5) * scene.distance * 0.5};
            pos = getCurvePoint(from, add(lerp(from, pos, 0.5), bend), pos, flightProgress);
            size = lerp(userSize * 0.07, targetSize * 0.15, flightProgress);
        }

        size = Math.min(size * (0.8 + 0.5 * scene.hash(722, i)), painter.limitGlowSize(pos, targetSize + userSize) * 0.45);
        if (t > SHOCKWAVE) size *= toQuarters(1 - (t - SHOCKWAVE) / 0.3);
        double tilt = Math.sin(angle) * 0.5 + 0.3 * Math.sin(t * 4 + i);
        double wingAngle = 1.15 * Math.abs(Math.sin(t * 13 + i * 1.7));
        double[] across = getTurnedAxes(painter.right, painter.up, 1, tilt)[0];
        double[] toEye = normalise(sub(painter.cameraPos, pos));
        for (int wingSide = -1; wingSide <= 1; wingSide += 2) {
            double[] wing = add(mul(across, size * Math.cos(wingAngle) * 0.5), mul(toEye, wingSide * size * Math.sin(wingAngle) * 0.5));
            drawPlane(painter, add(pos, mul(wing, wingSide)), wing, getTurnedAxes(painter.right, painter.up, size, tilt)[1],
                    32 * (i % 4) + (wingSide < 0 ? 0 : 16), SMALL_SPRITES_Y, 16, 32,
                    white(toQuarters(lengthOf(sub(pos, painter.cameraPos)) - 1.2)));
        }

        if (i % 2 == 0) {
            painter.drawSprite(GLOW, pos, Math.min(size * 1.1, painter.limitGlowSize(pos, size * 1.1) * 0.4),
                    argb(GLITTER[i % GLITTER.length], 0.25), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < ARRIVE) return;
        double targetSize = scene.getTargetSize(body);
        double[] feet = body.feet(0.02);
        drawRising(scene, painter, feet, targetSize * 1.3, targetSize * 1.2, 34, 0.6, t, ARRIVE, DOME, SPARK, targetSize * 0.045,
                GLITTER, 731);
        if (t >= HITS && t < DOME + 0.1) drawHits(scene, painter, body, t, targetSize, feet);
        if (t >= DOME) drawDome(scene, painter, body, t, targetSize, feet);
        if (body == scene.getTarget()) drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0xC5FF4D, SHARD, LIME);
        if (!scene.isHit || t < SHOCKWAVE) return;
        drawShockField(painter, body, targetSize, t - SHOCKWAVE, 128, GROUND_Y, FLAMES_Y, 3, 0.55);
        drawShards(scene, painter, body, targetSize, t - SHOCKWAVE);
    }

    static void drawShards(Scene scene, Painter painter, Body body, double targetSize, double sinceShockwave) {
        double reach = targetSize * (0.6 + 3.4 * easeOut(sinceShockwave));
        double opacity = toQuarters(1 - smooth((sinceShockwave - 0.8) / 0.6));
        if (opacity <= 0) return;
        for (int i = 0; i < 32; i++) {
            double angle = scene.randomAngle(761, i);
            boolean isDark = i % 4 == 3;
            painter.drawFlat(SHARD, body.pointAround(angle, reach * (0.3 + 0.7 * scene.hash(762, i)), body.y() + 0.06), targetSize * 0.25,
                    angle, isDark ? argb(DARK, 0.9 * opacity) : argb(DUST_COLOURS[i % 3], 0.85 * opacity), !isDark);
        }
    }

    private static void drawHits(Scene scene, Painter painter, Body body, double t, double targetSize, double[] feet) {
        double sinceHits = t - HITS;
        double bodyRadius = Math.max(body.width() * 0.35, targetSize * 0.3);
        double bigFlashStrength = 1 - Math.abs(t - BIG_FLASH - 0.08) / 0.3;
        int step = (int) (sinceHits * 12);
        double popSize = sinceHits < 0.08 ? 0.7 : 1;
        double wobble = step % 2 == 0 ? 1 : 0.94;
        int frame = sinceHits < 0.08 ? 0 : 1;
        drawGroundFrame(painter, feet, targetSize * 3.1 * popSize * wobble, (step % 3) * 0.7, GROUND_Y, frame,
                toQuarters(1 - (t - DOME) / 0.1));
        for (int i = 0; i < 13; i++) {
            double age = getLifeProgress(t, HITS + 0.095 * i, 0.5);
            if (age < 0) continue;
            double radius = targetSize * (0.62 + 0.22 * scene.hash(733, i) + 0.15 * smooth((t - BIG_FLASH) / 0.2))
                    * interpolateKeys(LUMP_SIZE_KEYS, age) + bodyRadius * 0.6;
            double ringRadius = 0;
            if (i != 0) ringRadius = bodyRadius * (0.45 + 0.75 * scene.hash(734, i));
            double lift = i % 3 == 2 ? targetSize * 0.4 : 0;
            double[] pos = body.pointAround(i * 2.4, ringRadius, body.y() + lift);
            int tornFrame = age > 0.62 ? 1 : 0;
            double alpha = age > 0.85 ? 0.75 : 1;
            int visibleSides = tornFrame == 1 ? BOTH_SIDES : NEAR_SIDE;
            MoveShapes.drawDome(painter, pos, radius, radius * (1.15 + 0.2 * scene.hash(735, i)), i * 2.4, MASS_Y + 32 * tornFrame,
                    64 * tornFrame, STARS_Y, white(alpha), visibleSides, 0, 0);
        }

        double[] front = painter.getPosInFront(body, 0.5);
        double sizeFactor = painter.getSizeRatio(body.atHeight(0.45), front);
        if (t < DOME) {
            for (int i = 0; i < 4; i++) {
                double cycles = sinceHits * 5 + i * 0.25;
                double age = fraction(cycles);
                double angle = scene.randomAngle(736, (long) Math.floor(cycles) * 4 + i);
                drawSprite(painter, add(front, mul(getTurnedAxes(painter.right, painter.up, 1, angle)[0],
                        targetSize * (0.75 + 0.7 * age) * sizeFactor)), targetSize * 0.42 * sizeFactor * (0.6 + 0.5 * age), angle,
                        age < 0.4 ? 128 : 192, STARS_Y, 64, white(toQuarters((1 - age) / 0.5)));
            }
        }

        for (int i = 0; i < 7; i++) {
            double age = getLifeProgress(t, FLASHES + 0.06 * i, 0.22);
            double[] pos = add(painter.getPosInFront(body, 0.2 + 0.9 * scene.hash(741, i)),
                    mul(painter.right, targetSize * 1.7 * (scene.hash(742, i) - 0.5)));
            if (age >= 0) painter.drawTurned(FLASH, pos, painter.limitGlowSize(pos, targetSize * 0.55 * (1 - age)), 0, white(0.95), true);
        }

        if (t > BIG_FLASH) {
            double streakLength = targetSize * 3.2 * easeOut((t - BIG_FLASH) / 0.15);
            painter.drawTurned(RAYS, front, painter.limitGlowSize(front, targetSize * 1.9), 0.3,
                    argb(0xD8FFC0, toQuarters(bigFlashStrength)), true);
            painter.drawRibbon(STREAK, add(front, mul(painter.right, -streakLength)),
                    add(front, add(mul(painter.right, streakLength), mul(painter.up, targetSize * 0.35))),
                    targetSize * 0.09 * bigFlashStrength, white(toQuarters(bigFlashStrength)), true);
        }

        for (int i = 0; i < 3; i++) {
            double age = getLifeProgress(t, BIG_FLASH + 0.09 * i, 0.6);
            double radius = targetSize * (0.9 + 2.3 * easeOut(age) + 0.3 * i);
            if (age >= 0) {
                drawWall(painter, feet, new double[][]{{radius * 1.06, targetSize * 0.42 * (1 - 0.4 * age)}, {radius, 0}}, i * 2.1 + age,
                        RIPPLE_Y, 32, toQuarters((1 - age) / 0.4));
            }
        }
    }

    private static void drawDome(Scene scene, Painter painter, Body body, double t, double targetSize, double[] feet) {
        double sinceDome = t - DOME;
        double age = sinceDome / 2.5;
        double breakProgress = clamp01((t - SHOCKWAVE) / 0.5);
        double widthScale = Math.max(1, body.width() * 0.62 / targetSize);
        if (breakProgress >= 1 && t > SHOCKWAVE + 1) return;
        double radius = targetSize * 1.36 * widthScale * interpolateKeys(DOME_SIZE_KEYS, Math.min(1, age));
        double height = radius * 0.88;
        double growth = interpolateKeys(DOME_SIZE_KEYS, Math.min(1, age)) / 1.45;
        drawGroundFrame(painter, body.feet(0.02, 0.012 + targetSize * 0.0015),
                targetSize * 4.5 * widthScale * growth * (1 + 0.25 * easeOut(breakProgress)), 0.4, GROUND_Y, t < SHOCKWAVE ? 2 : 3,
                toQuarters(1 - (t - SHOCKWAVE - 0.5) / 0.4));
        for (int i = 0; i < 9 && breakProgress < 1; i++) {
            double angle = scene.getSliceAngle(i, 0.5, 751, 9);
            double size = targetSize * (0.26 + 0.26 * scene.hash(753, i));
            double pop = easeOut(sinceDome / 0.14) * (1 - breakProgress);
            painter.drawBlock(ROCK, body.pointAround(angle, radius * (1.28 + 0.3 * scene.hash(752, i)), body.y() + size * 0.22 * pop), size,
                    size * 0.14, size * 0.7 * pop, angle + Math.PI / 2, 0.35 + 0.35 * scene.hash(754, i), 0xFF98FFF0);
        }

        int frame = getLoopFrame(t, 8, 8);
        if (breakProgress < 1) {
            MoveShapes.drawDome(painter, feet, radius * (1 + 0.1 * breakProgress), height * (1 + 0.1 * breakProgress), 0.3,
                    DOMES_Y + 32 * frame, 64 * (frame % 4), DOME_TOPS_Y + 64 * (frame / 4), white(toQuarters((1 - breakProgress) / 0.5)),
                    breakProgress > 0 ? BOTH_SIDES : NEAR_SIDE, targetSize * 2.6 * breakProgress,
                    targetSize * 1.2 * breakProgress * breakProgress);
        }

        if (breakProgress == 0) {
            for (int i = 0; i < 2; i++) {
                double flameHeight = targetSize * 0.62 * Math.min(1, age * 14) * (1 - 0.3 * i);
                double[][] profile = {{radius * (1.02 + 0.07 * i), flameHeight}, {radius * (1.04 + 0.08 * i), 0}};
                int stripY = FLAMES_Y + 32 * ((getLoopFrame(t, 11, 3) + i) % 3);
                drawWall(painter, body.feet(), profile, i * 1.7 + Math.floor(t * 11) * 0.9, stripY, 32, UNTINTED,
                        i == 0 ? NEAR_SIDE : BOTH_SIDES);
            }
            painter.drawLightOn(body, 0.4, targetSize * 1.6, 0xE8FFC0, 1 - sinceDome / 0.16);
        }

        for (int i = 0; i < 52; i++) {
            double life = 0.62 + 0.4 * scene.hash(755, i);
            double cycles = sinceDome / life - (i < 26 ? 0 : scene.hash(756, i));
            double progress = fraction(cycles);
            if (cycles < 0 || t - progress * life > SHOCKWAVE) continue;
            long cycleId = (long) Math.floor(cycles) * 52 + i;
            double[] dir = getDirection(scene.randomAngle(757, cycleId), 0.12 + 1.15 * scene.hash(758, cycleId));
            double distance = radius * (0.98 + (0.4 + 0.75 * scene.hash(759, cycleId)) * easeOut(progress));
            double[] pos = {body.x() + dir[0] * distance, body.y() + dir[1] * distance * 0.95 - targetSize * 0.35 * progress * progress,
                    body.z() + dir[2] * distance};
            if (pos[1] >= body.y()) {
                double spriteSize = 0.24;
                if (i % 7 != 0) spriteSize = 0.07 + 0.08 * scene.hash(760, cycleId);
                double shrink = progress > 0.8 ? toQuarters((1 - progress) / 0.2) : 1;
                drawSprite(painter, pos, targetSize * spriteSize * shrink,
                        Math.floor((scene.hash(763, cycleId) + progress) * 8) * Math.PI / 4, 128 + 32 * (int) (cycleId & 3), SMALL_SPRITES_Y,
                        32, UNTINTED);
            }
        }
        drawRising(scene, painter, feet, radius * 1.5, targetSize * 2.2, 26, 0.8, t, DOME, SHOCKWAVE - 0.4, SPARK, targetSize * 0.06,
                new int[]{CYAN, LIME, YELLOW}, 764);
    }
}
