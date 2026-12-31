package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class OldMaxMoves {
    static final String ATLAS = "textures/max_move/atlas_old.png";

    private OldMaxMoves() {}

    // The old atlas has the same cells but it only has 32 rows and no pages
    static Sink createOldAtlasSink(Sink sink) {
        return (corners, uv, argb, isGlowing) -> {
            float[] oldUv = new float[8];
            int scaleX = (ROWS + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE, scaleY = ROWS_PER_PAGE / SHARED_ROWS;
            for (int i = 0; i < 8; i++) oldUv[i] = uv[i] * (i % 2 == 0 ? scaleX : scaleY);
            sink.quad(corners, oldUv, argb, isGlowing);
        };
    }

    static void drawOldGlow(Painter painter, double[] pos, double halfSize, int colour, double opacity) {
        painter.drawLight(pos, painter.limitGlowSize(pos, halfSize), colour, opacity);
    }

    static void drawOldShock(Scene scene, Painter painter, double since, int colour, int edgeColour, double shockReach) {
        if (!scene.isHit || since < 0 || since > 1.6) return;

        for (Body body : scene.getStruck()) {
            double targetSize = scene.getTargetSize(body);
            double flashStrength = getFlashStrength(since, 0.12, 0.3);
            double progress = easeOut(since / 1.1);
            double radius = targetSize * (0.6 + shockReach * progress);
            double opacity = toQuarters(1 - smooth((since - 0.7) / 0.9));
            double[] middle = body.atHeight(0.4);
            double[] groundPos = body.feet(0.05);
            painter.drawLight(middle, targetSize * (0.9 + 0.6 * smooth(since / 0.25)), WHITE, flashStrength);
            painter.drawSprite(FLASH, middle, targetSize * 1.1, white(toQuarters(flashStrength)), true);
            if (opacity <= 0) continue;
            painter.drawFlat(SHOCK, groundPos, radius, since * 0.6, argb(edgeColour, 0.6 * opacity), true);
            painter.drawFlat(RING, groundPos, radius * 0.82, -since * 0.4, argb(colour, 0.5 * opacity), true);
            for (int i = 0; i < 28; i++) {
                painter.drawSprite(SPARK, pointAround(groundPos, scene.getSliceAngle(i, 1, 0, 28), radius * (0.92 + 0.12 * scene.hash(3, i)),
                        groundPos[1] + targetSize * 0.08 * (1 + 3 * scene.hash(5, i)) * progress),
                        targetSize * 0.09 * (1 + scene.hash(7, i)), argb(i % 3 == 0 ? WHITE : edgeColour, 0.9 * opacity), true);
            }
        }
    }
}
