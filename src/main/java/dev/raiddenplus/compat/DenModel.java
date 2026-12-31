package dev.raiddenplus.compat;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.joml.*;

import java.io.IOException;
import java.io.Reader;
import java.lang.Math;
import java.util.*;

final class DenModel {
    private record Face(Vector3f[] corners, float[] uv, Vector3f normal, int emission) {}

    private static final Map<ResourceLocation, DenModel> MODELS = new HashMap<>();
    // Which corners each side of a box uses. The far x adds 4, the top adds 2 and the far z adds 1
    private static final Map<String, int[]> CORNERS = Map.of(
            "down", new int[]{1, 0, 4, 5},
            "up", new int[]{2, 3, 7, 6},
            "north", new int[]{6, 4, 0, 2},
            "south", new int[]{3, 1, 5, 7},
            "west", new int[]{2, 0, 1, 3},
            "east", new int[]{7, 5, 4, 6});

    private final List<Face> faces = new ArrayList<>();
    private final Map<Integer, BakedMesh> meshesByLight = new HashMap<>();
    private TextureAtlas atlas;
    private ResourceLocation checkedTexture;
    private TextureAtlasSprite checkedSprite;

    static boolean draw(String den, boolean isLit, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        try {
            ResourceLocation file = RaidDenPlus.id("max_raid/den_model/"
                    + den.toLowerCase(Locale.ROOT) + (isLit ? "_den.json" : "_den_off.json"));
            DenModel model = MODELS.compute(file, (id, previous) -> getOrBake(previous, id));
            pose.translate(-0.5f, 0, -0.5f);
            Matrix4f place = pose.last().pose();
            if (canKeepMesh(place, buffers)) {
                model.getMesh(light).draw(RaidRender.DEN_MODEL, place.m30(), place.m31(), place.m32());
            } else {
                model.draw(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), light);
            }
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't draw the {} den model; falling back to the crystal", den, e);
            return false;
        } finally {
            pose.popPose();
        }
    }

    // Dens are worked out once and then stay on the graphics card, so the game doesn't have to do it again every frame.
    // Shader packs still need them drawn the normal way
    private static boolean canKeepMesh(Matrix4f place, MultiBufferSource buffers) {
        return !ShaderPacks.isPackOn() && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
                && place.m00() == 1 && place.m11() == 1 && place.m22() == 1;
    }

    private BakedMesh getMesh(int light) {
        BakedMesh mesh = meshesByLight.computeIfAbsent(light, key -> new BakedMesh(true));
        if (mesh.isEmpty()) mesh.rebuild(consumer -> draw(new PoseStack(), consumer, light));
        return mesh;
    }

    void draw(PoseStack pose, VertexConsumer consumer, int light) {
        Vector3f pos = new Vector3f();
        Vector3f normal = new Vector3f();
        for (Face face : faces) {
            int faceLight = light;
            if (face.emission > LightTexture.block(light)) {
                faceLight = LightTexture.pack(face.emission, LightTexture.sky(light));
            }
            pose.last().normal().transform(face.normal, normal);
            if (normal.lengthSquared() > 1e-8f) normal.normalize();
            for (int k = 0; k < 4; k++) {
                pose.last().pose().transformPosition(face.corners[k], pos);
                consumer.addVertex(pos.x, pos.y, pos.z, 0xFFFFFFFF, face.uv[k * 2], face.uv[k * 2 + 1], OverlayTexture.NO_OVERLAY, faceLight,
                        normal.x, normal.y, normal.z);
            }
        }
    }

    // A resource reload can move the textures around in the atlas
    static DenModel getOrBake(DenModel previous, ResourceLocation file) {
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        if (previous != null && previous.atlas == atlas && previous.checkedSprite == atlas.getSprite(previous.checkedTexture)) {
            return previous;
        }
        return bake(file, atlas);
    }

    private static DenModel bake(ResourceLocation file, TextureAtlas atlas) {
        DenModel model = new DenModel();
        model.atlas = atlas;
        JsonObject json;
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            json = JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("the den's model " + file + " can't be read", e);
        }
        for (JsonElement box : json.getAsJsonArray("elements")) model.addBox(box.getAsJsonObject(), json.getAsJsonObject("textures"));
        return model;
    }

    private void addBox(JsonObject box, JsonObject textures) {
        float[] min = readFloats(box, "from");
        float[] max = readFloats(box, "to");
        JsonObject rotation = GsonHelper.getAsJsonObject(box, "rotation", new JsonObject());
        Matrix4f turn = new Matrix4f().rotation(new Quaternionf()
                .rotationZYX(readAngle(rotation, "z"), readAngle(rotation, "y"), readAngle(rotation, "x")));
        Vector3f origin;
        if (rotation.has("origin")) origin = new Vector3f(readFloats(rotation, "origin")).div(16);
        else origin = new Vector3f();
        for (var side : box.getAsJsonObject("faces").entrySet()) {
            JsonObject face = side.getValue().getAsJsonObject();
            int[] cornerBits = CORNERS.get(side.getKey());
            String texture = face.get("texture").getAsString();
            for (int i = 0; i < 8 && texture != null && texture.startsWith("#"); i++) {
                texture = GsonHelper.getAsString(textures, texture.substring(1), null);
            }
            if (cornerBits == null || texture == null) continue;
            ResourceLocation id = ResourceLocation.parse(texture);
            TextureAtlasSprite sprite = atlas.getSprite(id);
            if (checkedSprite == null) {
                checkedTexture = id;
                checkedSprite = sprite;
            }
            float[] textureArea = face.has("uv") ? readFloats(face, "uv") : new float[]{0, 0, 16, 16};
            Vector3f[] corners = new Vector3f[4];
            float[] uv = new float[8];
            for (int k = 0; k < 4; k++) {
                float cornerX = (cornerBits[k] & 4) == 0 ? min[0] : max[0];
                float cornerY = (cornerBits[k] & 2) == 0 ? min[1] : max[1];
                float cornerZ = (cornerBits[k] & 1) == 0 ? min[2] : max[2];
                corners[k] = new Vector3f(cornerX, cornerY, cornerZ).div(16).sub(origin);
                turn.transformPosition(corners[k]).add(origin);
                uv[k * 2] = sprite.getU(textureArea[k < 2 ? 0 : 2] / 16);
                uv[k * 2 + 1] = sprite.getV(textureArea[k == 0 || k == 3 ? 1 : 3] / 16);
            }
            Vector3f normal = new Vector3f(corners[2]).sub(corners[1]).cross(new Vector3f(corners[0]).sub(corners[1]));
            boolean isShaded = GsonHelper.getAsBoolean(box, "shade", true) && normal.lengthSquared() > 1e-12f;
            faces.add(new Face(corners, uv, isShaded ? normal.normalize() : new Vector3f(0, 1, 0),
                    Math.clamp(GsonHelper.getAsInt(box, "light_emission", 0), 0, 15)));
        }
    }

    // Reads how far a part is turned. Files either have one axis with an angle or all three axes
    private static float readAngle(JsonObject rotation, String axis) {
        String key = axis;
        if (rotation.has("axis") && rotation.get("axis").getAsString().equals(axis)) key = "angle";
        return (float) Math.toRadians(GsonHelper.getAsFloat(rotation, key, 0));
    }

    private static float[] readFloats(JsonObject json, String key) {
        JsonArray array = json.getAsJsonArray(key);
        float[] values = new float[array.size()];
        for (int i = 0; i < values.length; i++) values[i] = array.get(i).getAsFloat();
        return values;
    }
}
