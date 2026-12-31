package dev.raiddenplus.megaden;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;

import java.util.function.Function;

public final class RedDistortionRenderer {
    private static final float PIXEL = 1 / 16f;
    private static final float WALL = -0.48f; // In front of the wall so they don't flicker
    private static final int HOLE_SIZE = 14;
    private static final float CLEARED_ALPHA = 0.4f;
    private static final int SPARKS = 8;
    private static final float[] NO_TINT = {1, 1, 1};
    private static final float[] RING_COLOUR = {1, 0.28f, 0.32f};
    private static final float[] WAVE_COLOUR = {1, 0.35f, 0.35f};
    private static final float[][] OUTLINE_COLOURS = {{1, 0.1f, 0.15f}, {1, 0.1f, 0.05f}, {1, 0.2f, 0.3f}};
    private static final float[][] SPARK_COLOURS = {{1, 0.35f, 0.35f}, {1, 0.1f, 0.1f}, {1, 0.3f, 0.2f}, {1, 0.7f, 0.65f}, {1, 0.45f, 0.5f},
            {0.75f, 0.05f, 0.08f}};

    private static final Sheet HOLE = new Sheet("hole", 768, 1104, 48);
    private static final Sheet HOLE_GLOW = new Sheet("hole_glow", 768, 1104, 48);
    private static final Sheet POINT = new Sheet("point", 1152, 1104, 48);
    private static final Sheet OUTLINE = new Sheet("rgb", 448, 672, 56);
    private static final Sheet WAVE = new Sheet("wave", 1024, 64, 64);
    private static final Sheet RING = new Sheet("gate", 320, 960, 80);
    private static final Sheet WHITE = new Sheet("white", 4, 4, 4);

    private static final Function<ResourceLocation, RenderType> DARK_TYPE = Util.memoize(texture ->
            createType("red_distortion_dark", RenderStateShard.TRANSLUCENT_TRANSPARENCY, texture));
    private static final Function<ResourceLocation, RenderType> LIGHT_TYPE = Util.memoize(texture ->
            createType("red_distortion_light", RenderStateShard.LIGHTNING_TRANSPARENCY, texture));

    // A texture with all the frames of an animation. The columns are the frames and the rows are sizes
    private record Sheet(ResourceLocation texture, int width, int height, int cell) {
        Sheet(String name, int width, int height, int cell) {
            this(RaidDenPlus.id("textures/effect/red_distortion/" + name + ".png"), width, height, cell);
        }
    }

    private record Canvas(Matrix4f pose, MultiBufferSource buffers) {
        void drawCell(Sheet sheet, int column, int row, int x, int y, float z, float[] colour, float alpha) {
            float u = (float) column * sheet.cell / sheet.width;
            float v = (float) row * sheet.cell / sheet.height;
            drawQuad(sheet, x - sheet.cell / 2f, y - sheet.cell / 2f, sheet.cell, z, u, v, colour, alpha);
        }

        void drawQuad(Sheet sheet, float x, float y, int size, float z, float u, float v, float[] colour, float alpha) {
            if (alpha <= 0.004f) return;
            VertexConsumer buffer = buffers.getBuffer((sheet == HOLE ? DARK_TYPE : LIGHT_TYPE).apply(sheet.texture));
            float u2 = u + (float) sheet.cell / sheet.width;
            float v2 = v + (float) sheet.cell / sheet.height;
            float right = (x + size) * PIXEL;
            float top = (y + size) * PIXEL;
            buffer.addVertex(pose, x * PIXEL, y * PIXEL, z).setUv(u, v2).setColor(colour[0], colour[1], colour[2], alpha);
            buffer.addVertex(pose, right, y * PIXEL, z).setUv(u2, v2).setColor(colour[0], colour[1], colour[2], alpha);
            buffer.addVertex(pose, right, top, z).setUv(u2, v).setColor(colour[0], colour[1], colour[2], alpha);
            buffer.addVertex(pose, x * PIXEL, top, z).setUv(u, v).setColor(colour[0], colour[1], colour[2], alpha);
        }
    }

    private RedDistortionRenderer() {}

    private static RenderType createType(String name, RenderStateShard.TransparencyStateShard blending, ResourceLocation texture) {
        return RenderType.create(RaidDenPlus.NAMESPACE + "_" + name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536,
                false, true, RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTransparencyState(blending)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    public static boolean draw(BlockEntity crystal, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        RedDistortions.Distortion distortion = RedDistortions.get(crystal);
        if (distortion == null || crystal.getLevel() == null) return false;
        boolean isOpen = crystal.getBlockState().getValue(RaidCrystalBlock.ACTIVE) && !SvRaidHudClient.isCleared(crystal.getBlockPos());
        long gameTime = crystal.getLevel().getGameTime();
        float age = Math.max(0, gameTime - distortion.openedAt()) + partialTick;
        float time = gameTime % 24000 + partialTick;

        pose.pushPose();
        pose.translate(0, 0.5f, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-distortion.facing().toYRot()));
        pose.translate(0, 0, WALL);
        draw(new Canvas(pose.last().pose(), buffers), age, time, isOpen ? 1 : CLEARED_ALPHA, crystal.getBlockPos().hashCode());
        pose.popPose();
        return true;
    }

    private static void draw(Canvas canvas, float age, float time, float alpha, int seed) {
        float opening = age * 1.5f;
        int size = roundToEven(HOLE_SIZE * Mth.clampedLerp(0.3f, 1, opening / 25));
        int row = size / 2 - 1;
        int radius = size / 2;
        canvas.drawCell(HOLE, getFrame(time, 30, 16), row, 0, 0, 0, NO_TINT, alpha);
        float outlineAlpha = 0.3f * Mth.clamp(opening / 60, 0, 1) * alpha;
        for (int i = 0; i < OUTLINE_COLOURS.length; i++) {
            float angle = time * 0.05f + i * Mth.TWO_PI / 3;
            canvas.drawCell(OUTLINE, Math.floorMod((int) (time / 4) + i * 3, 8), Math.max(0, Math.round((size - 6) / 4f)),
                    Math.round(Mth.cos(angle)), Math.round(Mth.sin(angle)), 0.01f, OUTLINE_COLOURS[i], outlineAlpha);
        }
        canvas.drawCell(HOLE_GLOW, getFrame(time, 30, 16), row, 0, 0, 0.015f, NO_TINT, alpha);
        int ringSize = Math.max(2, radius % 2 == 1 ? radius + 1 : radius + 2);
        canvas.drawCell(RING, getFrame(time, 6, 4), ringSize / 2 - 1, 0, 0, 0.02f, RING_COLOUR,
                0.85f * Mth.clamp(opening / 30, 0, 1) * alpha);
        canvas.drawCell(POINT, getFrame(time, 5, 24), row, 0, 0, 0.03f, NO_TINT, alpha);

        if (opening >= 50 && opening < 110) {
            float progress = (opening - 50) / 60;
            int waveSize = Mth.clamp(roundToEven(2 + 30 * progress), 2, 32);
            canvas.drawCell(WAVE, waveSize / 2 - 1, 0, 0, 0, 0.02f, WAVE_COLOUR, 0.6f * (1 - progress) * alpha);
        }
        if (alpha == 1) drawSparks(canvas, age, Math.max(radius + 3, 8), seed, Mth.clamp((opening - 50) / 20, 0, 1));
    }

    private static void drawSparks(Canvas canvas, float age, float radius, int seed, float alpha) {
        for (int i = 0; i < SPARKS; i++) {
            float life = 20 + 50 * getRandom(seed, i, 1, 0);
            float shiftedAge = age + getRandom(seed, i, 2, 0) * life;
            int round = Mth.floor(shiftedAge / life);
            float progress = shiftedAge / life - round;
            float strength = progress < 0.2f ? progress / 0.2f : (1 - progress) / 0.8f;
            if (strength < 0.3f) continue;
            float angle = getRandom(seed, i, round, 3) * Mth.TWO_PI;
            float reach = i % 3 == 0 ? radius + 12 : radius;
            float distance = Mth.sqrt(getRandom(seed, i, round, 4)) * reach * (1 + 0.35f * progress);
            float[] colour = SPARK_COLOURS[(int) (getRandom(seed, i, round, 5) * SPARK_COLOURS.length)];
            int size = 1;
            if (i % 4 == 0 && strength > 0.45f) size = i == 0 ? 3 : 2;
            canvas.drawQuad(WHITE, Math.round(Mth.cos(angle) * distance) - size / 2, Math.round(Mth.sin(angle) * distance) - size / 2, size,
                    0.025f, 0, 0, colour, alpha);
        }
    }

    private static int getFrame(float time, int ticksPerFrame, int frames) {
        return (int) (time / ticksPerFrame) % frames;
    }

    private static int roundToEven(float value) { return Math.round(value / 2) * 2; }

    // Same result every frame so the sparks don't jump around
    private static float getRandom(int seed, int spark, int round, int salt) {
        int mixed = Mth.murmurHash3Mixer(Mth.murmurHash3Mixer(seed * 31 + spark) * 31 + round);
        return (Mth.murmurHash3Mixer(mixed * 31 + salt) & 0xFFFFFF) / (float) 0x1000000;
    }
}
