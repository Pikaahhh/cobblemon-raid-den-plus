package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

public final class Boomerang {
    private static final float[] DEFAULT_TARGET = {0, 0, -90, 24, 12};

    private record Throws(String bone, float[][] throwFrames, Vector3f throwPosition, Quaternionf throwRotation, Vector3f catchPosition,
            Quaternionf catchRotation) {}

    private record ThrowTarget(Entity target, boolean missed) {}

    private static final Map<String, Throws> THROWS_BY_CLIP = new HashMap<>();
    private static final Map<Integer, ThrowTarget> TARGETS = new HashMap<>();

    private Boomerang() {}

    static void load(ResourceManager resources) {
        THROWS_BY_CLIP.clear();
        TARGETS.clear();
        ClipData.load(resources, "body_acts/boomerang.json", "Couldn't read how Marowak's bone is thrown, it stays in its hand", json -> {
            for (Map.Entry<String, JsonElement> clip : json.entrySet()) {
                JsonObject throwJson = clip.getValue().getAsJsonObject();
                float[][] frames = ClipData.toRows(throwJson.getAsJsonArray("throws"), 3);
                float[] from = ClipData.toFloats(throwJson.getAsJsonArray("from"), 7);
                float[] to = ClipData.toFloats(throwJson.getAsJsonArray("to"), 7);
                THROWS_BY_CLIP.put(clip.getKey(), new Throws(throwJson.get("bone").getAsString(), frames, new Vector3f(from),
                        readRotation(from), new Vector3f(to), readRotation(to)));
            }
        });
    }

    private static Quaternionf readRotation(float[] row) {
        return new Quaternionf(row[3], row[4], row[5], row[6]).normalize();
    }

    public static void setTarget(Entity user, @Nullable Entity target, boolean missed) {
        TARGETS.values().removeIf(throwTarget -> throwTarget.target.isRemoved());
        if (target == null || target == user) TARGETS.remove(user.getId());
        else TARGETS.put(user.getId(), new ThrowTarget(target, missed));
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state) {
        if (THROWS_BY_CLIP.isEmpty() || !(state.getEntity() instanceof PokemonEntity entity)) return;
        Throws thrown = THROWS_BY_CLIP.get(clip.file.name + ":" + clip.clip.name());
        if (thrown == null) return;
        for (float[] frames : thrown.throwFrames) {
            if (clip.frame <= frames[0] || clip.frame >= frames[2]) continue;
            List<ModelPart> path = clip.getBonePath(model, thrown.bone);
            if (path != null) fly(path, clip.frame, frames, thrown, entity);
            return;
        }
    }

    private static void fly(List<ModelPart> path, float frame, float[] frames, Throws thrown, PokemonEntity entity) {
        ThrowTarget throwTarget = TARGETS.get(entity.getId());
        boolean hasTarget = throwTarget != null && !throwTarget.target.isRemoved();
        float[] target = DEFAULT_TARGET;
        if (hasTarget) target = getTargetBox(entity, throwTarget.target);
        float distance = (float) Math.hypot(target[0], target[2]);
        float halfWidth = target[4] / 2;
        float swingWidth = halfWidth + 12;
        Vector3f ahead = new Vector3f(target[0], 0, target[2]).div(Math.max(1e-6f, distance));
        Vector3f right = new Vector3f(-ahead.z, 0, ahead.x);
        Vector3f hit = new Vector3f(target[0], target[1] + Math.max(target[3] * 0.55f, 5), target[2]).fma(-halfWidth - 1.5f, ahead);
        if (hasTarget && throwTarget.missed) hit.fma(halfWidth + 15, right);
        Vector3f pos;
        if (frame <= frames[1]) {
            Vector3f leaves = new Vector3f(thrown.throwPosition).fma(0.5f * distance, ahead).fma(1.3f * swingWidth, right);
            Vector3f arrives = new Vector3f(hit).fma(2.3f * swingWidth, right).fma(halfWidth + 24, ahead);
            pos = curve((frame - frames[0]) / (frames[1] - frames[0]), thrown.throwPosition, leaves, arrives, hit);
        } else {
            Vector3f leaves = new Vector3f(hit).fma(-0.7f * swingWidth, right).fma(-0.4f * halfWidth - 5, ahead);
            Vector3f arrives = new Vector3f(thrown.catchPosition).fma(0.35f * distance, ahead).fma(-9, right);
            pos = curve((frame - frames[1]) / (frames[2] - frames[1]), hit, leaves, arrives, thrown.catchPosition);
        }

        float progress = (frame - frames[0]) / (frames[2] - frames[0]);
        float levelling = ease(progress / 0.15f);
        float catching = ease((progress - 0.8f) / 0.2f);
        Vector3f tip = thrown.throwRotation.transform(new Vector3f(0, 0, -1));
        Quaternionf level = new Quaternionf().rotationTo(tip, new Vector3f(tip.x, 0, tip.z).normalize()).mul(thrown.throwRotation);
        Quaternionf turn = new Quaternionf().rotationAxis(14 * Math.min(levelling, 1 - catching) * Mth.DEG_TO_RAD, ahead)
                .rotateY(4 * Mth.TWO_PI * progress).mul(new Quaternionf(thrown.throwRotation).slerp(level, levelling)
                .slerp(thrown.catchRotation, catching));
        place(path, pos, turn);
    }

    private static float[] getTargetBox(PokemonEntity entity, Entity target) {
        float pixelSize = ClipData.getPixelSize(entity);
        Vec3 offset = target.position().subtract(entity.position());
        Vector3f vector = offset.toVector3f().rotateY((entity.yBodyRot - 180) * Mth.DEG_TO_RAD).div(pixelSize);
        return new float[]{vector.x, vector.y, vector.z, target.getBbHeight() / pixelSize, target.getBbWidth() / pixelSize};
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static Vector3f curve(float t, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        float s = 1 - t;
        return new Vector3f(a).mul(s * s * s).fma(3 * s * s * t, b).fma(3 * s * t * t, c).fma(t * t * t, d);
    }

    // The bone is still attached to the hand so this undoes whatever the arm does
    private static void place(List<ModelPart> path, Vector3f pos, Quaternionf turned) {
        Matrix4f transform = new Matrix4f();
        for (ModelPart part : path.subList(0, path.size() - 1)) {
            transform.translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot)
                    .scale(part.xScale, part.yScale, part.zScale);
        }
        PartPose rootPose = path.getFirst().getInitialPose();
        transform.invert().translate(rootPose.x - pos.x, rootPose.y - pos.y, rootPose.z + pos.z)
                .rotate(new Quaternionf(-turned.x, -turned.y, turned.z, turned.w));
        ModelPart bone = path.getLast();
        bone.setPos(transform.m30(), transform.m31(), transform.m32());
        bone.setRotation((float) Mth.atan2(transform.m12(), transform.m22()), (float) Math.asin(Math.clamp(-transform.m02(), -1f, 1f)),
                (float) Mth.atan2(transform.m01(), transform.m00()));
    }
}
