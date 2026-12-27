package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Marowak's bone in Bonemerang while it flies to its target and back. */
public final class Boomerang {
    private static final ResourceLocation THROWS = RaidDenPlus.id("body_acts/boomerang.json");
    private static final int TURNS = 4;
    private static final float TILT = 14;
    private static final float HALF = 7;
    private static final float[] NO_TARGET = {0, 0, -90, 24, 12};

    private record Throws(String bone, float[][] when, Vector3f from, Quaternionf turned, Vector3f to, Quaternionf taken) {
    }

    private static final Map<String, Throws> CLIPS = new HashMap<>();

    private record Goal(Entity who, boolean missed) {
    }

    private static final Map<Integer, Goal> GOALS = new HashMap<>();

    private Boomerang() {
    }

    static void load(ResourceManager resources) {
        CLIPS.clear();
        GOALS.clear();
        try {
            for (Map.Entry<String, JsonElement> e : ClipData.read(resources, THROWS).entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                float[][] when = ClipData.rows(o.getAsJsonArray("throws"), 3);
                float[] from = ClipData.floats(o.getAsJsonArray("from"), 7);
                float[] to = ClipData.floats(o.getAsJsonArray("to"), 7);
                CLIPS.put(e.getKey(),
                        new Throws(o.get("bone").getAsString(), when, new Vector3f(from), rotation(from), new Vector3f(to), rotation(to)));
            }
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Couldn't read how Marowak's bone is thrown, it stays in its hand", ex);
        }
    }

    private static Quaternionf rotation(float[] row) {
        return new Quaternionf(row[3], row[4], row[5], row[6]).normalize();
    }

    public static void setTarget(Entity user, @Nullable Entity target, boolean missed) {
        GOALS.values().removeIf(g -> g.who.isRemoved());
        if (target == null || target == user) {
            GOALS.remove(user.getId());
        } else {
            GOALS.put(user.getId(), new Goal(target, missed));
        }
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state) {
        if (CLIPS.isEmpty() || !(state.getEntity() instanceof PokemonEntity e)) return;
        Throws its = CLIPS.get(clip.file.name + ":" + clip.clip.name());
        if (its == null) return;
        for (float[] when : its.when) {
            if (clip.frame > when[0] && clip.frame < when[2]) {
                ModelPart[] way = clip.way(model, its.bone);
                if (way == null) return;
                Goal goal = GOALS.get(e.getId());
                boolean there = goal != null && !goal.who.isRemoved();
                Vector3f at = new Vector3f();
                Quaternionf turned = new Quaternionf();
                flight(clip.frame, when, its.from, its.turned, its.to, its.taken, there ? targetFrom(e, goal.who) : NO_TARGET,
                        there && goal.missed, at, turned);
                place(way, at, turned);
                return;
            }
        }
    }

    private static float[] targetFrom(PokemonEntity e, Entity target) {
        float by = ClipData.pixel(e);
        Vec3 off = target.position().subtract(e.position());
        Vector3f v = new Vector3f((float) off.x, (float) off.y, (float) off.z).rotateY((e.yBodyRot - 180) * Mth.DEG_TO_RAD).div(by);
        return new float[]{v.x, v.y, v.z, target.getBbHeight() / by, target.getBbWidth() / by};
    }

    static void flight(float frame, float[] when, Vector3f from, Quaternionf turned, Vector3f to, Quaternionf taken, float[] target,
            boolean missed, Vector3f at, Quaternionf turn) {
        float far = (float) Math.hypot(target[0], target[2]);
        float high = target[3];
        float half = target[4] / 2;
        float wide = half + HALF + 5;
        Vector3f ahead = new Vector3f(target[0], 0, target[2]).div(Math.max(1e-6f, far));
        Vector3f right = new Vector3f(-ahead.z, 0, ahead.x);
        Vector3f hit = new Vector3f(target[0], target[1] + Math.max(high * 0.55f, 5), target[2]).fma(-half - 1.5f, ahead);
        if (missed) hit.fma(half + HALF + 8, right);
        if (frame <= when[1]) {
            curve((frame - when[0]) / (when[1] - when[0]), from, new Vector3f(from).fma(0.5f * far, ahead).fma(1.3f * wide, right),
                    new Vector3f(hit).fma(2.3f * wide, right).fma(half + 24, ahead), hit, at);
        } else {
            curve((frame - when[1]) / (when[2] - when[1]), hit, new Vector3f(hit).fma(-0.7f * wide, right).fma(-0.4f * half - 5, ahead),
                    new Vector3f(to).fma(0.35f * far, ahead).fma(-9, right), to, at);
        }
        float share = (frame - when[0]) / (when[2] - when[0]);
        float in = ease(share / 0.15f);
        float out = ease((share - 0.8f) / 0.2f);
        Vector3f tip = turned.transform(new Vector3f(0, 0, -1));
        Quaternionf level = new Quaternionf().rotationTo(tip, new Vector3f(tip.x, 0, tip.z).normalize()).mul(turned);
        turn.rotationAxis(TILT * Math.min(in, 1 - out) * Mth.DEG_TO_RAD, ahead)
                .rotateY(TURNS * Mth.TWO_PI * share)
                .mul(new Quaternionf(turned).slerp(level, in).slerp(taken, out));
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static void curve(float t, Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f to) {
        float s = 1 - t;
        to.set(a).mul(s * s * s).fma(3 * s * s * t, b).fma(3 * s * t * t, c).fma(t * t * t, d);
    }

    private static void place(ModelPart[] way, Vector3f at, Quaternionf turned) {
        Matrix4f on = new Matrix4f();
        for (int i = 0; i < way.length - 1; i++) {
            ModelPart p = way[i];
            on.translate(p.x, p.y, p.z).rotateZYX(p.zRot, p.yRot, p.xRot).scale(p.xScale, p.yScale, p.zScale);
        }
        PartPose feet = way[0].getInitialPose();
        ModelPart part = way[way.length - 1];
        on.invert()
                .translate(feet.x - at.x, feet.y - at.y, feet.z + at.z)
                .rotate(new Quaternionf(-turned.x, -turned.y, turned.z, turned.w));
        part.setPos(on.m30(), on.m31(), on.m32());
        part.setRotation((float) Mth.atan2(on.m12(), on.m22()), (float) Math.asin(Math.clamp(-on.m02(), -1f, 1f)),
                (float) Mth.atan2(on.m01(), on.m00()));
    }
}
