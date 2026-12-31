package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldStrike extends MoveStrike {
    OldStrike() {
        super(userShot(0, STAMP, createPose(-22, 0.85, 0.1, 0.5, 58), createPose(-12, 0.78, 0.12, 0.56, 56)),
                userShot(STAMP, GROUND, createPose(-30, 1.55, 0.06, 0.42, 62), createPose(-36, 1.8, 0.08, 0.45, 62)),
                targetShot(GROUND, ORB, createPose(25, 2.0, 2.2, 0, 56), createPose(32, 1.75, 2.0, 0, 54)),
                targetShot(ORB, SHOCKWAVE, createPose(10, 2.6, 0.35, 1.0, 58), createPose(6, 3.1, 0.4, 1.45, 60)),
                targetShot(SHOCKWAVE, 6.3, createPose(100, 2.6, 3.6, 0.2, 64), createPose(106, 3.0, 4.0, 0.2, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double auraOpacity = fadeInOut(t, AURA, GROUND + 0.2, 0.15, 0.3);
        double sinceStamp = t - STAMP;
        Body user = scene.user;
        if (auraOpacity > 0) {
            for (int i = 0; i < 14; i++) {
                long id = (int) Math.floor(t / 0.07) * 31L + i;
                double[] boltStart = user.pointAround(scene.randomAngle(5, id), user.width() * 0.5 + 0.08 * userSize,
                        user.y() + user.height() * (0.1 + 0.85 * scene.hash(6, id)));
                double[] boltOffset = {(scene.hash(7, id) - 0.5) * 0.5 * userSize, (scene.hash(8, id) - 0.3) * 0.4 * userSize,
                        (scene.hash(9, id) - 0.5) * 0.5 * userSize};
                painter.drawRibbon(BOLT, boltStart, add(boltStart, boltOffset), 0.1 * userSize,
                        argb(i % 4 == 3 ? CYAN : YELLOW, auraOpacity), true);
            }
        }

        if (sinceStamp < 0 || t >= GROUND + 0.3) return;
        double opacity = 1 - smooth((t - GROUND + 0.1) / 0.4);
        double ringProgress = sinceStamp / 0.6;
        for (int i = 0; i < 44; i++) {
            double bornAt = 1.1 * scene.hash(11, i);
            double age = (sinceStamp - bornAt) / 0.45;
            if (age < 0 || age >= 1) continue;
            double[] base = user.pointAround(scene.randomAngle(12, i),
                    userSize * (0.25 + 1.1 * scene.hash(13, i)) * (0.6 + 0.4 * age), user.y());
            double height = userSize * (0.25 + 0.4 * scene.hash(14, i)) * (age < 0.3 ? age / 0.3 : 1);
            double spikeOpacity = toQuarters((1 - age) * opacity);
            if (bornAt < 0.45) painter.drawPillar(STREAK, base, userSize * 0.035, height, argb(0xE0F8FF, 0.9 * spikeOpacity), true);
            else painter.drawPillar(ICE, base, userSize * 0.06, height, argb(CYAN, 0.8 * spikeOpacity), true);
        }

        painter.drawFlat(SHOCK, user.feet(0.05), userSize * (0.3 + 1.4 * easeOut(ringProgress)), 0,
                argb(PINK, 0.75 * (1 - ringProgress)), true);
        drawBurst(scene, painter, user.feet(0.1 * userSize), userSize * 2.2, userSize * 2, 16, sinceStamp, 0.7, SPARK, 0.04 * userSize,
                SPARKS, true, 15);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double crackOpacity = fadeInOut(t, GROUND, SHARDS + 0.9, 0.2, 0.5);
        double zapOpacity = fadeInOut(t, GROUND + 0.25, SHARDS + 0.9, 0.15, 0.5);
        double growth = easeOut((t - GROUND) / 0.9);
        double[] groundPos = body.feet(0.05);
        if (crackOpacity > 0) {
            painter.drawFlat(CRACK, groundPos, targetSize * (0.4 + 1.8 * growth), 0.4, argb(0x2A2050, 0.7 * crackOpacity), false);
            painter.drawFlat(CRACK, add(groundPos, up(0.005)), targetSize * (0.4 + 1.8 * growth), 0.4, argb(PINK, 0.6 * zapOpacity), true);
        }

        if (zapOpacity > 0) {
            for (int i = 0; i < 6; i++) {
                int id = (int) Math.floor(t / 0.06) + i;
                double angle = scene.getSliceAngle(i, 1, 21, 6);
                double distance = targetSize * (0.4 + 1.6 * growth);
                double[] boltMiddle = {body.x() + Math.cos(angle + 0.3 * (scene.hash(22, id) - 0.5)) * distance * 0.5, body.y() + 0.07,
                        body.z() + Math.sin(angle + 0.3 * (scene.hash(23, id) - 0.5)) * distance * 0.5};
                painter.drawRibbon(BOLT, body.pointAround(angle, distance, body.y() + 0.07), boltMiddle, 0.06 * targetSize,
                        argb(i % 2 == 0 ? PINK : WHITE, 0.85 * zapOpacity), true);
                painter.drawRibbon(BOLT, boltMiddle, groundPos, 0.05 * targetSize, argb(PINK, 0.85 * zapOpacity), true);
            }
        }

        if (zapOpacity > 0) {
            for (int i = 0; i < 12; i++) {
                double age = (t - (GROUND + 0.4 + 0.6 * scene.hash(24, i))) / 0.3;
                if (age >= 0 && age < 1) {
                    painter.drawPillar(STREAK, body.pointAround(scene.getSliceAngle(i % 6, 1, 21, 6),
                            targetSize * (0.3 + 1.4 * growth * scene.hash(25, i)), body.y()), targetSize * 0.04,
                            targetSize * (0.25 + 0.3 * scene.hash(26, i)), white(0.8 * toQuarters((1 - age) * zapOpacity)), true);
                }
            }
        }

        if (t >= ORB && t < SHARDS + 0.25) {
            double orbProgress = (t - ORB) / (SHARDS - ORB);
            double orbOpacity = 1;
            if (orbProgress > 1) orbOpacity = 1 - (orbProgress - 1) * 3;
            double[] orbPos = body.feet(targetSize * (0.1 + 0.45 * smooth(orbProgress)));
            double orbRadius = targetSize * (0.5 + 0.4 * smooth(orbProgress)) * (orbProgress > 1 ? 1 + 2 * (orbProgress - 1) : 1);
            painter.drawSprite(DISC, orbPos, orbRadius, argb(YELLOW, 0.95 * toQuarters(orbOpacity)), false);
            painter.drawSprite(FIREBALL, orbPos, orbRadius * 0.95, argb(0xFFF4B0, 0.7 * toQuarters(orbOpacity)), true);
            painter.drawTurned(RING, orbPos, orbRadius * 1.05, t * 2, argb(CYAN, 0.6 * toQuarters(orbOpacity)), true);
            painter.drawLight(orbPos, orbRadius * 1.7, YELLOW, orbOpacity * 0.75);
        }

        double sinceShards = t - SHARDS;
        double opacity = 1 - smooth((sinceShards - 0.8) / 0.5);
        if (sinceShards >= 0) painter.drawLightOn(body, 0.45, targetSize * 1.9, WHITE, getFlashStrength(sinceShards, 0.06, 0.3));
        if (sinceShards >= 0 && opacity > 0) {
            painter.drawPillar(STREAK, groundPos, targetSize * 0.45, targetSize * 4.5 * easeOut(sinceShards / 0.2),
                    argb(YELLOW, 0.6 * toQuarters(opacity)), true);
            for (int i = 0; i < 34; i++) {
                double age = (sinceShards - 0.03 * (i % 12)) / (0.55 + 0.3 * scene.hash(31, i)) % 1;
                double angle = scene.randomAngle(32, i);
                if (age < 0) continue;
                painter.drawTurned(SHARD, body.pointAround(angle, targetSize * (0.15 + 0.5 * scene.hash(33, i)) * (1 + 0.6 * age),
                        body.y() + targetSize * 3.6 * easeOut(age)), targetSize * (0.16 + 0.12 * scene.hash(34, i)) * (1 - 0.4 * age),
                        angle + age * 3, argb(i % 2 == 0 ? YELLOW : CYAN, 0.95 * toQuarters(opacity * (1 - age * 0.5))), true);
            }
            for (int i = 0; i < 7; i++) {
                double angle = scene.getSliceAngle(i, 1, 35, 7);
                double[] from = body.atHeight(0.2);
                double[] to = add(from, new double[]{Math.cos(angle) * targetSize * 1.4, targetSize * (2.2 + scene.hash(36, i)),
                        Math.sin(angle) * targetSize * 1.4});
                painter.drawRibbon(STREAK, from, lerp(from, to, easeOut(sinceShards / 0.3)), targetSize * 0.1,
                        argb(i % 2 == 0 ? CYAN : YELLOW, 0.6 * toQuarters(opacity)), true);
            }
        }

        drawOldShock(scene, painter, t - SHOCKWAVE, CYAN, PINK, 3.6);
        if (scene.isHit) {
            painter.drawPillar(STREAK, groundPos, targetSize * 0.12, targetSize * 6.5,
                    argb(YELLOW, 0.8 * fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 0.8, 0.05, 0.4)), true);
        }
    }
}
