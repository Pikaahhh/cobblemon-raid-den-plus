package dev.raiddenplus.compat;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

// The burst when someone cheers and the ring that asks for help
final class CheerFx {
    private static final int CHEER_ROWS = 108;
    private static final double CHEER_BLOCKS_BEHIND = 0.6;
    private static final double CHEER_BLOCKS_IN_FRONT = 0.8;

    // The colours for each cheer, always attack, defence and then heal
    private static final int[] CHEER_GLOW_COLOURS = {0xE02A30, 0x2060F0, 0x12B08A};
    private static final int[] CHEER_RING_COLOURS = {0xFF4848, 0x4878FF, 0x40F09A};
    private static final int[] CHEER_PALE_COLOURS = {0xFFDAD4, 0xD4E4FF, 0xC8FFDC};
    private static final int[] CHEER_RAINBOW = {0x8040E0, 0x3868FF, 0x30D0F0, 0x48F070, 0xE8E838, 0xFF8028, 0xFF3838};
    private static final double[] CHEER_GROWTH = {0, 0, 0.16, 0.39, 0.33, 0.69, 0.64, 0.9, 1, 1};
    private static final double[] CHEER_GLOW_GROWTH = {0, 0.33, 0.17, 0.63, 0.39, 0.84, 0.69, 0.95, 1, 1};

    private static final int SIGNAL_DEEP = 0xC70045;
    private static final int SIGNAL_CRIMSON = 0xFF005E;
    private static final int SIGNAL_PINK = 0xFF3875;
    private static final int SIGNAL_HOT = 0xFF3A10;
    private static final int SIGNAL_WHITE = 0xFFE8F0;
    private static final double SIGNAL_FILL_FRAME = 2;
    private static final double SIGNAL_CHARGE_FRAME = 36;
    private static final double SIGNAL_FLASH_FRAME = 61;
    static final double SIGNAL_END_FRAME = 167;

    private CheerFx() {}

    // Gets the value at this time. The keys go time, value, time, value
    private static double valueAt(double time, double... keys) {
        for (int i = 2; i < keys.length; i += 2) {
            if (time <= keys[i]) {
                return keys[i - 1] + (keys[i + 1] - keys[i - 1]) * SvRaidStageFx.clamp01((time - keys[i - 2]) / (keys[i] - keys[i - 2]));
            }
        }
        return keys[keys.length - 1];
    }

    static void drawCheer(WorldRenderContext context, Vec3 feet, double frame, int kind, double fieldOfView) {
        if (frame < 60 || frame > 160) return;

        SvRaidStageFx.draw(context, fieldOfView, 40, "Raid cheer effect failed to draw and is turned off", batch -> {
            Vec3 chest = feet.add(0, 1.3, 0).subtract(batch.cameraPos);
            double depth = chest.dot(batch.forward);
            if (depth < 0.6) return;
            int rows = CHEER_ROWS;
            int columns = (int) Math.round(rows * batch.aspect);
            double pixelsPerBlock = rows / (2 * depth * batch.tanHalfView);
            double centreX = columns / 2.0 + chest.dot(batch.right) * pixelsPerBlock;
            double centreY = rows / 2.0 - chest.dot(batch.up) * pixelsPerBlock;
            SvRaidStageFx.CheerLight back = new SvRaidStageFx.CheerLight(0, columns, rows, pixelsPerBlock, centreX, centreY);
            SvRaidStageFx.CheerLight front = new SvRaidStageFx.CheerLight(1, columns, rows, pixelsPerBlock, centreX, centreY);
            drawCheerBurst(back, front, frame - 60, kind, 0);
            drawCheerBurst(back, front, frame - 76, kind, 1);
            drawCheerRing(back, front, frame - 114, kind);
            batch.drawLayer(true, depth + CHEER_BLOCKS_BEHIND, columns, rows, back.toImage());
            batch.drawLayer(true, Math.max(0.3, depth - CHEER_BLOCKS_IN_FRONT), columns, rows, front.toImage());
        });
    }

    private static void drawCheerBurst(SvRaidStageFx.CheerLight back, SvRaidStageFx.CheerLight front, double frame, int kind, int seed) {
        if (frame < 0 || frame > 30) return;

        double progress = frame / 30;
        double growth = valueAt(progress, CHEER_GROWTH);
        back.addGlow(1.58 * valueAt(progress, CHEER_GLOW_GROWTH), CHEER_GLOW_COLOURS[kind],
                Math.min(1, frame / 3) * (1 - progress * progress) * 1.2);
        drawCheerRays(front, 1.45 * growth, valueAt(progress, 0, 0, 0.12, 1, 0.6, 1, 0.8, 0.35, 1, 0), kind, seed);
        double dashLight = 0.8 * Math.min(1, frame / 2) * (1 - ease((progress - 0.6) / 0.4));
        for (int i = 0; i < 10; i++) {
            double angle = (i + 0.2 + 0.6 * SvRaidStageFx.random(i, 400 + seed)) / 10 * Math.PI * 2;
            double radius = 0.9 * growth * (0.92 + 0.16 * SvRaidStageFx.random(i, 402 + seed));
            for (int j = -2; j <= 2; j++) {
                double halfLength = (0.03 + 0.05 * SvRaidStageFx.random(i * 5 + j, 404 + seed)) * (0.4 + 0.6 * growth);
                if (j != 0) {
                    front.addRay(angle + j * 0.055, radius - halfLength, radius + halfLength, 1, dashLight, CHEER_PALE_COLOURS[kind]);
                }
            }
            for (int j = -8; j <= 8; j++) {
                front.addDot(Math.cos(angle + j * 0.019) * radius, Math.sin(angle + j * 0.019) * radius, CHEER_RING_COLOURS[kind],
                        dashLight);
            }
        }
    }

    private static void drawCheerRays(SvRaidStageFx.CheerLight light, double radius, double strength, int kind, int seed) {
        int ringColour = CHEER_RING_COLOURS[kind];
        int paleColour = CHEER_PALE_COLOURS[kind];
        for (int i = 0; i < 56; i++) {
            if (SvRaidStageFx.random(i / 2, 418 + seed) < 0.2) continue;
            double angle = (i + 1.8 * SvRaidStageFx.random(i, 410 + seed)) / 56 * Math.PI * 2;
            double innerRadius = radius * (0.4 + 0.3 * SvRaidStageFx.random(i, 412 + seed));
            double outerRadius = radius * (0.62 + 0.38 * Math.pow(SvRaidStageFx.random(i, 414 + seed), 0.7));
            if (i % 2 == 0) {
                light.addRay(angle, innerRadius, outerRadius, 2.4, strength * (0.55 + 0.45 * SvRaidStageFx.random(i, 416 + seed)),
                        CHEER_RAINBOW);
            } else {
                light.addRay(angle, innerRadius, outerRadius, 2, strength * (0.5 + 0.5 * SvRaidStageFx.random(i, 416 + seed)), ringColour,
                        paleColour, paleColour, ringColour);
            }
        }
    }

    private static void drawCheerRing(SvRaidStageFx.CheerLight back, SvRaidStageFx.CheerLight front, double frame, int kind) {
        if (frame < 0 || frame > 46) return;

        int ringColour = CHEER_RING_COLOURS[kind];
        int paleColour = CHEER_PALE_COLOURS[kind];
        if (frame < 40) {
            double progress = frame / 40;
            back.addGlow(2.44 * valueAt(progress, CHEER_GLOW_GROWTH), CHEER_GLOW_COLOURS[kind],
                    Math.min(1, frame / 3) * (1 - progress * progress * progress) * 1.15);
            drawCheerRays(front, 1.81 * valueAt(progress, CHEER_GROWTH),
                    0.35 * SvRaidStageFx.fadeIn(frame, 8, 4) * (1 - ease((progress - 0.55) / 0.35)), kind, 2);
        }

        double radius = 1.3 * (frame < 35 ? valueAt(frame / 35, CHEER_GROWTH) : 1);
        front.addRing(radius, valueAt(frame, 0, 0.015, 4, 0.03, 7, 0.06, 11, 0.08, 16, 0.05, 20, 0.01),
                0.05 + 0.14 * SvRaidStageFx.clamp01(frame / 8), paleColour, ringColour,
                SvRaidStageFx.fadeIn(frame, 0.5, 1.5) * (1 - ease((frame - 11) / 10)));
        double lineLight = SvRaidStageFx.fadeIn(frame, 8, 5) * (1 - ease((frame - 30) / 6));
        if (lineLight > 0.02) {
            int steps = (int) Math.ceil(Math.PI * 2 * radius * front.pixelsPerBlock * 1.5);
            int lastCell = -1;
            for (int i = 0; i < steps; i++) {
                double angle = i * Math.PI * 2 / steps;
                if (SvRaidStageFx.random((int) (angle * 8), 420) < (frame - 25) / 10) continue;
                int x = (int) Math.floor(front.centreX + Math.cos(angle) * radius * front.pixelsPerBlock);
                int y = (int) Math.floor(front.centreY - Math.sin(angle) * radius * front.pixelsPerBlock);
                int cell = y * 4096 + x;
                if (cell != lastCell) front.addPixel(x, y, paleColour, lineLight * 0.75);
                lastCell = cell;
            }
        }

        if (frame < 22) {
            double strength = SvRaidStageFx.fadeIn(frame, 2.5, 1.5) * (1 - ease((frame - 12) / 9));
            for (int i = 0; i < 26; i++) {
                double angle = (i % 8 + 0.25 + 0.4 * SvRaidStageFx.random(i % 8, 430)) / 8 * Math.PI * 2
                        + (SvRaidStageFx.random(i, 432) - 0.5) * 0.3;
                double innerRadius = radius * (0.88 + 0.3 * SvRaidStageFx.random(i, 434));
                front.addRay(angle, innerRadius, innerRadius + (0.16 + 0.42 * SvRaidStageFx.random(i, 436)) * Math.min(1, frame / 7), 3,
                        strength, paleColour, SvRaidStageFx.WHITE, paleColour, ringColour);
            }
            for (double angle : new double[]{Math.PI + 0.3, -0.25}) {
                front.addRay(angle, 0.5 + 0.03 * frame, 0.95 + 0.04 * frame, 4, strength, ringColour, paleColour, paleColour, ringColour);
            }
        }

        for (int i = 0; i < 24; i++) {
            double progress = (frame - (1 + 7 * SvRaidStageFx.random(i, 440))) / (14 + 24 * SvRaidStageFx.random(i, 441));
            if (progress < 0 || progress > 1) continue;
            double angle = SvRaidStageFx.random(i, 442) * Math.PI * 2;
            double distance = (0.45 + 0.85 * SvRaidStageFx.random(i, 443)) * (0.75 + 0.35 * (1 - Math.pow(1 - progress, 2)));
            double twinkle = Math.sin(progress * Math.PI) * (0.65 + 0.35 * Math.sin(frame * 0.9 + i * 2.1));
            front.addStar(Math.cos(angle) * distance * 1.25, Math.sin(angle) * distance,
                    2 + (int) (4 * SvRaidStageFx.random(i, 444) * Math.sin(progress * Math.PI) + 0.5), i % 3 == 0 ? ringColour
                    : SvRaidStageFx.WHITE, twinkle);
        }

        for (int i = 0; i < 130; i++) {
            double progress = (frame - 5 * SvRaidStageFx.random(i, 450)) / (16 + 28 * SvRaidStageFx.random(i, 451));
            if (progress < 0 || progress > 1) continue;
            double angle = SvRaidStageFx.random(i, 452) * Math.PI * 2;
            double distance = (0.15 + 1.35 * Math.sqrt(SvRaidStageFx.random(i, 453))) * (0.45 + 0.55 * (1 - Math.pow(1 - progress, 2)));
            int rgb = ringColour;
            if (i % 4 == 0) rgb = 0xFFFFC0;
            else if (i % 2 == 0) rgb = paleColour;
            front.addDot(Math.cos(angle) * distance * 1.15, Math.sin(angle) * distance, rgb,
                    Math.min(1, (1 - progress) * 2.2) * (0.5 + 0.5 * SvRaidStageFx.random(i + 130 * (int) (frame / 3), 454)));
        }

        if (frame > 6 && frame < 24) {
            for (int i = 0; i < 80; i++) {
                double angle = (0.5 * (i % 4) + 0.35 + (SvRaidStageFx.random(i, 460) - 0.5) * 0.34) * Math.PI;
                double distance = radius * (0.95 + 0.28 * SvRaidStageFx.random(i, 461));
                front.addDot(Math.cos(angle) * distance, Math.sin(angle) * distance, paleColour,
                        (1 - ease((frame - 14) / 10)) * (0.3 + 0.7 * SvRaidStageFx.random(i + 80 * (int) (frame / 2), 462)));
            }
        }
    }

    static void drawSignal(WorldRenderContext context, Vec3 feet, Vec3 hand, double scale, double frame) {
        if (frame < 0 || frame > SIGNAL_END_FRAME) return;

        SvRaidStageFx.draw(context, 35, 44, "Dynamax energy effect failed to draw and is turned off", batch -> {
            batch.untinted = true;
            double size = Math.max(0.6, scale);
            drawSignalFill(batch, feet, size, frame);
            drawSignalCharge(batch, hand, size, frame);
            drawSignalFlash(batch, hand, size, frame - SIGNAL_FLASH_FRAME);
            if (frame < SIGNAL_FLASH_FRAME) return;
            double fade = 1 - ease((frame - 145) / 22);
            double pulse = 0.5 + 0.5 * Math.sin(frame * 0.35);
            batch.drawSprite("glow", hand, (0.09 + 0.025 * pulse) * size, 0, SvRaidStageFx.argb(SIGNAL_CRIMSON, 0.85 * fade));
            batch.drawDot(hand, SvRaidStageFx.argb(SIGNAL_PINK, fade));
            for (int i = 0; i < 8; i++) {
                double lifetime = 26 + 14 * SvRaidStageFx.random(i, 520);
                double progress = ((frame - SIGNAL_FLASH_FRAME + i * 7) % lifetime) / lifetime;
                Vec3 pos = hand.add((SvRaidStageFx.random(i, 521) - 0.5) * 0.22 * size, progress * 0.45 * size,
                        (SvRaidStageFx.random(i, 522) - 0.5) * 0.22 * size);
                batch.drawDot(pos, SvRaidStageFx.argb(i % 3 == 0 ? SIGNAL_WHITE : SIGNAL_PINK, fade * Math.sin(progress * Math.PI)));
            }
        });
    }

    private static void drawSignalFill(SvRaidStageFx.Batch batch, Vec3 feet, double size, double frame) {
        double strength = ease((frame - SIGNAL_FILL_FRAME) / 18) * (1 - ease((frame - 130) / 37));
        if (strength <= 0.01) return;

        double maxHeight = 2.3 * size;
        for (int i = 0; i < 26; i++) {
            double angle = (i + 0.6 * SvRaidStageFx.random(i, 500)) / 26 * Math.PI * 2;
            double bottomRadius = (0.55 + 0.45 * SvRaidStageFx.random(i, 501)) * size;
            double period = 38 + 30 * SvRaidStageFx.random(i, 502);
            double topHeight = ((frame - SIGNAL_FILL_FRAME + period * SvRaidStageFx.random(i, 503)) % period) / period * maxHeight;
            for (int j = 0; j < 9; j++) {
                double height = topHeight - j * SvRaidStageFx.WORLD_TEXEL;
                if (height < 0) break;
                double radius = bottomRadius * (1 - 0.38 * height / maxHeight);
                double wobble = Math.sin(frame * 0.18 + i * 1.7 + height * 3) * 0.05 * size;
                Vec3 pos = feet.add(Math.cos(angle) * radius + Math.cos(angle + 1.57) * wobble, height,
                        Math.sin(angle) * radius + Math.sin(angle + 1.57) * wobble);
                double fade = strength * (1 - j / 9.0) * (1 - ease((height / maxHeight - 0.7) / 0.3));
                int rgb = SIGNAL_DEEP;
                if (j == 0) rgb = SIGNAL_PINK;
                else if (j < 3) rgb = SIGNAL_CRIMSON;
                batch.drawDot(pos, SvRaidStageFx.argb(rgb, fade));
            }
        }
    }

    private static void drawSignalCharge(SvRaidStageFx.Batch batch, Vec3 hand, double size, double frame) {
        if (frame < SIGNAL_CHARGE_FRAME || frame > SIGNAL_FLASH_FRAME + 14) return;

        double growth = ease((frame - SIGNAL_CHARGE_FRAME) / (SIGNAL_FLASH_FRAME - SIGNAL_CHARGE_FRAME))
                * (1 - ease((frame - SIGNAL_FLASH_FRAME) / 6));
        batch.drawSprite("glow", hand, (0.04 + 0.12 * growth) * size, 0, SvRaidStageFx.argb(SIGNAL_CRIMSON, 0.9 * growth + 0.1));
        batch.drawSprite("glow", hand, (0.02 + 0.05 * growth) * size, 0, SvRaidStageFx.argb(SIGNAL_HOT, 0.8 * growth));
        for (int i = 0; i < 18; i++) {
            double progress = (frame - (SIGNAL_CHARGE_FRAME + 16 * SvRaidStageFx.random(i, 510))) / (12 + 9 * SvRaidStageFx.random(i, 511));
            if (progress < 0 || progress > 1.25) continue;
            double yaw = SvRaidStageFx.random(i, 512) * Math.PI * 2;
            double tilt = Math.acos(2 * SvRaidStageFx.random(i, 513) - 1) * 0.8;
            double startRadius = (0.8 + 0.6 * SvRaidStageFx.random(i, 514)) * size;
            double spin = 2.4 + 1.2 * SvRaidStageFx.random(i, 515);
            for (int j = 0; j < 10; j++) {
                double tailProgress = Math.min(1, progress) - j * 0.035;
                if (tailProgress < 0) break;
                double radius = startRadius * Math.pow(1 - tailProgress, 1.3);
                double angle = yaw + spin * tailProgress;
                Vec3 pos = hand.add(Math.cos(angle) * Math.sin(tilt) * radius, Math.cos(tilt) * radius * 0.8,
                        Math.sin(angle) * Math.sin(tilt) * radius);
                double fade = (1 - j / 10.0) * Math.min(1, progress * 5) * (1 - ease((progress - 1) / 0.25));
                int rgb = SIGNAL_CRIMSON;
                if (j == 0) rgb = SIGNAL_WHITE;
                else if (j < 3) rgb = SIGNAL_PINK;
                batch.drawDot(pos, SvRaidStageFx.argb(rgb, fade));
            }
        }
    }

    private static void drawSignalFlash(SvRaidStageFx.Batch batch, Vec3 hand, double size, double frame) {
        if (frame < 0 || frame > 40) return;

        if (frame < 10) {
            double fade = 1 - frame / 10;
            batch.drawSprite("glow", hand, (0.26 - 0.012 * frame) * size, 0, SvRaidStageFx.argb(SIGNAL_PINK, fade));
            batch.drawSprite("glow", hand, 0.12 * size, 0, SvRaidStageFx.argb(SIGNAL_WHITE, fade));
        }
        if (frame < 20) {
            batch.drawSprite("flare", hand, (0.1 + 0.42 * (1 - frame / 20)) * size, 0,
                    SvRaidStageFx.argb(frame < 6 ? SIGNAL_WHITE : SIGNAL_PINK, 1 - ease((frame - 8) / 12)));
        }

        if (frame < 24) {
            drawSignalRing(batch, hand, (0.08 + 0.55 * (1 - Math.pow(1 - frame / 24, 3))) * size, 1,
                    SvRaidStageFx.argb(SIGNAL_PINK, 1 - frame / 24));
        }
        if (frame >= 2 && frame < 32) {
            drawSignalRing(batch, hand, (0.05 + 0.8 * (1 - Math.pow(1 - (frame - 2) / 30, 2))) * size, 2,
                    SvRaidStageFx.argb(SIGNAL_CRIMSON, 0.8 * (1 - (frame - 2) / 30)));
        }

        for (int i = 0; i < 20; i++) {
            double yaw = SvRaidStageFx.random(i, 530) * Math.PI * 2;
            double tilt = Math.acos(2 * SvRaidStageFx.random(i, 531) - 1);
            double distance = (0.15 + 0.55 * SvRaidStageFx.random(i, 532)) * (1 - Math.pow(1 - Math.min(1, frame / 30), 2)) * size;
            Vec3 pos = hand.add(Math.cos(yaw) * Math.sin(tilt) * distance, Math.cos(tilt) * distance - 0.0004 * frame * frame,
                    Math.sin(yaw) * Math.sin(tilt) * distance);
            batch.drawDot(pos, SvRaidStageFx.argb(i % 2 == 0 ? SIGNAL_WHITE : SIGNAL_PINK, 1 - frame / 36));
        }
    }

    private static void drawSignalRing(SvRaidStageFx.Batch batch, Vec3 centre, double radius, int step, int argb) {
        int dots = Math.max(8, (int) Math.ceil(Math.PI * 2 * radius / SvRaidStageFx.WORLD_TEXEL));
        for (int i = 0; i < dots; i += step) {
            double angle = i * Math.PI * 2 / dots;
            batch.drawDot(centre.add(batch.right.scale(Math.cos(angle) * radius)).add(batch.up.scale(Math.sin(angle) * radius)), argb);
        }
    }
}
