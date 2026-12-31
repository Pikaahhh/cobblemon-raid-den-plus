package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.HandFx.*;

final class FxTypeShot extends HandFx.Effect {
    private static final int[] SHOT_PICTURES = {STAR, FIREBALL, BLADE, BLOBS, ROCK, ROCK, SPARK, WISP, SHARD, FIREBALL, BUBBLE, LEAF, SPARK,
            PSYCHIC, ICEBALL, VORTEX, VORTEX, STAR_Y};
    private static final int[] BURST_PICTURES = {SPARK, BURST, WIND, SPLAT, PUFF, SHARD, SPARK, VORTEX, SHARD, FIREPUFF, SPLASH, LEAF, BOLT,
            PSYCHIC, FLAKE, VORTEX, SHARD, TWINKLE};
    private static final int TRAIL_LENGTH = 5;
    private static final int BURST_PIECES = 7;

    @Override
    void draw(HandFx.Use use, double time, Painter painter) {
        HandFx.drawCharging(use, time, painter);
        if (use.user == null || use.releaseTime < 0 || time < use.releaseTime) return;

        int mainColour = getMainColour(use.type);
        int lightColour = getLightColour(use.type);
        double sinceRelease = time - use.releaseTime;
        if (sinceRelease < 0.2 && use.shots.stream().anyMatch(HandFx.Shot::isMoving)) {
            double[] pos = use.createScene(false).getMoveStart(0.1);
            double opacity = toQuarters(1 - sinceRelease / 0.2) * painter.getNearFade(pos);
            painter.drawSprite(FLASH, pos, painter.limitGlowSize(pos, 0.45 * Math.sqrt(use.getUserScale())),
                    argb(lightColour, opacity), true);
            painter.drawSprite(GLOW, pos, painter.limitGlowSize(pos, 0.7 * Math.sqrt(use.getUserScale())),
                    argb(mainColour, 0.6 * opacity), true);
        }

        for (HandFx.Shot shot : use.shots) {
            double age = time - shot.startTime;
            if (age < 0) continue;
            if (!shot.isMoving()) drawBurst(use, shot.from, age, painter, mainColour, lightColour, shot.radius, use.isPhysical);
            else if (shot.hitTime < 0 ? age < shot.life : shot.startTime + age < shot.hitTime) {
                drawShot(use, shot, age, painter, mainColour, lightColour);
            } else if (shot.hitTime >= 0) {
                drawBurst(use, shot.getPos(shot.hitTime - shot.startTime), age - (shot.hitTime - shot.startTime), painter, mainColour,
                        lightColour, shot.radius, false);
            }
        }

        if (use.shots.isEmpty() && sinceRelease < 0.6 + 0.3) {
            Body body = use.user;
            double alpha = toQuarters(1 - clamp01((sinceRelease - 0.6) / 0.3));
            double[] pos = {body.x(), body.y() + body.height() * (0.05 + 0.9 * smooth(sinceRelease / 0.6)), body.z()};
            painter.drawFlat(RING, pos, body.getHalfWidth() + 0.3, sinceRelease * 2, argb(mainColour, 0.9 * alpha), true);
            painter.drawFlat(RING, pos, (body.getHalfWidth() + 0.3) * 0.85, -sinceRelease * 2, argb(lightColour, 0.7 * alpha), true);
            drawRising(use.createScene(false), painter, body.feet(), body.getHalfWidth() + 0.2, body.height(), 10, 0.5, sinceRelease, 0, 0.6,
                    SPARK, 0.12, new int[]{mainColour, lightColour}, use.seed + 71);
        }
    }

    private static void drawShot(HandFx.Use use, HandFx.Shot shot, double age, Painter painter, int mainColour, int lightColour) {
        int picture = SHOT_PICTURES[Math.floorMod(use.type, SHOT_PICTURES.length)];
        double[] head = shot.getPos(age);
        double size = Math.max(0.3, shot.radius * 0.9);
        double spin = age * 9;
        double opacity = use.isBoss ? toQuarters(painter.getNearFade(head)) : 1;
        if (opacity <= 0) return;
        for (int step = TRAIL_LENGTH; step >= 1; step--) {
            double trailAge = age - step * 0.035;
            double trailScale = 1 - step / (double) (TRAIL_LENGTH + 1);
            if (trailAge >= 0) {
                int cell = picture == ROCK ? SHARD : picture;
                int rgb = step % 2 == 0 ? lightColour : mainColour;
                painter.drawSprite(cell, shot.getPos(trailAge), size * 0.7 * trailScale,
                        argb(rgb, 0.85 * opacity * toQuarters(trailScale)), true);
            }
        }

        if (picture == ROCK) painter.drawBlock(ROCK, head, size * 0.5, size * 0.5, size * 0.5, spin, spin * 0.7, argb(mainColour, opacity));
        else if (picture == BLADE) {
            painter.drawTurned(BLADE, head, size * 1.4, Math.atan2(shot.velocity[1], Math.hypot(shot.velocity[0], shot.velocity[2])),
                    argb(0xFFFFFF, 0.95 * opacity), false);
        } else {
            painter.drawTurned(picture, head, size, picture == FIREBALL || picture == BUBBLE || picture == ICEBALL ? 0 : spin,
                    argb(mainColour, opacity), picture != BUBBLE);
            painter.drawSprite(GLOW, head, size * 1.3, argb(lightColour, 0.35 * opacity), true);
        }
    }

    private static void drawBurst(HandFx.Use use, double[] pos, double since, Painter painter, int mainColour, int lightColour,
            double radius, boolean isSwipe) {
        double progress = since / 0.45;
        double burstSize = Math.max(0.5, radius);
        double opacity = toQuarters(1 - progress) * painter.getNearFade(pos);
        if (since < 0 || since > 0.45) return;

        int picture = BURST_PICTURES[Math.floorMod(use.type, BURST_PICTURES.length)];
        if (since < 0.12) {
            painter.drawSprite(FLASH, pos, painter.limitGlowSize(pos, burstSize * (0.8 + 1.5 * since)), argb(lightColour, opacity), true);
        }
        painter.drawSprite(RING, pos, painter.limitGlowSize(pos, burstSize * (0.4 + 0.9 * easeOut(progress))),
                argb(mainColour, 0.9 * opacity), true);
        if (picture == BURST) {
            painter.drawSprite(painter.getOneShotCell(picture, progress), pos, painter.limitGlowSize(pos, burstSize * 0.9),
                    argb(0xFFFFFF, opacity), false);
        }

        if (picture == BOLT) {
            for (int i = 0; i < 4; i++) {
                double angle = 2 * Math.PI * (i + hash(use.seed + 81, i)) / 4;
                double[] tip = {pos[0] + Math.cos(angle) * burstSize * 1.2, pos[1] + (hash(use.seed + 82, i) - 0.5) * burstSize,
                        pos[2] + Math.sin(angle) * burstSize * 1.2};
                painter.drawRibbon(BOLT, pos, tip, 0.12 * burstSize, argb(i % 2 == 0 ? lightColour : mainColour, opacity), true);
            }
        }

        for (int i = 0; i < BURST_PIECES; i++) {
            double angle = 2 * Math.PI * (i + 0.5 * hash(use.seed + 83, i)) / BURST_PIECES;
            double rise = (hash(use.seed + 84, i) - 0.3) * burstSize;
            double distance = burstSize * (0.3 + 1.1 * easeOut(progress));
            double size = burstSize * 0.22 * (3 - Math.floor(progress * 3)) / 3;
            double[] piecePos = {pos[0] + Math.cos(angle) * distance, pos[1] + rise * easeOut(progress) - 2 * since * since,
                    pos[2] + Math.sin(angle) * distance};
            if (picture == PUFF) {
                painter.drawTurned(PUFF, piecePos, size * 1.4, angle,
                        argb(i % 2 == 0 ? mainColour : getDarkColour(use.type), 0.9 * opacity), false);
            } else {
                int cell = picture;
                if (picture == BURST || picture == BOLT) cell = SPARK;
                int rgb = i % 3 == 0 ? lightColour : mainColour;
                painter.drawTurned(cell, piecePos, size, angle + since * 6, argb(rgb, opacity), picture != SPLAT && picture != SHARD);
            }
        }

        if (isSwipe && since < 0.2) {
            painter.drawTurned(ARC, pos, painter.limitGlowSize(pos, burstSize * 1.3), -0.7 + 1.4 * (since / 0.2),
                    argb(0xFFFFFF, toQuarters(1 - since / 0.2) * painter.getNearFade(pos)), false);
        }
    }
}
