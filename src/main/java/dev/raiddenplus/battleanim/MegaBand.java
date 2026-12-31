package dev.raiddenplus.battleanim;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class MegaBand {
    static final float STONE_Y = 8f;
    private static final ResourceLocation BAND = ResourceLocation.fromNamespaceAndPath("mega_showdown",
            "textures/item/mega_bracelet_3d.png");
    private static final ResourceLocation STONE = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/item/keystone_base.png");
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ResourceLocation SPARKLE = RaidDenPlus.id("textures/effect/sparkle.png");
    private static Boolean hasTextures;

    static void drawBand(PoseStack poseStack, MultiBufferSource buffers, int light, ModelPart arm, boolean slim, boolean left,
            float ageInTicks, float sparkle) {
        float inside = 1.5f;
        float outside = slim ? 2.5f : 3.5f;
        float x0 = left ? -inside : -outside;
        float x1 = left ? outside : inside;
        float y0 = 7f;
        float y1 = 9f;
        float z0 = -2.5f;
        float z1 = 2.5f;
        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        poseStack.scale(1 / 16f, 1 / 16f, 1 / 16f);
        ResourceLocation texture = WHITE;
        int colour = 0xFFD6E2E4;
        if (hasTextures()) {
            texture = BAND;
            colour = -1;
        }

        Quads band = new Quads(poseStack.last(), buffers, texture, colour, light);
        float[] side = {0, 8, 16, 8};
        float[] end = {0, 0, 16, 8};
        float[] cap = {16, 0, 16, 16};
        band.add(side, 0, 0, -1, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        band.add(side, 0, 0, 1, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
        band.add(end, -1, 0, 0, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
        band.add(end, 1, 0, 0, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        band.add(cap, 0, -1, 0, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0);
        band.add(cap, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        poseStack.pushPose();
        poseStack.translate((x0 + x1) / 2, 0f, 0f);
        poseStack.mulPose(Axis.YP.rotationDegrees(left ? 90f : -90f));
        drawStone(poseStack, buffers, light, (x1 - x0) / 2);
        drawSparkle(poseStack, buffers, (x1 - x0) / 2 + 0.8f, ageInTicks, sparkle);
        poseStack.popPose();
        poseStack.popPose();
    }

    private static void drawStone(PoseStack poseStack, MultiBufferSource buffers, int light, float inner) {
        float halfSize = 0.75f;
        float y0 = STONE_Y - halfSize;
        float y1 = STONE_Y + halfSize;
        float outer = inner + 0.5f;
        float face = outer - 0.01f;
        ResourceLocation texture = WHITE;
        int colour = 0xFF78BEF0;
        if (hasTextures()) {
            texture = STONE;
            colour = -1;
        }
        Quads stone = new Quads(poseStack.last(), buffers, texture, colour, light);
        stone.add(new float[]{4, 4, 8, 8}, 0, 0, 1, -halfSize, y1, face, halfSize, y1, face, halfSize, y0, face, -halfSize, y0, face);
        stone.add(new float[]{4, 0, 8, 4}, 0, -1, 0, halfSize, y0, inner, -halfSize, y0, inner, -halfSize, y0, outer, halfSize, y0, outer);
        stone.add(new float[]{4, 12, 8, 4}, 0, 1, 0, -halfSize, y1, inner, halfSize, y1, inner, halfSize, y1, outer, -halfSize, y1, outer);
        stone.add(new float[]{0, 4, 4, 8}, -1, 0, 0, -halfSize, y0, inner, -halfSize, y1, inner, -halfSize, y1, outer, -halfSize,
                y0, outer);
        stone.add(new float[]{12, 4, 4, 8}, 1, 0, 0, halfSize, y1, inner, halfSize, y0, inner, halfSize, y0, outer, halfSize, y1, outer);
    }

    private record Quads(PoseStack.Pose pose, VertexConsumer consumer, int colour, int light) {
        Quads(PoseStack.Pose pose, MultiBufferSource buffers, ResourceLocation texture, int colour, int light) {
            this(pose, buffers.getBuffer(RenderType.entityCutout(texture)), colour, light);
        }

        void add(float[] textureBox, float nx, float ny, float nz, float... corners) {
            Vector3f normal = pose.transformNormal(nx, ny, nz, new Vector3f());
            for (int i = 0; i < 4; i++) {
                Vector3f pos = pose.pose().transformPosition(corners[3 * i], corners[3 * i + 1], corners[3 * i + 2], new Vector3f());
                float u = (textureBox[0] + (i == 1 || i == 2 ? textureBox[2] : 0)) / 32f;
                float v = (textureBox[1] + (i > 1 ? textureBox[3] : 0)) / 32f;
                consumer.addVertex(pos.x, pos.y, pos.z, colour, u, v, OverlayTexture.NO_OVERLAY, light, normal.x, normal.y, normal.z);
            }
        }
    }

    static void drawSparkle(PoseStack poseStack, MultiBufferSource buffers, ModelPart arm, boolean slim, boolean left, float ageInTicks,
            float strength) {
        poseStack.pushPose();
        float slimOffset = 0f;
        if (slim) slimOffset = (left ? -0.5f : 0.5f) / 16f;
        poseStack.translate(slimOffset, 0f, 0f);
        arm.translateAndRotate(poseStack);
        poseStack.scale(1 / 16f, 1 / 16f, 1 / 16f);
        poseStack.mulPose(Axis.YP.rotationDegrees(left ? 90f : -90f));
        drawSparkle(poseStack, buffers, 4.3f, ageInTicks, strength);
        poseStack.popPose();
    }

    private static void drawSparkle(PoseStack poseStack, MultiBufferSource buffers, float z, float ageInTicks, float strength) {
        if (strength <= 0.02f) return;

        float pulse = 0.7f + 0.3f * Mth.sin(ageInTicks * 0.35f) * Mth.sin(ageInTicks * 0.17f);
        int alpha = Math.round(255 * Mth.clamp(Math.min(1f, strength) * (0.6f + 0.4f * pulse), 0f, 1f));
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = buffers.getBuffer(RenderType.text(SPARKLE));
        Vector3f middle = pose.pose().transformPosition(0, STONE_Y, z, new Vector3f());
        float radius = 3f * (0.85f + 0.15f * pulse) * pose.pose().transformDirection(1, 0, 0, new Vector3f()).length();
        Quaternionf camera = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        for (int i : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) {
            int u = i / 2;
            int v = i == 1 || i == 2 ? 1 : 0;
            float cornerX = u == 0 ? -radius : radius;
            float cornerY = v == 0 ? -radius : radius;
            Vector3f pos = camera.transform(new Vector3f(cornerX, cornerY, 0)).add(middle);
            consumer.addVertex(pos.x, pos.y, pos.z).setColor(alpha << 24 | 0xFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
        }
    }

    private static boolean hasTextures() {
        if (hasTextures == null) {
            var resources = Minecraft.getInstance().getResourceManager();
            hasTextures = resources.getResource(BAND).isPresent() && resources.getResource(STONE).isPresent();
            if (!hasTextures) {
                RaidDenPlus.LOGGER.warn("Mega Showdown's bracelet textures are missing, so the Mega Bracelet is drawn in plain colours");
            }
        }
        return hasTextures;
    }
}
