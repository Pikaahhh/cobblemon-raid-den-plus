package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The cudgel Ogerpon swings in Ivy Cudgel. */
public final class Cudgel {
    private static final ResourceLocation SHAPE = RaidDenPlus.id("cudgel/ivy_cudgel.geo.json");
    private static final ResourceLocation HELD = RaidDenPlus.id("cudgel/ivy_cudgel_held.json");
    private static final float NOTHING = 0.03f;
    private static final float LIGHT_LASTS = 7;
    private static final float LIGHT_LONG = 48;
    private static final float LIGHT_WIDE = 12;
    private static final float LIGHT_TEXEL = 2;

    private record Held(String act, String bone, float[][] frames, float[][][] trails) {
    }

    private record Face(float[] corners, float[] uv, Vector3f normal) {
    }

    private static final Map<String, Held> CLIPS = new HashMap<>();
    private static Face[] faces = {};

    private Cudgel() {
    }

    static void load(ResourceManager resources) {
        CLIPS.clear();
        faces = new Face[0];
        try {
            JsonObject held = read(resources, HELD);
            for (Map.Entry<String, JsonElement> e : held.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                JsonArray all = o.getAsJsonArray("frames");
                JsonArray ways = o.getAsJsonArray("trails");
                float[][][] trails = new float[ways.size()][][];
                for (int i = 0; i < trails.length; i++) {
                    trails[i] = rows(ways.get(i).getAsJsonArray());
                }
                CLIPS.put(e.getKey(), new Held(o.get("act").getAsString(), o.get("bone").getAsString(), rows(all), trails));
            }
            faces = shape(read(resources, SHAPE).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject());
        } catch (IOException | RuntimeException ex) {
            CLIPS.clear();
            RaidDenPlus.LOGGER.warn("Couldn't read Ogerpon's cudgel, it swings without one", ex);
        }
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation id) throws IOException {
        try (InputStreamReader in = new InputStreamReader(resources.getResourceOrThrow(id).open(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    private static float[][] rows(JsonArray a) {
        float[][] out = new float[a.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = floats(a.get(i).getAsJsonArray());
        }
        return out;
    }

    private static float[] floats(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsFloat();
        }
        return out;
    }

    private static Face[] shape(JsonObject geo) {
        JsonObject d = geo.getAsJsonObject("description");
        float wide = d.get("texture_width").getAsFloat();
        float high = d.get("texture_height").getAsFloat();
        List<Face> out = new ArrayList<>();
        for (JsonElement bone : geo.getAsJsonArray("bones")) {
            for (JsonElement e : bone.getAsJsonObject().getAsJsonArray("cubes")) {
                JsonObject c = e.getAsJsonObject();
                float[] o = floats(c.getAsJsonArray("origin"));
                float[] s = floats(c.getAsJsonArray("size"));
                float x0 = o[0];
                float x1 = o[0] + s[0];
                float y0 = -o[1];
                float y1 = -(o[1] + s[1]);
                float z0 = o[2];
                float z1 = o[2] + s[2];
                Matrix4f turn = new Matrix4f().scale(1 / 16f);
                if (c.has("rotation")) {
                    float[] p = floats(c.getAsJsonArray("pivot"));
                    float[] r = floats(c.getAsJsonArray("rotation"));
                    turn.translate(p[0], -p[1], p[2])
                            .rotate(new Quaternionf().rotationZYX(r[2] * Mth.DEG_TO_RAD, r[1] * Mth.DEG_TO_RAD, r[0] * Mth.DEG_TO_RAD))
                            .translate(-p[0], p[1], -p[2]);
                }
                for (Map.Entry<String, JsonElement> side : c.getAsJsonObject("uv").entrySet()) {
                    float[] at = switch (side.getKey()) {
                        case "north" -> new float[]{x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0};
                        case "south" -> new float[]{x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1};
                        case "east" -> new float[]{x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0};
                        case "west" -> new float[]{x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1};
                        case "up" -> new float[]{x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0};
                        default -> new float[]{x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1};
                    };
                    Vector3f v = new Vector3f();
                    for (int i = 0; i < 4; i++) {
                        turn.transformPosition(at[3 * i], at[3 * i + 1], at[3 * i + 2], v);
                        at[3 * i] = v.x;
                        at[3 * i + 1] = v.y;
                        at[3 * i + 2] = v.z;
                    }
                    Vector3f normal = new Vector3f(switch (side.getKey()) {
                        case "east" -> 1;
                        case "west" -> -1;
                        default -> 0;
                    }, switch (side.getKey()) {
                        case "up" -> -1;
                        case "down" -> 1;
                        default -> 0;
                    }, switch (side.getKey()) {
                        case "north" -> -1;
                        case "south" -> 1;
                        default -> 0;
                    });
                    turn.transformDirection(normal).normalize();
                    JsonObject uv = side.getValue().getAsJsonObject();
                    float[] a = floats(uv.getAsJsonArray("uv"));
                    float[] b = floats(uv.getAsJsonArray("uv_size"));
                    float u0 = a[0] / wide;
                    float v0 = a[1] / high;
                    float u1 = (a[0] + b[0]) / wide;
                    float v1 = (a[1] + b[1]) / high;
                    out.add(new Face(at, new float[]{u0, v0, u1, v0, u1, v1, u0, v1}, normal));
                }
            }
        }
        return out.toArray(Face[]::new);
    }

    public static void drawn(PosableModel model, PoseStack stack, int light, int overlay, int color) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (state == null || buffers == null || faces.length == 0) return;
        BodyClip clip = clip(state);
        Held held = clip == null ? null : CLIPS.get(clip.file.name);
        if (held == null || !(state.getEntity() instanceof PokemonEntity e)) return;
        String mask = mask(e.getPokemon().getAspects());
        if (color >>> 24 == 255) {
            for (float[][] trail : held.trails) {
                light(trail, clip.frame, clip.shown, stack, buffers, overlay, RaidDenPlus.id("textures/cudgel/ivy_light" + mask + ".png"));
            }
        }
        float at = Mth.clamp(clip.frame, 0, held.frames.length - 1);
        int i = Math.min((int) at, held.frames.length - 2);
        float k = at - i;
        float size = Mth.lerp(k, held.frames[i][7], held.frames[i + 1][7]) * clip.shown;
        ModelPart[] way = size < NOTHING ? null : clip.way(model, held.bone);
        if (way == null) return;
        float[] a = held.frames[i];
        float[] b = held.frames[i + 1];
        stack.pushPose();
        for (ModelPart part : way) {
            part.translateAndRotate(stack);
        }
        stack.translate(Mth.lerp(k, a[0], b[0]) / 16, Mth.lerp(k, a[1], b[1]) / 16, Mth.lerp(k, a[2], b[2]) / 16);
        stack.mulPose(new Quaternionf(a[3], a[4], a[5], a[6]).slerp(new Quaternionf(b[3], b[4], b[5], b[6]), k));
        stack.scale(size, size, size);
        ResourceLocation picture = RaidDenPlus.id("textures/cudgel/ivy_cudgel" + mask + ".png");
        VertexConsumer out = buffers
                .getBuffer(color >>> 24 < 255 ? RenderType.entityTranslucent(picture) : RenderType.entityCutoutNoCull(picture));
        PoseStack.Pose pose = stack.last();
        for (Face f : faces) {
            for (int c = 0; c < 4; c++) {
                out.addVertex(pose, f.corners[3 * c], f.corners[3 * c + 1], f.corners[3 * c + 2])
                        .setColor(color)
                        .setUv(f.uv[2 * c], f.uv[2 * c + 1])
                        .setOverlay(overlay)
                        .setLight(light)
                        .setNormal(pose, f.normal.x, f.normal.y, f.normal.z);
            }
        }
        stack.popPose();
    }

    private static BodyClip clip(PosableState state) {
        PrimaryAnimation plays = state.getPrimaryAnimation();
        if (plays == null || !(plays.getAnimation() instanceof BodyClip clip) || clip.shown <= 0) return null;
        Held held = CLIPS.get(clip.file.name);
        return held != null && held.act.equals(clip.clip.name()) ? clip : null;
    }

    private static void light(float[][] trail, float frame, float shown, PoseStack stack, MultiBufferSource buffers, int overlay,
            ResourceLocation picture) {
        if (frame <= trail[0][0] || frame >= trail[trail.length - 1][0] + LIGHT_LASTS) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(picture));
        PoseStack.Pose pose = stack.last();
        for (int i = 0; i + 1 < trail.length && trail[i][0] < frame; i++) {
            float[] a = trail[i];
            float[] b = trail[i + 1];
            float old = (frame - a[0]) / LIGHT_LASTS;
            float end = Math.min(1, (frame - a[0]) / (b[0] - a[0]));
            if (old >= 1) continue;
            int alpha = Math.min(255, 64 * Mth.ceil(4 * (1 - old) * shown));
            float[] c = new float[a.length];
            for (int k = 0; k < c.length; k++) {
                c[k] = Mth.lerp(end, a[k], b[k]);
            }
            float in = LIGHT_WIDE * (1 - old);
            float next = LIGHT_WIDE * Math.min(1, 1 - (frame - c[0]) / LIGHT_LASTS);
            edge(out, pose, a, 0, alpha, overlay);
            edge(out, pose, c, 0, alpha, overlay);
            edge(out, pose, c, next, alpha, overlay);
            edge(out, pose, a, in, alpha, overlay);
        }
    }

    private static void edge(VertexConsumer out, PoseStack.Pose pose, float[] at, float in, int alpha, int overlay) {
        float k = in / LIGHT_WIDE;
        out.addVertex(pose, Mth.lerp(k, at[5], at[2]) / 16, Mth.lerp(k, at[6], at[3]) / 16, Mth.lerp(k, at[7], at[4]) / 16)
                .setColor(255, 255, 255, alpha)
                .setUv(at[1] / LIGHT_TEXEL / LIGHT_LONG, k)
                .setOverlay(overlay)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, -1, 0);
    }

    public static float @Nullable [] gone(Entity user, float partial) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state)) return null;
        BodyClip clip = clip(state);
        if (clip == null) return null;
        float[][] frames = CLIPS.get(clip.file.name).frames;
        float at = Mth.clamp(clip.frame, 0, frames.length - 1);
        int i = Math.min((int) at, frames.length - 2);
        float[] a = frames[i];
        float[] b = frames[i + 1];
        float k = at - i;
        float by = clip.shown * e.getPokemon().getForm().getBaseScale() * e.getPokemon().getScaleModifier() * e.getScale() / 16;
        Vector3f v = new Vector3f(-Mth.lerp(k, a[8], b[8]), -Mth.lerp(k, a[9], b[9]), Mth.lerp(k, a[10], b[10])).mul(by);
        v.rotateY((180 - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)) * Mth.DEG_TO_RAD);
        return new float[]{v.x, v.y, v.z};
    }

    private static String mask(Set<String> aspects) {
        return aspects.contains("wellspring-mask") ? "_water"
                : aspects.contains("hearthflame-mask") ? "_fire" : aspects.contains("cornerstone-mask") ? "_rock" : "";
    }
}
