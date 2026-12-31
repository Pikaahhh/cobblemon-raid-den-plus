package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawRocks;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldGeyser extends MoveGeyser {
    OldGeyser() {
        super(userShot(0, MUZZLE, createPose(4, 1.45, 0.5, 0.6, 56), createPose(4, 1.2, 0.55, 0.62, 54)),
                userShot(MUZZLE, JET_DIVES, createPose(78, 1.2, 0.5, 0.55, 60), createPose(88, 1.35, 0.5, 0.55, 62)),
                targetShot(JET_DIVES, HIT, createPose(32, 3.0, 0.9, 0.8, 58), createPose(26, 2.8, 0.8, 0.7, 58)),
                targetShot(HIT, SHOCKWAVE, createPose(16, 2.8, 0.5, 1.0, 60), createPose(10, 3.4, 0.6, 1.4, 62)),
                targetShot(SHOCKWAVE, 7.1, createPose(-95, 2.4, 4.0, 0, 64), createPose(-100, 2.8, 4.4, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double orbOpacity = fadeInOut(t, 0, JET_START + 0.4, 0.2, 0.3);
        double burstStrength = fadeInOut(t, MUZZLE, MUZZLE + 0.45, 0.05, 0.35);
        double[] mouthPos = scene.getMoveStart(0.12, 0.3);
        if (orbOpacity > 0) {
            double orbRadius = userSize * (0.08 + 0.1 * smooth(t / MUZZLE));
            painter.drawSprite(BUBBLE, mouthPos, orbRadius, argb(CYAN, orbOpacity), false);
            painter.drawSprite(DISC, mouthPos, orbRadius * 0.8, argb(BLUE, 0.6 * orbOpacity), true);
            painter.drawTurned(SWIRL, mouthPos, orbRadius * 0.85, -t * 4,
                    argb(PALE, 0.7 * orbOpacity * painter.getNearFade(mouthPos)), true);
            drawOldGlow(painter, mouthPos, orbRadius * 1.4, PALE, orbOpacity * 0.5);
            if (t >= BUBBLES) {
                for (int i = 0; i < 2; i++) {
                    double ringProgress = ((t - BUBBLES) * 1.4 + i * 0.5) % 1;
                    painter.drawTurned(RING, mouthPos, painter.limitGlowSize(mouthPos, orbRadius * (1.2 + 1.8 * ringProgress)), t,
                            argb(PALE, 0.8 * (1 - ringProgress) * orbOpacity * painter.getNearFade(mouthPos)), true);
                }
            }
            if (t < MUZZLE) {
                for (int i = 0; i < 30; i++) {
                    double progress = getLifeProgress(t, (MUZZLE - 0.7) * scene.hash(101, i), 0.7);
                    double distance = userSize * (0.3 + 0.45 * scene.hash(104, i)) * (1 - smooth(progress));
                    if (progress < 0) continue;
                    painter.phase = scene.hash(106, i);
                    int rgb = BLUE;
                    if (i % 3 == 0) rgb = PALE;
                    else if (i % 3 == 1) rgb = CYAN;
                    painter.drawSprite(BUBBLE, add(mouthPos,
                            mul(getDirection(scene.randomAngle(102, i), (scene.hash(103, i) - 0.5) * 2.4), distance)),
                            userSize * 0.025 * (1 + 1.4 * scene.hash(105, i)), argb(rgb, 0.9), false);
                }
            }
        }

        if (burstStrength > 0) {
            drawOldGlow(painter, mouthPos, userSize * 0.45, PALE, burstStrength);
            painter.drawSprite(FLASH, mouthPos, painter.limitGlowSize(mouthPos, userSize * 0.4),
                    white(burstStrength * painter.getNearFade(mouthPos)), true);
            for (int i = 0; i < 3; i++) {
                painter.drawPlane(RING, add(mouthPos, mul(scene.forward, userSize * (0.1 + 0.3 * i) * (0.5 + (t - MUZZLE) * 3))),
                        scene.getUprightAxes(userSize * (0.3 - 0.07 * i), 0), argb(CYAN, 0.8 * burstStrength), true);
            }
        }
        if (t >= JET_START && t < HIT + 0.5) drawBeam(scene, painter, t, mouthPos);
    }

    private static void drawBeam(Scene scene, Painter painter, double t, double[] mouthPos) {
        double beamProgress = smooth((t - JET_START) / (HIT - JET_START));
        double opacity = 1 - smooth((t - HIT) / 0.5);
        double beamWidth = scene.getUserSize() * 0.16;
        double[] beamEnd = lerp(mouthPos, scene.getTarget().atHeight(0.45), beamProgress);
        painter.phase = 0.6;
        painter.drawRibbon(BEAM, mouthPos, beamEnd, beamWidth * 2.0, argb(PALE, 0.4 * opacity), true);
        for (int k = 0; k < 3; k++) {
            double angle = t * 9 + k * 2.1;
            double[] offset = add(mul(scene.sideways, Math.cos(angle) * beamWidth * 0.35), up(Math.sin(angle) * beamWidth * 0.35));
            painter.phase = k * 0.37;
            double widthShare = 0.6;
            int rgb = PALE;
            double layerAlpha = 0.35;
            if (k == 0) {
                widthShare = 1;
                rgb = CYAN;
                layerAlpha = 0.65;
            }
            painter.drawRibbon(BEAM, add(mouthPos, offset), add(beamEnd, offset), beamWidth * widthShare,
                    argb(rgb, layerAlpha * opacity), true);
        }

        int ringCount = (int) Math.max(2, lengthOf(sub(beamEnd, mouthPos)) / (beamWidth * 3));
        for (int i = 0; i < ringCount; i++) {
            double beamShare = (i + t * 3) % ringCount / ringCount;
            painter.drawPlane(RING, lerp(mouthPos, beamEnd, beamShare),
                    scene.getUprightAxes(beamWidth * (1.3 + 0.4 * Math.sin(beamShare * 20 + t * 6)), 0), argb(PALE, 0.55 * opacity), true);
        }

        if (t >= HIT) return;
        double tipRadius = beamWidth * 1.2 + scene.getTargetSize(scene.getTarget()) * 0.25 * beamProgress;
        painter.drawTurned(BUBBLE, beamEnd, tipRadius, t * 5, argb(CYAN, 0.9), false);
        painter.drawTurned(SWIRL, beamEnd, tipRadius * 1.1, -t * 6, argb(CYAN, 0.8), true);
        painter.drawLight(beamEnd, tipRadius * 1.4, PALE, 0.6);
        painter.drawPlane(SHOCK, beamEnd, scene.getUprightAxes(tipRadius * 1.4, 0), argb(PALE, 0.6), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceHit = t - HIT;
        double sinceBoom = t - BOOM;
        double opacity = 1 - smooth((sinceHit - 1.8) / 0.45);
        double sinceShock = t - SHOCKWAVE;
        double[] middle = body.atHeight(0.45);
        double[] groundPos = body.feet(0.05);
        if (sinceHit < 0) return;
        painter.drawLightOn(body, 0.45, targetSize * 1.1, PALE, getFlashStrength(sinceHit, 0.06, 0.3));
        if (opacity > 0) {
            for (int i = 0; i < 12; i++) {
                double growth = easeOut(sinceHit / 0.5) * (sinceHit > BOOM - HIT ? 1 + 0.4 * easeOut((sinceHit - (BOOM - HIT)) / 0.5) : 1);
                painter.phase = scene.hash(114, i);
                painter.drawPillar(WAVE, body.pointAround(scene.getSliceAngle(i, 0.4, 111, 12),
                        targetSize * (0.4 + 0.5 * scene.hash(112, i)), body.y()), targetSize * 0.5,
                        targetSize * (0.9 + 0.8 * scene.hash(113, i)) * growth, argb(i % 2 == 0 ? CYAN : BLUE, 0.7 * opacity), true);
            }
            drawSplashes(scene, painter, body, sinceHit, targetSize, 161);
            drawSplashes(scene, painter, body, sinceBoom, targetSize * 1.2, 162);
            drawBurst(scene, painter, middle, targetSize * 3.4, targetSize * 5, 30, sinceHit, 1.6, DROP, targetSize * 0.1, WATER,
                    true, 121);
            drawBurst(scene, painter, middle, targetSize * 4, targetSize * 5, 30, sinceBoom, 1.4, DROP, targetSize * 0.12, WATER,
                    true, 122);
            if (sinceHit < BOOM - HIT) drawRocks(scene, painter, body, sinceHit, targetSize, 6, 0.2, 0.35, 0xFF5A6474, 141);
            drawRocks(scene, painter, body, sinceBoom, targetSize, 22, 0.06, 1.1, 0xFF5A6474, 145);
        }

        double boomStrength = fadeInOut(t, BOOM, BOOM + 0.5, 0.05, 0.4);
        painter.drawLightOn(body, 0.45, targetSize * 1.4, WHITE, boomStrength);
        painter.drawFlat(SHOCK, groundPos, targetSize * (0.6 + 2.2 * easeOut(sinceBoom / 0.5)), 0, argb(CYAN, 0.8 * boomStrength), true);
        drawOldShock(scene, painter, sinceShock, CYAN, PALE, 3.8);
        if (!scene.isHit || sinceShock < 0) return;
        double shockRadius = targetSize * (0.6 + 3.6 * easeOut(sinceShock));
        double poolOpacity = toQuarters(1 - smooth((sinceShock - 0.9) / 0.5));
        painter.drawFlat(POOL, groundPos, shockRadius * 0.95, 0, argb(0x1E5AD0, 0.35 * poolOpacity), true);
        for (int i = 0; i < 2; i++) {
            painter.drawFlat(RING, groundPos, shockRadius * (0.5 + 0.25 * i), sinceShock * (i + 1), argb(CYAN, 0.45 * poolOpacity), true);
        }
        if (poolOpacity > 0) drawBubbles(scene, painter, targetSize, groundPos, t);
        drawRain(scene, painter, body, t, targetSize);
    }

    private static void drawSplashes(Scene scene, Painter painter, Body body, double since, double targetSize, long salt) {
        for (int i = 0; i < 6; i++) {
            double progress = (since - 0.05 * i) / 0.7;
            if (progress >= 0 && progress < 1) {
                painter.drawSprite(painter.getOneShotCell(SPLAT, progress),
                        body.pointAround(scene.getSliceAngle(i, 0.5, salt, 6), targetSize * (0.35 + 0.45 * scene.hash(salt + 1, i)),
                        body.y() + targetSize * (0.25 + 0.5 * scene.hash(salt + 2, i))),
                        targetSize * (0.45 + 0.25 * scene.hash(salt + 3, i)), argb(i % 2 == 0 ? PALE : CYAN, 0.85), true);
            }
        }
    }
}
