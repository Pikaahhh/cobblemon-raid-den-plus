package dev.raiddenplus.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

public final class SvRaidStageFx {
    public record Scene(double frame, Vec3 eyePos, Vec3 bossPos, double bossHeight, double bossWidth, int teraColour, List<BallPop> pops,
            double fieldOfView, double openingFrame) {}
    public record BallPop(Vec3 centre, double size, double cutFrame, int rgb) {}

    private static final int MAX_CELLS = 72;
    private static final int SCREEN_ROWS = 120;
    static final int WHITE = 0xFFFFFF;
    static final double WORLD_TEXEL = 1 / 16.0;
    private static final double WARP_TEXEL = 1 / 112.0;
    private static final double WARP_DEPTH = 6;
    private static final double WARP_DEPTH_SLOPE = 0.45;
    private static final double WARP_HEIGHT_SLOPE = 0.12;
    private static final double REVEAL_TEXELS = 80;

    private static final int[] WARP_TINTS = {0xFFFFFF, 0xC8F4F0, 0xD8C8FF, 0xFFE6B8, 0xB8E0FF, 0xFFC8E8, 0xE8FFE0, 0xFFFFFF, 0xC0B0F0,
            0xFFF0C8};
    private static final int[] STAR_COLOURS = {0xFFF2A0, 0x9CF0FF, 0xFFB0E8, 0xFFFFFF, 0xFFE070};
    private static final int[] BURST_COLOURS = {0x48C8D8, 0x8C7CE0, 0xE888C0, 0xF0A050, 0xE8D070, 0x70D0A0, 0x60B0F0, 0xF07898};
    private static final int[] SPARK_COLOURS = {0xFFFFFF, 0xFFFFFF, 0xFFE0A0, 0xA0F0FF, 0xFFB0E0};
    private static final int[] SHARD_COLOURS = {0xC8B8FF, 0x9CE8FF, 0xFFFFFF};

    private static final Set<String> FAILED_EFFECTS = new HashSet<>();
    private static final Map<String, Optional<PixelTexture>> TEXTURES = new HashMap<>();
    private static final Map<String, Squares> SQUARES = new HashMap<>();
    private static final Squares ADDITIVE_SQUARES = getSquares("add_white");
    private static final Squares BLENDED_SQUARES = getSquares("blend_white");
    private static final int[] TEXTURE_COLUMNS = new int[161];
    private static final int[] ROW_COLOURS = new int[161];
    private static final double[][] LIGHT_BUFFERS = new double[2][0];
    private static int[] imageBuffer = {};

    // Anything queued last frame has been drawn by now
    static void newFrame() { for (Squares squares : SQUARES.values()) squares.size = 0; }

    public static RenderType glowType(ResourceLocation texture) {
        return RaidRender.getTexColorType("sv_raid_stage_glow", texture, Blend.ADDITIVE, false);
    }

    static void draw(WorldRenderContext context, double fieldOfView, int order, String failMessage, Consumer<Batch> effect) {
        if (FAILED_EFFECTS.contains(failMessage)) return;
        try {
            Batch batch = new Batch(context, fieldOfView);
            effect.accept(batch);
            batch.submit(order);
        } catch (RuntimeException e) {
            FAILED_EFFECTS.add(failMessage);
            RaidDenPlus.LOGGER.warn(failMessage, e);
        }
    }

    private static final class Squares {
        final RenderType type;
        // All the squares waiting to be drawn. Each one is 13 numbers, four corners and then which way up the texture goes
        float[] corners = new float[13 * 256];
        int[] colours = new int[256];
        int size;
        int batchStart = -1;

        Squares(String name) {
            boolean isAdditive = name.startsWith("add_");
            int prefixLength = 6;
            RaidRender.Blend blend = Blend.TRANSLUCENT;
            if (isAdditive) {
                prefixLength = 4;
                blend = Blend.ADDITIVE;
            }
            type = RaidRender.getTexColorType("sv_raid_stage_" + name,
                    RaidDenPlus.id("textures/sv_raid_fx/" + name.substring(prefixLength) + ".png"), blend, false);
        }

        void writeTo(VertexConsumer consumer, int start, int end, boolean untinted) {
            boolean inMaxDen = !untinted && SvRaidDensClient.isMax();
            int lastColour = 0, tintedColour = 0;
            for (int i = start; i < end; i++) {
                if (inMaxDen && colours[i] != lastColour) tintedColour = MaxDenRenderer.tintPink(colours[i]);
                lastColour = colours[i];
                int colour = inMaxDen ? tintedColour : lastColour;
                int corner = i * 13;
                float v = corners[corner + 12];
                consumer.addVertex(corners[corner], corners[corner + 1], corners[corner + 2]).setUv(0, v).setColor(colour);
                consumer.addVertex(corners[corner + 3], corners[corner + 4], corners[corner + 5]).setUv(0, 1 - v).setColor(colour);
                consumer.addVertex(corners[corner + 6], corners[corner + 7], corners[corner + 8]).setUv(1, 1 - v).setColor(colour);
                consumer.addVertex(corners[corner + 9], corners[corner + 10], corners[corner + 11]).setUv(1, v).setColor(colour);
            }
        }
    }

    static final class Batch {
        final Vec3 cameraPos;
        final Vec3 right, up;
        final Vec3 forward;
        final double tanHalfView;
        final double realAspect;
        final double aspect;
        final List<Squares> usedSquares = new ArrayList<>();
        double texelSize = WORLD_TEXEL;
        boolean untinted;
        private double dotSize = -1;
        private Vec3 dotLow;
        private Vec3 dotHigh;

        Batch(WorldRenderContext context, double fieldOfView) {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            var window = Minecraft.getInstance().getWindow();
            Vector3f look = new Vector3f(camera.getLookVector()).normalize();
            Vector3f side = new Vector3f(look).cross(camera.getUpVector()).normalize();
            cameraPos = context.camera().getPosition();
            forward = new Vec3(look);
            right = new Vec3(side);
            up = new Vec3(new Vector3f(side).cross(look).normalize());
            tanHalfView = Math.tan(Math.toRadians(fieldOfView) / 2);
            realAspect = (double) window.getWidth() / Math.max(1, window.getHeight());
            aspect = Math.max(1.0, realAspect);
            for (Squares squares : SQUARES.values()) squares.batchStart = -1;
        }

        private int addSquare(Squares squares, int v, int argb) {
            if (squares.batchStart < 0) {
                squares.batchStart = squares.size;
                usedSquares.add(squares);
            }
            if (squares.size == squares.colours.length) {
                squares.colours = Arrays.copyOf(squares.colours, squares.size * 2);
                squares.corners = Arrays.copyOf(squares.corners, squares.corners.length * 2);
            }
            squares.colours[squares.size] = argb;
            squares.corners[squares.size * 13 + 12] = v;
            return squares.size++ * 13;
        }

        void drawQuad(boolean isAdditive, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
            if ((argb >>> 24) == 0 || isAdditive && (argb & WHITE) == 0) return;
            Squares squares = isAdditive ? ADDITIVE_SQUARES : BLENDED_SQUARES;
            int index = addSquare(squares, 0, argb);
            for (Vec3 corner : new Vec3[]{a, b, c, d}) {
                squares.corners[index++] = (float) (corner.x - cameraPos.x);
                squares.corners[index++] = (float) (corner.y - cameraPos.y);
                squares.corners[index++] = (float) (corner.z - cameraPos.z);
            }
        }

        void drawStrip(Squares squares, double x, double y, double z, Vec3 axis, double start, double end, Vec3 low, Vec3 high, int v,
                int argb) {
            if ((argb >>> 24) == 0 || squares != BLENDED_SQUARES && (argb & WHITE) == 0) return;

            int index = addSquare(squares, v, argb);
            float[] corners = squares.corners;
            double ax = x + axis.x * start, ay = y + axis.y * start, az = z + axis.z * start;
            double bx = x + axis.x * end, by = y + axis.y * end, bz = z + axis.z * end;
            corners[index] = (float) (ax + low.x - cameraPos.x);
            corners[index + 1] = (float) (ay + low.y - cameraPos.y);
            corners[index + 2] = (float) (az + low.z - cameraPos.z);
            corners[index + 3] = (float) (ax + high.x - cameraPos.x);
            corners[index + 4] = (float) (ay + high.y - cameraPos.y);
            corners[index + 5] = (float) (az + high.z - cameraPos.z);
            corners[index + 6] = (float) (bx + high.x - cameraPos.x);
            corners[index + 7] = (float) (by + high.y - cameraPos.y);
            corners[index + 8] = (float) (bz + high.z - cameraPos.z);
            corners[index + 9] = (float) (bx + low.x - cameraPos.x);
            corners[index + 10] = (float) (by + low.y - cameraPos.y);
            corners[index + 11] = (float) (bz + low.z - cameraPos.z);
        }

        Vec3 directionAt(double angle) { return right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))); }

        double getTexelSize(Vec3 pos) {
            if (texelSize > 0) return texelSize;
            return 2 * Math.max(0.05, pos.subtract(cameraPos).dot(forward)) * tanHalfView / SCREEN_ROWS;
        }

        void drawDot(Vec3 pos, int argb) { drawDot(pos, texelSize, argb); }

        void drawDot(Vec3 pos, double size, int argb) {
            if (size != dotSize) {
                dotSize = size;
                dotLow = up.scale(-(size * 0.5));
                dotHigh = up.scale(size * 0.5);
            }
            drawStrip(ADDITIVE_SQUARES, pos.x, pos.y, pos.z, right, -(size * 0.5), size * 0.5, dotLow, dotHigh, 0, argb);
        }

        void drawSprite(String texture, Vec3 centre, double radius, double roll, int argb) {
            PixelTexture image = getTexture(texture);
            Vec3 across = right.scale(Math.cos(roll)).add(up.scale(Math.sin(roll)));
            Vec3 upward = up.scale(Math.cos(roll)).subtract(right.scale(Math.sin(roll)));
            if (image == null) {
                drawStrip(getSquares("add_" + texture), centre.x, centre.y, centre.z, across, -radius, radius, upward.scale(-radius),
                        upward.scale(radius), 0, argb);
                return;
            }

            double cellSize = Math.max(getTexelSize(centre), 2 * radius / MAX_CELLS);
            int cells = Math.max(1, (int) Math.round(2 * radius / cellSize));
            double x0 = -cells * cellSize * 0.5, y0 = cells * cellSize * 0.5;
            image.pickColumns(cells, 0, 1);
            for (int j = 0; j < cells; j++) {
                image.tintRow(cells, (float) ((j + 0.5) / cells), argb);
                Vec3 high = upward.scale(y0 - j * cellSize);
                Vec3 low = upward.scale(y0 - (j + 1) * cellSize);
                for (int i = 0, runEnd; i < cells; i = runEnd) {
                    runEnd = findRunEnd(ROW_COLOURS, i, cells);
                    drawStrip(ADDITIVE_SQUARES, centre.x, centre.y, centre.z, across, x0 + i * cellSize, x0 + runEnd * cellSize, low, high,
                            0, ROW_COLOURS[i]);
                }
            }
        }

        void drawRibbon(String texture, Vec3 start, Vec3 end, double halfWidth, int argb) {
            PixelTexture image = getTexture(texture);
            double length = end.subtract(start).length();
            if (length < 1e-6) return;

            Vec3 direction = end.subtract(start).scale(1 / length);
            Vec3 middle = start.add(end).scale(0.5);
            Vec3 side = getSide(direction, middle);
            double cellSize = Math.max(getTexelSize(middle), Math.max(length, 2 * halfWidth) / 160);
            int columns = Math.max(1, (int) Math.round(length / cellSize));
            int rows = Math.max(1, (int) Math.round(2 * halfWidth / cellSize));
            if (image != null) image.pickColumns(columns, 0.25, 0.5);
            for (int j = 0; j < rows; j++) {
                if (image != null) image.tintRow(columns, (float) ((j + 0.5) / rows), argb);
                Vec3 low = start.add(side.scale(-halfWidth + j * (2 * halfWidth / rows)));
                Vec3 high = start.add(side.scale(-halfWidth + (j + 1) * (2 * halfWidth / rows)));
                for (int i = 0, runEnd; i < columns; i = runEnd) {
                    runEnd = image == null ? columns : findRunEnd(ROW_COLOURS, i, columns);
                    drawStrip(ADDITIVE_SQUARES, 0, 0, 0, direction, i * (length / columns), runEnd * (length / columns), low, high, 0,
                            image == null ? argb : ROW_COLOURS[i]);
                }
            }
        }

        void drawStreak(String texture, Vec3 start, Vec3 end, double width, int argb) {
            PixelTexture image = getTexture(texture);
            Vec3 along = end.subtract(start);
            Vec3 middle = start.add(end).scale(0.5);
            Vec3 side = getSide(along, middle);
            double cellSize = getTexelSize(middle);
            int steps = Math.max(1, (int) Math.round(along.length() / cellSize));
            int cellsAcross = Math.max(1, (int) Math.round(width / cellSize));
            for (int i = 0; i < steps; i++) {
                double progress = (i + 0.5) / steps;
                int colour = image == null ? argb : shade(image.getColour(0.5, progress), argb);
                if (colour == 0) continue;
                Vec3 pos = start.add(along.scale(progress));
                for (int k = 0; k < cellsAcross; k++) {
                    drawDot(pos.add(side.scale((k - (cellsAcross - 1) * 0.5) * cellSize)), cellSize, colour);
                }
            }
        }

        private Vec3 getSide(Vec3 along, Vec3 pos) {
            Vec3 side = along.cross(pos.subtract(cameraPos));
            return side.lengthSqr() < 1e-12 ? up : side.normalize();
        }

        void drawLayer(boolean isAdditive, double depth, int columns, int rows, int[] pixels) {
            Vec3 middle = cameraPos.add(forward.scale(depth));
            for (int y = 0; y < rows; y++) {
                Vec3 high = up.scale((1 - 2.0 * y / rows) * depth * tanHalfView);
                Vec3 low = up.scale((1 - 2.0 * (y + 1) / rows) * depth * tanHalfView);
                for (int x = y * columns, rowEnd = x + columns, runEnd; x < rowEnd; x = runEnd) {
                    runEnd = findRunEnd(pixels, x, rowEnd);
                    if (pixels[x] == 0) continue;
                    double leftEdge = -1 + 2.0 * (x - y * columns) / columns;
                    double rightEdge = -1 + 2.0 * (runEnd - y * columns) / columns;
                    drawStrip(isAdditive ? ADDITIVE_SQUARES : BLENDED_SQUARES, middle.x, middle.y, middle.z, right,
                            leftEdge * depth * tanHalfView * aspect, rightEdge * depth * tanHalfView * aspect, low, high, 1, pixels[x]);
                }
            }
        }

        void submit(int order) {
            for (Squares squares : usedSquares) {
                int start = squares.batchStart, end = squares.size;
                boolean untinted = this.untinted;
                RaidRender.submit(order++, squares.type, consumer -> squares.writeTo(consumer, start, end, untinted));
            }
        }
    }

    private static Squares getSquares(String name) { return SQUARES.computeIfAbsent(name, Squares::new); }

    private static int findRunEnd(int[] colours, int start, int end) {
        int runEnd = start + 1;
        while (runEnd < end && colours[runEnd] == colours[start]) runEnd++;
        return runEnd;
    }

    private static int[] getBlankImage(int size) {
        if (imageBuffer.length < size) imageBuffer = new int[size];
        else Arrays.fill(imageBuffer, 0, size, 0);
        return imageBuffer;
    }

    private record PixelTexture(int width, int height, int[] pixels) {
        int getColour(double u, double v) {
            return pixels[getRowStart(v) + Math.floorMod((int) Math.floor(u * width), width)];
        }

        int getRowStart(double v) { return Math.floorMod((int) Math.floor(v * height), height) * width; }

        void pickColumns(int count, double start, double span) {
            for (int i = 0; i < count; i++) {
                TEXTURE_COLUMNS[i] = Math.floorMod((int) Math.floor((start + (i + 0.5) / count * span) * width), width);
            }
        }

        void tintRow(int count, double v, int argb) {
            int rowStart = getRowStart(v);
            int lastTexel = 0;
            int colour = 0;
            for (int i = 0; i < count; i++) {
                int texel = pixels[rowStart + TEXTURE_COLUMNS[i]];
                if (texel != lastTexel) colour = shade(texel, argb);
                lastTexel = texel;
                ROW_COLOURS[i] = colour;
            }
        }
    }

    private static @Nullable PixelTexture getTexture(String name) {
        if (name.equals("white")) return null;
        return TEXTURES.computeIfAbsent(name, SvRaidStageFx::readTexture).orElse(null);
    }

    private static Optional<PixelTexture> readTexture(String name) {
        try (InputStream input = Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("textures/sv_raid_fx/" + name + ".png"));
                NativeImage image = NativeImage.read(input)) {
            int[] pixels = Arrays.stream(image.getPixelsRGBA()).map(FastColor.ABGR32::fromArgb32).toArray();
            return Optional.of(new PixelTexture(image.getWidth(), image.getHeight(), pixels));
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read raid effect texture {}: {}", name, e.toString());
            return Optional.empty();
        }
    }

    private static int shade(int texel, int tint) {
        int colour = 0xFF;
        int brightest = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int channel = (texel >> shift & 255) * (tint >> shift & 255) / 255;
            brightest = Math.max(brightest, channel);
            colour = colour << 8 | roundShade(channel);
        }
        return brightest < 12 ? 0 : colour;
    }

    private static int roundShade(int value) { return Math.min(255, Math.round(value / 17f) * 17); }

    static double random(int index, int salt) {
        long hash = (index * 0x9E3779B97F4A7C15L) ^ (salt * 0xC2B2AE3D27D4EB4FL) ^ 0x165667B19E3779F9L;
        hash ^= hash >>> 31;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 29;
        return (hash >>> 11) * 0x1.0p-53;
    }

    static int argb(int rgb, double bright) { return 0xFF000000 | mix(0, rgb, bright); }

    private static int withAlpha(int rgb, double opacity) {
        return (int) Math.round(255 * clamp01(opacity)) << 24 | rgb;
    }

    static double clamp01(double value) { return Math.clamp(value, 0, 1); }

    static double fadeIn(double frame, double start, double length) {
        return clamp01((frame - start) / length);
    }

    private static int mix(int a, int b, double amount) {
        amount = clamp01(amount);
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            mixed = mixed << 8 | (int) Math.round((a >> shift & 255) * (1 - amount) + (b >> shift & 255) * amount);
        }
        return mixed;
    }

    static void drawIntro(WorldRenderContext context, Scene scene) {
        if (scene == null) return;

        draw(context, Math.max(1, scene.fieldOfView()), 40, "Raid intro effects failed to draw and are turned off", batch -> {
            double frame = scene.frame();
            double openingFrame = scene.openingFrame();
            batch.texelSize = 0;
            if (openingFrame >= 0) {
                batch.untinted = true;
                if (openingFrame >= MaxRaidOpening.ZOOM_START && openingFrame < MaxRaidOpening.ZOOM_END) {
                    drawSpeedLines(batch, openingFrame, MaxRaidOpening.ZOOM_START, 4, MaxRaidOpening.ZOOM_END - 6, MaxRaidOpening.ZOOM_END);
                }
                if (openingFrame >= MaxRaidOpening.SHOUT_START && openingFrame < MaxRaidOpening.SHOUT_END) {
                    drawShout(batch, scene, openingFrame - MaxRaidOpening.SHOUT_START);
                }
            } else if (frame >= 0) {
                if (frame < SvRaidIntroClient.BOSS_REVEAL_FRAME) drawEyeWarp(batch, scene, frame);
                if (frame >= 132 && frame < 336) drawReveal(batch, scene, frame);
                batch.texelSize = 0;
                if (frame >= 331 && frame < 352) drawFlash(batch, frame);
                if (frame >= 332 && frame < 404) drawShards(batch, scene, frame);
                if (frame >= 792 && frame < 852) drawSpeedLines(batch, frame, 792, 9, 840, 852);
                batch.texelSize = WORLD_TEXEL;
                if (frame >= 341 && frame < 402) drawCrown(batch, scene, frame, 1 - ease((frame - 380) / 22));
            }
        });
    }

    private static void drawShout(Batch batch, Scene scene, double frame) {
        Vec3 mouth = scene.bossPos().add(0, scene.bossHeight() * 0.72, 0);
        Vec3 toMouth = mouth.subtract(batch.cameraPos);
        double depth = toMouth.dot(batch.forward);
        if (depth < 2) return;

        double mouthX = toMouth.dot(batch.right) / (depth * batch.tanHalfView);
        double mouthY = toMouth.dot(batch.up) / (depth * batch.tanHalfView);
        int rows = SCREEN_ROWS;
        int columns = (int) Math.round(rows * batch.aspect);
        int[] pixels = getBlankImage(columns * rows);
        for (int ring = 0; ring < 2; ring++) {
            double growth = (frame - 6 * ring) / 24;
            if (growth <= 0 || growth >= 1) continue;
            double radius = 0.1 + 2.2 * (1 - (1 - growth) * (1 - growth));
            double thickness = 0.05 + 0.08 * growth;
            int edgeColour = withAlpha(WHITE, roundShade((int) (255 * (1 - growth) * (ring == 0 ? 0.75 : 0.5))) / 255.0);
            int bodyColour = withAlpha(WHITE, roundShade((int) (255 * (1 - growth) * (ring == 0 ? 0.4 : 0.25))) / 255.0);
            for (int y = 0; y < rows; y++) {
                double dy = 1 - 2 * (y + 0.5) / rows - mouthY;
                for (int x = 0; x < columns; x++) {
                    double dx = (2 * (x + 0.5) / columns - 1) * batch.aspect - mouthX;
                    double distanceInside = radius - Math.sqrt(dx * dx + dy * dy);
                    if (distanceInside < 0 || distanceInside > thickness) continue;
                    double noise = random((int) ((Math.atan2(dy, dx) / (2 * Math.PI) + 0.5) * 44), 201 + ring);
                    if (noise < 0.22 || distanceInside > thickness * (0.35 + 0.65 * noise)) continue;
                    pixels[y * columns + x] = distanceInside < thickness * 0.3 ? edgeColour : bodyColour;
                }
            }
        }

        batch.drawLayer(false, Math.max(1, depth - scene.bossWidth() * 0.5), columns, rows, pixels);
        double bossHeight = scene.bossHeight();
        for (int i = 0; i < 44; i++) {
            double progress = (frame - 8 * random(i, 211)) / 24;
            if (progress <= 0 || progress >= 1) continue;
            Vec3 direction = batch.directionAt(random(i, 212) * Math.PI * 2);
            double headRadius = bossHeight * (0.25 + 1.1 * progress);
            double tailRadius = Math.max(bossHeight * 0.2, headRadius - bossHeight * (0.12 + 0.3 * progress));
            Vec3 tail = mouth.add(direction.scale(tailRadius)).subtract(toMouth.scale(0.1 + 0.62 * progress));
            Vec3 head = mouth.add(direction.scale(headRadius)).subtract(toMouth.scale(0.1 + 0.72 * progress));
            batch.drawStreak("white", tail, head, 0, argb(WHITE, 0.85 * Math.sin(Math.PI * progress)));
        }
    }

    private static void drawEyeWarp(Batch batch, Scene scene, double frame) {
        double seconds = frame / 60.0;
        double faceDepth = scene.eyePos().subtract(batch.cameraPos).dot(batch.forward);
        if (faceDepth < 0.3) return;

        batch.texelSize = WARP_TEXEL;
        double nearDepth = faceDepth + 0.45;
        double backDepth = faceDepth + WARP_DEPTH;
        var level = Minecraft.getInstance().level;
        for (double depth = faceDepth + 0.3; level != null && depth < backDepth; depth += 0.2) {
            BlockPos pos = BlockPos.containing(batch.cameraPos.add(batch.forward.scale(depth)));
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) continue;
            backDepth = Math.max(nearDepth + 0.6, depth - 0.3);
            break;
        }

        Vec3 topOffset = batch.up.scale(backDepth * batch.tanHalfView * 1.3);
        Vec3 rightEdge = batch.cameraPos.add(batch.forward.scale(backDepth))
                .add(batch.right.scale(backDepth * batch.tanHalfView * 1.3 * batch.aspect * 1.3));
        Vec3 leftEdge = batch.cameraPos.add(batch.forward.scale(backDepth))
                .add(batch.right.scale(-(backDepth * batch.tanHalfView * 1.3 * batch.aspect * 1.3)));
        batch.drawQuad(false, leftEdge, leftEdge.add(topOffset), rightEdge.add(topOffset), rightEdge, 0xFF4A4468);
        batch.drawQuad(false, leftEdge.subtract(topOffset), leftEdge, rightEdge, rightEdge.subtract(topOffset), 0xFF3A3352);
        double span = backDepth - nearDepth;
        double bandLight = 1 - 0.55 * ease((frame - 100) / 40);
        for (int i = 0; i < 30; i++) {
            double depth = nearDepth + 0.3 + (span - 0.3) * random(i, 1);
            double halfHeight = depth * batch.tanHalfView, halfWidth = halfHeight * batch.aspect;
            double length = halfWidth * (1.4 + 1.2 * random(i, 2));
            double x = getPassingX(halfWidth * 1.4, length, seconds * halfWidth * (0.55 + 0.5 * random(i, 4)), random(i, 5));
            double y = (random(i, 6) * 2.4 - 1.2) * halfHeight + Math.sin(seconds * (0.5 + random(i, 7)) + i) * halfHeight * 0.03;
            batch.drawRibbon("band", getFlowingPos(batch, nearDepth, depth, x, y), getFlowingPos(batch, nearDepth, depth, x + length, y),
                    halfHeight * (0.06 + 0.14 * random(i, 3)),
                    argb(WARP_TINTS[i % WARP_TINTS.length], bandLight * (0.55 + 0.35 * random(i, 8))));
        }

        double nearBandLight = fadeIn(frame, 30, 20) * (1 - ease((frame - 105) / 12));
        if (nearBandLight > 0) {
            for (int i = 0; i < 3; i++) {
                double depth = Math.max(0.2, faceDepth * (0.45 + 0.15 * i));
                double halfHeight = depth * batch.tanHalfView, halfWidth = halfHeight * batch.aspect;
                double length = halfWidth * 1.6;
                double x = getPassingX(halfWidth, length, seconds * halfWidth * (0.9 + 0.3 * i), random(i, 21));
                double y = (random(i, 22) - 0.5) * halfHeight * 1.4;
                batch.drawRibbon("band", getWarpPos(batch, depth, x, y), getWarpPos(batch, depth, x + length, y),
                        halfHeight * (0.12 + 0.1 * random(i, 23)), argb(WARP_TINTS[(i * 3) % WARP_TINTS.length], nearBandLight * 0.22));
            }
        }

        double starLight = 1 - ease((frame - 146) / 6);
        for (int i = 0; i < 140; i++) {
            double depth = nearDepth + 0.2 + (span - 0.2) * random(i, 11);
            double halfHeight = depth * batch.tanHalfView, halfWidth = halfHeight * batch.aspect;
            double speed = halfWidth * (0.8 + 1.2 * random(i, 12));
            double length = speed * (0.05 + 0.06 * random(i, 15));
            double x = getPassingX(halfWidth * 1.4, length, seconds * speed, random(i, 13));
            double y = (random(i, 14) * 2.3 - 1.15) * halfHeight;
            double twinkle = starLight * (0.45 + 0.3 * Math.sin(seconds * 9 + i * 1.7));
            batch.drawStreak("white", getFlowingPos(batch, nearDepth, depth, x + length, y), getFlowingPos(batch, nearDepth, depth, x, y),
                    WARP_TEXEL, argb(STAR_COLOURS[i % STAR_COLOURS.length], twinkle));
        }

        for (int i = 0; i < 160; i++) {
            double depth = nearDepth + 0.3 + (span - 0.3) * (0.3 + 0.7 * random(i, 31));
            double halfHeight = depth * batch.tanHalfView, halfWidth = halfHeight * batch.aspect;
            double x = getPassingX(halfWidth * 1.4, 0, seconds * halfWidth * (0.25 + 0.3 * random(i, 32)), random(i, 33));
            double twinkle = starLight * (0.25 + 0.25 * Math.sin(seconds * 7 + i * 2.3));
            batch.drawDot(getFlowingPos(batch, nearDepth, depth, x, (random(i, 34) * 2.3 - 1.15) * halfHeight),
                    argb(STAR_COLOURS[(i + 2) % STAR_COLOURS.length], twinkle));
        }

        for (int i = 0; i < 5; i++) {
            double depth = nearDepth + span * (0.75 + 0.25 * random(i, 41));
            double halfHeight = depth * batch.tanHalfView, halfWidth = halfHeight * batch.aspect;
            double x = getPassingX(halfWidth * 1.6, 0, seconds * halfWidth * 0.15, random(i, 42));
            batch.drawSprite("glow", getFlowingPos(batch, nearDepth, depth, x, (random(i, 43) - 0.5) * halfHeight * 1.6),
                    halfHeight * (0.35 + 0.3 * random(i, 44)), 0, argb(WARP_TINTS[(i * 2 + 1) % WARP_TINTS.length], bandLight * 0.3));
        }
    }

    private static double getPassingX(double edge, double length, double moved, double offset) {
        double fullWidth = edge * 2 + length;
        return edge - (moved + offset * fullWidth) % fullWidth;
    }

    private static Vec3 getFlowingPos(Batch batch, double nearDepth, double depth, double x, double y) {
        return getWarpPos(batch, Math.max(nearDepth, depth + WARP_DEPTH_SLOPE * x), x, y);
    }

    private static Vec3 getWarpPos(Batch batch, double depth, double x, double y) {
        return batch.cameraPos.add(batch.forward.scale(depth)).add(batch.right.scale(x)).add(batch.up.scale(y + WARP_HEIGHT_SLOPE * x));
    }

    private static void drawReveal(Batch batch, Scene scene, double frame) {
        double seconds = (frame - 132) / 60.0;
        double bossHeight = scene.bossHeight(), bossWidth = Math.max(0.6, scene.bossWidth());
        Vec3 bossCentre = scene.bossPos().add(0, bossHeight * 0.5, 0);
        Vec3 toBoss = bossCentre.subtract(batch.cameraPos);
        double distance = toBoss.length();
        if (distance < 1e-3) return;
        Vec3 viewDirection = toBoss.scale(1 / distance);
        double fade = fadeIn(frame, 132, 8) * (1 - ease((frame - 326) / 8));
        batch.texelSize = bossHeight / REVEAL_TEXELS;
        if (frame >= SvRaidIntroClient.BOSS_REVEAL_FRAME - 1 && frame < 333) {
            double backDepth = Math.max(bossWidth, bossHeight) * 0.5;
            double turn = seconds * 0.06;
            for (int k = 0; k < 64; k++) {
                Vec3 direction = batch.directionAt(random(k, 141) * Math.PI * 2 + turn * (0.6 + 0.8 * random(k, 142)));
                double depth = backDepth + bossHeight * 1.2 * random(k, 143);
                double swing = 0.15 + 0.45 * random(k, 144);
                double innerRadius = bossHeight * (0.25 + 0.2 * random(k, 145));
                double outerRadius = bossHeight * (2.2 + 1.8 * random(k, 146));
                double width = bossHeight * (0.012 + 0.03 * random(k, 147));
                double pulse = 0.75 + 0.25 * Math.sin(seconds * (1.2 + 2 * random(k, 148)) + k);
                DoubleFunction<Vec3> pointAt = radius -> bossCentre.add(viewDirection.scale(depth - radius * swing))
                        .add(direction.scale(radius));
                for (int segment = 0; segment < 3; segment++) {
                    int colour = mix(BURST_COLOURS[k % BURST_COLOURS.length], WHITE, 0.55 - 0.25 * segment);
                    batch.drawRibbon("white", pointAt.apply(innerRadius + (outerRadius - innerRadius) * segment / 3.0),
                            pointAt.apply(innerRadius + (outerRadius - innerRadius) * (segment + 1) / 3.0), width * (1 + 1.4 * segment),
                            argb(colour, fade * pulse * (0.42 - 0.08 * segment)));
                }
            }
            for (int k = 0; k < 110; k++) {
                Vec3 direction = batch.directionAt(random(k, 151) * Math.PI * 2 + turn);
                double depth = backDepth + bossHeight * random(k, 152);
                double swing = 0.2 + 0.4 * random(k, 153);
                double progress = (seconds * (0.5 + 0.6 * random(k, 154)) + random(k, 155)) % 1.0;
                double headRadius = bossHeight * (0.3 + 3.2 * progress);
                double tailRadius = Math.max(bossHeight * 0.25, headRadius - bossHeight * (0.25 + 0.5 * progress));
                DoubleFunction<Vec3> pointAt = radius -> bossCentre.add(viewDirection.scale(depth - radius * swing))
                        .add(direction.scale(radius));
                int colour = mix(BURST_COLOURS[(k * 3) % BURST_COLOURS.length], WHITE, 0.3 + 0.4 * random(k, 156));
                batch.drawStreak("white", pointAt.apply(tailRadius), pointAt.apply(headRadius), batch.texelSize,
                        argb(colour, fade * Math.sin(Math.PI * progress) * 0.7));
            }
            Vec3 core = bossCentre.add(viewDirection.scale(backDepth * 0.6));
            batch.drawSprite("glow", core, bossHeight * 0.95, 0, argb(WHITE, fade * 0.55));
            batch.drawSprite("glow", core, bossHeight * 0.55, 0, argb(WHITE, fade * 0.6));
        }

        double farRadius = (distance + bossWidth * 0.6) * batch.tanHalfView * 2.6;
        for (int i = 0; i < 90; i++) {
            double progress = (seconds * (0.7 + 0.8 * random(i, 21)) + random(i, 22)) % 1.0;
            Vec3 direction = batch.directionAt(random(i, 23) * Math.PI * 2);
            Vec3 pos = bossCentre.add(direction.scale(bossHeight * 0.3 + progress * farRadius * 0.9))
                    .subtract(viewDirection.scale(progress * distance * 0.55));
            double length = (0.2 + 0.8 * progress) * bossHeight * (0.5 + random(i, 24));
            int colour = argb(SPARK_COLOURS[i % SPARK_COLOURS.length], fade * Math.sin(Math.PI * progress) * 0.8);
            if (i % 5 == 4) batch.drawSprite("sparkle", pos, bossHeight * (0.04 + 0.06 * random(i, 25)), 0, colour);
            else batch.drawStreak("white", pos.subtract(direction.scale(length)), pos, 0, colour);
        }
    }

    private static void drawFlash(Batch batch, double frame) {
        double opacity = frame < 332 ? frame - 331 : 1 - ease((frame - 336) / 14);
        double halfHeight = 0.25 * batch.tanHalfView * 1.6;
        Vec3 centre = batch.cameraPos.add(batch.forward.scale(0.25));
        double halfWidth = halfHeight * Math.max(2.2, batch.aspect);
        batch.drawStrip(BLENDED_SQUARES, centre.x, centre.y, centre.z, batch.right, -halfWidth, halfWidth, batch.up.scale(-halfHeight),
                batch.up.scale(halfHeight), 0, withAlpha(WHITE, opacity));
    }

    private static void drawShards(Batch batch, Scene scene, double frame) {
        double seconds = (frame - 332) / 60.0;
        Vec3 origin = batch.cameraPos.add(batch.forward.scale(2.9));
        double fade = 1 - ease((frame - 384) / 20);
        for (int i = 0; i < 46; i++) {
            double angle = random(i, 31) * Math.PI * 2;
            double outwardSpeed = 1.4 + 3.6 * random(i, 32);
            double forwardSpeed = 0.4 + 2.2 * random(i, 33);
            Vec3 direction = batch.right.scale(Math.cos(angle)).add(batch.up.scale(Math.sin(angle) * 0.75));
            Vec3 centre = origin.add(direction.scale(random(i, 34) * 0.35 + outwardSpeed * seconds))
                    .subtract(batch.forward.scale(forwardSpeed * seconds));
            if (centre.subtract(batch.cameraPos).dot(batch.forward) < 0.12) continue;
            double size = 0.05 + 0.12 * random(i, 35);
            double spin = (3 + 6 * random(i, 36)) * seconds + random(i, 37) * 6.28;
            Vec3 axis = new Vec3(random(i, 38) - 0.5, random(i, 39) - 0.5, random(i, 40) - 0.5).normalize();
            Vec3 shardRight = rotate(batch.right, axis, spin);
            Vec3 shardUp = rotate(batch.up, axis, spin);
            Vec3[] corners = new Vec3[5];
            for (int k = 0; k < 5; k++) {
                double cornerAngle = k * Math.PI * 2 / 5 + random(i, 41 + k) * 0.9;
                double cornerRadius = size * (0.45 + 0.55 * random(i, 47 + k)) * (k % 2 == 0 ? 1.3 : 0.7);
                corners[k] = centre.add(shardRight.scale(Math.cos(cornerAngle) * cornerRadius * 0.55))
                        .add(shardUp.scale(Math.sin(cornerAngle) * cornerRadius * 2.0));
            }
            double light = fade * (0.6 + 0.4 * Math.abs(Math.sin(spin)));
            for (int k = 1; k < 4; k++) {
                batch.drawQuad(false, corners[0], corners[k], corners[k + 1], corners[k + 1], withAlpha(SHARD_COLOURS[i % 3], 0.55 * fade));
                batch.drawQuad(true, corners[0], corners[k], corners[k + 1], corners[k + 1], argb(WHITE, light * 0.25));
            }
        }

        double dustLight = fadeIn(frame, 340, 6) * (1 - ease((frame - 390) / 14));
        for (int i = 0; i < 4; i++) {
            Vec3 pos = getFloatingPos(batch, 3 + 3 * random(i, 61), (random(i, 62) * 2 - 1) * 2.6, (random(i, 63) * 2 - 1) * 1.5);
            batch.drawSprite("bokeh", pos, 0.14 + 0.16 * random(i, 64), 0,
                    argb(i == 0 ? mix(scene.teraColour(), WHITE, 0.5) : WHITE, dustLight * 0.3));
        }

        for (int i = 0; i < 34; i++) {
            Vec3 pos = getFloatingPos(batch, 2 + 7 * random(i, 71), (random(i, 72) * 2 - 1) * 3.5, (random(i, 73) * 2 - 1) * 2);
            double twinkle = Math.max(0, Math.sin(seconds * (6 + 6 * random(i, 74)) + i));
            batch.drawSprite("sparkle", pos, 0.08 + 0.16 * random(i, 75), 0,
                    argb(i % 3 == 0 ? scene.teraColour() : WHITE, dustLight * twinkle));
        }
    }

    private static Vec3 getFloatingPos(Batch batch, double depth, double x, double y) {
        return batch.cameraPos.add(batch.forward.scale(depth)).add(batch.right.scale(x)).add(batch.up.scale(y));
    }

    private static Vec3 rotate(Vec3 vector, Vec3 axis, double angle) {
        double cos = Math.cos(angle);
        return vector.scale(cos).add(axis.cross(vector).scale(Math.sin(angle))).add(axis.scale(axis.dot(vector) * (1 - cos)));
    }

    private static void drawCrown(Batch batch, Scene scene, double frame, double strength) {
        double bossHeight = scene.bossHeight();
        Vec3 crownPos = scene.bossPos().add(0, bossHeight * 0.95, 0);
        double seconds = frame / 60.0;
        double breathe = 0.9 + 0.1 * Math.sin(seconds * 3.1);
        batch.drawSprite("glow", crownPos, bossHeight * 0.2 * breathe, 0, argb(scene.teraColour(), 0.4 * strength));
        batch.drawSprite("glow", crownPos, bossHeight * 0.08, 0, argb(WHITE, 0.6 * strength));
        batch.drawSprite("flare", crownPos, bossHeight * 0.3 * breathe, Math.sin(seconds * 0.7) * 0.15, argb(WHITE, 0.6 * strength));
        for (int i = 0; i < 10; i++) {
            double angle = random(i, 81) * Math.PI * 2;
            double radius = scene.bossWidth() * (0.35 + 0.5 * random(i, 82));
            Vec3 pos = scene.bossPos().add(Math.cos(angle) * radius, bossHeight * (0.1 + random(i, 83)), Math.sin(angle) * radius);
            double twinkle = Math.max(0, Math.sin(seconds * (2.5 + 3 * random(i, 84)) + i * 2.1));
            batch.drawSprite("sparkle", pos, bossHeight * (0.05 + 0.05 * random(i, 85)), 0,
                    argb(i % 2 == 0 ? scene.teraColour() : WHITE, twinkle * strength));
        }
    }

    private static void drawSpeedLines(Batch batch, double frame, double start, double fadeInFrames, double fadeOutStart, double end) {
        double fade = fadeIn(frame, start, fadeInFrames) * (1 - ease((frame - fadeOutStart) / (end - fadeOutStart)));
        int seed = (int) (frame / 2) * 64;
        double depth = 2.6;
        Vec3 centre = batch.cameraPos.add(batch.forward.scale(depth));
        double halfH = depth * batch.tanHalfView;
        double halfWidth = halfH * batch.realAspect;
        double halfDiagonal = Math.hypot(halfH, halfWidth);
        for (int i = seed; i < seed + 48; i++) {
            double angle = random(i, 111) * Math.PI * 2;
            Vec3 direction = batch.directionAt(angle);
            double edgeDistance = Math.min(Math.abs(halfWidth / Math.max(1e-4, Math.abs(Math.cos(angle)))),
                    Math.abs(halfH / Math.max(1e-4, Math.abs(Math.sin(angle)))));
            batch.drawStreak("speed", centre.add(direction.scale(Math.min(halfDiagonal * 1.1, edgeDistance * 1.08))),
                    centre.add(direction.scale(edgeDistance * (0.55 + 0.35 * random(i, 112)))), halfH * (0.006 + 0.01 * random(i, 113)),
                    argb(WHITE, fade * (0.5 + 0.5 * random(i, 114))));
        }
    }

    static final class CheerLight {
        static final int STEPS = 512;
        static final double[] GLOW_LEVELS = new double[STEPS + 1];
        final int columns;
        final int rows;
        final double pixelsPerBlock;
        final double centreX, centreY;
        final double[] pixels;

        CheerLight(int buffer, int columns, int rows, double pixelsPerBlock, double centreX, double centreY) {
            this.columns = columns;
            this.rows = rows;
            this.pixelsPerBlock = pixelsPerBlock;
            this.centreX = centreX;
            this.centreY = centreY;
            if (LIGHT_BUFFERS[buffer].length < columns * rows * 3) LIGHT_BUFFERS[buffer] = new double[columns * rows * 3];
            else Arrays.fill(LIGHT_BUFFERS[buffer], 0, columns * rows * 3, 0);
            pixels = LIGHT_BUFFERS[buffer];
        }

        void addPixel(int x, int y, int rgb, double strength) {
            if (x < 0 || y < 0 || x >= columns || y >= rows || strength <= 0) return;
            int index = (y * columns + x) * 3;
            pixels[index] += (rgb >> 16 & 255) / 255.0 * strength;
            pixels[index + 1] += (rgb >> 8 & 255) / 255.0 * strength;
            pixels[index + 2] += (rgb & 255) / 255.0 * strength;
        }

        void addDot(double x, double y, int rgb, double strength) {
            addPixel((int) Math.floor(centreX + x * pixelsPerBlock), (int) Math.floor(centreY - y * pixelsPerBlock), rgb, strength);
        }

        double getDistance(int x, int y) { return Math.hypot(x + 0.5 - centreX, y + 0.5 - centreY); }

        double getDistanceSquared(int x, int y) {
            return (x + 0.5 - centreX) * (x + 0.5 - centreX) + (y + 0.5 - centreY) * (y + 0.5 - centreY);
        }

        int getFirstPixel(double centre, double radius) {
            return Math.max(0, (int) (centre - radius * pixelsPerBlock) - 1);
        }

        int getLastPixel(double centre, double radius, int limit) {
            return Math.min(limit, (int) (centre + radius * pixelsPerBlock) + 2);
        }

        void addGlow(double radius, int rgb, double strength) {
            if (strength <= 0.01) return;
            // Paints a round glow in 16 shades. Most pixels are clearly one shade, only the ones in between need the exact maths
            for (int i = 0; i <= STEPS; i++) GLOW_LEVELS[i] = getGlow(Math.sqrt(i / (double) STEPS), strength);
            double scale = STEPS / (radius * pixelsPerBlock * (radius * pixelsPerBlock));
            for (int y = getFirstPixel(centreY, radius); y < getLastPixel(centreY, radius, rows); y++) {
                for (int x = getFirstPixel(centreX, radius); x < getLastPixel(centreX, radius, columns); x++) {
                    int i = (int) (getDistanceSquared(x, y) * scale);
                    if (i >= STEPS) continue;
                    boolean needsExact = i == 0 || i + 2 > STEPS || GLOW_LEVELS[i - 1] != GLOW_LEVELS[i + 2];
                    addPixel(x, y, rgb, needsExact ? getGlow(getDistance(x, y) / (radius * pixelsPerBlock), strength) : GLOW_LEVELS[i]);
                }
            }
        }

        private static double getGlow(double distance, double strength) {
            if (distance < 1) return Math.round(Math.min(0.8, Math.pow(1 - distance, 1.25) * strength * 1.3) * 16) / 16.0;
            return 0;
        }

        void addRing(double radius, double core, double soft, int pale, int rgb, double strength) {
            if (strength <= 0.01) return;
            double outerRadius = radius + core + soft;
            double innerPixels = Math.max(0, (radius - core - soft) * pixelsPerBlock - 1);
            for (int y = getFirstPixel(centreY, outerRadius); y < getLastPixel(centreY, outerRadius, rows); y++) {
                for (int x = getFirstPixel(centreX, outerRadius); x < getLastPixel(centreX, outerRadius, columns); x++) {
                    if (getDistanceSquared(x, y) < innerPixels * innerPixels) continue;
                    double distance = Math.abs(getDistance(x, y) / pixelsPerBlock - radius) - core;
                    if (distance >= soft) continue;
                    double falloff = 1 - distance / soft;
                    if (distance < 0) addPixel(x, y, WHITE, strength);
                    else addPixel(x, y, rgb, Math.round(falloff * strength * 8) / 8.0);
                    if (distance >= 0 && falloff > 0.75) addPixel(x, y, pale, strength * 0.3);
                }
            }
        }

        void addRay(double angle, double innerRadius, double outerRadius, double thickness, double strength, int... colours) {
            if (strength <= 0.02 || outerRadius <= innerRadius) return;

            double cos = Math.cos(angle), sin = -Math.sin(angle);
            double length = (outerRadius - innerRadius) * pixelsPerBlock;
            boolean isFlat = Math.abs(cos) >= Math.abs(sin);
            int steps = Math.max(1, (int) Math.round(length * Math.max(Math.abs(cos), Math.abs(sin))));
            for (int i = 0; i <= steps; i++) {
                double progress = (i + 0.5) / (steps + 1);
                double radius = innerRadius * pixelsPerBlock + length * progress;
                double taper = progress < 0.35 ? progress / 0.35 : (1 - progress) / 0.65;
                int x = (int) Math.floor(centreX + cos * radius);
                int y = (int) Math.floor(centreY + sin * radius);
                int width = Math.max(1, (int) Math.round(thickness * taper));
                int rgb = colours[Math.min(colours.length - 1, (int) (progress * colours.length))];
                for (int j = -(width / 2); j < width - width / 2; j++) {
                    int pixelX = isFlat ? x : x + j;
                    int pixelY = isFlat ? y + j : y;
                    addPixel(pixelX, pixelY, rgb, strength * (0.45 + 0.55 * taper));
                }
            }
        }

        void addStar(double starX, double starY, int size, int rgb, double strength) {
            if (strength <= 0.05) return;
            int x = (int) Math.floor(centreX + starX * pixelsPerBlock);
            int y = (int) Math.floor(centreY - starY * pixelsPerBlock);
            addPixel(x, y, WHITE, strength);
            for (int i = 1; i <= size; i++) {
                double fade = strength * (1 - (i - 1.0) / size);
                for (int offset = -i; offset <= i; offset += 2 * i) {
                    addPixel(x + offset, y, rgb, fade);
                    addPixel(x, y + offset, rgb, fade);
                }
            }
            if (size >= 3) {
                for (int corner = 0; corner < 4; corner++) {
                    addPixel(x + (corner & 1) * 2 - 1, y + (corner & 2) - 1, rgb, strength * 0.6);
                }
            }
        }

        int[] toImage() {
            int[] image = getBlankImage(columns * rows);
            for (int i = 0; i < columns * rows; i++) {
                if (pixels[i * 3] + pixels[i * 3 + 1] + pixels[i * 3 + 2] == 0) continue;
                int colour = toShade(pixels[i * 3]) << 16 | toShade(pixels[i * 3 + 1]) << 8 | toShade(pixels[i * 3 + 2]);
                if (colour != 0) image[i] = 0xFF000000 | colour;
            }
            return image;
        }

        private static int toShade(double light) {
            return roundShade((int) Math.round(Math.min(1, light) * 255));
        }
    }
}
