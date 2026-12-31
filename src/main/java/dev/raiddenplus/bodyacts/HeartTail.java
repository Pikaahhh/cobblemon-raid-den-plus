package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.CubePolygonsAccessor;
import dev.raiddenplus.compat.mixin.ModelPartCubesAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

// The bones can't bend into a heart so we hide the real cubes and draw them along a line instead
public final class HeartTail {
    private static final ResourceLocation PLAIN_TEXTURE = RaidDenPlus.id("textures/body_acts/plain.png");
    private static final int SEGMENTS = 3;
    // The line the heart gets drawn along. Each point is its position, which way is up, width and height
    private static final int NUMBERS_PER_POINT = 8;
    private static final int[] GLOW_COLOURS = {0xC81EB4, 0xEB32D4, 0xF77FE8};

    private record Box(String bone, String part, boolean isFlipped, boolean isTurned) {}

    private record Side(float[] corners, float[] uv, boolean runsAlong) {}

    private record Skin(Side[][] cubeSides, float tipHalfWidth, float tipHalfHeight) {}

    private static String file = "";
    private static String clipName = "";
    private static String hiddenBone = "";
    private static String parentBone = "";
    private static int firstFrame;
    private static Box[] boxes = {};
    private static float[][] frames = {};
    private static final Map<PosableModel, Optional<Skin>> SKINS = new WeakHashMap<>();

    private HeartTail() {}

    static void load(ResourceManager resources) {
        frames = new float[0][];
        SKINS.clear();
        ClipData.load(resources, "body_acts/heart_tail.json", "Couldn't read the way of Enamorus's tail, it stays round its neck", json -> {
            List<Box> allBoxes = new ArrayList<>();
            for (JsonElement element : json.getAsJsonArray("boxes")) {
                JsonArray box = element.getAsJsonArray();
                String bone = box.get(0).getAsString();
                allBoxes.add(new Box(bone, "%" + bone + "%" + box.get(1).getAsInt(), box.get(2).getAsInt() < 0, box.get(3).getAsInt() < 0));
            }
            float[][] rows = ClipData.toRows(json.getAsJsonArray("frames"));
            for (float[] row : rows) {
                if (row.length != NUMBERS_PER_POINT * (allBoxes.size() + 1) + 2) {
                    throw new IllegalArgumentException("a frame has " + row.length + " numbers");
                }
                for (int i = 0; i < row.length; i++) row[i] /= 100;
            }
            boxes = allBoxes.toArray(Box[]::new);
            file = json.get("file").getAsString();
            clipName = json.get("act").getAsString();
            hiddenBone = json.get("hides").getAsString();
            parentBone = json.get("under").getAsString();
            firstFrame = json.get("first").getAsInt();
            frames = rows;
        });
    }

    private static boolean isReplacingTail(BodyClip clip) {
        return frames.length > 1 && clip.shownStrength > 0 && clip.frame >= firstFrame && clip.frame <= firstFrame + frames.length - 1
                && clip.isClip(file, clipName);
    }

    static void hideOwnTail(PosableModel model, BodyClip clip) {
        if (!isReplacingTail(clip) || getSkin(model) == null) return;
        ModelPart tail = model.getRelevantPartsByName().get(hiddenBone);
        tail.xScale = tail.yScale = tail.zScale = 0;
    }

    public static void draw(PosableModel model, PoseStack poseStack, int light, int overlay, int colour) {
        PosableState state = model.getCurrentState();
        MultiBufferSource buffers = model.getBufferProvider();
        if (buffers == null || !(ClipData.getPlayingClip(state) instanceof BodyClip clip) || !isReplacingTail(clip)
                || !(state.getEntity() instanceof PokemonEntity entity)) {
            return;
        }

        Skin skin = getSkin(model);
        List<ModelPart> bonePath = clip.getBonePath(model, parentBone);
        if (skin == null || bonePath == null) return;
        float[] row = ClipData.getRowAt(frames, clip.frame - firstFrame);
        float glow = Math.round(row[row.length - 1] * 4) / 4f;
        poseStack.pushPose();
        bonePath.forEach(part -> part.translateAndRotate(poseStack));
        if (glow < 1) {
            RenderType normalLayer = model.getLayer(ClipData.getTexture(entity, state), false, false, false);
            renderTail(skin, row, poseStack.last(), buffers.getBuffer(normalLayer), light, overlay, colour, 0);
        }

        if (glow > 0) {
            RenderType glowLayer;
            if (glow < 1 || colour >>> 24 < 255) glowLayer = RenderType.entityTranslucentCull(PLAIN_TEXTURE);
            else glowLayer = RenderType.entitySolid(PLAIN_TEXTURE);
            renderTail(skin, row, poseStack.last(), buffers.getBuffer(glowLayer), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    colour, glow);
        }
        poseStack.popPose();
    }

    private static void renderTail(Skin skin, float[] row, PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int colour,
            float glow) {
        float tipScale = row[row.length - 2];
        int count = skin.cubeSides.length;
        Vector3f[] corners = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        float[] uv = new float[8];
        Vector3f centre = new Vector3f();
        Vector3f direction = new Vector3f();
        Vector3f heightAxis = new Vector3f();
        Vector3f widthAxis = new Vector3f();
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        for (int cubeIndex = 0; cubeIndex < count; cubeIndex++) {
            for (Side side : skin.cubeSides[cubeIndex]) {
                for (int segment = 0; segment < (side.runsAlong ? SEGMENTS : 1); segment++) {
                    for (int corner = 0; corner < 4; corner++) {
                        float cornerX = side.corners[3 * corner];
                        float cornerY = side.corners[3 * corner + 1];
                        float cornerZ = side.corners[3 * corner + 2];
                        uv[2 * corner] = side.uv[2 * corner];
                        uv[2 * corner + 1] = side.uv[2 * corner + 1];
                        if (side.runsAlong) {
                            int otherCorner;
                            if (side.corners[3 * ((corner + 1) % 4) + 1] * cornerY < 0) otherCorner = (corner + 1) % 4;
                            else otherCorner = (corner + 3) % 4;
                            float segmentY = -1 + 2f * (cornerY < 0 ? segment : segment + 1) / SEGMENTS;
                            float share = (segmentY - cornerY) / (side.corners[3 * otherCorner + 1] - cornerY);
                            uv[2 * corner] += (side.uv[2 * otherCorner] - uv[2 * corner]) * share;
                            uv[2 * corner + 1] += (side.uv[2 * otherCorner + 1] - uv[2 * corner + 1]) * share;
                            cornerY = segmentY;
                        }
                        float linePos = Mth.clamp(cubeIndex + (cornerY + 1) / 2, 0, count);
                        float cubeProgress = linePos - cubeIndex;
                        int rowIndex = cubeIndex * NUMBERS_PER_POINT;
                        getCurvePoint(row, linePos, centre);
                        getCurvePoint(row, Math.min(linePos + 0.02f, count), direction)
                                .sub(getCurvePoint(row, Math.max(linePos - 0.02f, 0), widthAxis)).normalize();
                        for (int rowOffset = 3; rowOffset < 6; rowOffset++) {
                            heightAxis.setComponent(rowOffset - 3,
                                    Mth.lerp(cubeProgress, row[rowIndex + rowOffset], row[rowIndex + NUMBERS_PER_POINT + rowOffset]));
                        }
                        heightAxis.fma(-heightAxis.dot(direction), direction).normalize();
                        direction.cross(heightAxis, widthAxis);
                        float halfWidth;
                        float halfHeight;
                        if (cubeIndex == count - 1) {
                            halfWidth = skin.tipHalfWidth * tipScale;
                            halfHeight = skin.tipHalfHeight * tipScale;
                        } else {
                            halfWidth = Mth.lerp(cubeProgress, row[rowIndex + 6], row[rowIndex + NUMBERS_PER_POINT + 6]);
                            halfHeight = Mth.lerp(cubeProgress, row[rowIndex + 7], row[rowIndex + NUMBERS_PER_POINT + 7]);
                        }
                        corners[corner].set(centre.x + widthAxis.x * cornerX * halfWidth + heightAxis.x * cornerZ * halfHeight,
                                centre.y + widthAxis.y * cornerX * halfWidth + heightAxis.y * cornerZ * halfHeight,
                                centre.z + widthAxis.z * cornerX * halfWidth + heightAxis.z * cornerZ * halfHeight);
                    }
                    corners[2].sub(corners[0], edge);
                    corners[3].sub(corners[1], normal).cross(edge);
                    if (normal.lengthSquared() < 1e-8f) continue;
                    normal.normalize();
                    float outwards = 0;
                    for (int corner = 0; corner < 12; corner += 3) {
                        outwards += normal.x * (widthAxis.x * side.corners[corner] + direction.x * side.corners[corner + 1]
                                + heightAxis.x * side.corners[corner + 2])
                                + normal.y * (widthAxis.y * side.corners[corner] + direction.y * side.corners[corner + 1]
                                + heightAxis.y * side.corners[corner + 2])
                                + normal.z * (widthAxis.z * side.corners[corner] + direction.z * side.corners[corner + 1]
                                + heightAxis.z * side.corners[corner + 2]);
                    }
                    if (outwards < 0) normal.negate();
                    int tint = colour;
                    if (glow > 0) {
                        float up = pose.transformNormal(normal, edge).y;
                        int band = 0;
                        if (up > 0.55f) band = 2;
                        else if (up > -0.45f) band = 1;
                        tint = Math.round((colour >>> 24) * glow) << 24 | GLOW_COLOURS[band];
                    }
                    for (int corner = 0; corner < 4; corner++) {
                        consumer.addVertex(pose, corners[corner].x / 16, corners[corner].y / 16, corners[corner].z / 16).setColor(tint)
                                .setUv(uv[2 * corner], uv[2 * corner + 1]).setOverlay(overlay).setLight(light);
                        if (glow > 0) consumer.setNormal(0, 1, 0);
                        else consumer.setNormal(pose, normal.x, normal.y, normal.z);
                    }
                }
            }
        }
    }

    private static Vector3f getCurvePoint(float[] row, float linePos, Vector3f result) {
        int lastPoint = (row.length - 2) / NUMBERS_PER_POINT - 1;
        int i = Math.min((int) linePos, lastPoint - 1);
        float t = linePos - i;
        for (int axis = 0; axis < 3; axis++) {
            float a = row[NUMBERS_PER_POINT * Math.max(i - 1, 0) + axis];
            float b = row[NUMBERS_PER_POINT * i + axis];
            float c = row[NUMBERS_PER_POINT * (i + 1) + axis];
            float d = row[NUMBERS_PER_POINT * Math.min(i + 2, lastPoint) + axis];
            result.setComponent(axis, b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a))));
        }
        return result;
    }

    private static @Nullable Skin getSkin(PosableModel model) {
        return SKINS.computeIfAbsent(model, m -> Optional.ofNullable(readSkin(m))).orElse(null);
    }

    private static @Nullable Skin readSkin(PosableModel model) {
        Map<String, ModelPart> parts = model.getRelevantPartsByName();
        Side[][] cubeSides = new Side[boxes.length][];
        float tipHalfWidth = 0, tipHalfHeight = 0;
        for (int index = 0; index < boxes.length; index++) {
            Box box = boxes[index];
            ModelPart bone = parts.get(box.bone);
            if (bone == null || !bone.hasChild(box.part) || !parts.containsKey(hiddenBone)) return null;
            List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) bone.getChild(box.part)).raid_den_plus$cubes();
            if (cubes.isEmpty()) return null;
            ModelPart.Cube cube = cubes.getFirst();
            cubeSides[index] = createSides(cube, box);
            tipHalfWidth = (cube.maxX - cube.minX) / 2;
            tipHalfHeight = (cube.maxZ - cube.minZ) / 2;
        }
        return new Skin(cubeSides, tipHalfWidth, tipHalfHeight);
    }

    private static Side[] createSides(ModelPart.Cube cube, Box box) {
        return Arrays.stream(((CubePolygonsAccessor) cube).raid_den_plus$polygons()).map(polygon -> {
            float[] corners = new float[12];
            float[] uv = new float[8];
            for (int corner = 0; corner < 4; corner++) {
                ModelPart.Vertex vertex = polygon.vertices[corner];
                corners[3 * corner] = vertex.pos.x > (cube.minX + cube.maxX) / 2 == (box.isFlipped != box.isTurned) ? 1 : -1;
                corners[3 * corner + 1] = vertex.pos.y > (cube.minY + cube.maxY) / 2 == box.isFlipped ? 1 : -1;
                corners[3 * corner + 2] = vertex.pos.z > (cube.minZ + cube.maxZ) / 2 == box.isTurned ? -1 : 1;
                uv[2 * corner] = vertex.u;
                uv[2 * corner + 1] = vertex.v;
            }
            return new Side(corners, uv, corners[1] != corners[4] || corners[4] != corners[7]);
        }).toArray(Side[]::new);
    }
}
