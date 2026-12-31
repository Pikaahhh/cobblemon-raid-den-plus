package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.GuardPen.*;

final class MindFx {
    private static final int BULK_UP = 0xFF4545;
    private static final int BULK_UP_LIGHT = 0xFF8C54;
    private static final int BULK_UP_DARK = 0x9E1A1A;

    private static final int CALM_MIND = 0xC8A4FF;
    private static final int CALM_MIND_LIGHT = 0xDCC4FF;
    private static final int CALM_MIND_DARK = 0x5A3AA8;

    private static final int DETECT = 0x3C6CFF;
    private static final int DETECT_LIGHT = 0x8CCBFF;

    private static final int[] TELEPORT = {0x968CFF, 0xCD4BFF, 0x7D28FF};

    private static final int[] PASTEL = {0xFF6A84, 0xFFB3A8, 0xFFF0A0, 0x70F090, 0x58D0FF, 0xB484FF};

    private static final int ROSE = 0xFF5C9E;
    private static final int ROSE_LIGHT = 0xFFC8DC;
    private static final int ROSE_DARK = 0xB81E62;

    private static final int[] GHOST = {0x6A44FF, 0xFF7A54, 0xFF1C58};
    private static final int[] GHOST_LIGHT = {0xB8A4FF, 0xFFC8CA, 0xFF9C98};

    private static final int SOUL = 0x12A4D0;
    private static final int SOUL_LIGHT = 0x62E8F4;

    private static final int TRANCE = 0xC21EEB;
    private static final int TRANCE_LIGHT = 0xFFC0FF;
    private static final int TRANCE_DARK = 0x4A0C78;
    private static final double GAZE_HALF_ANGLE = Math.toRadians(HypnosisAct.GAZE_HALF_ANGLE);

    private static final int GLEAM = 0xFF90D0;
    private static final int GLEAM_LIGHT = 0xFFE4F4;
    private static final int[] SHEEN = {0xFF5CDC, 0x7A6CFF, 0xFFFFFF, 0x8AF0FF};

    private static final int MIND = 0xB04CFF;
    private static final int MIND_LIGHT = 0xFFD8FF;
    private static final int MIND_DARK = 0x3A10A0;
    private static final int MIND_HOT = 0xFF12D0;

    private static final int ICE = 0x86D4FF;
    private static final int ICE_LIGHT = 0xDCF6FF;
    private static final int ICE_DARK = 0x3C8CD8;
    private MindFx() {}

    private static double getRadius(double width) { return Math.max(0.9, width * 0.62) + 0.3; }

    private static void drawRisingDots(GuardPen pen, double radius, double maxHeight, int count, double period, double time, double alpha,
            int... rgb) {
        for (int i = 0; i < count; i++) {
            double dotPeriod = period * (0.8 + 0.4 * hash(i, 1));
            double progress = getLoopProgress(time, dotPeriod, hash(i, 2));
            double pixels = progress > 0.7 ? 2 : 3;
            double dotAlpha = progress > 0.85 ? 0.5 * alpha : alpha;
            pen.around(TAU * hash(getLoopCount(time, dotPeriod, hash(i, 2)) * 31 + i, 3), radius * (0.85 + 0.35 * hash(i, 4)),
                    maxHeight * progress).drawDot(pixels, rgb[i % rgb.length], dotAlpha);
        }
    }

    private static double getNewAngle(double time, double period, int i, int count, int salt) {
        return TAU * hash(getLoopCount(time, period, i / (double) count) * 31 + i, salt);
    }

    static void drawBulkUp(GuardPen pen, Vec3 pos, double width, double height, double age, double visibility, double time) {
        double radius = getRadius(width);
        double alpha = toQuarters(visibility);
        if (alpha <= 0) return;

        pen.startFrom(pos);
        for (int burst = 0; burst < 2; burst++) {
            double progress = (age - 0.05 - 0.28 * burst) / 0.42;
            double ringRadius = radius * (1 + 1.3 * smooth(progress));
            if (progress < 0 || progress > 1) continue;
            pen.onFloor(1).drawRing(ringRadius - 0.25, ringRadius, BULK_UP_LIGHT, toQuarters(1 - progress));
            pen.drawHoop(ringRadius * 0.8, height * 0.45, 0.1875, BULK_UP, toQuarters(1 - progress));
            for (int side = -1; side <= 1; side += 2) {
                double sideOffset = side * (width * 0.55 + 0.5 + 0.5 * progress);
                int turnStep = side > 0 ? 3 : 13;
                double fade = progress > 0.75 ? 0.5 : 1;
                pen.at(pen.right[0] * sideOffset, height * (0.72 + 0.1 * burst), pen.right[2] * sideOffset)
                        .drawSprite("moves_acts", "flex.bulk", 1.3 + 0.35 * burst, turnStep, 0, fade);
            }
            for (int i = 0; i < 8; i++) {
                pen.around(TAU * i / 8, ringRadius, 0.35).drawSprite("moves_acts", "puff.bulk", 0.8, 0, (int) (progress * 6), 1);
            }
        }

        pen.onFloor(0).drawRing(radius - 0.19, radius, BULK_UP_DARK, 0.75 * alpha);
        for (int i = 0; i < 2; i++) {
            double progress = getLoopProgress(time, 2.2, i / 2.0);
            int rgb = i == 0 ? BULK_UP : BULK_UP_LIGHT;
            double hoopAlpha = 0.5;
            if (progress < 0.15 || progress > 0.8) hoopAlpha = 0.25;
            pen.drawHoop(radius * (1 - 0.15 * progress), height * 0.95 * progress, 0.125, rgb, alpha * hoopAlpha);
        }
        drawRisingDots(pen, radius, height * 0.8, 12, 1.1, time, alpha, BULK_UP, BULK_UP_LIGHT, 0xFF2A2A);
    }

    static void drawCalmMind(GuardPen pen, Vec3 pos, double width, double height, double age, double visibility, double time) {
        double radius = getRadius(width) + 0.15;
        double alpha = toQuarters(visibility);
        if (alpha <= 0) return;

        pen.startFrom(pos);
        for (int i = 0; i < 3; i++) {
            double progress = (age - 0.18 * i) / 0.7;
            double ringRadius = radius + 2.6 * (1 - smooth(progress));
            if (progress > 0 && progress < 1) {
                pen.onFloor(1).drawRing(ringRadius - 0.19, ringRadius, i % 2 == 0 ? CALM_MIND_LIGHT : WHITE,
                        0.25 + toQuarters(progress) * 0.75);
            }
        }

        pen.onFloor(0).drawRing(radius - 0.19, radius, CALM_MIND_DARK, 0.75 * alpha);
        for (int i = 0; i < 2; i++) {
            double progress = getLoopProgress(time, 3, i / 2.0);
            int rgb = i == 0 ? CALM_MIND : CALM_MIND_LIGHT;
            double hoopAlpha = 0.5;
            if (progress < 0.15 || progress > 0.85) hoopAlpha = 0.25;
            pen.drawHoop(radius * (0.85 + 0.15 * progress), height * (0.95 - 0.9 * progress), 0.125, rgb, alpha * hoopAlpha);
        }

        for (int i = 0; i < 6; i++) {
            pen.around(TAU * i / 6 + time * 0.9, radius, height * (0.5 + 0.12 * Math.sin(time * 1.4 + i * 2)))
                    .drawSprite("moves_auras", "bead.calm", 0.32, alpha);
        }
    }

    static void drawDetect(GuardPen pen, Vec3 pos, double width, double height, int dodgesLeft, double age, double time) {
        double radius = getRadius(width);
        double openRadius = radius * clamp01(age / 0.25);
        pen.startFrom(pos).onFloor(0).drawRing(openRadius - 0.19, openRadius, DETECT, 0.75);
        for (int i = 0; i < 8; i++) {
            if ((i + (int) (time * 5)) % 4 != 0) pen.drawArc(TAU * i / 8, TAU * i / 8 + 0.5, radius, 0.08, 0.1875, DETECT_LIGHT, 0.5);
        }
        for (int i = 0; i < dodgesLeft; i++) {
            pen.around(TAU * i / dodgesLeft + time * 1.6, Math.max(0.7, width * 0.45) + 0.2, height + 0.35)
                    .drawSprite("moves_auras", "glint.detect", 0.9, 0, (int) (time * 8) + i, 1);
        }
        if (age < 0.5) pen.up(height * 0.85).drawSprite("moves_auras", "glint.detect", 2 * Math.sin(Math.PI * age / 0.5), 0, 1, 1);
    }

    static void drawDetectDodge(GuardPen pen, Vec3 pos, double width, double height, double sideX, double sideZ, double distance,
            double age) {
        double progress = age / 0.45;
        double ringRadius = width * 0.5 + 1.2 * progress;
        if (progress >= 1) return;
        pen.startFrom(pos);
        for (int i = 0; i < 9; i++) {
            int rgb = DETECT;
            if (i % 3 == 0) rgb = WHITE;
            else if (i % 3 == 1) rgb = DETECT_LIGHT;
            pen.along(sideX, sideZ, distance * smooth(progress * 1.6) * (0.7 + 0.5 * hash(i, 12)), width * (hash(i, 13) - 0.5),
                    height * (0.1 + 0.85 * hash(i, 11))).drawStreak(sideX, 0, sideZ, distance * (0.9 - 0.6 * progress), TEXEL * (2 + i % 2),
                    rgb, 1 - progress);
        }
        pen.up(height * 0.55).drawGlow("star", 2.4 * (1 - progress), DETECT_LIGHT, 1);
        pen.onFloor(1).drawRing(ringRadius - 0.125, ringRadius, DETECT_LIGHT, toQuarters(1 - progress));
    }

    static void drawTeleportReady(GuardPen pen, Vec3 pos, double width, double height, double age, double time) {
        double radius = getRadius(width);
        double fadeIn = toQuarters(clamp01(age / 0.3));
        pen.startFrom(pos).onFloor(0).drawRing(radius - 0.25, radius, TELEPORT[2], fadeIn);
        for (int i = 0; i < 4; i++) {
            double progress = getLoopProgress(time, 1.3, i / 4.0);
            pen.drawHoop(radius, height * progress, 0.125, TELEPORT[i % 3], fadeIn * (progress > 0.8 ? 0.5 : 1));
        }
        for (int i = 0; i < 10; i++) {
            pen.around(i * 2.4 + time, radius + 0.15, height * getLoopProgress(time, 1, i / 10.0))
                    .drawSprite("moves_auras2", "bit.tele", 0.3, fadeIn);
        }
    }

    static void drawTeleportRest(GuardPen pen, Vec3 pos, double width, double progress) {
        double radius = getRadius(width);
        pen.startFrom(pos).onFloor(0).drawRing(0, radius * progress, TELEPORT[2], 0.5);
        pen.onFloor(1).drawRing(radius - 0.125, radius, TELEPORT[0], 0.5);
    }

    static void drawTeleportSlit(GuardPen pen, Vec3 pos, double height, boolean isArriving, double age) {
        double progress = age / 0.45;
        double openness = isArriving ? smooth(progress * 2) : 1 - smooth(progress * 1.6);
        if (progress >= 1) return;

        pen.startFrom(pos);
        if (progress < 0.65) pen.drawUpright("moves_acts", "slit.tele", height * (0.4 + 0.8 * openness), 0);
        double spread = isArriving ? 1.8 * (1 - smooth(progress)) : 0.3 + 1.6 * smooth(progress);
        for (int i = 0; i < 30; i++) {
            pen.around(TAU * hash(i, 21), spread * (0.5 + 0.8 * hash(i, 22)), height * hash(i, 23) + 0.6 * progress)
                    .drawSprite("moves_auras2", "bit.tele", 0.32, progress > 0.75 ? 0.5 : 1);
        }

        for (int i = 0; i < 2; i++) {
            double ringRadius = 0.6 + (2.6 - 0.8 * i) * (isArriving ? 1 - progress : progress);
            pen.onFloor(i).drawRing(ringRadius - 0.19, ringRadius, TELEPORT[i], toQuarters(1 - progress));
        }
    }

    static void drawWishStar(GuardPen pen, Vec3 pos, double size, double time) {
        pen.startFrom(pos).drawGlow("corona", size * 2.2, 0xE0A020, 0.5);
        pen.drawSprite("moves_auras2", "star.wish", size * (getLoopProgress(time, 1.6, 0) < 0.15 ? 1.1 : 1), 1);
        for (int i = 0; i < 3; i++) {
            pen.aroundUpright(getNewAngle(time, 1.2, i, 3, 31), size * (0.7 + 0.4 * hash(i, 32)))
                    .drawGlow("star", 0.6 * Math.sin(Math.PI * getLoopProgress(time, 1.2, i / 3.0)), PASTEL[(i + 2) % 6], 1);
        }
        for (int i = 0; i < 6; i++) {
            double progress = getLoopProgress(time, 1.8, i / 6.0);
            double pixels = progress > 0.6 ? 2 : 3;
            double fade = progress > 0.8 ? 0.5 : 1;
            pen.around(getNewAngle(time, 1.8, i, 6, 33), size * 0.35, -size * 0.4 - 0.9 * progress).drawDot(pixels, PASTEL[i], fade);
        }
    }

    static void drawWishStarTrail(GuardPen pen, Vec3 pos, double trailHeight, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 12; i++) {
            double progress = (i + getLoopProgress(time, 0.1, 0)) / 12;
            pen.at(0.25 * (hash(i, 34) - 0.5), 0.4 + trailHeight * progress, 0.25 * (hash(i, 35) - 0.5))
                    .drawDot(progress > 0.5 ? 2 : 4, PASTEL[i % 6], 1 - 0.75 * progress);
        }
    }

    static void drawWishHeal(GuardPen pen, Vec3 pos, double width, double height, double age, double duration, double time) {
        double radius = getRadius(width) + 0.1;
        double visibility = clamp01((duration - age) / 0.4);
        double alpha = toQuarters(visibility);
        if (visibility <= 0) return;

        pen.startFrom(pos);
        if (age < 0.6) {
            for (int i = 0; i < 2; i++) {
                double progress = clamp01((age - 0.12 * i) / 0.48);
                double ringRadius = radius * (0.5 + 1.6 * smooth(progress));
                pen.onFloor(i).drawRing(ringRadius - 0.25, ringRadius, i == 0 ? 0xFFE4A0 : PASTEL[3], toQuarters(1 - progress));
            }
        }
        if (age < 0.3) pen.up(height * 0.7).drawGlow("burst", 5, 0xFFE4A0, 1 - age / 0.3);
        pen.onFloor(0).drawRing(0, radius, PASTEL[3], 0.25 * alpha);
        drawRisingDots(pen, radius * 0.8, height, 26, 0.9, time, alpha, PASTEL[3], WHITE, PASTEL[2], PASTEL[4]);
        for (int i = 0; i < 7; i++) {
            pen.around(getNewAngle(time, 0.8, i, 7, 36), radius * 0.7,
                    height * (0.2 + 0.8 * hash(getLoopCount(time, 0.8, i / 7.0) + i, 37)))
                    .drawGlow("star", 0.9 * Math.sin(Math.PI * getLoopProgress(time, 0.8, i / 7.0)), PASTEL[3], visibility);
        }
    }

    private static void drawGroundRing(GuardPen pen, Vec3 pos, double heightAboveGround, double radius, int rgb, int lightRgb,
            double alpha) {
        pen.startFrom(pos.add(0, -heightAboveGround, 0)).onFloor(0).drawRing(0, radius, rgb, 0.35 * alpha);
        pen.onFloor(1).drawRing(radius - 0.125, radius, lightRgb, 0.75 * alpha);
        pen.startFrom(pos);
    }

    private static void drawHeart(GuardPen pen, double size, double alpha) {
        pen.drawSprite("moves_marks", "heart.charm", size, alpha);
    }

    static void drawCharmForming(GuardPen pen, Vec3 pos, double progress, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 6; i++) {
            double heartProgress = getLoopProgress(time, 0.5, i / 6.0);
            drawHeart(pen.aroundUpright(TAU * i / 6 + time * 3, 1.4 * (1 - heartProgress)), 0.35 + 0.2 * heartProgress,
                    heartProgress < 0.2 ? 0.5 : 1);
        }
        drawHeart(pen.up(0), 0.5 + 0.9 * progress, 1);
    }

    static void drawHeart(GuardPen pen, Vec3 pos, Vec3 direction, double radius, double visibility, double time) {
        double size = 2 * radius * (getLoopProgress(time, 0.7, 0) < 0.12 ? 1.12 : 1) * (0.5 + 0.5 * visibility);
        double alpha = toQuarters(visibility);
        drawGroundRing(pen, pos, CharmAct.HEIGHT, radius, ROSE_DARK, ROSE_LIGHT, alpha);
        pen.drawGlow("corona", size * 1.9, ROSE_DARK, 0.5 * alpha);
        drawHeart(pen.up(0.08 * Math.sin(time * 4)), size, alpha);
        for (int i = 0; i < 6; i++) {
            double progress = getLoopProgress(time, 0.9, i / 6.0);
            long heartSeed = getLoopCount(time, 0.9, i / 6.0) * 31 + i;
            drawHeart(pen.at(0.5 * (hash(heartSeed, 41) - 0.5) - direction.x * 0.9 * progress,
                    0.5 * (hash(heartSeed, 42) - 0.5) + 0.3 * progress, 0.5 * (hash(heartSeed, 43) - 0.5) - direction.z * 0.9 * progress),
                    0.45 * (1 - 0.6 * progress), alpha * (progress > 0.7 ? 0.5 : 1));
        }
    }

    static void drawHeartEnd(GuardPen pen, Vec3 pos, boolean hasHit, double age) {
        double progress = age / 0.6;
        if (progress >= 1) return;

        pen.startFrom(pos);
        if (hasHit) {
            pen.drawSprite("moves_acts", "ring", 0.8 + 2.4 * smooth(progress), 0, 0, ROSE, toQuarters(1 - progress), false);
            pen.drawGlow("star", 2.6 * (1 - progress), ROSE_LIGHT, 1);
        }
        int count = hasHit ? 12 : 6;
        for (int i = 0; i < count; i++) {
            double spread = hasHit ? 1.7 : 0.7;
            double fade = progress > 0.7 ? 0.5 : 1;
            drawHeart(pen.aroundUpright(TAU * i / count, spread * smooth(progress), 0.3 * progress), 0.5 * (1 - 0.5 * progress), fade);
        }
    }

    static void drawCharmed(GuardPen pen, Vec3 pos, double height, double visibility, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 3; i++) {
            double progress = getLoopProgress(time, 2.1, i / 3.0);
            drawHeart(pen.around(getNewAngle(time, 2.1, i, 3, 44), 0.45, height * 0.6 + 0.9 * progress), 0.3,
                    (progress > 0.8 || progress < 0.1 ? 0.5 : 1) * toQuarters(visibility));
        }
    }

    private static void drawConfuseLights(GuardPen pen, double spread, double size, double alpha, double time) {
        for (int i = 0; i < 3; i++) {
            double angle = TAU * i / 3 + time * 4.2;
            int frame = (int) (time * 10) + i;
            for (int trail = 4; trail > 0; trail--) {
                pen.aroundUpright(angle - trail * 0.22, spread).drawSprite("moves_balls", "orb.wisp", size * (1 - trail * 0.15), 0, frame,
                        GHOST[i], alpha * (1 - 0.2 * trail), false);
            }
            pen.aroundUpright(angle, spread).drawGlow("corona", size * 2.6, GHOST[i], 0.75 * alpha);
            pen.drawSprite("moves_balls", "orb.wisp", size, 0, frame, GHOST_LIGHT[i], alpha, false);
        }
    }

    static void drawConfuseForming(GuardPen pen, Vec3 pos, double progress, double time) {
        drawConfuseLights(pen.startFrom(pos), 1.6 - 1.2 * smooth(progress), 0.3 + 0.3 * progress, 1, time);
    }

    static void drawConfuseBall(GuardPen pen, Vec3 pos, Vec3 direction, double radius, double visibility, double time) {
        double alpha = toQuarters(visibility);
        drawGroundRing(pen, pos, ConfuseAct.HEIGHT, radius, GHOST[0], GHOST_LIGHT[0], alpha);
        drawConfuseLights(pen, radius * 0.52, 0.62, alpha, time);
        for (int i = 0; i < 9; i++) {
            double progress = getLoopProgress(time, 1, i / 9.0);
            long dotSeed = getLoopCount(time, 1, i / 9.0) * 31 + i;
            double pixels = progress > 0.6 ? 2 : 3;
            double fade = progress > 0.7 ? 0.5 : 1;
            pen.at(0.7 * (hash(dotSeed, 51) - 0.5) - direction.x * progress, 0.7 * (hash(dotSeed, 52) - 0.5),
                    0.7 * (hash(dotSeed, 53) - 0.5) - direction.z * progress).drawDot(pixels, GHOST_LIGHT[i % 3], alpha * fade);
        }
    }

    static void drawConfuseEnd(GuardPen pen, Vec3 pos, boolean hasHit, double age) {
        double progress = age / 0.5;
        if (progress >= 1) return;
        pen.startFrom(pos);
        for (int i = 0; i < 3 && hasHit; i++) {
            pen.drawSprite("moves_acts", "ring", 0.6 + (1.4 + 0.7 * i) * smooth(progress), 0, 0, GHOST[i], toQuarters(1 - progress), false);
        }
        for (int i = 0; i < 18; i++) {
            double spread = hasHit ? 1.6 : 0.6;
            double fade = progress > 0.7 ? 0.5 : 1;
            pen.aroundUpright(i * 2.4, spread * smooth(progress) * (0.5 + 0.5 * hash(i, 54))).drawDot(3, GHOST_LIGHT[i % 3], fade);
        }
    }

    static void drawConfused(GuardPen pen, Vec3 pos, double width, double height, double visibility, double time) {
        double radius = Math.max(0.42, width * 0.4);
        double alpha = toQuarters(visibility);
        pen.startFrom(pos);
        for (int i = 0; i < 3; i++) {
            double angle = TAU * i / 3 + time * 3;
            for (int trail = 3; trail > 0; trail--) {
                pen.around(angle - trail * 0.25, radius, height + 0.22).drawDot(2, GHOST[i], alpha * (1 - 0.25 * trail));
            }
            pen.around(angle, radius, height + 0.22).drawSprite("moves_balls", "orb.wisp", 0.28, 0, (int) (time * 10) + i, GHOST_LIGHT[i],
                    alpha, false);
        }
    }

    private static void drawSoulFlame(GuardPen pen, double size, int frame, double alpha) {
        pen.drawSprite("moves_balls", "wisp.soul", size, 0, frame, alpha);
    }

    static void drawWispForming(GuardPen pen, Vec3 pos, double progress, double time) {
        pen.startFrom(pos).drawGlow("corona", 1.5 + 2 * progress, SOUL, 0.5);
        drawSoulFlame(pen, 0.5 + 1.3 * smooth(progress), (int) (time * 12), 1);
        for (int i = 0; i < 10; i++) {
            pen.aroundUpright(i * 2.4, 1.5 * (1 - getLoopProgress(time, 0.55, i / 10.0))).drawDot(3, i % 2 == 0 ? SOUL : SOUL_LIGHT, 1);
        }
    }

    static void drawWisp(GuardPen pen, Vec3 pos, Vec3 direction, double radius, double time) {
        drawGroundRing(pen, pos, WillOWispAct.HEIGHT, radius, SOUL, SOUL_LIGHT, 1);
        for (int i = 6; i > 0; i--) {
            double alpha = 1;
            if (i > 4) alpha = 0.5;
            else if (i > 2) alpha = 0.75;
            drawSoulFlame(pen.at(-direction.x * i * 0.035, 0.04 * i, -direction.z * i * 0.035), 1.5 - 0.17 * i,
                    (int) (time * 12) + i, alpha);
        }
        pen.up(0).drawGlow("corona", 3, SOUL, 0.75);
        drawSoulFlame(pen, 1.9, (int) (time * 12), 1);
    }

    static void drawWispEnd(GuardPen pen, Vec3 pos, boolean hasHit, double age) {
        double progress = age / 0.5;
        if (progress >= 1) return;
        pen.startFrom(pos);
        if (hasHit) pen.drawGlow("burst", 4, SOUL, 1 - progress);
        for (int i = 0; i < 9; i++) {
            double spread = hasHit ? 1.3 : 0.5;
            double fade = progress > 0.7 ? 0.5 : 1;
            drawSoulFlame(pen.around(TAU * i / 9, spread * smooth(progress), 0.5 * progress - 0.4), 0.8 * (1 - 0.6 * progress),
                    (int) (progress * 8) + i, fade);
        }
    }

    static void drawBurning(GuardPen pen, Vec3 pos, double height, double visibility, double time) {
        pen.startFrom(pos);
        for (int i = 0; i < 7; i++) {
            pen.around(TAU * i / 7 + 0.4 * hash(i, 61), 0.42, 0)
                    .drawUpright("moves_balls", "wisp.soul", (0.55 + 0.3 * hash(i, 62)) * (0.4 + 0.6 * toQuarters(visibility)),
                    (int) (time * 12) + i * 3);
        }
        for (int i = 0; i < 4; i++) {
            double progress = getLoopProgress(time, 0.9, i / 4.0);
            drawSoulFlame(pen.around(getNewAngle(time, 0.9, i, 4, 63), 0.35, height * (0.3 + 0.8 * progress)), 0.4 * (1 - 0.5 * progress),
                    (int) (time * 12) + i, visibility > 0.1 ? 1 : 0.5);
        }
    }

    private static int getTranceColour(int i) {
        return i % 2 == 0 ? TRANCE : TRANCE_LIGHT;
    }

    static void drawGaze(GuardPen pen, Vec3 pos, Vec3 direction, double height, boolean isLocked, double progress, double time) {
        double distance = HypnosisAct.GAZE_RANGE;
        int edgeRgb = TRANCE_LIGHT;
        if (isLocked && getLoopProgress(time, progress > 0.6 ? 0.16 : 0.32, 0) < 0.5) edgeRgb = WHITE;
        pen.startFrom(pos).onFloor(0).drawWedge(0, distance, direction.x, direction.z, GAZE_HALF_ANGLE, TRANCE_DARK, 0.5);
        if (isLocked) pen.onFloor(1).drawWedge(0, distance * progress, direction.x, direction.z, GAZE_HALF_ANGLE, TRANCE, 0.35);
        for (int i = 0; i < 5; i++) {
            double waveDistance = distance * getLoopProgress(time, 1.8, i / 5.0);
            pen.onFloor(2).drawWedge(Math.max(0, waveDistance - 0.5), waveDistance, direction.x, direction.z, GAZE_HALF_ANGLE,
                    getTranceColour(i), 0.5);
        }

        pen.onFloor(3).drawWedge(distance - 0.375, distance, direction.x, direction.z, GAZE_HALF_ANGLE, edgeRgb, 1);
        for (int side = -1; side <= 1; side += 2) {
            double cos = Math.cos(GAZE_HALF_ANGLE), sin = Math.sin(GAZE_HALF_ANGLE) * side;
            double dx = direction.x * cos - direction.z * sin;
            double dz = direction.x * sin + direction.z * cos;
            for (double edgeDistance = 1.2; edgeDistance < distance; edgeDistance += 0.5) {
                pen.onFloor(3).moveBy(dx * edgeDistance, dz * edgeDistance).drawPlate(0.125, edgeRgb, 1);
            }
        }
        drawGazeRings(pen, direction, height, time);
    }

    private static void drawGazeRings(GuardPen pen, Vec3 direction, double height, double time) {
        for (int i = 0; i < 4; i++) {
            double progress = getLoopProgress(time, 1.2, i / 4.0);
            pen.along(direction.x, direction.z, 0.6 + 5 * progress, 0, height * 0.8 - 0.6 * progress)
                    .drawSprite("moves_acts", "ring", 0.5 + 2.2 * progress, 0, 0, getTranceColour(i), progress > 0.75 ? 0.5 : 1, false);
        }
        pen.along(direction.x, direction.z, 0.6, 0, height * 0.8).drawGlow("star", 1.5 + 0.4 * Math.sin(time * 9), TRANCE_LIGHT, 1);
    }

    static void drawCommanding(GuardPen pen, Vec3 pos, Vec3 direction, double height, double time) {
        drawGazeRings(pen.startFrom(pos), direction, height, time * 0.7);
    }

    static void drawGazeFlash(GuardPen pen, Vec3 pos, Vec3 direction, double age) {
        double progress = age / 0.4;
        pen.startFrom(pos).onFloor(0).drawWedge(0, HypnosisAct.GAZE_RANGE, direction.x, direction.z, GAZE_HALF_ANGLE,
                progress < 0.3 ? TRANCE_LIGHT : TRANCE, 0.75 * toQuarters(1 - progress));
    }

    static void drawEntranced(GuardPen pen, Vec3 pos, double width, double height, double visibility, double time) {
        double radius = Math.max(0.5, width * 0.6) + 0.12;
        double alpha = toQuarters(visibility);
        pen.startFrom(pos);
        for (int i = 0; i < 3; i++) {
            double progress = getLoopProgress(time, 1.1, i / 3.0);
            pen.drawHoop(radius, (height + 0.35) * (1 - progress), 0.125, getTranceColour(i), alpha * (progress > 0.8 ? 0.5 : 0.75));
        }
        for (int i = 0; i < 2; i++) {
            pen.up(height + 0.55).drawSprite("moves_acts", "ring", 0.9 * (1 - getLoopProgress(time, 0.9, i / 2.0)) + 0.15, 0, 0,
                    getTranceColour(i), alpha, false);
        }
    }

    static void drawResisted(GuardPen pen, Vec3 pos, double width, double age) {
        double progress = age / 0.6;
        if (progress >= 1) return;
        pen.startFrom(pos);
        for (int i = 0; i < 10; i++) {
            pen.around(TAU * i / 10, width * 0.5 + 0.2 + 0.9 * smooth(progress), 0.4 - 0.7 * progress * progress)
                    .drawDot(3, getTranceColour(i), progress > 0.6 ? 0.5 : 1);
        }
        pen.up(0.3).drawSprite("moves_acts", "ring", width + 0.4 + 0.8 * progress, 0, 0, TRANCE_LIGHT, toQuarters(1 - progress), false);
    }

    static void drawGleamGathering(GuardPen pen, Vec3 pos, Vec3 arenaCentre, double radius, double progress, double time) {
        double orbSize = 0.5 + 2.1 * smooth(progress);
        double speedUp = 1 + 2 * progress;
        pen.startFrom(pos).drawGlow("corona", orbSize * 2.6, GLEAM, 0.5 + 0.25 * toQuarters(progress));
        for (int i = 0; i < 12 && i < 3 + 9 * progress; i++) {
            double angle = TAU * i / 12 + Math.floor(time * 6) * 0.13;
            pen.aroundFacingCamera(angle, orbSize * (0.7 + 0.25 * (i % 2)))
                    .drawSprite("moves", "ray", orbSize * 1.1, (int) Math.round((TAU / 4 - angle) / (TAU / 16)), 0, SHEEN[i % 4],
                    0.75, true);
        }

        pen.up(0).drawSprite("moves", "orb.gleam", orbSize, 0, (int) (time * 10), 1);
        for (int i = 0; i < 40 && i <= 14 + 26 * progress; i++) {
            double sparkPeriod = 0.9 / speedUp + 0.3 * hash(i, 71);
            double sparkProgress = getLoopProgress(time, sparkPeriod, hash(i, 72));
            double sparkDistance = 5 * (1 - sparkProgress * sparkProgress);
            double angle = TAU * hash(getLoopCount(time, sparkPeriod, hash(i, 72)) * 31 + i, 73);
            double elevation = Math.PI * (hash(i, 74) - 0.4);
            pen.around(angle, Math.cos(elevation) * sparkDistance,
                    Math.max(arenaCentre.y + 0.1 - pos.y, Math.sin(elevation) * sparkDistance))
                    .drawSpark(i % 3 == 0 ? 4 : 3, SHEEN[i % 4], 1);
        }
        if (progress > 0.35) pen.startFrom(arenaCentre).onFloor(0).drawRing(0, radius, GLEAM, progress > 0.7 ? 0.5 : 0.25);
    }

    static void drawGleamFlash(GuardPen pen, Vec3 pos, Vec3 arenaCentre, double radius, double age, double time) {
        double progress = age / 1.1;
        if (progress >= 1) return;

        if (age < 0.35) pen.startFrom(pos).drawGlow("burst", 12, GLEAM_LIGHT, 1 - age / 0.35);
        pen.startFrom(new Vec3(pos.x, arenaCentre.y, pos.z));
        for (int i = 0; i < 28; i++) {
            pen.around(TAU * i / 28, 1.6 + 2.2 * smooth(progress), 0)
                    .drawUpright("moves", "aurora", 2.6 * (1 - 0.5 * progress), (int) (time * 12) + i, WHITE, toQuarters(1 - progress));
        }

        pen.startFrom(arenaCentre).onFloor(0).drawRing(0, radius, GLEAM_LIGHT, 0.75 * toQuarters(1 - progress));
        for (int i = 0; i < 46; i++) {
            double distance = radius * 0.9 * Math.sqrt((i + 0.5) / 46);
            double sinceReached = age - 0.35 * distance / radius;
            if (sinceReached > 0 && sinceReached < 0.6) {
                pen.around(i * 2.4, distance, 0.5 + 2.5 * hash(i, 75))
                        .drawGlow("star", 1.4 * Math.sin(Math.PI * sinceReached / 0.6), SHEEN[i % 4], 1);
            }
        }
    }

    static void drawLiftRing(GuardPen pen, Vec3 pos, double radius, double progress, double time) {
        pen.startFrom(pos).onFloor(0).drawRing(0, radius, MIND_DARK, 0.4);
        pen.onFloor(1).drawRing(0, radius * progress, MIND, 0.3);
        for (int i = 0; i < 3; i++) {
            double ringRadius = radius * (1 - getLoopProgress(time, 1.7, i / 3.0));
            if (ringRadius > 0.6) {
                pen.onFloor(2).drawQuarters("moves_bosses", "ring.mind", ringRadius, (int) (time * 8), WHITE,
                        ringRadius > radius * 0.85 ? 0.5 : 0.75);
            }
        }
        for (int i = 0; i < 26; i++) {
            pen.around(TAU * i / 26, radius, 0).drawUpright("moves_bosses", "fire7.mind", 0.7 + 0.7 * progress * (0.6 + 0.4 * hash(i, 81)),
                    (int) (time * 12) + i * 3);
        }
        drawRisingDots(pen, radius * 0.6, 2.4, 24, 1.3, time, 1, MIND_HOT, MIND, 0x6C6CFF, MIND_LIGHT);
    }

    static void drawLiftRingClosing(GuardPen pen, Vec3 pos, double radius, double age) {
        double progress = age / 0.5;
        if (progress >= 1) return;
        pen.startFrom(pos);
        for (int i = 0; i < 3; i++) {
            pen.onFloor(i).drawQuarters("moves_bosses", "hoop.mind", radius * (1 - 0.8 * smooth(progress)) * (1 - 0.18 * i), 0, WHITE,
                    toQuarters(1 - progress));
        }
        for (int i = 0; i < 30; i++) {
            pen.around(i * 2.4, radius * Math.sqrt((i + 0.5) / 30), 0)
                    .drawUpright("moves_bosses", "fire7.mind", 1.7 * (1 - progress), (int) (progress * 8) + i);
        }
    }

    static void drawLifted(GuardPen pen, Vec3 pos, double width, double height, double floorY, double time) {
        double radius = Math.max(0.6, width * 0.8);
        pen.startFrom(pos);
        for (int i = 0; i < 4; i++) {
            double progress = getLoopProgress(time, 0.8, i / 4.0);
            int rgb = i % 2 == 0 ? MIND : MIND_LIGHT;
            double hoopAlpha = progress > 0.8 ? 0.5 : 0.75;
            pen.drawHoop(radius + 0.15 * Math.sin(Math.PI * progress), height * progress, 0.125, rgb, hoopAlpha);
        }

        pen.up(height / 2).drawGlow("corona", 3.2, MIND, 0.5);
        pen.startFrom(new Vec3(pos.x, floorY, pos.z)).onFloor(0).drawRing(0, 0.9, MIND_HOT, 0.35);
        pen.onFloor(1).drawRing(0.77, 0.9, MIND_LIGHT, 1);
        for (int i = 0; i < 14; i++) {
            int rgb = MIND_LIGHT;
            if (i % 3 == 0) rgb = MIND_HOT;
            else if (i % 3 == 1) rgb = MIND;
            pen.around(i * 2.4 + time * 2, radius, (pos.y + height - floorY) * getLoopProgress(time, 0.7, i / 14.0)).drawDot(3, rgb, 1);
        }
    }

    static void drawSlam(GuardPen pen, Vec3 pos, double age) {
        double progress = age / 0.8;
        if (progress >= 1) return;

        pen.startFrom(pos).onFloor(0).drawFlat("moves_ground", "cracks.fissure", 4, 0, 3, toQuarters(1 - progress));
        if (progress < 0.65) {
            for (int i = 0; i < 2; i++) {
                pen.onFloor(i + 1).drawQuarters("moves_bosses", "hoop.mind", Math.max(0.3, (3.6 - i) * smooth(progress * 1.6)), 0, WHITE,
                        toQuarters(1 - progress * 1.4));
            }
        }
        if (age < 0.25) pen.up(0.6).drawGlow("burst", 4.5, MIND_HOT, 1 - age / 0.25);
        for (int i = 0; i < 16; i++) {
            double angle = TAU * i / 16;
            double rockHeight = (5 + 3 * hash(i, 83)) * age - 12 * age * age;
            if (rockHeight > -0.1) {
                pen.around(angle, (2.5 + 3 * hash(i, 82)) * age, 0.1 + rockHeight).drawSprite("moves_shared2", "rock.bit", 0.4, i, i, 1);
            }
            if (i % 2 == 0) {
                pen.around(angle, 0.6 + 1.4 * progress, 0.35 + 0.3 * progress)
                        .drawSprite("moves_shared2", "dust", 1.1, 0, (int) (progress * 6), 1);
            }
        }
    }

    static void drawFreezeBreath(GuardPen pen, Vec3 mouth, Vec3 pos, Vec3 direction, double length, double progress, boolean isLocked,
            double time) {
        GuardFx.drawIceBreath(pen, mouth, 24, 0.55, 3, 91, 3, ICE, 0.6 + 1.3 * progress, time);
        pen.startFrom(pos);
        for (int i = 0; i < 60 && isLocked; i++) {
            double distance = length * (i + 0.5) / 60;
            double sideOffset = FreezeDryAct.BREATH_RADIUS * 0.85 * (2 * hash(i, 95) - 1);
            if (distance > length * progress) return;
            pen.along(direction.x, direction.z, distance, sideOffset, 0.3)
                    .drawSprite("moves_ice", "mist.ice", 0.9, i % 4 * 4, (int) (time * 5 + i) % 3, 0.5);
            if (i % 2 == 0) pen.along(direction.x, direction.z, distance, sideOffset, 0).drawUpright("moves_ice", "spire.ice", 0.35, i);
        }
    }

    static void drawFreeze(GuardPen pen, Vec3 pos, Vec3 direction, double length, double age) {
        double secondsLeft = 0.9 - age;
        pen.startFrom(pos);
        if (secondsLeft < 0) return;
        for (int i = 0; i < 90; i++) {
            double distance = length * (i + 0.5) / 90;
            double sideOffset = FreezeDryAct.BREATH_RADIUS * (2 * hash(i, 96) - 1);
            double sinceReached = age - 0.15 * distance / length;
            if (sinceReached < 0) continue;
            pen.along(direction.x, direction.z, distance, sideOffset, 0)
                    .drawUpright("moves_ice", "spire.ice", (0.9 + 1.3 * hash(i,
                    97)) * clamp01(sinceReached / 0.1) * clamp01(secondsLeft / 0.2), i);
            if (i % 5 == 0) {
                pen.onFloor(i / 30.0).moveBy(direction.x * distance - direction.z * sideOffset,
                        direction.z * distance + direction.x * sideOffset)
                        .drawFlat("moves_ice", "frost", 2.6, i, 0, 0.75 * toQuarters(secondsLeft / 0.3));
            }
            if (i % 3 == 0 && sinceReached < 0.5) {
                pen.along(direction.x, direction.z, distance, sideOffset, 0.7 + 1.4 * sinceReached)
                        .drawSprite("moves_ice", "mist.ice", 1.6, i % 4 * 4, (int) (sinceReached * 12), sinceReached > 0.35 ? 0.5 : 0.75);
            }
            if (i % 2 == 0 && sinceReached < 0.35) {
                pen.along(direction.x, direction.z, distance + 3 * sinceReached, sideOffset, 0.4 + 1.6 * hash(i, 98))
                        .drawStreak(direction.x, 0, direction.z, 2.4, TEXEL * 2, i % 4 == 0 ? WHITE : ICE, 1);
            }
        }
    }

    static void drawIceBlock(GuardPen pen, Vec3 pos, double width, double height, double age, double crackProgress, double time) {
        double halfWidth = width / 2 + 0.28;
        double growth = clamp01(age / 0.12);
        double toEyeX = pen.eye[0] - pos.x, toEyeZ = pen.eye[2] - pos.z;
        double eyeDistance = Math.max(1e-6, Math.hypot(toEyeX, toEyeZ));
        double facingX = toEyeX / eyeDistance, facingZ = toEyeZ / eyeDistance;
        pen.startFrom(pos);
        drawIceSheet(pen, -halfWidth, facingX, facingZ, halfWidth * 1.2, (height + 0.45) * growth, 0.75, 0, 3);
        drawIceSheet(pen, halfWidth, facingX, facingZ, halfWidth, (height + 0.2) * growth, 0.5, crackProgress, 7);
        for (int i = 0; i < 9; i++) {
            pen.around(TAU * i / 9, halfWidth + 0.3, 0).drawUpright("moves_ice", "spire.ice", (0.5 + 0.5 * hash(i, 104)) * growth, i);
        }
        for (int i = 0; i < 6; i++) {
            pen.around(i * 2.4, halfWidth + 0.2, height * (1 - getLoopProgress(time, 1.4, i / 6.0))).drawDot(2, ICE_LIGHT, 0.75);
        }
    }

    private static void drawIceSheet(GuardPen pen, double offset, double facingX, double facingZ, double halfWidth, double height,
            double alpha, double crackProgress, long salt) {
        int stripCount = Math.max(4, (int) Math.round(2 * halfWidth / 0.125));
        for (int i = 0; i < stripCount; i++) {
            double across = (i + 0.5) / stripCount;
            double stripStart = -halfWidth + i * 0.125;
            double heightShare = Math.max(1 - Math.abs(across - 0.36) * 1.15, 0.86 - Math.abs(across - 0.78) * 1.6);
            double top = Math.round(height * Math.min(1, heightShare - 0.06 * hash(i, salt)) / TEXEL) * TEXEL;
            if (top <= 0.125) continue;
            int rgb = ICE;
            if (i < 2) rgb = ICE_LIGHT;
            else if (i >= stripCount - 2) rgb = ICE_DARK;
            drawIceStrip(pen, offset, facingX, facingZ, stripStart, 0.125, 0, top, rgb, alpha);
            drawIceStrip(pen, offset, facingX, facingZ, stripStart, 0.125, top, 0.0625, WHITE, 1);
            if (hash(i, salt + 1) > 0.55) {
                drawIceStrip(pen, offset, facingX, facingZ, stripStart, 0.0625, top * (0.2 + 0.5 * hash(i, salt + 2)), 0.3125, WHITE, 0.75);
            }
        }

        double crackStart = 0;
        for (int i = 0; i < (int) (crackProgress * 9) - 2; i++) {
            crackStart = Math.max(-halfWidth + 0.2, Math.min(halfWidth - 0.3, crackStart + (hash(i, salt + 3) > 0.5 ? 0.125 : -0.125)));
            drawIceStrip(pen, offset, facingX, facingZ, crackStart, 0.0625, height * (0.12 + 0.1 * i), height * 0.1, WHITE, 1);
        }
    }

    private static void drawIceStrip(GuardPen pen, double offset, double facingX, double facingZ, double start, double width, double bottom,
            double height, int rgb, double alpha) {
        double end = start + width;
        pen.drawPanel(facingX * offset - facingZ * start, facingZ * offset + facingX * start, facingX * offset - facingZ * end,
                facingZ * offset + facingX * end, bottom, height, rgb, alpha);
    }

    static void drawIceBreaking(GuardPen pen, Vec3 pos, double height, double age, double time) {
        double progress = age / 0.9;
        double ringRadius = 3 * smooth(age / 0.5);
        if (progress >= 1) return;

        pen.startFrom(pos);
        if (age < 0.25) pen.up(height / 2).drawGlow("burst", 5, ICE, 1 - age / 0.25);
        pen.onFloor(0).drawRing(ringRadius - 0.25, ringRadius, ICE_LIGHT, toQuarters(1 - age / 0.5));
        for (int i = 0; i < 40; i++) {
            double chipHeight = height * hash(i, 107) + (1.5 + 5 * hash(i, 106)) * age - 11 * age * age;
            if (chipHeight > 0) {
                pen.around(i * 2.4, (2 + 4 * hash(i, 105)) * age, chipHeight)
                        .drawSprite("moves_ice", "chip.ice", 0.45 + 0.35 * hash(i, 108), (int) (time * 10 + i) * 4, i, 1);
            }
        }

        for (int i = 0; i < 9; i++) {
            pen.around(TAU * i / 9, 0.5 + 1.5 * smooth(progress), 0.6 + 0.5 * progress)
                    .drawSprite("moves_ice", "mist.ice", 1.2, i % 4 * 4, (int) (progress * 6), progress > 0.6 ? 0.5 : 1);
        }
    }
}
