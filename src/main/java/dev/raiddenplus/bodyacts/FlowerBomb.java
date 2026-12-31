package dev.raiddenplus.bodyacts;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;

public final class FlowerBomb {
    private static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/flower_bomb/flower_bomb.png");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 15));
    private static final int PETALS = 6;

    private static PropSide[] bodySides = {};
    private static PropSide[] petalSides = {};

    private FlowerBomb() {}

    static void load(ResourceManager resources) {
        bodySides = petalSides = new PropSide[0];
        try {
            bodySides = PropSide.read(resources, "flower_bomb/body.geo.json");
            petalSides = PropSide.read(resources, "flower_bomb/petal.geo.json");
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the bomb Flower Trick drops, it goes without one", e);
        }
    }

    public static void draw(Vec3 pos, double size, double time, double age, double fallProgress, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || petalSides.length == 0) return;

        double closed = 1 - Mth.clamp(age / 0.22, 0, 1);
        float petalAngle = (float) Mth.lerp(fallProgress, Mth.lerp(closed * closed, 10, 82), 44);
        int worldLight = LevelRenderer.getLightColor(mc.level, BlockPos.containing(pos));
        int light = LightTexture.pack(Math.max(12, LightTexture.block(worldLight)), LightTexture.sky(worldLight));
        PoseStack poseStack = new PoseStack();
        poseStack.translate(pos.x - camera.x, pos.y - camera.y, pos.z - camera.z);
        poseStack.mulPose(Axis.YP.rotationDegrees((float) (time * 40)));
        poseStack.mulPose(Axis.ZP.rotationDegrees((float) Mth.lerp(fallProgress, 24, 14)));
        poseStack.mulPose(Axis.YP.rotationDegrees((float) (time * 110)));
        poseStack.scale((float) -size, (float) -size, (float) size);
        VertexConsumer consumer = BUFFERS.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PropSide.draw(bodySides, poseStack.last(), consumer, light, OverlayTexture.NO_OVERLAY, -1);
        for (int i = 0; i < PETALS; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(360f * i / PETALS));
            poseStack.translate(0, -4 / 16f, 1 / 16f);
            poseStack.mulPose(Axis.XP.rotationDegrees(petalAngle));
            PropSide.draw(petalSides, poseStack.last(), consumer, light, OverlayTexture.NO_OVERLAY, -1);
            poseStack.popPose();
        }
        BUFFERS.endBatch();
    }
}
