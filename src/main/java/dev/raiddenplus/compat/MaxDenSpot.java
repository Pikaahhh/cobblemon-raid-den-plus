package dev.raiddenplus.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Client side of a Max den (MaxRaids): draws its crystal as a Power Spot (mixin.MaxDenSpotMixin) and colours its beam the red the den's
 *  pit glows with, at every star level.
 *  <p>The den models (max_raid/den_model/max_den.json and max_den_off.json) use block model features this version's loader rejects:
 *  elements turned 30 degrees or on two axes (only one axis in 22.5 degree steps is allowed, otherwise the whole model fails) and
 *  per-element light_emission. They live outside models/ so the game doesn't try to load them, and are built here instead: corners
 *  and UVs as FaceBakery lays them out, rotations about each element's origin (two axes as rotationZYX), textures from the block
 *  atlas. The result is drawn into the crystal's buffers with Sheets.cutoutBlockSheet, each face lit at least as bright as its
 *  light_emission, and faces with shade false left unshaded. Vanilla's FaceBakery can't do this: BlockElementRotation turns about
 *  one axis only, 1.21.1's quads carry no light emission, and its quads are lit by their face direction rather than the turned
 *  normal. */
public final class MaxDenSpot {
    /** Crystals seen as Max dens this session, by dimension and position. */
    private static final Set<GlobalPos> SEEN = ConcurrentHashMap.newKeySet();
    /** The bright red of the den model's glowing pit (max_den_pit textures). */
    private static final int RED = 0xFF6E67;
    private static boolean failed;
    /** The crystal whose beam is being drawn right now. */
    private static BlockEntity beaming;

    private MaxDenSpot() {
    }

    /** Called by mixin.MaxDenSpotMixin in place of Raid Dens drawing the crystal; the pose is GeckoLib's, at the bottom centre of the
     *  block. Returns true when the den was drawn and the crystal should be skipped. */
    public static boolean draw(BlockEntity crystalEntity, PoseStack pose, MultiBufferSource buffers, int light) {
        ClientLevel world = Minecraft.getInstance().level;
        if (failed || world == null || crystalEntity == null) return false;
        BlockPos at = crystalEntity.getBlockPos();
        GlobalPos seen = GlobalPos.of(world.dimension(), at.immutable());
        BlockState crystal = world.getBlockState(at);
        // Raid Dens gives an emptied crystal another raid type, so an inactive den is drawn as Max going by what the server says its
        // next boss will be (DenIcons.maxOut), or failing that by having been seen as Max. The client can't check the room around it
        // itself. An active den is drawn as Max only when its crystal is, since only then does the server start a Max raid.
        if (MaxRaids.isMax(crystal)) SEEN.add(seen);
        if (MaxRaids.value(crystal, "is_active").equals("true")) {
            if (!MaxRaids.isMax(crystal)) return false;
        } else {
            Boolean said = DenIcons.maxOut(world.dimension().location(), at);
            if (!(said != null ? said : MaxRaids.isMax(crystal) || SEEN.contains(seen))) return false;
        }
        try {
            boolean lit = MaxRaids.value(crystal, "is_active").equals("true") && !SvRaidHudClient.cleared(at);
            Model model = model(lit);
            if (model == null) return false;
            pose.pushPose();
            pose.translate(-0.5f, 0, -0.5f);
            model.draw(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), light);
            pose.popPose();
            return true;
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max den model; falling back to the crystal", e);
            return false;
        }
    }

    private static final Model[] MODELS = new Model[2];

    /** The lit or unlit den model, baked on first use and again whenever the block atlas is rebuilt (a resource reload). */
    private static Model model(boolean lit) {
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        Model m = MODELS[lit ? 0 : 1];
        if (m != null && m.atlas == atlas && m.check == atlas.getSprite(m.checkId)) return m;
        m = bake(RaidDenPlus.id("max_raid/den_model/" + (lit ? "max_den" : "max_den_off") + ".json"), atlas);
        MODELS[lit ? 0 : 1] = m;
        return m;
    }

    /** One face: its four corners (in blocks from the block's corner), atlas UVs, normal and light emission. */
    private record Face(float[] p, float[] uv, float nx, float ny, float nz, int emission) {
    }

    private static final class Model {
        final List<Face> faces = new ArrayList<>();
        TextureAtlas atlas;
        ResourceLocation checkId;
        TextureAtlasSprite check;

        void draw(PoseStack pose, VertexConsumer out, int light) {
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            Vector3f at = new Vector3f(), dir = new Vector3f();
            int block = LightTexture.block(light), sky = LightTexture.sky(light);
            for (Face f : faces) {
                int lit = f.emission > block ? LightTexture.pack(f.emission, sky) : light;
                n.transform(dir.set(f.nx, f.ny, f.nz));
                if (dir.lengthSquared() > 1e-8f) dir.normalize();
                for (int k = 0; k < 4; k++) {
                    m.transformPosition(f.p[k * 3], f.p[k * 3 + 1], f.p[k * 3 + 2], at);
                    out.addVertex(at.x, at.y, at.z, 0xFFFFFFFF, f.uv[k * 2], f.uv[k * 2 + 1], OverlayTexture.NO_OVERLAY, lit, dir.x, dir.y, dir.z);
                }
            }
        }
    }

    /** Each face's corners in FaceInfo order: per corner, x, y and z are 0 for the element's from or 1 for its to. */
    private static final Map<String, int[]> CORNERS = Map.of(
            "down", new int[] {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1},
            "up", new int[] {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0},
            "north", new int[] {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0},
            "south", new int[] {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1},
            "west", new int[] {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1},
            "east", new int[] {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0});

    private static Model bake(ResourceLocation file, TextureAtlas atlas) {
        Model model = new Model();
        model.atlas = atlas;
        JsonObject json;
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(file), StandardCharsets.UTF_8)) {
            json = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("the den's model " + file + " can't be read", e);
        }
        Map<String, String> textures = new HashMap<>();
        for (var e : json.getAsJsonObject("textures").entrySet()) textures.put(e.getKey(), e.getValue().getAsString());
        for (JsonElement el : json.getAsJsonArray("elements")) {
            JsonObject e = el.getAsJsonObject();
            float[] from = vec(e.getAsJsonArray("from")), to = vec(e.getAsJsonArray("to"));
            int emission = e.has("light_emission") ? e.get("light_emission").getAsInt() : 0;
            boolean shade = !e.has("shade") || e.get("shade").getAsBoolean();
            Matrix4f turn = null;
            float ox = 0, oy = 0, oz = 0;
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
                    // rotation on several axes: Euler x, then y, then z (rotationZYX)
                    q.rotationZYX((float) Math.toRadians(num(r, "z")), (float) Math.toRadians(num(r, "y")), (float) Math.toRadians(num(r, "x")));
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
                float[] uv = face.has("uv") ? vec(face.getAsJsonArray("uv")) : new float[] {0, 0, 16, 16};
                float[] p = new float[12], t = new float[8];
                Vector3f v = new Vector3f();
                for (int k = 0; k < 4; k++) {
                    v.set((c[k * 3] == 0 ? from[0] : to[0]) / 16, (c[k * 3 + 1] == 0 ? from[1] : to[1]) / 16, (c[k * 3 + 2] == 0 ? from[2] : to[2]) / 16);
                    if (turn != null) {
                        v.sub(ox, oy, oz);
                        turn.transformPosition(v);
                        v.add(ox, oy, oz);
                    }
                    p[k * 3] = v.x;
                    p[k * 3 + 1] = v.y;
                    p[k * 3 + 2] = v.z;
                    // BlockFaceUV: corner 0 (u0, v0), 1 (u0, v1), 2 (u1, v1), 3 (u1, v0)
                    float u = k < 2 ? uv[0] : uv[2], w = k == 0 || k == 3 ? uv[1] : uv[3];
                    t[k * 2] = sprite.getU(u / 16);
                    t[k * 2 + 1] = sprite.getV(w / 16);
                }
                float nx = 0, ny = 1, nz = 0;
                if (shade) {
                    Vector3f a = new Vector3f(p[6] - p[3], p[7] - p[4], p[8] - p[5]), b = new Vector3f(p[0] - p[3], p[1] - p[4], p[2] - p[5]);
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
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsFloat();
        return v;
    }

    /** Resolves a face's texture through the model's texture variables ("#side" to its id), or null. */
    private static String texture(Map<String, String> textures, String name) {
        for (int i = 0; i < 8 && name != null && name.startsWith("#"); i++) name = textures.get(name.substring(1));
        return name;
    }

    /** Forgets the dens seen, when this client leaves a world (MaxMovesClient). */
    public static void clear() {
        SEEN.clear();
    }

    /** The crosshair's hit, replaced by a known Max den's shape when the look ray meets it closer than what it hit. */
    public static HitResult pick(Entity camera, float partial, double range, HitResult was) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null || SEEN.isEmpty()) return was;
        Vec3 eye = camera.getEyePosition(partial);
        Vec3 end = eye.add(camera.getViewVector(partial).scale(range));
        double best = was == null || was.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : was.getLocation().distanceToSqr(eye);
        HitResult out = was;
        double reach = (range + 2) * (range + 2);
        for (GlobalPos seen : SEEN) {
            BlockPos pos = seen.pos();
            if (!seen.dimension().equals(world.dimension()) || pos.distToCenterSqr(eye) > reach) continue;
            if (!MaxDenShape.isMax(world.getBlockState(pos))) continue;
            BlockHitResult hit = MaxDenShape.SHAPE.clip(eye, end, pos);
            if (hit == null) continue;
            double d = hit.getLocation().distanceToSqr(eye);
            if (d < best) {
                best = d;
                out = hit;
            }
        }
        return out;
    }

    public static void beaming(BlockEntity crystal) {
        beaming = crystal;
    }

    public static int beam(int colour) {
        BlockEntity crystal = beaming;
        return crystal != null && MaxRaids.isMax(crystal.getBlockState()) ? RED : colour;
    }
}
