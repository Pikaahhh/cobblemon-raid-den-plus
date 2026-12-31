package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

final class ClipData {
    interface Reader {
        void read(JsonObject json) throws IOException;
    }

    record Turning(String[] bones, Map<String, float[][]> clips) {
        static float @Nullable [] getRow(Map<String, Turning> files, BodyClip clip) {
            Turning turning = files.get(clip.file.name);
            float[][] rows = turning == null ? null : turning.clips.get(clip.clip.name());
            if (rows == null || rows.length < 2) return null;
            return getRowAt(rows, clip.frame);
        }
    }

    static final Map<Integer, Entity> TARGETS = new HashMap<>();

    private ClipData() {}

    static void load(ResourceManager resources, String path, String warning, Reader reader) {
        try {
            reader.read(readJson(resources, RaidDenPlus.id(path)));
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn(warning, e);
        }
    }

    static JsonObject readJson(ResourceManager resources, ResourceLocation id) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(resources.getResourceOrThrow(id).open(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    static float[] toFloats(JsonArray array) { return toFloats(array, array.size()); }

    static float[] toFloats(JsonArray array, int count) {
        float[] floats = new float[count];
        for (int i = 0; i < count; i++) floats[i] = array.get(i).getAsFloat();
        return floats;
    }

    static float[][] toRows(JsonArray array) {
        return array.asList().stream().map(row -> toFloats(row.getAsJsonArray())).toArray(float[][]::new);
    }

    static float[][] toRows(JsonArray array, int width) {
        return array.asList().stream().map(row -> toFloats(row.getAsJsonArray(), width)).toArray(float[][]::new);
    }

    static String[] toStrings(JsonArray array) {
        return array.asList().stream().map(JsonElement::getAsString).toArray(String[]::new);
    }

    static void loadPoints(ResourceManager resources, String path, String warning, Map<String, Vector3f[]> points) {
        points.clear();
        load(resources, path, warning, json -> {
            for (Map.Entry<String, JsonElement> file : json.entrySet()) {
                for (Map.Entry<String, JsonElement> clip : file.getValue().getAsJsonObject().entrySet()) {
                    points.put(file.getKey() + "/" + clip.getKey(), clip.getValue().getAsJsonArray().asList().stream()
                            .map(point -> new Vector3f(toFloats(point.getAsJsonArray(), 3))).toArray(Vector3f[]::new));
                }
            }
        });
    }

    static float[] getRowAt(float[][] rows, float frame) {
        float clampedFrame = Mth.clamp(frame, 0, rows.length - 1);
        int i = Math.min((int) clampedFrame, rows.length - 2);
        float[] blended = new float[rows[i].length];
        for (int column = 0; column < blended.length; column++) {
            blended[column] = Mth.lerp(clampedFrame - i, rows[i][column], rows[i + 1][column]);
        }
        return blended;
    }

    static @Nullable BodyClip getPlayingClip(@Nullable PosableState state) {
        if (state != null && state.getPrimaryAnimation() instanceof PrimaryAnimation primary
                && primary.getAnimation() instanceof BodyClip clip && clip.shownStrength > 0) {
            return clip;
        }
        return null;
    }

    static @Nullable BodyClip getPlayingClip(PokemonEntity entity) {
        if (entity.getDelegate() instanceof PosableState state) return getPlayingClip(state);
        return null;
    }

    static float getScale(PokemonEntity entity) {
        return entity.getPokemon().getForm().getBaseScale() * entity.getPokemon().getScaleModifier() * entity.getScale();
    }

    static float getPixelSize(PokemonEntity entity) { return getScale(entity) / 16; }

    static Vector3f turnWithBody(PokemonEntity entity, Vector3f offset, float partialTick) {
        return offset.rotateY((180 - Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)) * Mth.DEG_TO_RAD);
    }

    static Vec3 toWorldPos(PokemonEntity entity, Vector3f point, float partialTick) {
        Vector3f offset = turnWithBody(entity, point.mul(getPixelSize(entity)), partialTick);
        return entity.getPosition(partialTick).add(offset.x, offset.y, offset.z);
    }

    static @Nullable Vec3 getPointPos(@Nullable Entity user, Map<String, Vector3f[]> points, float partialTick) {
        if (!(user instanceof PokemonEntity entity) || !(getPlayingClip(entity) instanceof BodyClip clip)) return null;
        Vector3f[] frames = points.get(clip.file.name + "/" + clip.clip.name());
        if (frames == null || frames.length < 2) return null;
        float frame = Mth.clamp(clip.frame, 0, frames.length - 1);
        int i = Math.min((int) frame, frames.length - 2);
        Vector3f point = new Vector3f(frames[i]).lerp(frames[i + 1], frame - i);
        return toWorldPos(entity, new Vector3f(frames[0]).lerp(point, clip.shownStrength), partialTick);
    }

    static void setTarget(Map<Integer, Entity> targets, Entity user, @Nullable Entity target) {
        targets.values().removeIf(Entity::isRemoved);
        if (target == null || target == user) targets.remove(user.getId());
        else targets.put(user.getId(), target);
    }

    // How far a Pokemon has to tip to aim at its target. Tipping moves the part it aims with too, it takes a few goes to line up
    static float computeTilt(float[] row, PokemonEntity entity, float partialTick, double targetInset, float maxTilt,
            Function<Float, Vector3f> endAtTilt) {
        Entity target = row[0] <= 0 ? null : TARGETS.get(entity.getId());
        if (target == null || target.isRemoved()) return 0;
        Vec3 offset = target.getPosition(partialTick).subtract(entity.getPosition(partialTick));
        float distance = (float) (offset.horizontalDistance() - targetInset * target.getBbWidth()) / getPixelSize(entity);
        float height = (float) (offset.y + target.getBbHeight() / 2) / getPixelSize(entity);
        float tilt = 0;
        for (int i = 0; i < 4; i++) {
            Vector3f endPos = endAtTilt.apply(tilt);
            float angle = (float) Mth.atan2(height - endPos.y, Math.max(8, distance + endPos.z)) * Mth.RAD_TO_DEG;
            tilt = Mth.clamp(angle - row[1], -maxTilt, maxTilt);
        }
        return tilt * row[0];
    }

    static ResourceLocation getTexture(PokemonEntity entity, PosableState state) {
        return VaryingModelRepository.INSTANCE.getTexture(entity.getPokemon().getSpecies().getResourceIdentifier(), state);
    }

    static void renderGlow(PosableModel model, RenderContext context, PoseStack poseStack, ResourceLocation texture, int overlay,
            int colour) {
        model.getRootPart().render(context, poseStack, model.getBufferProvider().getBuffer(model.getLayer(texture, true, true, false)),
                LightTexture.FULL_BRIGHT, overlay, colour);
    }
}
