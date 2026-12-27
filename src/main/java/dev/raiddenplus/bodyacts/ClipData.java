package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.util.List;
import java.util.Map;

/** Reads the per-frame data that goes with body clips. */
final class ClipData {
    private ClipData() {
    }

    static JsonObject read(ResourceManager resources, ResourceLocation id) throws IOException {
        try (InputStreamReader in = new InputStreamReader(resources.getResourceOrThrow(id).open(), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    static float[] floats(JsonArray array) {
        return floats(array, array.size());
    }

    static float[] floats(JsonArray array, int count) {
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }

    static float[][] rows(JsonArray array) {
        float[][] out = new float[array.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = floats(array.get(i).getAsJsonArray());
        }
        return out;
    }

    static float[][] rows(JsonArray array, int width) {
        float[][] out = new float[array.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = floats(array.get(i).getAsJsonArray(), width);
        }
        return out;
    }

    static void readPoints(ResourceManager resources, ResourceLocation id, Map<String, Vector3f[]> into) throws IOException {
        for (Map.Entry<String, JsonElement> file : read(resources, id).entrySet()) {
            for (Map.Entry<String, JsonElement> clip : file.getValue().getAsJsonObject().entrySet()) {
                List<JsonElement> rows = clip.getValue().getAsJsonArray().asList();
                Vector3f[] points = rows.stream().map(row -> new Vector3f(floats(row.getAsJsonArray(), 3))).toArray(Vector3f[]::new);
                into.put(file.getKey() + "/" + clip.getKey(), points);
            }
        }
    }

    static float[] rowAt(float[][] rows, float frame) {
        float at = Mth.clamp(frame, 0, rows.length - 1);
        int i = Math.min((int) at, rows.length - 2);
        float[] out = new float[rows[i].length];
        for (int k = 0; k < out.length; k++) {
            out[k] = Mth.lerp(at - i, rows[i][k], rows[i + 1][k]);
        }
        return out;
    }

    static @Nullable BodyClip playing(PosableState state) {
        return state.getPrimaryAnimation() instanceof PrimaryAnimation primary && primary.getAnimation() instanceof BodyClip clip
                && clip.shown > 0 ? clip : null;
    }

    static @Nullable BodyClip playing(PokemonEntity pokemon) {
        return pokemon.getDelegate() instanceof PosableState state ? playing(state) : null;
    }

    static float scale(PokemonEntity pokemon) {
        return pokemon.getPokemon().getForm().getBaseScale() * pokemon.getPokemon().getScaleModifier() * pokemon.getScale();
    }

    static float pixel(PokemonEntity pokemon) {
        return scale(pokemon) / 16;
    }

    static Vector3f facing(PokemonEntity pokemon, Vector3f offset, float partial) {
        return offset.rotateY((180 - Mth.rotLerp(partial, pokemon.yBodyRotO, pokemon.yBodyRot)) * Mth.DEG_TO_RAD);
    }

    static Vec3 inWorld(PokemonEntity pokemon, Vector3f point, float partial) {
        Vector3f offset = facing(pokemon, point.mul(pixel(pokemon)), partial);
        return pokemon.getPosition(partial).add(offset.x, offset.y, offset.z);
    }

    static @Nullable Vec3 pointAt(@Nullable Entity user, Map<String, Vector3f[]> points, float partial) {
        if (!(user instanceof PokemonEntity pokemon) || !(playing(pokemon) instanceof BodyClip clip)) return null;
        Vector3f[] frames = points.get(clip.file.name + "/" + clip.clip.name());
        if (frames == null || frames.length < 2) return null;
        float frame = Mth.clamp(clip.frame, 0, frames.length - 1);
        int i = Math.min((int) frame, frames.length - 2);
        Vector3f point = new Vector3f(frames[0]).lerp(new Vector3f(frames[i]).lerp(frames[i + 1], frame - i), clip.shown);
        return inWorld(pokemon, point, partial);
    }
}
