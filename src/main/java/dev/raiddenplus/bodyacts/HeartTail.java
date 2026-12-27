package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.CubePolygonsAccessor;
import dev.raiddenplus.compat.mixin.ModelPartCubesAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/** Draws Enamorus's tail as a heart in Springtide Storm. */
public final class HeartTail {
    private static final ResourceLocation LINE = RaidDenPlus.id("body_acts/heart_tail.json");
    private static final ResourceLocation PLAIN = RaidDenPlus.id("textures/body_acts/plain.png");
    private static final int PIECES = 3;
    private static final int ROW = 8;
    private static final int[] GLOW = {0xC81EB4, 0xEB32D4, 0xF77FE8};

    private record Box(String bone, String part, boolean flip, boolean turned) {
    }

    private record Side(float[] at, float[] uv, boolean along) {
    }

    private static String file = "";
    private static String act = "";
    private static String hides = "";
    private static String under = "";
    private static int first, last;
    private static Box[] boxes = {};
    private static float[][] frames = {};
    private static final WeakHashMap<PosableModel, Side[][]> SKINS = new WeakHashMap<>();
    private static final WeakHashMap<PosableModel, float[]> HEADS = new WeakHashMap<>();

    private HeartTail() {
    }

    static void load(ResourceManager resources) {
        frames = new float[0][];
        SKINS.clear();
        HEADS.clear();
        try {
            JsonObject o = ClipData.read(resources, LINE);
            List<Box> some = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("boxes")) {
                JsonArray b = e.getAsJsonArray();
                some.add(new Box(b.get(0).getAsString(), "%" + b.get(0).getAsString() + "%" + b.get(1).getAsInt(), b.get(2).getAsInt() < 0,
                        b.get(3).getAsInt() < 0));
            }
            JsonArray rows = o.getAsJsonArray("frames");
            float[][] all = new float[rows.size()][];
            for (int f = 0; f < all.length; f++) {
                JsonArray row = rows.get(f).getAsJsonArray();
                all[f] = new float[row.size()];
                for (int i = 0; i < row.size(); i++) {
                    all[f][i] = row.get(i).getAsFloat() / 100;
                }
                if (row.size() != ROW * (some.size() + 1) + 2)
                    throw new IllegalArgumentException("frame " + f + " has " + row.size() + " numbers");
            }
            boxes = some.toArray(Box[]::new);
            file = o.get("file").getAsString();
            act = o.get("act").getAsString();
            hides = o.get("hides").getAsString();
            under = o.get("under").getAsString();
            first = o.get("first").getAsInt();
            last = first + all.length - 1;
            frames = all;
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Couldn't read the way of Enamorus's tail, it stays round its neck", ex);
        }
    }

    private static boolean loose(BodyClip clip) {
        return frames.length > 1 && clip.shown > 0 && clip.frame >= first && clip.frame <= last && clip.file.name.equals(file)
                && clip.clip.name().equals(act);
    }

    static void hideOwnTail(PosableModel model, BodyClip clip) {
        if (!loose(clip) || skin(model) == null) return;
        ModelPart part = model.getRelevantPartsByName().get(hides);
        part.xScale = part.yScale = part.zScale = 0;
    }

    public static void draw(PosableModel model, PoseStack stack, int light, int overlay, int color) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (state == null || buffers == null || frames.length < 2 || !(state.getEntity() instanceof PokemonEntity e)) return;
        if (!(ClipData.playing(state) instanceof BodyClip clip) || !loose(clip)) return;
        Side[][] skin = skin(model);
        ModelPart[] way = clip.way(model, under);
        if (skin == null || way == null) return;
        float[] row = ClipData.rowAt(frames, clip.frame - first);
        float glow = Math.round(row[row.length - 1] * 4) / 4f;
        stack.pushPose();
        for (ModelPart part : way) {
            part.translateAndRotate(stack);
        }
        if (glow < 1) {
            ResourceLocation own = VaryingModelRepository.INSTANCE.getTexture(e.getPokemon().getSpecies().getResourceIdentifier(), state);
            tail(skin, HEADS.get(model), row, stack.last(), buffers.getBuffer(model.getLayer(own, false, false, false)), light, overlay,
                    color, 0);
        }
        if (glow > 0) {
            RenderType shines = glow < 1 || color >>> 24 < 255 ? RenderType.entityTranslucentCull(PLAIN) : RenderType.entitySolid(PLAIN);
            tail(skin, HEADS.get(model), row, stack.last(), buffers.getBuffer(shines), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    color, glow);
        }
        stack.popPose();
    }

    private static void tail(Side[][] skin, float[] head, float[] row, PoseStack.Pose pose, VertexConsumer out, int light, int overlay,
            int color, float glow) {
        float grow = row[row.length - 2];
        float[] corners = new float[12];
        Vector3f p = new Vector3f();
        Vector3f way = new Vector3f();
        Vector3f broad = new Vector3f();
        Vector3f across = new Vector3f();
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        for (int n = 0; n < skin.length; n++) {
            for (Side side : skin[n]) {
                for (int s = 0; s < (side.along ? PIECES : 1); s++) {
                    float[] uv = new float[8];
                    for (int c = 0; c < 4; c++) {
                        float a = side.at[3 * c];
                        float y = side.at[3 * c + 1];
                        float b = side.at[3 * c + 2];
                        float u = side.uv[2 * c];
                        float v = side.uv[2 * c + 1];
                        if (side.along) {
                            int o = side.at[3 * ((c + 1) % 4) + 1] * y < 0 ? (c + 1) % 4 : (c + 3) % 4;
                            float to = -1 + 2f * (y < 0 ? s : s + 1) / PIECES;
                            float k = (to - y) / (side.at[3 * o + 1] - y);
                            u += (side.uv[2 * o] - u) * k;
                            v += (side.uv[2 * o + 1] - v) * k;
                            y = to;
                        }
                        float x = Mth.clamp(n + (y + 1) / 2, 0, skin.length);
                        float t = x - n;
                        place(row, x, p);
                        place(row, Math.min(x + 0.02f, skin.length), way).sub(place(row, Math.max(x - 0.02f, 0), across)).normalize();
                        int j = n * ROW;
                        broad.set(Mth.lerp(t, row[j + 3], row[j + 11]), Mth.lerp(t, row[j + 4], row[j + 12]),
                                Mth.lerp(t, row[j + 5], row[j + 13]));
                        broad.fma(-broad.dot(way), way).normalize();
                        way.cross(broad, across);
                        float w = n == skin.length - 1 ? head[0] * grow : Mth.lerp(t, row[j + 6], row[j + 14]);
                        float h = n == skin.length - 1 ? head[1] * grow : Mth.lerp(t, row[j + 7], row[j + 15]);
                        corners[3 * c] = p.x + across.x * a * w + broad.x * b * h;
                        corners[3 * c + 1] = p.y + across.y * a * w + broad.y * b * h;
                        corners[3 * c + 2] = p.z + across.z * a * w + broad.z * b * h;
                        uv[2 * c] = u;
                        uv[2 * c + 1] = v;
                    }
                    edge.set(corners[6] - corners[0], corners[7] - corners[1], corners[8] - corners[2]);
                    normal.set(corners[9] - corners[3], corners[10] - corners[4], corners[11] - corners[5]).cross(edge);
                    if (normal.lengthSquared() < 1e-8f) continue;
                    normal.normalize();
                    float outwards = 0;
                    for (int c = 0; c < 4; c++) {
                        outwards += normal.x * (across.x * side.at[3 * c] + way.x * side.at[3 * c + 1] + broad.x * side.at[3 * c + 2])
                                + normal.y * (across.y * side.at[3 * c] + way.y * side.at[3 * c + 1] + broad.y * side.at[3 * c + 2])
                                + normal.z * (across.z * side.at[3 * c] + way.z * side.at[3 * c + 1] + broad.z * side.at[3 * c + 2]);
                    }
                    if (outwards < 0) normal.negate();
                    int tint = color;
                    if (glow > 0) {
                        float up = pose.transformNormal(normal, edge).y;
                        tint = Math.round((color >>> 24) * glow) << 24 | GLOW[up > 0.55f ? 2 : up > -0.45f ? 1 : 0];
                    }
                    for (int c = 0; c < 4; c++) {
                        out.addVertex(pose, corners[3 * c] / 16, corners[3 * c + 1] / 16, corners[3 * c + 2] / 16)
                                .setColor(tint)
                                .setUv(uv[2 * c], uv[2 * c + 1])
                                .setOverlay(overlay)
                                .setLight(light);
                        if (glow > 0) {
                            out.setNormal(0, 1, 0);
                        } else {
                            out.setNormal(pose, normal.x, normal.y, normal.z);
                        }
                    }
                }
            }
        }
    }

    private static Vector3f place(float[] row, float x, Vector3f to) {
        int most = (row.length - 2) / ROW - 1;
        int i = Math.min((int) x, most - 1);
        float t = x - i;
        for (int k = 0; k < 3; k++) {
            float a = row[ROW * Math.max(i - 1, 0) + k];
            float b = row[ROW * i + k];
            float c = row[ROW * (i + 1) + k];
            float d = row[ROW * Math.min(i + 2, most) + k];
            to.setComponent(k, b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a))));
        }
        return to;
    }

    private static Side @Nullable [][] skin(PosableModel model) {
        if (SKINS.containsKey(model)) return SKINS.get(model);
        Side[][] out = new Side[boxes.length][];
        for (int n = 0; n < boxes.length; n++) {
            ModelPart bone = model.getRelevantPartsByName().get(boxes[n].bone);
            List<ModelPart.Cube> cubes = bone == null || !bone.hasChild(boxes[n].part) ? List.of()
                    : ((ModelPartCubesAccessor) (Object) bone.getChild(boxes[n].part)).raid_den_plus$cubes();
            if (cubes.isEmpty() || !model.getRelevantPartsByName().containsKey(hides)) {
                RaidDenPlus.LOGGER.debug("Enamorus's tail has no {}, it stays round its neck", boxes[n].part);
                out = null;
                break;
            }
            ModelPart.Cube c = cubes.getFirst();
            out[n] = sides(c, ((CubePolygonsAccessor) c).raid_den_plus$polygons(), boxes[n]);
            if (n == boxes.length - 1) HEADS.put(model, new float[]{(c.maxX - c.minX) / 2, (c.maxZ - c.minZ) / 2});
        }
        SKINS.put(model, out);
        return out;
    }

    private static Side[] sides(ModelPart.Cube cube, ModelPart.Polygon[] all, Box box) {
        Side[] out = new Side[all.length];
        for (int i = 0; i < all.length; i++) {
            float[] at = new float[12];
            float[] uv = new float[8];
            for (int c = 0; c < 4; c++) {
                ModelPart.Vertex v = all[i].vertices[c];
                int x = v.pos.x > (cube.minX + cube.maxX) / 2 ? 1 : -1;
                int y = v.pos.y > (cube.minY + cube.maxY) / 2 ? 1 : -1;
                int z = v.pos.z > (cube.minZ + cube.maxZ) / 2 ? 1 : -1;
                at[3 * c] = (box.flip == box.turned ? -1 : 1) * x;
                at[3 * c + 1] = -y * (box.flip ? -1 : 1);
                at[3 * c + 2] = z * (box.turned ? -1 : 1);
                uv[2 * c] = v.u;
                uv[2 * c + 1] = v.v;
            }
            out[i] = new Side(at, uv, at[1] != at[4] || at[4] != at[7]);
        }
        return out;
    }
}
