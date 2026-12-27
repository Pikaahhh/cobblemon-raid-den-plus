package dev.raiddenplus.bodyacts;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;

/** Draws the flower bomb that Flower Trick drops. */
public final class FlowerBomb {
    private static final ResourceLocation BODY = RaidDenPlus.id("flower_bomb/body.geo.json");
    private static final ResourceLocation PETAL = RaidDenPlus.id("flower_bomb/petal.geo.json");
    private static final ResourceLocation PICTURE = RaidDenPlus.id("textures/flower_bomb/flower_bomb.png");
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 15));
    private static final int PETALS = 6;
    private static final float TOP = 4 / 16f;
    private static final float OUT = 1 / 16f;
    private static final double SHUT = 82;
    private static final double OPEN = 10;
    private static final double STREAMS = 44;
    private static final double OPENS = 0.22;
    private static final double TIPS = 24;
    private static final double TIPS_FALLING = 14;
    private static final double ROUND = 40;
    private static final double TURNS = 110;
    private static final int LAMP = 12;

    private static Cudgel.Face[] body = {};
    private static Cudgel.Face[] petal = {};

    private FlowerBomb() {
    }

    static void load(ResourceManager resources) {
        body = petal = new Cudgel.Face[0];
        try {
            body = Cudgel.shape(resources, BODY);
            petal = Cudgel.shape(resources, PETAL);
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Couldn't read the bomb Flower Trick drops, it goes without one", ex);
        }
    }

    public static void draw(Vec3 at, double size, double t, double age, double falls, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || petal.length == 0) return;
        double shut = 1 - Mth.clamp(age / OPENS, 0, 1);
        float lifts = (float) Mth.lerp(falls, Mth.lerp(shut * shut, OPEN, SHUT), STREAMS);
        float s = (float) size;
        int world = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at));
        int light = LightTexture.pack(Math.max(LAMP, LightTexture.block(world)), LightTexture.sky(world));
        PoseStack stack = new PoseStack();
        stack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        stack.mulPose(Axis.YP.rotationDegrees((float) (t * ROUND)));
        stack.mulPose(Axis.ZP.rotationDegrees((float) Mth.lerp(falls, TIPS, TIPS_FALLING)));
        stack.mulPose(Axis.YP.rotationDegrees((float) (t * TURNS)));
        stack.scale(-s, -s, s);
        VertexConsumer out = BUFFERS.getBuffer(RenderType.entityCutoutNoCull(PICTURE));
        faces(body, stack.last(), out, light);
        for (int i = 0; i < PETALS; i++) {
            stack.pushPose();
            stack.mulPose(Axis.YP.rotationDegrees(360f * i / PETALS));
            stack.translate(0, -TOP, OUT);
            stack.mulPose(Axis.XP.rotationDegrees(lifts));
            faces(petal, stack.last(), out, light);
            stack.popPose();
        }
        BUFFERS.endBatch();
    }

    private static void faces(Cudgel.Face[] faces, PoseStack.Pose pose, VertexConsumer out, int light) {
        for (Cudgel.Face f : faces) {
            for (int c = 0; c < 4; c++) {
                out.addVertex(pose, f.corners()[3 * c], f.corners()[3 * c + 1], f.corners()[3 * c + 2])
                        .setColor(-1)
                        .setUv(f.uv()[2 * c], f.uv()[2 * c + 1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(pose, f.normal().x, f.normal().y, f.normal().z);
            }
        }
    }
}
