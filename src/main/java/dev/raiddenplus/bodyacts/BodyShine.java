package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

public final class BodyShine {
    private static final int GLOW_STEPS = 5;
    private static final int WHITE_OVERLAY = OverlayTexture.pack(OverlayTexture.u(1), OverlayTexture.v(false));

    private record ShineStyle(String clipName, int colour, boolean isAdditive, float[] strength, float[] whiteness, int nextColour,
            float[] colourShift, float delay) {}

    private record Struck(ShineStyle light, long startsAt) {}

    private static final Map<String, ShineStyle> LIGHTS = new HashMap<>();
    private static final Map<Integer, Struck> STRUCK = new HashMap<>();

    private BodyShine() {}

    static void load(ResourceManager resources) {
        LIGHTS.clear();
        STRUCK.clear();
        ClipData.load(resources, "body_acts/shine.json",
                "Couldn't read how bodies shine in their own moves, they stay as they are", json -> {
            for (Map.Entry<String, JsonElement> look : json.entrySet()) {
                JsonObject lightJson = look.getValue().getAsJsonObject();
                String clipName = lightJson.has("act") ? lightJson.get("act").getAsString() : "";
                float delay = lightJson.has("from") ? lightJson.get("from").getAsFloat() : 0;
                boolean isAdditive = lightJson.has("adds") && lightJson.get("adds").getAsBoolean();
                LIGHTS.put(look.getKey(), new ShineStyle(clipName, readColour(lightJson, "colour"), isAdditive,
                        readFloats(lightJson, "much"), readFloats(lightJson, "white"), lightJson.has("next") ? readColour(lightJson, "next")
                        : 0, readFloats(lightJson, "turns"), delay));
            }
        });
    }

    private static int readColour(JsonObject json, String name) {
        return Integer.parseInt(json.get(name).getAsString().substring(1), 16);
    }

    private static float[] readFloats(JsonObject json, String name) {
        if (json.has(name)) return ClipData.toFloats(json.getAsJsonArray(name));
        return new float[0];
    }

    public static void startOnHit(Entity target, String lightId, double hitSeconds) {
        ShineStyle light = LIGHTS.get(lightId);
        if (light == null) return;
        STRUCK.values().removeIf(struck -> Util.getMillis() - struck.startsAt > 5000);
        STRUCK.put(target.getId(), new Struck(light, Util.getMillis() + Math.round((hitSeconds + light.delay) * 1000)));
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack poseStack, int colour) {
        if (LIGHTS.isEmpty() || colour >>> 24 < 255 || model.getCurrentState() == null || model.getBufferProvider() == null
                || !(model.getCurrentState().getEntity() instanceof PokemonEntity entity)) {
            return;
        }
        Struck struck = STRUCK.get(entity.getId());
        if (struck != null) renderLight(model, context, poseStack, entity, struck.light, (Util.getMillis() - struck.startsAt) * 0.03f, 1);
        if (!(ClipData.getPlayingClip(model.getCurrentState()) instanceof BodyClip clip)) return;
        ShineStyle light = LIGHTS.getOrDefault(clip.file.name + ":" + clip.clip.name(), LIGHTS.get(clip.file.name));
        if (light != null && clip.clip.name().equals(light.clipName)) {
            renderLight(model, context, poseStack, entity, light, clip.frame, clip.shownStrength);
        }
    }

    private static void renderLight(PosableModel model, RenderContext context, PoseStack poseStack, PokemonEntity entity, ShineStyle light,
            float frame, float shown) {
        int frameIndex = Math.max(0, (int) frame);
        if (frame < 0 || frameIndex + 1 >= light.strength.length) return;

        int glowStep = Math.min(GLOW_STEPS, Math.round(Mth.lerp(frame - frameIndex, light.strength[frameIndex],
                light.strength[frameIndex + 1]) * shown * GLOW_STEPS));
        if (glowStep <= 0) return;
        ResourceLocation texture = ClipData.getTexture(entity, model.getCurrentState());
        if (light.isAdditive) {
            VertexConsumer glow = RaidRender.getGlowBuffers().getBuffer(SvRaidStageFx.glowType(IntroTextures.getLightTexture(texture)));
            model.getRootPart().render(context, poseStack,
                    ShineConsumer.create(entity, poseStack, glow, light.colour, (float) glowStep / GLOW_STEPS), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, -1);
            return;
        }

        int colour = light.colour;
        int overlay = WHITE_OVERLAY;
        if (light.colourShift.length > 0) colour = blendColour(light.colourShift, frameIndex, colour, light.nextColour);
        if (light.whiteness.length > 0) {
            texture = IntroTextures.getWhiteTexture(texture);
            overlay = OverlayTexture.NO_OVERLAY;
            colour = blendColour(light.whiteness, frameIndex, colour, 0xFFFFFF);
        }
        ClipData.renderGlow(model, context, poseStack, texture, overlay, 255 * glowStep / GLOW_STEPS << 24 | colour);
    }

    private static int blendColour(float[] amounts, int frame, int from, int to) {
        return FastColor.ARGB32.lerp(amounts[Math.min(frame, amounts.length - 1)], from, to) & 0xFFFFFF;
    }

    private static final class ShineConsumer extends RaidGlowConsumer {
        private static final float[] OUTLINE_SIZES = {0.011f, 0.032f};
        private static final float[] OUTLINE_STRENGTHS = {0.85f, 0.22f};

        private final int bodyColour;
        private final int[] outlineColours = new int[OUTLINE_SIZES.length];
        private final float height;
        private final float offsetX, offsetY, offsetZ;
        private final float outlinePush;

        private ShineConsumer(VertexConsumer glow, float height, Vector3f offset, float distance, int rgb, float strength) {
            super(NoVertices.INSTANCE, glow, NO_LAYERS, NO_LAYERS, rgb);
            this.height = height;
            offsetX = offset.x;
            offsetY = offset.y;
            offsetZ = offset.z;
            outlinePush = 1 + 0.11f * height / Math.max(2, distance);
            bodyColour = scaleColour(rgb, 0.6f * strength, 0);
            for (int i = 0; i < outlineColours.length; i++) outlineColours[i] = scaleColour(rgb, OUTLINE_STRENGTHS[i] * strength, 0.45f);
        }

        static ShineConsumer create(PokemonEntity entity, PoseStack poseStack, VertexConsumer glow, int rgb, float strength) {
            Minecraft mc = Minecraft.getInstance();
            Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
            Vector3f feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)).subtract(camera).toVector3f();
            Vector3f root = poseStack.last().pose().getTranslation(new Vector3f());
            boolean fromCamera = root.distanceSquared(feet) < root.lengthSquared();
            float height = (float) Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity));
            return new ShineConsumer(glow, height, fromCamera ? new Vector3f() : feet, feet.length(), rgb, strength);
        }

        private static int scaleColour(int rgb, float brightness, float whiteness) {
            int scaled = 0xFF;
            for (int shift = 16; shift >= 0; shift -= 8) {
                scaled = scaled << 8 | Math.round(Math.min(1, brightness) * Mth.lerp(whiteness, rgb >> shift & 255, 255));
            }
            return scaled;
        }

        @Override
        protected void drawGlow(float[] quad) {
            float x = (quad[0] + quad[8] + quad[16] + quad[24]) / 4 + offsetX;
            float y = (quad[1] + quad[9] + quad[17] + quad[25]) / 4 + offsetY;
            float z = (quad[2] + quad[10] + quad[18] + quad[26]) / 4 + offsetZ;
            if (quad[5] * x + quad[6] * y + quad[7] * z <= 0) {
                for (int vertexStart = 0; vertexStart < 32; vertexStart += 8) {
                    addPushedVertex(quad[vertexStart], quad[vertexStart + 1], quad[vertexStart + 2], quad[vertexStart + 3],
                            quad[vertexStart + 4], bodyColour, 1);
                }
                return;
            }

            computeEdges(quad);
            for (int i = 0; i < OUTLINE_SIZES.length; i++) {
                growQuad(quad, OUTLINE_SIZES[i] * height);
                for (int corner = 0; corner < 4; corner++) {
                    addPushedVertex(grownCorners[corner * 3], grownCorners[corner * 3 + 1], grownCorners[corner * 3 + 2],
                            quad[corner * 8 + 3], quad[corner * 8 + 4], outlineColours[i], outlinePush);
                }
            }
        }

        private void addPushedVertex(float x, float y, float z, float u, float v, int colour, float push) {
            glow.addVertex((x + offsetX) * push - offsetX, (y + offsetY) * push - offsetY, (z + offsetZ) * push - offsetZ, colour, u, v,
                    OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0, 1, 0);
        }
    }
}
