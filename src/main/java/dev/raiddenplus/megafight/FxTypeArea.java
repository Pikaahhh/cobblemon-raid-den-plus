package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.HandFx.*;

final class FxTypeArea extends HandFx.Effect {
    @Override
    void draw(HandFx.Use use, double time, Painter painter) {
        HandFx.drawCharging(use, time, painter);
        int type = Math.floorMod(use.type, 18);
        int mainColour = getMainColour(type);
        int lightColour = getLightColour(type);
        int darkColour = getDarkColour(type);
        for (HandFx.Shot shot : use.shots) {
            double age = time - shot.startTime;
            double shownFor = Math.max(0.9, shot.life);
            if (age < 0 || age > shownFor + 0.4) continue;
            double radius = Math.max(0.6, shot.getRadius(age));
            double[] ground = shot.getFloorPos(age);
            if (age < 0.35) {
                painter.drawFlat(SHOCK, ground, radius * easeOut(age / 0.35), 0,
                        argb(lightColour, 0.85 * toQuarters(1 - age / 0.35)), true);
            }
            drawEdge(painter, ground, radius, mainColour, darkColour, 0.9 * toQuarters(1 - clamp01((age - shownFor) / 0.4)), age * 0.6);
            long seed = use.seed + shot.id * 31L;
            for (int i = 0; i < 14; i++) {
                double progress = (age - 0.6 * hash(seed + 101, i)) / 0.55;
                double angle = 2 * Math.PI * hash(seed + 102, i);
                double size = Math.max(0.35, radius * 0.16);
                if (progress < 0 || progress >= 1) continue;
                drawPiece(painter, type, beside(ground, angle, radius * Math.sqrt(0.08 + 0.92 * hash(seed + 103, i)), 0), progress, size,
                        angle, mainColour, lightColour, darkColour, use.seed + i);
            }
        }
    }

    private static double[] above(double[] pos, double y) { return new double[]{pos[0], pos[1] + y, pos[2]}; }

    private static double[] beside(double[] pos, double angle, double distance, double y) {
        return new double[]{pos[0] + Math.cos(angle) * distance, pos[1] + y, pos[2] + Math.sin(angle) * distance};
    }

    private static void drawPiece(Painter painter, int type, double[] pos, double progress, double size, double angle, int mainColour,
            int lightColour, int darkColour, long seed) {
        double rise = Math.sin(Math.PI * progress);
        double opacity = toQuarters(1 - progress);
        double sinkScale = 1;
        if (progress > 0.7) sinkScale = (1 - progress) / 0.3;
        switch (type) {
            case T_FIRE -> {
                painter.drawPillar(FLAME, pos, size * 0.8, size * 3 * rise, argb(mainColour, 0.95 * opacity), true);
                painter.drawSprite(SPARK, above(pos, size * 4 * progress), size * 0.3, argb(lightColour, opacity), true);
            }
            case T_WATER -> {
                painter.drawPillar(SPLASH, pos, size, size * 2.6 * rise, argb(mainColour, 0.9 * opacity), false);
                painter.drawSprite(DROP, above(pos, size * 2.5 * rise), size * 0.4, argb(lightColour, opacity), false);
            }
            case T_ELECTRIC -> {
                if (progress >= 0.5 || (int) (progress * 12) % 2 != 0) return;
                double[] sky = {pos[0] + (hash(seed, 1) - 0.5) * size * 2, pos[1] + size * 7, pos[2] + (hash(seed, 2) - 0.5) * size * 2};
                painter.drawRibbon(BOLT, sky, pos, size * 0.45, argb(lightColour, 1), true);
                painter.drawFlat(SHOCK, pos, size * 1.2, 0, argb(mainColour, 0.9), true);
            }
            case T_GRASS -> painter.drawTurned(LEAF, beside(pos, angle + progress * 4, size, size * 3 * progress), size * 0.6, progress * 8,
                    argb(progress < 0.5 ? mainColour : lightColour, opacity), false);
            case T_ICE -> painter.drawPillar(ICE, pos, size * 0.7, size * 2.4 * Math.min(1, progress * 4) * sinkScale,
                    argb(lightColour, 0.95), false);
            case T_GROUND -> {
                painter.drawFlat(CRACK, pos, size * 2, angle, argb(darkColour, 0.9 * opacity), false);
                double[] rock = {pos[0], pos[1] + size * 0.9 * rise - size * 0.4, pos[2]};
                painter.drawBlock(ROCK, rock, size * 0.5, size * 0.5, size * 0.5, angle, 0.3, argb(mainColour, 1));
                if (progress > 0.3) painter.drawTurned(PUFF, above(pos, size), size, angle, argb(lightColour, 0.8 * opacity), false);
            }
            case T_ROCK -> {
                double fall = Math.max(0, 1 - progress * 2.2);
                double[] rock = {pos[0], pos[1] + size * 6 * fall * fall + size * 0.5, pos[2]};
                painter.drawBlock(ROCK, rock, size * 0.6, size * 0.6, size * 0.6, angle + progress * 3, progress * 2,
                        argb(mainColour, opacity < 0.5 ? 0.6 : 1));
                if (fall <= 0) painter.drawTurned(PUFF, above(pos, size * 0.6), size * 1.1, angle, argb(lightColour, 0.8 * opacity), false);
            }
            case T_POISON -> {
                painter.drawFlat(SLUDGE, pos, size * 1.2, angle, argb(darkColour, 0.9 * opacity), false);
                painter.drawSprite(BUBBLE, above(pos, size * 2 * progress), size * 0.4, argb(mainColour, 0.95), true);
            }
            case T_PSYCHIC -> painter.drawFlat(PSYCHIC, above(pos, 0.02), size * (0.6 + 1.4 * progress), progress * 3,
                    argb(mainColour, 0.9 * opacity), true);
            case T_GHOST -> painter.drawSprite(WISP, above(pos, size * 3 * progress), size * 0.8,
                    argb(progress < 0.5 ? mainColour : lightColour, 0.9 * opacity), true);
            case T_DARK, T_DRAGON -> {
                painter.drawFlat(VORTEX, pos, size * 1.6, progress * 6, argb(darkColour, 0.9 * opacity), false);
                painter.drawPillar(STREAK, pos, size * 0.25, size * 3 * rise, argb(mainColour, 0.9 * opacity), true);
            }
            case T_FAIRY -> {
                if ((int) (progress * 8) % 3 == 0) {
                    drawStar(painter, above(pos, size * 3 * progress), size * 0.5, progress * 5, lightColour, opacity);
                } else {
                    painter.drawSprite(TWINKLE, above(pos, size * 3 * progress), size * 0.45, argb(mainColour, opacity), true);
                }
            }
            case T_STEEL -> painter.drawPillar(SPIKE, pos, size * 0.5, size * 2.6 * Math.min(1, progress * 5) * sinkScale,
                    argb(lightColour, 1), false);
            case T_FIGHTING -> {
                painter.drawFlat(SHOCK, pos, size * (0.5 + 2 * progress), 0, argb(mainColour, 0.9 * opacity), true);
                if (progress < 0.3) painter.drawSprite(FLASH, above(pos, size), size * 1.2, argb(lightColour, opacity), true);
            }
            case T_BUG -> {
                for (int i = 0; i < 3; i++) {
                    double[] bug = beside(pos, angle + progress * 10 + i * 2.1, size, size * (1 + Math.sin(progress * 9 + i)));
                    painter.drawSprite(SPARK, bug, size * 0.3, argb(i == 0 ? lightColour : mainColour, opacity), true);
                }
            }
            case T_FLYING -> {
                double gustAngle = angle + progress * 5;
                double[] gust = {pos[0] + Math.cos(gustAngle) * size * 1.5, pos[1] + size * (0.5 + 1.5 * progress),
                        pos[2] + Math.sin(gustAngle) * size * 1.5};
                painter.drawTurned(WIND, gust, size * 0.9, gustAngle, argb(0xFFFFFF, 0.9 * opacity), false);
            }
            default -> painter.drawTurned(PUFF, above(pos, size * (0.5 + progress)), size * (0.8 + progress), angle,
                    argb(progress < 0.5 ? mainColour : darkColour, 0.85 * opacity), false);
        }
    }
}
