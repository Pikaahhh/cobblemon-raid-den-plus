package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

public final class FireWheel {
    private static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/koraidon/fire_wheel.png");
    private static final float WHEEL_SIZE = 56;
    private static final float RIM_RADIUS = 20;
    private static final float HUB_RADIUS = 6;
    private static final float WHEEL_WIDTH = 18;
    private static final int SPIN_FRAMES = 4;
    private static final int RIM_PIECES = 16;
    private static final int GLOW_STEPS = 4;

    private static String file = "";
    private static String clipName = "";
    private static float[] hubPos = {};
    private static float[][] frames = {};

    private FireWheel() {}

    static void load(ResourceManager resources) {
        frames = new float[0][];
        ClipData.load(resources, "koraidon/fire_wheel.json", "Couldn't read Koraidon's wheel of fire, it curls up without one", json -> {
            file = json.get("file").getAsString();
            clipName = json.get("act").getAsString();
            hubPos = ClipData.toFloats(json.getAsJsonArray("hub"));
            frames = ClipData.toRows(json.getAsJsonArray("frames"));
        });
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack poseStack, int light, int overlay, int colour) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (frames.length < 2 || buffers == null || colour >>> 24 < 255 || !(ClipData.getPlayingClip(state) instanceof BodyClip clip)
                || !clip.isClip(file, clipName) || !(state.getEntity() instanceof PokemonEntity entity)) {
            return;
        }

        float[] row = ClipData.getRowAt(frames, clip.frame);
        int glowStep = Math.round(row[1] * clip.shownStrength * GLOW_STEPS);
        if (glowStep > 0) {
            ClipData.renderGlow(model, context, poseStack, ClipData.getTexture(entity, state), overlay,
                    80 * glowStep / GLOW_STEPS << 24 | 0xFF6E46);
        }

        if (row[0] <= 0.03f) return;
        float pixelScale = row[0] / (entity.getPokemon().getForm().getBaseScale() * 16);
        int frame = (int) Mth.clamp(clip.frame, 0, frames.length - 1);
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        poseStack.pushPose();
        poseStack.translate(hubPos[0] / 16, hubPos[1] / 16, hubPos[2] / 16);
        poseStack.scale(pixelScale, pixelScale, pixelScale);
        renderWheel(frame, poseStack.last(), consumer, overlay);
        poseStack.popPose();
    }

    private static void renderWheel(int frame, PoseStack.Pose pose, VertexConsumer consumer, int overlay) {
        float halfSize = WHEEL_SIZE / 2;
        float u = frame % SPIN_FRAMES * WHEEL_SIZE;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * WHEEL_WIDTH / 2;
            addVertex(consumer, pose, x, -halfSize, halfSize, u, 0, overlay);
            addVertex(consumer, pose, x, -halfSize, -halfSize, u + WHEEL_SIZE, 0, overlay);
            addVertex(consumer, pose, x, halfSize, -halfSize, u + WHEEL_SIZE, WHEEL_SIZE, overlay);
            addVertex(consumer, pose, x, halfSize, halfSize, u, WHEEL_SIZE, overlay);
        }

        for (int ring = 0; ring < 2; ring++) {
            float radius = ring == 0 ? RIM_RADIUS : HUB_RADIUS;
            float v = WHEEL_SIZE + ring * WHEEL_WIDTH;
            for (int piece = 0; piece < RIM_PIECES; piece++) {
                float startAngle = Mth.TWO_PI * piece / RIM_PIECES;
                float endAngle = Mth.TWO_PI * (piece + 1) / RIM_PIECES;
                float u0 = Math.floorMod(piece - frame, RIM_PIECES) * 8;
                addVertex(consumer, pose, -WHEEL_WIDTH / 2, -radius * Mth.cos(startAngle), -radius * Mth.sin(startAngle), u0, v, overlay);
                addVertex(consumer, pose, WHEEL_WIDTH / 2, -radius * Mth.cos(startAngle), -radius * Mth.sin(startAngle), u0,
                        v + WHEEL_WIDTH, overlay);
                addVertex(consumer, pose, WHEEL_WIDTH / 2, -radius * Mth.cos(endAngle), -radius * Mth.sin(endAngle), u0 + 8,
                        v + WHEEL_WIDTH, overlay);
                addVertex(consumer, pose, -WHEEL_WIDTH / 2, -radius * Mth.cos(endAngle), -radius * Mth.sin(endAngle), u0 + 8, v, overlay);
            }
        }
    }

    private static void addVertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int overlay) {
        consumer.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u / 256, v / 128).setOverlay(overlay)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, -1, 0);
    }
}
