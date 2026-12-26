package dev.raiddenplus.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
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

/** A den's model, drawn by MaxDenSpot and MegaDenSpot. */
final class DenModel {
    private final List<Face> faces = new ArrayList<>();
    private TextureAtlas atlas;
    private ResourceLocation checkId;
    private TextureAtlasSprite check;

    void draw(PoseStack pose, VertexConsumer out, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        Vector3f at = new Vector3f();
        Vector3f dir = new Vector3f();
        int block = LightTexture.block(light);
        int sky = LightTexture.sky(light);
        for (Face f : faces) {
            int lit = f.emission > block ? LightTexture.pack(f.emission, sky) : light;
            n.transform(dir.set(f.nx, f.ny, f.nz));
            if (dir.lengthSquared() > 1e-8f) dir.normalize();
            for (int k = 0; k < 4; k++) {
                m.transformPosition(f.p[k * 3], f.p[k * 3 + 1], f.p[k * 3 + 2], at);
                out.addVertex(at.x, at.y, at.z, 0xFFFFFFFF, f.uv[k * 2], f.uv[k * 2 + 1], OverlayTexture.NO_OVERLAY, lit, dir.x, dir.y,
                        dir.z);
            }
        }
    }

    private DenModel() {
    }

    static DenModel of(DenModel was, ResourceLocation file) {
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        return was != null && was.atlas == atlas && was.check == atlas.getSprite(was.checkId) ? was : bake(file, atlas);
    }

    private record Face(float[] p, float[] uv, float nx, float ny, float nz, int emission) {
    }

    private static final Map<String, int[]> CORNERS = Map.of("down", new int[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}, "up",
            new int[]{0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, "north", new int[]{1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0}, "south",
            new int[]{0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1}, "west", new int[]{0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1}, "east",
            new int[]{1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0});

    private static DenModel bake(ResourceLocation file, TextureAtlas atlas) {
        DenModel model = new DenModel();
        model.atlas = atlas;
        JsonObject json;
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(file),
                StandardCharsets.UTF_8)) {
            json = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("the den's model " + file + " can't be read", e);
        }
        Map<String, String> textures = new HashMap<>();
        for (var e : json.getAsJsonObject("textures").entrySet()) {
            textures.put(e.getKey(), e.getValue().getAsString());
        }
        for (JsonElement el : json.getAsJsonArray("elements")) {
            JsonObject e = el.getAsJsonObject();
            float[] from = vec(e.getAsJsonArray("from"));
            float[] to = vec(e.getAsJsonArray("to"));
            int emission = e.has("light_emission") ? e.get("light_emission").getAsInt() : 0;
            boolean shade = !e.has("shade") || e.get("shade").getAsBoolean();
            Matrix4f turn = null;
            float ox = 0;
            float oy = 0;
            float oz = 0;
            if (e.has("rotation")) {
                JsonObject r = e.getAsJsonObject("rotation");
                float[] o = vec(r.getAsJsonArray("origin"));
                ox = o[0] / 16;
                oy = o[1] / 16;
                oz = o[2] / 16;
                Quaternionf q = new Quaternionf();
                if (r.has("axis")) {
                    float a = (float) Math.toRadians(r.get("angle").getAsFloat());
                    switch (r.get("axis").getAsString()) {
                        case "x" -> q.rotationAxis(a, 1, 0, 0);
                        case "y" -> q.rotationAxis(a, 0, 1, 0);
                        default -> q.rotationAxis(a, 0, 0, 1);
                    }
                } else {
                    q.rotationZYX((float) Math.toRadians(num(r, "z")), (float) Math.toRadians(num(r, "y")),
                            (float) Math.toRadians(num(r, "x")));
                }
                turn = new Matrix4f().rotation(q);
            }
            for (var fe : e.getAsJsonObject("faces").entrySet()) {
                JsonObject face = fe.getValue().getAsJsonObject();
                int[] c = CORNERS.get(fe.getKey());
                if (c == null) continue;
                String tex = texture(textures, face.get("texture").getAsString());
                if (tex == null) continue;
                ResourceLocation id = ResourceLocation.parse(tex);
                TextureAtlasSprite sprite = atlas.getSprite(id);
                if (model.check == null) {
                    model.checkId = id;
                    model.check = sprite;
                }
                float[] uv = face.has("uv") ? vec(face.getAsJsonArray("uv")) : new float[]{0, 0, 16, 16};
                float[] p = new float[12];
                float[] t = new float[8];
                Vector3f v = new Vector3f();
                for (int k = 0; k < 4; k++) {
                    v.set((c[k * 3] == 0 ? from[0] : to[0]) / 16, (c[k * 3 + 1] == 0 ? from[1] : to[1]) / 16,
                            (c[k * 3 + 2] == 0 ? from[2] : to[2]) / 16);
                    if (turn != null) {
                        v.sub(ox, oy, oz);
                        turn.transformPosition(v);
                        v.add(ox, oy, oz);
                    }
                    p[k * 3] = v.x;
                    p[k * 3 + 1] = v.y;
                    p[k * 3 + 2] = v.z;
                    float u = k < 2 ? uv[0] : uv[2];
                    float w = k == 0 || k == 3 ? uv[1] : uv[3];
                    t[k * 2] = sprite.getU(u / 16);
                    t[k * 2 + 1] = sprite.getV(w / 16);
                }
                float nx = 0;
                float ny = 1;
                float nz = 0;
                if (shade) {
                    Vector3f a = new Vector3f(p[6] - p[3], p[7] - p[4], p[8] - p[5]);
                    Vector3f b = new Vector3f(p[0] - p[3], p[1] - p[4], p[2] - p[5]);
                    Vector3f n = a.cross(b);
                    if (n.lengthSquared() > 1e-12f) {
                        n.normalize();
                        nx = n.x;
                        ny = n.y;
                        nz = n.z;
                    }
                }
                model.faces.add(new Face(p, t, nx, ny, nz, Math.max(0, Math.min(15, emission))));
            }
        }
        RaidDenPlus.LOGGER.debug("Baked den model {} with {} faces", file.getPath(), model.faces.size());
        return model;
    }

    private static float num(JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsFloat() : 0;
    }

    private static float[] vec(JsonArray a) {
        float[] v = new float[a.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = a.get(i).getAsFloat();
        }
        return v;
    }

    private static String texture(Map<String, String> textures, String name) {
        for (int i = 0; i < 8 && name != null && name.startsWith("#"); i++) {
            name = textures.get(name.substring(1));
        }
        return name;
    }
}
