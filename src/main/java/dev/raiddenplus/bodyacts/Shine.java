package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.NoVertices;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidStageFx;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Makes a body shine for a moment during a move, or when one hits it. */
public final class Shine {
    private static final ResourceLocation TIMES = RaidDenPlus.id("body_acts/shine.json");
    private static final int SHADES = 5;
    private static final long STRUCK_MS = 5000;
    private static final float FRAMES_PER_MS = 0.03f;
    private static final int WHITE = OverlayTexture.pack(OverlayTexture.u(1), OverlayTexture.v(false));

    private record Light(String act, int colour, boolean adds, float[] strength, float[] white, int next, float[] turns, float from) {
    }

    private record Struck(Light light, long since) {
    }

    private static final Map<String, Light> LIGHTS = new HashMap<>();
    private static final Map<Integer, Struck> STRUCK = new HashMap<>();
    private static boolean shining;

    private Shine() {
    }

    static void load(ResourceManager resources) {
        LIGHTS.clear();
        STRUCK.clear();
        try {
            for (Map.Entry<String, JsonElement> e : ClipData.read(resources, TIMES).entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                String act = o.has("act") ? o.get("act").getAsString() : "";
                int next = o.has("next") ? colour(o, "next") : 0;
                float from = o.has("from") ? o.get("from").getAsFloat() : 0;
                boolean adds = o.has("adds") && o.get("adds").getAsBoolean();
                LIGHTS.put(e.getKey(),
                        new Light(act, colour(o, "colour"), adds, floats(o, "much"), floats(o, "white"), next, floats(o, "turns"), from));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read how bodies shine in their own moves, they stay as they are", e);
        }
    }

    private static int colour(JsonObject o, String name) {
        return Integer.parseInt(o.get(name).getAsString().substring(1), 16);
    }

    private static float[] floats(JsonObject o, String name) {
        return o.has(name) ? ClipData.floats(o.getAsJsonArray(name)) : new float[0];
    }

    public static void struck(Entity target, String look, double hit) {
        Light light = LIGHTS.get(look);
        if (light == null) return;
        STRUCK.values().removeIf(s -> Util.getMillis() - s.since > STRUCK_MS);
        STRUCK.put(target.getId(), new Struck(light, Util.getMillis() + Math.round((hit + light.from) * 1000)));
    }

    public static void draw(PosableModel model, RenderContext context, PoseStack stack, int color) {
        if (shining || LIGHTS.isEmpty() || color >>> 24 < 255) return;
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (state == null || buffers == null || !(state.getEntity() instanceof PokemonEntity e)) return;
        Struck struck = STRUCK.get(e.getId());
        if (struck != null) {
            shine(model, context, stack, state, e, buffers, struck.light, (Util.getMillis() - struck.since) * FRAMES_PER_MS, 1);
        }
        if (!(ClipData.playing(state) instanceof BodyClip clip)) return;
        Light light = LIGHTS.getOrDefault(clip.file.name + ":" + clip.clip.name(), LIGHTS.get(clip.file.name));
        if (light != null && clip.clip.name().equals(light.act))
            shine(model, context, stack, state, e, buffers, light, clip.frame, clip.shown);
    }

    private static void shine(PosableModel model, RenderContext context, PoseStack stack, PosableState state, PokemonEntity e,
            MultiBufferSource buffers, Light light, float frame, float shown) {
        int i = Math.max(0, (int) frame);
        if (frame < 0 || i + 1 >= light.strength.length) return;
        int shade = Math.round(Mth.lerp(frame - i, light.strength[i], light.strength[i + 1]) * shown * SHADES);
        if (shade <= 0) return;
        shining = true;
        try {
            ResourceLocation own = VaryingModelRepository.INSTANCE.getTexture(e.getPokemon().getSpecies().getResourceIdentifier(), state);
            if (light.adds) {
                Lit lit = Lit.of(e, stack, RaidRender.glowBuffers().getBuffer(SvRaidStageFx.glowType(SvRaidIntroClient.lightTexture(own))),
                        light.colour, (float) Math.min(shade, SHADES) / SHADES);
                model.getRootPart().render(context, stack, lit, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
                return;
            }
            int colour = light.colour;
            int overlay = WHITE;
            if (light.turns.length > 0) {
                colour = FastColor.ARGB32.lerp(light.turns[Math.min(i, light.turns.length - 1)], colour, light.next) & 0xFFFFFF;
            }
            if (light.white.length > 0) {
                own = SvRaidIntroClient.whiteTexture(own);
                overlay = OverlayTexture.NO_OVERLAY;
                colour = FastColor.ARGB32.lerp(light.white[Math.min(i, light.white.length - 1)], colour, 0xFFFFFF) & 0xFFFFFF;
            }
            VertexConsumer out = buffers.getBuffer(model.getLayer(own, true, true, false));
            model.getRootPart()
                    .render(context, stack, out, LightTexture.FULL_BRIGHT, overlay, 255 * Math.min(shade, SHADES) / SHADES << 24 | colour);
        } finally {
            shining = false;
        }
    }

    private static final class Lit extends RaidGlowConsumer {
        private static final float BODY = 0.6f;
        private static final float BEHIND = 0.11f;
        private static final float[] OUT = {0.011f, 0.032f};
        private static final float[] LINE = {0.85f, 0.22f};

        private final int body;
        private final int[] lines = new int[OUT.length];
        private final float height, ox, oy, oz, away;

        private Lit(VertexConsumer glow, float height, Vector3f from, float far, int rgb, float much) {
            super(NoVertices.INSTANCE, glow, NONE, NONE, rgb);
            this.height = height;
            ox = from.x;
            oy = from.y;
            oz = from.z;
            away = 1 + BEHIND * height / Math.max(2, far);
            body = times(rgb, BODY * much, 0);
            for (int i = 0; i < lines.length; i++) {
                lines[i] = times(rgb, LINE[i] * much, 0.45f);
            }
        }

        static Lit of(PokemonEntity e, PoseStack pose, VertexConsumer glow, int rgb, float much) {
            Minecraft mc = Minecraft.getInstance();
            Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
            Vector3f feet = e.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)).subtract(camera).toVector3f();
            Vector3f root = pose.last().pose().getTranslation(new Vector3f());
            boolean fromCamera = root.distanceSquared(feet) < root.lengthSquared();
            return new Lit(glow, (float) Math.max(0.5, SvRaidIntroClient.drawnHeight(e)), fromCamera ? new Vector3f() : feet, feet.length(),
                    rgb, much);
        }

        private static int times(int rgb, float s, float white) {
            int out = 0xFF;
            for (int k = 16; k >= 0; k -= 8) {
                out = out << 8 | Math.round(Math.min(1, s) * Mth.lerp(white, rgb >> k & 255, 255));
            }
            return out;
        }

        @Override
        protected void emit(float[] q) {
            float x = (q[0] + q[8] + q[16] + q[24]) / 4 + ox;
            float y = (q[1] + q[9] + q[17] + q[25]) / 4 + oy;
            float z = (q[2] + q[10] + q[18] + q[26]) / 4 + oz;
            if (q[5] * x + q[6] * y + q[7] * z <= 0) {
                for (int k = 0; k < 32; k += 8) {
                    put(q[k], q[k + 1], q[k + 2], q[k + 3], q[k + 4], body, 1);
                }
                return;
            }
            edges(q);
            for (int i = 0; i < OUT.length; i++) {
                grow(q, OUT[i] * height);
                for (int k = 0; k < 4; k++) {
                    put(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], q[k * 8 + 3], q[k * 8 + 4], lines[i], away);
                }
            }
        }

        private void put(float x, float y, float z, float u, float v, int c, float far) {
            glow.addVertex((x + ox) * far - ox, (y + oy) * far - oy, (z + oz) * far - oz, c, u, v, OverlayTexture.NO_OVERLAY,
                    LightTexture.FULL_BRIGHT, 0, 1, 0);
        }
    }
}
