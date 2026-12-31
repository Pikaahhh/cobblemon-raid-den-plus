package dev.raiddenplus.bodyacts;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import com.google.gson.*;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Cobblemon turns every number into a Molang expression, which took seconds and hundreds of MB with our files
public record KeyframeCurve(double[] times, double[] values, boolean smooth) implements BedrockBoneValue {
    public static Gson createGson(String file) {
        boolean isBodyClip = file.contains(BodyFile.GROUP_PREFIX);
        JsonDeserializer<BedrockAnimation> deserializer = (json, type, context) -> {
            Map<String, KeyframeCurve[]> curves = new HashMap<>();
            JsonObject bones = json.getAsJsonObject().getAsJsonObject("bones");
            if (bones != null) {
                for (Map.Entry<String, JsonElement> bone : bones.entrySet()) {
                    JsonObject boneJson = bone.getValue().getAsJsonObject();
                    curves.put(bone.getKey(), new KeyframeCurve[]{read(boneJson, "position", isBodyClip),
                            read(boneJson, "rotation", isBodyClip), read(boneJson, "scale", isBodyClip)});
                }
            }

            BedrockAnimation clip = BedrockAnimationAdapter.INSTANCE.deserialize(json, type, context);
            clip.getBoneTimelines().replaceAll((bone, timeline) -> {
                KeyframeCurve[] boneCurves = curves.get(bone);
                BedrockBoneValue positionCurve = boneCurves[0] == null ? timeline.getPosition() : boneCurves[0];
                BedrockBoneValue rotationCurve = boneCurves[1] == null ? timeline.getRotation() : boneCurves[1];
                BedrockBoneValue scaleCurve = boneCurves[2] == null ? timeline.getScale() : boneCurves[2];
                return new BedrockBoneTimeline(positionCurve, rotationCurve, scaleCurve);
            });
            return clip;
        };
        return new GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                .registerTypeAdapter(BedrockAnimation.class, deserializer).create();
    }

    private static @Nullable KeyframeCurve read(JsonObject bone, String kind, boolean isBodyClip) {
        if (!(bone.get(kind) instanceof JsonObject json) || json.isEmpty()) return null;

        // Cobblemon's smooth keys overshoot when they aren't evenly spaced, which only matters for body clips
        boolean smooth = isBodyClip && json.asMap().values().stream()
                .anyMatch(key -> key instanceof JsonObject keyJson && new JsonPrimitive("catmullrom").equals(keyJson.get("lerp_mode")));
        Map<Double, JsonArray> keys = new TreeMap<>();
        for (Map.Entry<String, JsonElement> key : json.entrySet()) {
            JsonElement value;
            if (smooth && key.getValue() instanceof JsonObject keyJson) value = keyJson.get("post");
            else value = key.getValue();
            if (!(value instanceof JsonArray row) || row.size() != 3) return null;
            for (JsonElement element : row) if (!(element instanceof JsonPrimitive number) || !number.isNumber()) return null;
            keys.put(Double.parseDouble(key.getKey()), row);
        }

        bone.remove(kind);
        double[] times = keys.keySet().stream().mapToDouble(time -> time).toArray();
        double[] values = keys.values().stream().flatMap(row -> row.asList().stream()).mapToDouble(JsonElement::getAsDouble).toArray();
        // Positions need y flipped because it goes down in models
        if (kind.equals("position")) for (int i = 1; i < values.length; i += 3) values[i] *= -1;
        return new KeyframeCurve(times, values, smooth);
    }

    @Override public boolean isEmpty() { return false; }

    @Override
    public Vec3 resolve(double time, MoLangRuntime runtime) {
        int next = 0;
        while (next < times.length && times[next] <= time) next++;
        int i = Math.max(next - 1, 0), j = Math.min(next, times.length - 1);
        if (i == j) return new Vec3(values[3 * i], values[3 * i + 1], values[3 * i + 2]);
        double duration = times[j] - times[i];
        double progress = (time - times[i]) / duration;
        double[] result = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            double start = values[3 * i + axis];
            double change = values[3 * j + axis] - start;
            result[axis] = start + (smooth ? change * progress * progress * (3 - 2 * progress)
                    + (getSlope(i, axis) * (1 - progress) - getSlope(j, axis) * progress) * progress * (1 - progress) * duration
                    : change * progress);
        }
        return new Vec3(result[0], result[1], result[2]);
    }

    private double getSlope(int i, int axis) {
        if (i == 0 || i == times.length - 1) return 0;
        return (values[3 * i + 3 + axis] - values[3 * i - 3 + axis]) / (times[i + 1] - times[i - 1]);
    }
}
