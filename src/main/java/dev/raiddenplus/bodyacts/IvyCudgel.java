package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

public final class IvyCudgel {
    private static final float LIGHT_FRAMES = 7;
    private static final float LIGHT_WIDTH = 12;

    // Where Ogerpon's cudgel is each frame. 3 for position, 4 for rotation, 1 for size, 3 for how far Ogerpon has jumped
    private record Held(String clipName, String bone, float[][] frames, float[][][] trails) {}

    private static final Map<String, Held> CLIPS = new HashMap<>();
    private static PropSide[] sides = {};

    private IvyCudgel() {}

    static void load(ResourceManager resources) {
        CLIPS.clear();
        sides = new PropSide[0];
        ClipData.load(resources, "cudgel/ivy_cudgel_held.json", "Couldn't read Ogerpon's cudgel, it swings without one", json -> {
            Map<String, Held> clips = new HashMap<>();
            for (Map.Entry<String, JsonElement> file : json.entrySet()) {
                JsonObject held = file.getValue().getAsJsonObject();
                float[][][] trails = held.getAsJsonArray("trails").asList().stream().map(trail -> ClipData.toRows(trail.getAsJsonArray()))
                        .toArray(float[][][]::new);
                clips.put(file.getKey(), new Held(held.get("act").getAsString(), held.get("bone").getAsString(),
                        ClipData.toRows(held.getAsJsonArray("frames")), trails));
            }
            sides = PropSide.read(resources, "cudgel/ivy_cudgel.geo.json");
            CLIPS.putAll(clips);
        });
    }

    private static @Nullable Held getHeld(@Nullable BodyClip clip) {
        Held held = clip == null ? null : CLIPS.get(clip.file.name);
        if (held != null && held.clipName.equals(clip.clip.name())) return held;
        return null;
    }

    public static void draw(PosableModel model, PoseStack poseStack, int light, int overlay, int colour) {
        PosableState state = model.getCurrentState();
        BodyClip clip = ClipData.getPlayingClip(state);
        MultiBufferSource buffers = model.getBufferProvider();
        Held held = getHeld(clip);
        if (held == null || buffers == null || sides.length == 0 || !(state.getEntity() instanceof PokemonEntity entity)) return;
        Set<String> aspects = entity.getPokemon().getAspects();
        String mask = "";
        if (aspects.contains("wellspring-mask")) mask = "_water";
        else if (aspects.contains("hearthflame-mask")) mask = "_fire";
        else if (aspects.contains("cornerstone-mask")) mask = "_rock";

        if (colour >>> 24 == 255) for (float[][] trail : held.trails) renderTrail(trail, clip, poseStack.last(), buffers, overlay, mask);
        float[] row = ClipData.getRowAt(held.frames, clip.frame);
        float size = row[7] * clip.shownStrength;
        List<ModelPart> bonePath = size < 0.03f ? null : clip.getBonePath(model, held.bone);
        if (bonePath == null) return;
        float clampedFrame = Mth.clamp(clip.frame, 0, held.frames.length - 1);
        int i = Math.min((int) clampedFrame, held.frames.length - 2);
        poseStack.pushPose();
        bonePath.forEach(part -> part.translateAndRotate(poseStack));
        poseStack.translate(row[0] / 16, row[1] / 16, row[2] / 16);
        poseStack.mulPose(getRotation(held.frames[i]).slerp(getRotation(held.frames[i + 1]), clampedFrame - i));
        poseStack.scale(size, size, size);
        RenderType layer = PropSide.getRenderType(RaidDenPlus.id("textures/cudgel/ivy_cudgel" + mask + ".png"), colour);
        PropSide.draw(sides, poseStack.last(), buffers.getBuffer(layer), light, overlay, colour);
        poseStack.popPose();
    }

    private static Quaternionf getRotation(float[] row) {
        return new Quaternionf(row[3], row[4], row[5], row[6]);
    }

    private static void renderTrail(float[][] trail, BodyClip clip, PoseStack.Pose pose, MultiBufferSource buffers, int overlay,
            String mask) {
        float frame = clip.frame;
        if (frame <= trail[0][0] || frame >= trail[trail.length - 1][0] + LIGHT_FRAMES) return;

        VertexConsumer consumer = buffers
                .getBuffer(RenderType.entityTranslucentEmissive(RaidDenPlus.id("textures/cudgel/ivy_light" + mask + ".png")));
        for (int i = 0; i + 1 < trail.length && trail[i][0] < frame; i++) {
            float[] from = trail[i], to = trail[i + 1];
            float age = (frame - from[0]) / LIGHT_FRAMES;
            if (age >= 1) continue;
            float reached = Math.min(1, (frame - from[0]) / (to[0] - from[0]));
            float[] end = new float[from.length];
            for (int column = 0; column < end.length; column++) end[column] = Mth.lerp(reached, from[column], to[column]);
            int alpha = Math.min(255, 64 * Mth.ceil(4 * (1 - age) * clip.shownStrength));
            float endWidth = LIGHT_WIDTH * Math.min(1, 1 - (frame - end[0]) / LIGHT_FRAMES);
            addTrailVertex(consumer, pose, from, 0, alpha, overlay);
            addTrailVertex(consumer, pose, end, 0, alpha, overlay);
            addTrailVertex(consumer, pose, end, endWidth, alpha, overlay);
            addTrailVertex(consumer, pose, from, LIGHT_WIDTH * (1 - age), alpha, overlay);
        }
    }

    private static void addTrailVertex(VertexConsumer consumer, PoseStack.Pose pose, float[] point, float inset, int alpha, int overlay) {
        float share = inset / LIGHT_WIDTH;
        consumer.addVertex(pose, Mth.lerp(share, point[5], point[2]) / 16, Mth.lerp(share, point[6], point[3]) / 16,
                Mth.lerp(share, point[7], point[4]) / 16).setColor(255, 255, 255, alpha).setUv(point[1] / 2 / 48, share).setOverlay(overlay)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, -1, 0);
    }

    public static float @Nullable [] getJumpOffset(Entity user, float partialTick) {
        if (!(user instanceof PokemonEntity entity) || !(ClipData.getPlayingClip(entity) instanceof BodyClip clip)
                || !(getHeld(clip) instanceof Held held)) {
            return null;
        }
        float[] row = ClipData.getRowAt(held.frames, clip.frame);
        float scale = clip.shownStrength * ClipData.getPixelSize(entity);

        Vector3f offset = ClipData.turnWithBody(entity, new Vector3f(-row[8], -row[9], row[10]).mul(scale), partialTick);
        return new float[]{offset.x, offset.y, offset.z};
    }
}
