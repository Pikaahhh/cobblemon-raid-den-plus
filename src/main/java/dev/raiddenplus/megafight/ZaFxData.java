package dev.raiddenplus.megafight;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class ZaFxData {
    record Emitter(
            @SerializedName("n") String name,
            @SerializedName("tex") String texture,
            @SerializedName("div") int[] sheetGrid,
            @SerializedName("add") int additive,
            @SerializedName("fr") @Nullable Frames frames,
            @SerializedName("uv") float[] uvWindow,
            @SerializedName("bb") int facing,
            @SerializedName("prim") @Nullable String mesh,
            int life,
            @SerializedName("lr") int maxExtraLife,
            // When it makes particles. If it ever stops, start frame, how long, how many, frames between, how much that varies
            @SerializedName("em") float[] emission,
            @SerializedName("sh") float[] spawnShape,
            @SerializedName("tr") float[] offset,
            @SerializedName("er") float[] tilt,
            // How particles fly off. Speed out, speed forward, which way forward is (x, y, z), spread in degrees, how much the speed varies
            @SerializedName("v") float[] launch,
            @SerializedName("air") float speedKept,
            @SerializedName("grav") float[] gravity,
            @SerializedName("col") float[][] colourKeys,
            @SerializedName("glow") float glowStrength,
            @SerializedName("alp") float[][] alphaKeys,
            @SerializedName("sc") float[] baseSize,
            @SerializedName("scr") float[] sizeRandomness,
            @SerializedName("sca") float[][] sizeKeys,
            @SerializedName("rot") float[] rotation) {

        boolean isGlowing() { return additive != 0; }
        int getPictureCount() { return sheetGrid[0] * sheetGrid[1]; }
    }

    record Frames(@SerializedName("t") int @Nullable [] pictures, @SerializedName("f") int framesEach, @SerializedName("m") int playMode) {}

    record Prim(@SerializedName("p") float[] positions, @SerializedName("uv") float[] uvs, @SerializedName("a") float @Nullable [] alphas,
            @SerializedName("i") int[] triangles) {}

    private record Set(@SerializedName("e") List<Emitter> emitters) {}

    private static final Map<String, Set> EFFECTS = read("cmn.json", new TypeToken<>() {});
    private static final Map<String, Prim> MESHES = read("prims.json", new TypeToken<>() {});

    private ZaFxData() {}

    static @Nullable List<Emitter> getEmitters(String name) {
        Set effect = EFFECTS.get(name);
        if (effect == null) return null;
        return effect.emitters;
    }

    static Prim getMesh(String name) { return MESHES.get(name); }

    private static <T> Map<String, T> read(String file, TypeToken<Map<String, T>> type) {
        try (var in = new InputStreamReader(ZaFxData.class.getResourceAsStream("/assets/raid_den_plus/za_fx/" + file),
                StandardCharsets.UTF_8)) {
            return new Gson().fromJson(in, type);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read {}", file, e);
            return Map.of();
        }
    }
}
