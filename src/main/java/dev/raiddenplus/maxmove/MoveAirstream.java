package dev.raiddenplus.maxmove;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveAirstream extends Move {
    static final double LET_GO = 53 / 60.0;
    static final double STORM = 117 / 60.0;
    static final double BIG_HIT = 153 / 60.0;
    static final double BURST = 163 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int DARK = 0x3A3840;
    private static final int SKY = 0xC8E6FF;
    private static final int SOOT = 0x201E26;

    private static final int TUNNEL_Y = KIT_TOP + 1088;
    private static final int TUNNEL_CORE_Y = TUNNEL_Y + 64;
    private static final int GLASS_STRIP_Y = TUNNEL_Y + 128;
    private static final int NAVY_STRIP_Y = TUNNEL_Y + 144;
    private static final int CYAN_STRIP_Y = TUNNEL_Y + 160;
    private static final int DUST_Y = TUNNEL_Y + 192;
    private static final int SCOUR_Y = TUNNEL_Y + 320;
    private static final double[] SCOUR_FRAME_STARTS = {0, 0.05, 0.12, 0.22, 2.0, 2.3, 2.5, 2.7};
    private static final Rings GUST_RINGS = new Rings(new double[][]{{0, 0x9CA8BC}}, new double[][]{{0, SKY}});

    MoveAirstream() {
        this(userShot(0, LET_GO + 0.1, createPose(8, 2.35, 0.45, 0.52, 56), createPose(14, 2.1, 0.5, 0.52, 56)),
                userShot(LET_GO + 0.1, 1.6, createPose(32, 2.1, 0.7, 0.5, 62, 0.12), createPose(42, 2.5, 0.85, 0.45, 62, 0.24)),
                targetShot(1.6, BIG_HIT - 0.1, createPose(48, 4.0, 0.8, 0.8, 62), createPose(54, 3.7, 0.8, 0.85, 62)),
                targetShot(BIG_HIT - 0.1, SHOCKWAVE, createPose(58, 3.9, 1.2, 0.7, 64), createPose(72, 4.5, 1.8, 0.6, 64)),
                endingShot(SHOCKWAVE, 6.4));
    }

    MoveAirstream(Shot... shots) {
        super("Max Airstream", 6.4, LET_GO, flinchAt(BIG_HIT, SHOCKWAVE), shots, playAlways("airstream", 6 / 60.0),
                playOnHit("airstream_shock", 294 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        drawSpiral(scene, painter, t);
        if (t >= LET_GO && t < SHOCKWAVE + 0.42) drawTunnel(scene, painter, scene.getTarget(), t);
    }

    private static void drawSpiral(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double opacity = toQuarters(1 - smooth((t - LET_GO) / 0.3));
        double spread = 1 + 0.9 * smooth((t - LET_GO) / 0.3);
        if (opacity <= 0) return;

        double[] front = scene.getMoveStart(0.16, 0.5);
        double gather = smooth(t / 0.35);
        double turn = -t * 7;
        double radius = userSize * 0.62 * lerp(1.7, 1, smooth(t / 0.7)) * spread;
        double innerGrowth = smooth((t - 25 / 60.0) / 0.25);
        double charge = smooth((t - LET_GO + 0.25) / 0.25);
        for (int i = 0; i < 3; i++) {
            drawWindArm(scene, painter, front, radius, turn + i * 2 * Math.PI / 3, 1.5, 0.46, white(gather * opacity), t);
        }
        if (innerGrowth > 0) {
            for (int i = 0; i < 2; i++) {
                drawWindArm(scene, painter, front, radius * 0.5 * innerGrowth, turn * 1.5 + i * Math.PI + 0.5, 1.2, 0.42,
                        argb(SKY, opacity), t);
            }
        }

        drawCorona(painter, front, painter.limitGlowSize(front, userSize * (0.08 + 0.14 * charge) * spread), t,
                white(toQuarters(0.4 + t) * opacity * painter.getNearFade(front)));
        painter.drawLight(front, painter.limitGlowSize(front, userSize * (0.10 + 0.12 * charge) * gather), SKY, 0.7 * opacity);
        drawRising(scene, painter, scene.user.feet(), getWaistRadius(scene) * 1.6, userSize * 0.7, 10, 0.5, t, 0, LET_GO, SPARK,
                userSize * 0.03, new int[]{WHITE, SKY}, 602);
    }

    private static void drawWindArm(Scene scene, Painter painter, double[] mid, double radius, double turn, double turns,
            double relativeWidth, int argb, double t) {
        drawBand(painter, 26, GLASS_STRIP_Y, 10, -t * 50, argb, progress -> {
            double distance = radius * Math.pow(1 - progress, 1.25) + radius * 0.04;
            double angle = turn + progress * turns * 2 * Math.PI;
            double width = distance * relativeWidth * Math.min(1, progress * 6 + 0.1);
            return new double[][]{getPosAround(scene, mid, distance + width * 0.5, angle, (distance - radius) * 0.45),
                    getPosAround(scene, mid, Math.max(0, distance - width * 0.5), angle, (distance - radius) * 0.45 - width * 0.25)};
        });
    }

    private static double[] getPosAround(Scene scene, double[] mid, double distance, double angle, double ahead) {
        return add(scene.getUprightPoint(mid, distance, angle), mul(scene.forward, ahead));
    }

    private static double getTunnelRadius(Scene scene, Body body) {
        return Math.max(scene.getTargetSize(body) * 0.85, Math.min(scene.getTargetSize(body) * 1.05, scene.getUserSize() * 1.3));
    }

    private static void drawTunnel(Scene scene, Painter painter, Body body, double t) {
        double startRadius = scene.getUserSize() * 0.42;
        double endRadius = getTunnelRadius(scene, body);
        double fadeOut = smooth((t - SHOCKWAVE) / 0.4);
        double spread = 1 + 0.9 * fadeOut;
        double opacity = toQuarters(1 - fadeOut);
        double[] from = scene.getMoveStart(0.1, 0.4);
        double[] aboveTarget = body.feet(endRadius * 0.86);
        double length = Math.max(1e-3, lengthOf(sub(aboveTarget, from)));
        double flightProgress = (t - LET_GO) / (STORM - LET_GO);
        double headDistance;
        if (t < STORM) headDistance = length * lerp(smooth(flightProgress), clamp01(flightProgress), 0.6);
        else headDistance = length + endRadius * 2.6 * easeOut((t - STORM) / 0.35);
        double tailDistance;
        if (t < BURST) tailDistance = 0;
        else tailDistance = Math.max(0, length - endRadius * 2.2) * smooth((t - BURST) / 0.8);
        double distance = tailDistance;
        double[] direction = mul(sub(aboveTarget, from), 1 / length);
        double[] radii = new double[64];
        double[][] points = new double[64][];
        int count = 0;
        for (boolean isLast = false; !isLast; count++) {
            double radius = lerp(startRadius, endRadius, Math.pow(clamp01(distance / length), 1.3)) * spread;
            isLast = distance >= headDistance || count == 63;
            distance = Math.min(distance, headDistance);
            points[count] = getPathPos(scene, from, direction, aboveTarget, length, distance);
            double frontTaper = 1;
            if (t < STORM + 0.35) frontTaper = Math.sqrt(clamp01((headDistance - distance) / (radius * 0.9) + 0.06));
            double backTaper;
            if (t < BURST) backTaper = 1;
            else backTaper = 0.35 + 0.65 * clamp01((distance - tailDistance) / (endRadius * 1.5));
            radii[count] = radius * frontTaper * backTaper;
            distance += radius * 0.40;
        }

        if (count < 2) return;
        double[][] path = Arrays.copyOf(points, count);
        double spin = Math.floor(t * 60) * 0.11;
        drawTube(painter, path, (i, texel, around) -> radii[i] * 0.74, TUNNEL_CORE_Y, t * 110, -spin * 0.7, white(opacity));
        drawTube(painter, path, (i, texel, around) -> radii[i] * (1.1 - 0.20 * fraction(texel / STRIP_LENGTH * 8 + around * 2)), TUNNEL_Y,
                t * 60, -spin, white(opacity));
        for (int i = 0; i < 5; i++) {
            double cycles = t * 1.7 + i * 0.2;
            double progress = fraction(cycles);
            double arcDistance = tailDistance + (headDistance - tailDistance) * scene.hash(603, (long) Math.floor(cycles) * 8 + i);
            double radius = lerp(startRadius, endRadius, Math.pow(clamp01(arcDistance / length), 1.3)) * spread;
            drawArc(scene, painter, getPathPos(scene, from, direction, aboveTarget, length, arcDistance), radius * (1.12 + 0.25 * progress),
                    scene.randomAngle(604, i) - t * 9, 1.9, radius * 0.10 * (1 - progress * 0.6), radius * 0.25, GLASS_STRIP_Y, t,
                    toQuarters(1.3 - progress) * opacity);
        }
    }

    private static double[] getPathPos(Scene scene, double[] from, double[] direction, double[] aboveTarget, double length,
            double distance) {
        if (distance <= length) return add(from, mul(direction, distance));
        return add(aboveTarget, mul(scene.forward, distance - length));
    }

    private static void drawArc(Scene scene, Painter painter, double[] mid, double radius, double startAngle, double span,
            double maxHalfWidth, double lean, int stripY, double t, double alpha) {
        drawBand(painter, 14, stripY, 8, t * 40, white(alpha), progress -> {
            double halfWidth = maxHalfWidth * Math.sin(Math.PI * Math.pow(progress, 0.7));
            double angle = startAngle + span * progress;
            double ahead = lean * (progress - 0.5) * 2;
            return new double[][]{getPosAround(scene, mid, radius + halfWidth, angle, ahead + halfWidth * 0.6),
                    getPosAround(scene, mid, radius - halfWidth, angle, ahead - halfWidth * 0.6)};
        });
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double radius = getTunnelRadius(scene, body);
        double sinceHit = t - BIG_HIT;
        double scourSize = targetSize * 1.5 + radius * 2.4;
        double sinceBurst = t - BURST;
        double sinceShockwave = t - SHOCKWAVE;
        double[] foot = body.feet(0.02, targetSize * 0.002);
        if (sinceBurst >= 0) {
            drawMark(painter, foot, scourSize * (0.94 + 0.06 * clamp01(sinceBurst)), Math.floor(sinceBurst * 20) * 0.05, SCOUR_Y,
                    getStep(SCOUR_FRAME_STARTS, sinceBurst), toQuarters(1 - smooth((t - SHOCKWAVE - 0.3) / 0.4)));
            if (sinceBurst < 1.4) {
                for (int i = 0; i < 2; i++) {
                    drawWave(painter, add(foot, up(0.01)), scourSize * 1.1, (sinceBurst - 0.22 * i) * 1.4, GUST_RINGS, i * 2.0,
                            toQuarters((1.4 - sinceBurst) / 0.3));
                }
            }
        }

        drawDust(scene, painter, body, t, targetSize, radius);
        if (sinceHit >= 0) {
            double progress = sinceHit / 0.7;
            double halfWidth = radius * 0.34 * (1 - 0.7 * progress * progress);
            double arcRadius = radius * (1.22 + 0.25 * progress);
            double angle = 2.6 - 4.4 * easeOut(progress);
            double[] aboveTarget = body.feet(radius * 0.86);
            painter.drawLightOn(body, 0.4, targetSize * 1.2, WHITE, getFlashStrength(sinceHit, 0.06, 0.3) * 0.8);
            if (progress < 1) {
                drawArc(scene, painter, aboveTarget, arcRadius, angle, 2.5, halfWidth, radius * 0.35, NAVY_STRIP_Y, t,
                        toQuarters(1.25 - progress));
                drawArc(scene, painter, add(aboveTarget, mul(scene.forward, radius * 0.5)), arcRadius * 1.1, angle + 2.9, 2.3,
                        halfWidth * 0.7, radius * 0.35, CYAN_STRIP_Y, t, toQuarters(1.25 - progress));
            }
            for (int i = 0; i < 3; i++) {
                double arcProgress = (t - BIG_HIT - 0.75 - 0.45 * i) / 0.5;
                if (arcProgress >= 0 && arcProgress < 1) {
                    drawArc(scene, painter, add(aboveTarget, mul(scene.forward, radius * (scene.hash(605, i) * 2 - 1))),
                            radius * (1.18 + 0.2 * arcProgress), 6 * scene.hash(606, i) - 4 * easeOut(arcProgress), 1.8,
                            radius * 0.13 * (1 - 0.6 * arcProgress), radius * 0.3, i % 2 == 0 ? CYAN_STRIP_Y : NAVY_STRIP_Y, t,
                            toQuarters(1.2 - arcProgress));
                }
            }
            drawBurst(scene, painter, body.atHeight(0.35), targetSize * 4.2, targetSize * 3, 18, sinceBurst, 1.0, SHARD, targetSize * 0.11,
                    new int[]{SOOT, DARK}, false, 621);
        }

        drawShock(scene, painter, sinceShockwave, 3.6, WHITE, SPARK, WHITE, GUST_RINGS);
        double opacity = toQuarters(1 - smooth((sinceShockwave - 0.45) / 0.45));
        if (scene.isHit && sinceShockwave >= 0 && opacity > 0) {
            for (int i = 0; i < 6; i++) {
                double startAngle = scene.getSliceAngle(i, 1, 631, 6) + sinceShockwave * 1.6;
                double distance = radius * (0.9 + 3.2 * easeOut(sinceShockwave / 0.9));
                double maxHalfWidth = radius * 0.16 * (1 - 0.6 * clamp01(sinceShockwave / 0.9));
                double y = body.y() + radius * (0.25 + 1.1 * sinceShockwave);
                drawBand(painter, 10, GLASS_STRIP_Y, 12, t * 40, white(opacity), progress -> {
                    double halfWidth = maxHalfWidth * Math.sin(Math.PI * Math.pow(progress, 0.6));
                    double angle = startAngle + 0.85 * progress;
                    return new double[][]{body.pointAround(angle, distance + halfWidth * 0.5, y + radius * progress * progress + halfWidth),
                            body.pointAround(angle, distance - halfWidth * 0.5, y + radius * progress * progress - halfWidth)};
                });
            }
        }
    }

    private static void drawDust(Scene scene, Painter painter, Body body, double t, double targetSize, double radius) {
        if (t >= STORM - 0.15 && t < SHOCKWAVE + 0.1) {
            for (int i = 0; i < 18; i++) {
                double cycles = (t - STORM + 0.15) / 0.75 - scene.hash(611, i);
                double progress = fraction(cycles);
                if (cycles < 0) continue;
                long puffId = (long) Math.floor(cycles) * 32 + i;
                double ahead = ((i / 2 + scene.hash(612, puffId)) / 9 * 4.6 - 1.9) * radius;
                double size = radius * (0.32 + 0.20 * scene.hash(613, puffId)) * (0.6 + 0.5 * easeOut(progress * 2));
                double sideways = radius * (0.62 + 0.3 * scene.hash(614, puffId) + 0.45 * progress) * (i % 2 == 0 ? 1 : -1);
                double[] pos = add(add(body.feet(size * 0.72, radius * 0.22 * progress), mul(scene.forward, ahead)),
                        mul(scene.sideways, sideways));
                drawDustPuff(painter, pos, size, (int) (puffId & 3), progress > 0.7, toQuarters((1 - progress) * 5));
                if (i % 2 == 0) {
                    painter.drawTurned(SHARD, add(pos, up(size * (0.6 + 1.2 * progress))), radius * 0.05, t * 9 + i, argb(SOOT, 1), false);
                }
            }
        }

        double progress = (t - SHOCKWAVE) / 1.25;
        for (int i = 0; i < 20 && scene.isHit && progress >= 0 && progress < 1; i++) {
            double distance = targetSize * (1.2 + (3.1 + 0.9 * scene.hash(616, i)) * easeOut(progress));
            double size = targetSize * (0.42 + 0.22 * scene.hash(617, i)) * (0.7 + 0.3 * easeOut(progress * 2));
            drawDustPuff(painter, body.pointAround(scene.getSliceAngle(i, 0.7, 615, 20), distance,
                    body.y() + size * 0.75 + targetSize * 0.25 * progress), size, i & 3, progress > 0.6, toQuarters((1 - progress) * 3));
        }
    }

    private static void drawDustPuff(Painter painter, double[] pos, double halfSize, int variant, boolean isTorn, double alpha) {
        drawSquare(painter, pos, halfSize, 0, 64 * variant, DUST_Y + (isTorn ? 64 : 0), 64, alpha * toQuarters(painter.getNearFade(pos)));
    }
}
