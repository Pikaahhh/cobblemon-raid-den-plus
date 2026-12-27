package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

import java.io.IOException;

/** Draws the wheel of fire Koraidon curls up into in Collision Course. */
public final class FireWheel {
    private static final ResourceLocation TIMES = RaidDenPlus.id("koraidon/fire_wheel.json");
    private static final ResourceLocation PICTURE = RaidDenPlus.id("textures/koraidon/fire_wheel.png");
    private static final float SIDE = 56;
    private static final float RIM = 20;
    private static final float HUB = 6;
    private static final float WIDE = 18;
    private static final float LONG = 128;
    private static final float SHEET_WIDE = 256;
    private static final float SHEET_HIGH = 128;
    private static final int STEPS = 4;
    private static final int PIECES = 16;
    private static final int HOT = 0xFF6E46;
    private static final int MAX_GLOW = 80;
    private static final int SHADES = 4;

    private static String file = "";
    private static String act = "";
    private static float[] hub = new float[3];
    private static float[][] frames = {};
    private static boolean glowing;

    private FireWheel() {
    }

    static void load(ResourceManager resources) {
        frames = new float[0][];
        try {
            JsonObject o = ClipData.read(resources, TIMES);
            file = o.get("file").getAsString();
            act = o.get("act").getAsString();
            hub = ClipData.floats(o.getAsJsonArray("hub"));
            frames = ClipData.rows(o.getAsJsonArray("frames"));
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Koraidon's wheel of fire, it curls up without one", e);
        }
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack stack, int light, int overlay, int color) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (glowing || state == null || buffers == null || frames.length < 2 || color >>> 24 < 255
                || !(state.getEntity() instanceof PokemonEntity e))
            return;
        if (!(ClipData.playing(state) instanceof BodyClip clip) || !clip.file.name.equals(file) || !clip.clip.name().equals(act)) return;
        float[] row = ClipData.rowAt(frames, clip.frame);
        float size = row[0];
        float heat = row[1] * clip.shown;
        int shade = Math.round(heat * SHADES);
        if (shade > 0) glow(model, e, state, context, stack, buffers, overlay, MAX_GLOW * shade / SHADES);
        if (size > 0.03f) {
            wheel(size / (e.getPokemon().getForm().getBaseScale() * 16), (int) Mth.clamp(clip.frame, 0, frames.length - 1), stack,
                    buffers.getBuffer(RenderType.entityCutoutNoCull(PICTURE)), overlay);
        }
    }

    private static void glow(PosableModel model, PokemonEntity e, PosableState state, RenderContext context, PoseStack stack,
            MultiBufferSource buffers, int overlay, int alpha) {
        glowing = true;
        try {
            ResourceLocation own = VaryingModelRepository.INSTANCE.getTexture(e.getPokemon().getSpecies().getResourceIdentifier(), state);
            VertexConsumer out = buffers.getBuffer(model.getLayer(own, true, true, false));
            model.getRootPart().render(context, stack, out, LightTexture.FULL_BRIGHT, overlay, alpha << 24 | HOT);
        } finally {
            glowing = false;
        }
    }

    private static void wheel(float texel, int step, PoseStack stack, VertexConsumer out, int overlay) {
        stack.pushPose();
        stack.translate(hub[0] / 16, hub[1] / 16, hub[2] / 16);
        stack.scale(texel, texel, texel);
        PoseStack.Pose pose = stack.last();
        float half = SIDE / 2;
        float u = step % STEPS * SIDE;
        for (int s = -1; s <= 1; s += 2) {
            float x = s * WIDE / 2;
            corner(out, pose, x, -half, half, u, 0, overlay);
            corner(out, pose, x, -half, -half, u + SIDE, 0, overlay);
            corner(out, pose, x, half, -half, u + SIDE, SIDE, overlay);
            corner(out, pose, x, half, half, u, SIDE, overlay);
        }
        float piece = LONG / PIECES;
        for (int ring = 0; ring < 2; ring++) {
            for (int p = 0; p < PIECES; p++) {
                float r = ring == 0 ? RIM : HUB;
                float a = Mth.TWO_PI * p / PIECES;
                float b = Mth.TWO_PI * (p + 1) / PIECES;
                float v = SIDE + ring * WIDE;
                float from = Math.floorMod(p - step, PIECES) * piece;
                corner(out, pose, -WIDE / 2, -r * Mth.cos(a), -r * Mth.sin(a), from, v, overlay);
                corner(out, pose, WIDE / 2, -r * Mth.cos(a), -r * Mth.sin(a), from, v + WIDE, overlay);
                corner(out, pose, WIDE / 2, -r * Mth.cos(b), -r * Mth.sin(b), from + piece, v + WIDE, overlay);
                corner(out, pose, -WIDE / 2, -r * Mth.cos(b), -r * Mth.sin(b), from + piece, v, overlay);
            }
        }
        stack.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int overlay) {
        out.addVertex(pose, x, y, z)
                .setColor(255, 255, 255, 255)
                .setUv(u / SHEET_WIDE, v / SHEET_HIGH)
                .setOverlay(overlay)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, -1, 0);
    }
}
