package dev.raiddenplus.arena;

import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.arena.DynamaxFx.getPosAround;
import static dev.raiddenplus.arena.DynamaxFx.toQuarters;
import static dev.raiddenplus.arena.TransformStreaks.*;
import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class MaxCatchFx {
    private static final int WHITE = 0xFFFFFF;
    private static final int PINK = 0xFF9AD8;
    private static final int RED = 0xFF2A78;
    private static final int[] ENERGY_COLOURS = {0xFF2A60, 0xFF4A80, 0xE8205A, 0xFF8AB4};
    private static final int[] FLASH_RINGS = {0xF2FFF0F6, 0xD9FF9EC0, 0xA6FF6A9A, 0x6BFF6A9A, 0x33E8466E};

    public static void drawStreams(Sink sink, double[][] starts, double[] end, double width, double t, double strength, long seed,
            double[] cameraPos, double[] cameraRight, double[] cameraUp) {
        if (strength <= 0.01) return;

        FxPen pen = new FxPen(sink, toVec3(cameraPos), toVec3(cameraRight), toVec3(cameraUp));
        for (int stream = 0; stream < starts.length; stream++) {
            Vec3 from = toVec3(starts[stream]);
            Vec3 line = toVec3(end).subtract(from);
            double length = line.length();
            if (length < 1e-3) continue;
            Vec3 direction = line.scale(1 / length);
            double pieceWidth = width * (0.7 + 0.6 * hash(seed + 3, stream)) * strength;
            int pieceCount = Math.max(2, (int) Math.ceil(length / (pieceWidth * 2.2)));
            double scroll = t * 1.6 + hash(seed + 5, stream);
            for (int i = 0; i < pieceCount; i++) {
                double progress = (i + scroll * pieceCount % 1) / pieceCount;
                Vec3 piecePos = from.add(line.scale(progress));
                Vec3 side = direction.cross(pen.cameraPos().subtract(piecePos));
                if (side.length() < 1e-6) continue;
                side = side.scale(1 / side.length()).scale(pieceWidth / 2 * (0.6 + 0.4 * progress));
                pen.drawStrip(piecePos, side, piecePos.add(direction.scale(pieceWidth * 1.2)), side, getFlatUv(SOLID),
                        argb(ENERGY_COLOURS[(i + stream) % 4], (0.55 + 0.35 * progress) * strength));
            }
            pen.drawSprite(SOLID, from.add(line.scale((t * 0.9 + hash(seed + 7, stream)) % 1)), width * 0.45,
                    argb(stream % 2 == 0 ? WHITE : PINK, 0.9 * strength));
        }
    }

    public static void drawBreakOut(Sink sink, double[] middle, double radius, double since, long seed, double[] cameraRight,
            double[] cameraUp) {
        if (since < 0 || since > 1.8) return;

        FxPen pen = new FxPen(sink, Vec3.ZERO, toVec3(cameraRight), toVec3(cameraUp));
        Vec3 pos = toVec3(middle);
        double swell = smooth(since / (0.7 * 0.25));
        double opacity = 1 - smooth((since - 0.7 * 0.2) / (0.7 * 0.8));
        if (opacity > 0) {
            pen.drawSprite(GLOW, pos, radius * 7 * (0.35 + 0.65 * swell), argb(DynamaxFx.FLASH, 0.85 * opacity));
            pen.drawSprite(CORE, pos, radius * 7 * (0.12 + 0.18 * swell), argb(DynamaxFx.FLASH_CORE, 0.95 * opacity));
            pen.drawHalo(pos, radius * 7 * (0.4 + 0.6 * swell) / 20, 10, FLASH_RINGS, toQuarters(opacity));
        }

        double spread = smooth(Math.min(1, since / 1.1));
        double remaining = 1 - since / 1.8;
        for (int k = 0; k < 20; k++) {
            Vec3 piecePos = getPosAround(pos, 2 * Math.PI * (k + 0.4 * hash(seed, k)) / 20,
                    radius * (1 + 3.5 * spread * (0.6 + 0.4 * hash(seed + 1, k))),
                    radius * (0.5 + 9 * since * (0.5 + 0.5 * hash(seed + 2, k))));
            pen.drawSprite(PUFF, piecePos, radius * (0.6 + 0.5 * hash(seed + 3, k)) * Math.ceil(remaining * 5) / 5,
                    argb(ENERGY_COLOURS[k % 4], 0.8 * Math.min(1, remaining * 2.5)));
        }

        if (since >= 1.2) return;
        for (int k = 0; k < 24; k++) {
            double speed = radius * (4 + 4 * hash(seed + 5, k));
            pen.drawSprite(SOLID, getPosAround(pos, 2 * Math.PI * hash(seed + 4, k), speed * since * 0.5, speed * since),
                    radius * 0.12 * (3 - Math.floor(since / 1.2 * 3)) / 3, argb(k % 3 == 0 ? WHITE : RED, 0.9));
        }
    }

    private static Vec3 toVec3(double[] xyz) { return new Vec3(xyz[0], xyz[1], xyz[2]); }
}
