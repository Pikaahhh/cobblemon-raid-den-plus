package dev.raiddenplus.bodyacts;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.*;

import java.io.IOException;
import java.util.*;

record PropSide(float[] corners, float[] uv, Vector3f normal) {
    static PropSide[] read(ResourceManager resources, String path) throws IOException {
        JsonObject geo = ClipData.readJson(resources, RaidDenPlus.id(path)).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geo.getAsJsonObject("description");
        float textureWidth = description.get("texture_width").getAsFloat();
        float textureHeight = description.get("texture_height").getAsFloat();
        List<PropSide> sides = new ArrayList<>();
        for (JsonElement bone : geo.getAsJsonArray("bones")) {
            for (JsonElement cube : bone.getAsJsonObject().getAsJsonArray("cubes")) {
                readCube(cube.getAsJsonObject(), textureWidth, textureHeight, sides);
            }
        }
        return sides.toArray(PropSide[]::new);
    }

    private static void readCube(JsonObject cube, float textureWidth, float textureHeight, List<PropSide> sides) {
        float[] from = ClipData.toFloats(cube.getAsJsonArray("origin"));
        float[] size = ClipData.toFloats(cube.getAsJsonArray("size"));
        float x0 = from[0];
        float x1 = from[0] + size[0];
        float y0 = -from[1];
        float y1 = -(from[1] + size[1]);
        float z0 = from[2];
        float z1 = from[2] + size[2];
        Matrix4f transform = new Matrix4f().scale(1 / 16f);
        if (cube.has("rotation")) {
            float[] pivot = ClipData.toFloats(cube.getAsJsonArray("pivot"));
            float[] rotation = ClipData.toFloats(cube.getAsJsonArray("rotation"));
            transform.translate(pivot[0], -pivot[1], pivot[2])
                    .rotate(new Quaternionf().rotationZYX(rotation[2] * Mth.DEG_TO_RAD, rotation[1] * Mth.DEG_TO_RAD,
                    rotation[0] * Mth.DEG_TO_RAD)).translate(-pivot[0], pivot[1], -pivot[2]);
        }

        for (Map.Entry<String, JsonElement> side : cube.getAsJsonObject("uv").entrySet()) {
            float[] corners = switch (side.getKey()) {
                case "north" -> new float[]{x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0};
                case "south" -> new float[]{x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1};
                case "east" -> new float[]{x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0};
                case "west" -> new float[]{x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1};
                case "up" -> new float[]{x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
                default -> new float[]{x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0};
            };
            Vector3f corner = new Vector3f();
            for (int i = 0; i < 12; i += 3) {
                transform.transformPosition(corners[i], corners[i + 1], corners[i + 2], corner);
                corners[i] = corner.x;
                corners[i + 1] = corner.y;
                corners[i + 2] = corner.z;
            }
            Direction direction = Direction.byName(side.getKey());
            Vector3f normal;
            if (direction == null) normal = new Vector3f();
            else normal = new Vector3f(direction.getStepX(), -direction.getStepY(), direction.getStepZ());
            float[] uv = ClipData.toFloats(side.getValue().getAsJsonObject().getAsJsonArray("uv"));
            float[] uvSize = ClipData.toFloats(side.getValue().getAsJsonObject().getAsJsonArray("uv_size"));
            float u0 = uv[0] / textureWidth;
            float u1 = (uv[0] + uvSize[0]) / textureWidth;
            float v0 = uv[1] / textureHeight;
            float v1 = (uv[1] + uvSize[1]) / textureHeight;
            sides.add(new PropSide(corners, new float[]{u0, v1, u1, v1, u1, v0, u0, v0}, transform.transformDirection(normal).normalize()));
        }
    }

    static RenderType getRenderType(ResourceLocation texture, int colour) {
        if (colour >>> 24 < 255) return RenderType.entityTranslucent(texture);
        return RenderType.entityCutoutNoCull(texture);
    }

    static void draw(PropSide[] sides, PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int colour) {
        for (PropSide side : sides) {
            for (int corner = 0; corner < 4; corner++) {
                consumer.addVertex(pose, side.corners[3 * corner], side.corners[3 * corner + 1], side.corners[3 * corner + 2])
                        .setColor(colour).setUv(side.uv[2 * corner], side.uv[2 * corner + 1]).setOverlay(overlay).setLight(light)
                        .setNormal(pose, side.normal.x, side.normal.y, side.normal.z);
            }
        }
    }
}
