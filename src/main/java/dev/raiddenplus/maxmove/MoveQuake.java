package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawShock;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveQuake extends Move {
    static final double STAMP = 29 / 60.0;
    static final double WAVE_AT = 59 / 60.0;
    static final double ARRIVES = 151 / 60.0;
    static final double PILLARS = 199 / 60.0;
    static final double BLAST = 211 / 60.0;
    static final double SHOCKWAVE = 324 / 60.0;
    static final double[] BLAST_TIMES = {BLAST, 224 / 60.0, 229 / 60.0, 234 / 60.0};
    private static final int GOLD = 0xFFD474;
    // The rock piles around the target in Max Quake. Each one is angle, distance, width, height
    private static final double[][] ROCK_PILES = {{-72, 1.75, 0.95, 0.95}, {-118, 1.9, 1.15, 1.25}, {-160, 1.9, 1.0, 1.05},
            {158, 1.85, 1.2, 1.35}, {112, 2.0, 0.95, 0.9}, {-40, 2.5, 0.6, 0.36}};
    private static final int ROCKS_Y = 544 * CELL_SIZE;
    private static final int SLABS_Y = ROCKS_Y + 128;
    private static final int BITS_Y = ROCKS_Y + 192;
    private static final int MOUNDS_Y = ROCKS_Y + 224;
    private static final int HILLS_Y = ROCKS_Y + 288;
    private static final int CURTAINS_Y = ROCKS_Y + 352;
    private static final int CLOUDS_Y = ROCKS_Y + 480;
    private static final int BEAMS_Y = ROCKS_Y + 544;
    private static final int FIRES_Y = ROCKS_Y + 672;
    private static final int GROUNDS_Y = ROCKS_Y + 736;
    private static final int DUST_RING_Y = ROCKS_Y + 864;
    private static final int SMALL_SPRITES_Y = ROCKS_Y + 992;

    MoveQuake() {
        this(userShot(0, WAVE_AT + 0.15, createPose(-18, 1.5, 0.35, 0.5, 66), createPose(-14, 1.65, 0.45, 0.5, 68)),
                userShot(WAVE_AT + 0.15, ARRIVES, createPose(58, 2.1, 0.55, 0.3, 64, 0.35), createPose(52, 2.2, 0.6, 0.3, 64, 0.65)),
                targetShot(ARRIVES, BLAST, createPose(24, 5.2, 0.9, 0.9, 62), createPose(20, 5.0, 0.7, 0.9, 62)),
                targetShot(BLAST, SHOCKWAVE, createPose(14, 4.9, 1.2, 1.0, 64), createPose(9, 5.3, 1.6, 0.9, 64)),
                targetShot(SHOCKWAVE, 7.0, createPose(4, 5.6, 2.1, 0.6, 62), createPose(-3, 6.8, 2.5, 0.5, 64)));
    }

    MoveQuake(Shot... shots) {
        super("Max Quake", 7.0, STAMP, flinchAt(PILLARS, SHOCKWAVE), shots, playAlways("quake", 24 / 60.0),
                playOnHit("quake_shock", 276 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        drawStamp(scene, painter, t);
        if (t >= WAVE_AT && t < ARRIVES + 0.7) drawWave(scene, painter, scene.getTarget(), t);
    }

    private static void drawStamp(Scene scene, Painter painter, double t) {
        double sinceStamp = t - STAMP;
        double userSize = scene.getUserSize();
        double opacity = 1 - smooth((t - ARRIVES) / 0.4);
        double radius = scene.user.getHalfWidth() + userSize * 0.25;
        double sinceSlabs = t - 49 / 60.0;
        double[] feet = scene.user.feet(0.03);
        if (sinceStamp < 0 || opacity <= 0) return;
        painter.drawLight(add(feet, up(userSize * 0.15)), userSize * 0.7, GOLD, 0.7 * (1 - sinceStamp / 0.16));
        drawNeedles(scene, painter, feet, radius, userSize, sinceStamp, 911);
        drawNeedles(scene, painter, feet, radius, userSize, sinceStamp - 0.16, 915);
        drawDust(scene, painter, feet, radius * 0.9, userSize * 0.8, sinceStamp, 1.1, 0, 921);
        for (int i = 0; i < 6; i++) {
            double[] foot = add(feet, mul(mul(getDirection(2 * Math.PI * (i + 0.5) / 6, 0), radius), 1.15));
            if (dot(sub(foot, feet), sub(painter.cameraPos, feet)) < 0) {
                drawCurtain(painter, foot, userSize * (0.42 + 0.14 * scene.hash(926, i)), userSize * (1.1 + 0.5 * scene.hash(927, i)),
                        (sinceStamp - 0.05 * (i % 3)) / (1.7 + 0.3 * scene.hash(925, i)), t, i);
            }
        }

        drawBits(scene, painter, feet, radius, userSize, 26, sinceStamp, 1.5, 931);
        if (sinceSlabs < 0) return;
        drawGroundFrame(painter, feet, (radius + userSize * 0.75) * easeOut(sinceSlabs / 0.12), 0.6, GROUNDS_Y, 2, toQuarters(opacity));
        for (int i = 0; i < 11; i++) {
            double[] direction = getDirection(scene.getSliceAngle(i, 0.4, 941, 11), 0);
            boolean isAhead = dot(direction, sub(painter.cameraPos, feet)) > 0.75 * lengthOf(sub(painter.cameraPos, feet));
            double gap = 0.22;
            double slabSize = 1;
            if (isAhead) {
                gap = 0.42;
                slabSize = 0.7;
            }
            drawSlab(painter, add(feet, mul(direction, radius + userSize * gap)), userSize * (0.24 + 0.12 * scene.hash(942, i)) * slabSize,
                    (sinceSlabs - 0.015 * i) / 0.16, opacity, i);
        }
        drawBits(scene, painter, feet, radius, userSize, 18, sinceSlabs, 1.4, 945);
    }

    private static void drawWave(Scene scene, Painter painter, Body body, double t) {
        double reach = smooth((t - WAVE_AT) / (ARRIVES - WAVE_AT));
        double startSize = Math.min(scene.getUserSize() * 0.75, scene.distance * 0.13);
        double endSize = Math.min(scene.getTargetSize(body) * 0.95, scene.distance * 0.16);
        double[] from = scene.getPosInFront(0, 0.5, 0), to = body.feet();
        from[1] = scene.user.y();
        int count = (int) Math.max(5, Math.min(14, lengthOf(sub(to, from)) / (0.5 * (startSize + endSize) * 0.8)));
        for (int i = 0; i < count; i++) {
            double progress = (i + 0.5) / count;
            double age = (reach - progress) / 0.46;
            double halfSize = lerp(startSize, endSize, progress) * (0.8 + 0.4 * scene.hash(951, i));
            double rise = age < 0.25 ? easeOut(age / 0.25) : 1 - smooth((age - 0.6) / 0.4);
            if (age <= 0 || age >= 1) continue;
            double[] pos = add(lerp(from, to, progress), mul(scene.sideways, (scene.hash(952, i) - 0.5) * halfSize * 1.5));
            double[] behind = add(pos, mul(getDirectionToEye(painter, pos), -halfSize * 0.5));
            drawMound(painter, pos, halfSize, halfSize * 1.15 * rise, 64 * (i % 4), MOUNDS_Y, 64);
            drawCurtain(painter, behind, halfSize * 0.8, halfSize * 2.6, age, t, i);
            if (i % 2 == 0 && age > 0.08 && age < 0.8) {
                drawFireArch(painter, add(behind, up(halfSize * 0.3)), halfSize * 1.5, halfSize * 2.0 * Math.min(1, rise * 1.2), t, i);
            }
            drawBits(scene, painter, pos, halfSize * 0.5, halfSize * 1.3, 7, age * 1.1, 1.0, 955 + 3 * i);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < ARRIVES) return;

        double targetSize = scene.getTargetSize(body);
        double sinceBlast = t - BLAST;
        double opacity = 1 - smooth((t - SHOCKWAVE + 0.1) / 0.25);
        double sincePillars = t - PILLARS;
        double sinceShockwave = t - SHOCKWAVE;
        double[] feet = body.feet(0.04);
        if (opacity > 0) {
            for (int i = 0; i < ROCK_PILES.length; i++) drawPile(scene, painter, body, t, targetSize, opacity, i);
        }
        if (sincePillars < 0) return;
        int frame = 2;
        if (sincePillars < 0.1) frame = 0;
        else if (t < BLAST + 1.1) frame = 1;
        drawGroundFrame(painter, feet, targetSize * 2.5 * (frame == 0 ? 0.8 : 1), 0.4, GROUNDS_Y, frame, toQuarters(opacity));
        for (int i = 0; i < 12; i++) {
            double[] direction = getDirection(scene.getSliceAngle(i, 0.4, 971, 12), 0);
            boolean isAhead = dot(direction, sub(painter.cameraPos, feet)) > 0.8 * lengthOf(sub(painter.cameraPos, feet));
            drawSlab(painter, add(feet, mul(direction, targetSize * (1.05 + 0.2 * scene.hash(972, i)))),
                    targetSize * (0.30 + 0.16 * scene.hash(973, i)) * (isAhead ? 0.6 : 1), (sincePillars - 0.01 * i) / 0.14, opacity, i);
        }

        painter.drawLightOn(body, 0.2, targetSize * 1.2, 0xFF48B4, 1 - sincePillars / 0.25);
        drawDust(scene, painter, feet, targetSize * 0.9, targetSize * 0.8, sincePillars, 1.0, 0, 975);
        drawBoulders(scene, painter, body, targetSize, 9, sincePillars, 2.1, 0.75, 981);
        painter.drawLightOn(body, 0.4, targetSize * 1.4, GOLD, getFlashStrength(sinceBlast, 0.06, 0.35));
        for (int blast = 0; blast < 4; blast++) {
            drawBoulders(scene, painter, body, targetSize, blast == 0 ? 10 : 6, t - BLAST_TIMES[blast], 2.3, 1, 985 + 7 * blast);
            if (blast % 2 == 0) {
                drawDust(scene, painter, feet, targetSize * (0.6 + 0.2 * blast), targetSize * 0.95, t - BLAST_TIMES[blast], 1.6, 2,
                        1015 + blast);
            }
        }

        drawBits(scene, painter, feet, targetSize * 0.8, targetSize * 1.3, 30, sinceBlast, 1.6, 1021);
        for (int i = 0; i < 34; i++) {
            double cycles = sinceBlast / 1.2 + scene.hash(1041, i) - 1;
            double age = fraction(cycles);
            double[] pos = body.pointAround(scene.randomAngle(1042, i) + age, targetSize * (0.5 + 2.2 * scene.hash(1043, i)),
                    body.y() + targetSize * (0.1 + 2.6 * age * (0.4 + 0.6 * scene.hash(1044, i))));
            if (cycles >= 0 && t - age * 1.2 <= SHOCKWAVE - 0.5) {
                drawSolidCard(painter, pos, targetSize * 0.075 * toQuarters((1 - age) / 0.4), 0, 32 * (i % 4), SMALL_SPRITES_Y, 32,
                        getNearFade(painter, pos, 0.1));
            }
        }

        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.8, 0xFFF97F, SAND, 0xD8B070);
        if (scene.isHit && sinceShockwave >= 0 && sinceShockwave < 1.4) {
            drawDustRing(scene, painter, body, targetSize, sinceShockwave, feet);
        }
    }

    private static void drawPile(Scene scene, Painter painter, Body body, double t, double targetSize, double opacity, int i) {
        double[] pile = ROCK_PILES[i];
        double angle = Math.toRadians(pile[0]);
        double sinceBlast = t - BLAST;
        double sinceArrival = t - ARRIVES - 0.07 * (i * 3 % 7);
        double rise = easeOut(sinceArrival / 0.2);
        double sinceLit = t - BLAST_TIMES[i % 4];
        double swell = 1 + 0.22 * easeOut((t - PILLARS) / 0.12) + 0.05 * Math.sin(t * 34 + i) * (t >= PILLARS && sinceBlast < 0 ? 1 : 0);
        if (rise <= 0) return;
        double[] pos = add(add(body.feet(0.02), mul(scene.forward, -Math.cos(angle) * targetSize * pile[1])),
                mul(scene.sideways, Math.sin(angle) * targetSize * pile[1]));
        double[] behind = add(pos, mul(getDirectionToEye(painter, pos), -targetSize * 0.35));
        drawMound(painter, pos, targetSize * pile[2] * swell,
                targetSize * pile[3] * rise * swell * (1 - 0.45 * smooth((sinceBlast - 0.2) / 1.4)) * opacity, 128 * (i % 2), HILLS_Y, 128);
        if (i < 5) {
            if (sinceBlast < 0.1) {
                drawCurtain(painter, behind, targetSize * pile[2] * 0.75, targetSize * pile[3] * 1.9,
                        Math.min(0.85, sinceArrival / 0.9), t, i);
            }
            if (i % 2 == 1 && sinceBlast < 0) {
                drawFireArch(painter, add(behind, up(targetSize * 0.35)), targetSize * 1.15, targetSize * 1.5 * rise, t, i);
            }
            drawBits(scene, painter, pos, targetSize * 0.4, targetSize, 8, sinceArrival, 1.0, 961 + 5 * i);
        }

        if (sinceLit >= 0 && sinceLit < 0.6) {
            drawBeam(painter, add(pos, up(targetSize * pile[3] * 0.55)), body, targetSize * (i < 5 ? 1 : 0.7), sinceLit / 0.6, i);
        }
    }

    private static void drawDustRing(Scene scene, Painter painter, Body body, double targetSize, double sinceShockwave, double[] feet) {
        double progress = sinceShockwave / 1.4;
        double fade = toQuarters((1 - progress) / 0.25);
        double radius = targetSize * (1.4 + 3.6 * easeOut(progress * 1.3));
        drawFlat(painter, feet, radius, 0.3 + 0.1 * progress, 128, DUST_RING_Y, 128, fade);
        drawWall(painter, feet, radius * 0.93, 1.06,
                targetSize * 0.85 * Math.min(1, progress / 0.12) * (1 - 0.5 * smooth((progress - 0.4) / 0.6)), 0.2 * progress, 1,
                MoveRockfall.SAND_WALLS_Y + 32 * getLoopFrame(sinceShockwave, 10, 4), argb(0xDCC89C, fade), BOTH_SIDES);
        for (int i = 0; i < 20; i++) {
            double halfSize = targetSize * (0.30 + 0.20 * scene.hash(1032, i)) * (1 - 0.5 * progress);
            drawFadingCard(painter, add(body.feet(halfSize * 0.75),
                    mul(mul(getDirection(scene.getSliceAngle(i, 1, 1031, 20), 0), radius), 0.84)), halfSize, 0, 64 * (i % 4),
                    CLOUDS_Y, 64, fade);
        }
        drawBits(scene, painter, feet, radius * 0.8, targetSize, 24, sinceShockwave, 1.1, 1035);
    }

    private static void drawSlab(Painter painter, double[] foot, double halfSize, double progress, double opacity, int i) {
        double overshoot;
        if (progress < 1) overshoot = 1.15 * easeOut(progress);
        else overshoot = 1 + 0.15 * Math.max(0, 1 - (progress - 1) / 0.6);
        if (progress > 0 && opacity > 0) {
            drawFadingCard(painter, add(foot, up(halfSize * (1.35 * overshoot * opacity - 0.95))), halfSize, 0, 64 * (i % 4),
                    SLABS_Y, 64, 1);
        }
    }

    private static void drawMound(Painter painter, double[] foot, double halfSize, double height, int x, int y, int w) {
        if (height > halfSize * 0.15) drawPillar(painter, foot, halfSize, height, x, y, w, 64, white(getNearFade(painter, foot, halfSize)));
    }

    static void drawCurtain(Painter painter, double[] foot, double halfWidth, double height, double progress, double t, int i) {
        if (progress <= 0 || progress >= 1) return;
        int frame = progress > 0.78 ? 3 : (getLoopFrame(t, 9, 3) + i) % 3;
        drawPillar(painter, foot, halfWidth, height * (easeOut(progress / 0.2) * (1 - 0.35 * smooth((progress - 0.78) / 0.22))), 64 * frame,
                CURTAINS_Y, 64, 128, white(0.94 * getNearFade(painter, foot, halfWidth)));
    }

    private static void drawFireArch(Painter painter, double[] foot, double halfWidth, double height, double t, int i) {
        drawPillar(painter, foot, halfWidth, height, 128 * ((getLoopFrame(t, 10, 2) + i) % 2), FIRES_Y, 128, 64,
                white(getNearFade(painter, foot, halfWidth * 0.5)));
    }

    private static void drawBeam(Painter painter, double[] from, Body body, double size, double progress, int i) {
        double[] outward = normalise(new double[]{from[0] - body.x(), 0, from[2] - body.z()});
        double[] top = add(from, add(mul(outward, size * 0.9), up(size * 3.4 * easeOut(progress * 4))));
        int frame;
        if (i == 2) frame = 2;
        else if (i == 5) frame = 3;
        else frame = (getLoopFrame(progress, 8, 2) + i) % 2;
        drawRibbon(painter, from, top, size * 0.62 * toQuarters((1 - progress) / 0.4), 64 * frame, BEAMS_Y, 64, 128,
                0.94 * Math.min(getNearFade(painter, from, 0.5), getNearFade(painter, top, 0.5)));
    }

    private static void drawNeedles(Scene scene, Painter painter, double[] feet, double radius, double size, double since, long salt) {
        double progress = since / 0.45;
        double endDistance = size * (0.5 + 1.5 * easeOut(progress * 1.6));
        double startDistance = size * 1.6 * easeIn(progress);
        if (since >= 0 && since < 0.45 && endDistance > startDistance) {
            for (int i = 0; i < 9; i++) {
                double[] direction = getDirection(scene.getSliceAngle(i, 1, salt, 9), Math.toRadians(50 + 30 * scene.hash(salt + 1, i)));
                double[] from = {feet[0] + direction[0] * radius, feet[1], feet[2] + direction[2] * radius};
                drawRibbon(painter, add(from, mul(direction, startDistance)), add(from, mul(direction, endDistance)),
                        size * 0.14 * toQuarters(1.2 - progress), 160, SMALL_SPRITES_Y, 32, 32, getNearFade(painter, from, 0.3));
            }
        }
    }

    static void drawDust(Scene scene, Painter painter, double[] feet, double radius, double size, double since, double life, int kind,
            long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < 15; i++) {
            double angle = scene.getSliceAngle(i, 0.5, salt, 15);
            double progress = clamp01(since / life + 0.12 * (scene.hash(salt + 1, i) - 0.5));
            if (progress >= 1) continue;
            double sizeFactor = 1 - 0.55 * smooth((getFacing(painter, feet, angle) - 0.35) / 0.4);
            double halfSize = size * (0.42 + 0.24 * scene.hash(salt + 3, i)) * Math.min(1, since / 0.08)
                    * (1 - 0.45 * smooth((progress - 0.6) / 0.4)) * sizeFactor;
            double[] pos = pointAround(feet, angle, radius
                    + size * (0.2 + 1.5 * easeOut(progress * 1.4)) * (0.6 + 0.4 * scene.hash(salt + 2, i)),
                    feet[1] + halfSize * 0.7 + size * (i % 3 == 0 ? 1.5 : 0.4) * progress);
            drawFadingCard(painter, pos, halfSize, 0, 64 * (kind + i % 2), CLOUDS_Y, 64, 0.94 * toQuarters((1 - progress) / 0.22));
        }
    }

    private static void drawBoulders(Scene scene, Painter painter, Body body, double targetSize, int count, double since, double life,
            double sizeFactor, long salt) {
        if (since >= 0 && since < life) {
            for (int i = 0; i < count; i++) {
                double halfSize = targetSize * sizeFactor * (0.26 + 0.62 * Math.pow(scene.hash(salt + 1, i), 1.6));
                double speed = targetSize * (0.9 + 1.5 * scene.hash(salt + 2, i));
                double y = targetSize * (2.5 + 2.3 * scene.hash(salt + 3, i)) * since * (1 - 0.18 * since)
                        - 0.5 * targetSize * 3.1 * since * since;
                int frame = getLoopFrame(since * (5 + 4 * scene.hash(salt + 4, i)) + 3 * i, 1, 8);
                if (y >= -halfSize) {
                    drawFadingCard(painter, body.pointAround(scene.getSliceAngle(i, 0.8, salt, count), targetSize * 0.6 + speed * since,
                            body.y() + targetSize * 0.1 + y), halfSize, 0, 64 * (frame % 4), ROCKS_Y + 64 * (frame / 4), 64, 1);
                }
            }
        }
    }

    private static void drawBits(Scene scene, Painter painter, double[] feet, double radius, double size, int count, double since,
            double life, long salt) {
        if (since >= 0 && since < life) {
            for (int i = 0; i < count; i++) {
                double distance = size * (0.1 + 0.9 * scene.hash(salt + 1, i)) * since;
                double y = size * (1.6 + 2.4 * scene.hash(salt + 2, i)) * since - 0.5 * size * 4.6 * since * since;
                if (y >= 0) {
                    drawFadingCard(painter, pointAround(feet, scene.randomAngle(salt, i), radius + distance, feet[1] + y),
                            size * (0.05 + 0.10 * Math.pow(scene.hash(salt + 1, i + 40), 2)), Math.PI / 4 * Math.floor(since * 8 + i),
                            32 * (i % 8), BITS_Y, 32, 1);
                }
            }
        }
    }
}
