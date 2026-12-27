package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** A body clip being played on one Pokémon. */
final class BodyClip implements ActiveAnimation, Function1<Float, Float> {
    private static final float NOTHING = -0.97f;
    private static final float FADE_IN = 0.12f;
    private static final float FADE_OUT = 0.22f;
    private static final float AIR_IN = 0.3f;
    private static final float AIR_OUT = 0.45f;

    final BodyFile file;
    final BodyFile.Clip clip;
    private final ModelPart[] parts;
    private final float wait, from, all;
    private final boolean stays;
    private final @Nullable ShutEyes eyes;
    private final boolean goesOn;
    private final float fadeIn, fadeOut;
    private float started = -1;
    private @Nullable PosableModel startedOn;
    float frame, shown;

    BodyClip(BodyFile file, BodyFile.Clip clip, ModelPart[] parts, float wait, float from, float stays, @Nullable ShutEyes eyes,
            boolean goesOn) {
        this.file = file;
        this.clip = clip;
        this.parts = parts;
        this.wait = wait;
        this.from = from;
        this.stays = stays > 0;
        this.eyes = eyes;
        this.goesOn = goesOn;
        boolean air = clip.name().endsWith(BodyActs.AIR);
        fadeIn = air ? AIR_IN : FADE_IN;
        fadeOut = air ? AIR_OUT : FADE_OUT;
        all = this.stays ? Math.max(stays, clip.seconds()) : wait + clip.seconds() - from;
    }

    @Override
    public boolean isTransition() {
        return false;
    }

    @Override
    public float getDuration() {
        return all;
    }

    @Override
    public boolean getEnduresPrimaryAnimations() {
        return false;
    }

    @Override
    public void start(PosableState state) {
        started = state.getAnimationSeconds();
    }

    @Override
    public Float invoke(Float part) {
        float t = part * all - wait;
        float k = goesOn ? 1 : Mth.clamp(t / fadeIn, 0, 1);
        if (!stays) k = Math.min(k, Mth.clamp((all - wait - t) / fadeOut, 0, 1));
        return k * k * (3 - 2 * k);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        float t = state.getAnimationSeconds() - started;
        shown = strength;
        if (startedOn == null) startedOn = model;
        if (t > all && !stays || startedOn != model) return false;
        if (strength <= 0) return true;
        float at = Math.max(0, t - wait) + from;
        float frame = clip.frame(at);
        this.frame = frame;
        float[] v = new float[3];
        boolean going = !stays && strength < 1 && t > all / 2;
        if (going && home == null) home = homes();
        if (clip.keeps()) idle(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
        if (clip.wings() != null) {
            wings(clip.wings(), frame >= clip.wings().from() && frame < clip.wings().to() && strength > 0.97f);
        }
        for (int i = 0; i < clip.channels().length; i++) {
            BodyFile.Channel c = clip.channels()[i];
            ModelPart part = parts[c.bone()];
            if (part == null) continue;
            if ((Object) part == model.getRootPart()) BodyActs.MOVED.add(part);
            c.value(frame, v);
            switch (c.what()) {
                case BodyFile.TURN -> {
                    if (going) home[i].turn(part, v);
                    part.xRot += v[0] * Mth.DEG_TO_RAD * strength;
                    part.yRot += v[1] * Mth.DEG_TO_RAD * strength;
                    part.zRot += v[2] * Mth.DEG_TO_RAD * strength;
                }
                case BodyFile.PLACE -> {
                    part.x += v[0] * strength;
                    part.y -= v[1] * strength;
                    part.z += v[2] * strength;
                }
                default -> {
                    part.xScale *= v[0] < NOTHING ? 0 : 1 + v[0] * strength;
                    part.yScale *= v[1] < NOTHING ? 0 : 1 + v[1] * strength;
                    part.zScale *= v[2] < NOTHING ? 0 : 1 + v[2] * strength;
                }
            }
        }
        Maw.turnBones(this, model, state, strength);
        Brow.turnBones(this, model, state, strength);
        Aim.turnBones(this, model, state, strength);
        Boomerang.turnBones(this, model, state);
        if (eyes != null) eyes.run(model, state, at, clip, strength);
        HeartTail.hideOwnTail(model, this);
        return true;
    }

    private void idle(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        Pose pose = state.getCurrentPose() == null ? null : model.getPoses().get(state.getCurrentPose());
        if (pose == null) return;
        BodyFile.Channel[] all = clip.channels();
        float[] was = new float[3 * all.length];
        for (int i = 0; i < all.length; i++) {
            if (parts[all[i].bone()] instanceof ModelPart part) {
                boolean turn = all[i].what() == BodyFile.TURN;
                boolean place = all[i].what() == BodyFile.PLACE;
                was[3 * i] = turn ? part.xRot : place ? part.x : part.xScale;
                was[3 * i + 1] = turn ? part.yRot : place ? part.y : part.yScale;
                was[3 * i + 2] = turn ? part.zRot : place ? part.z : part.zScale;
            }
        }
        for (PoseAnimation a : pose.getAnimations()) {
            a.apply(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
        }
        for (int i = 0; i < all.length; i++) {
            if (parts[all[i].bone()] instanceof ModelPart part) {
                float x = was[3 * i];
                float y = was[3 * i + 1];
                float z = was[3 * i + 2];
                switch (all[i].what()) {
                    case BodyFile.TURN -> part.setRotation(x, y, z);
                    case BodyFile.PLACE -> part.setPos(x, y, z);
                    default -> {
                        part.xScale = x;
                        part.yScale = y;
                        part.zScale = z;
                    }
                }
            }
        }
    }

    float @Nullable [] on(PosableState state) {
        float t = state.getAnimationSeconds() - started;
        return started < 0 || stays || t < 0 || t > all - fadeOut ? null : new float[]{Math.max(0, wait - t), Math.max(0, t - wait) + from};
    }

    ModelPart @Nullable [] way(PosableModel model, String bone) {
        return file.way(model, parts, bone);
    }

    private record Home(boolean over, float x, float y, float z) {
        void turn(ModelPart part, float[] v) {
            if (over) over(part, v);
            v[0] += x;
            v[1] += y;
            v[2] += z;
        }

        private static void over(ModelPart part, float[] v) {
            v[0] += 180;
            v[1] = 180 - v[1] - 2 * part.getInitialPose().yRot * Mth.RAD_TO_DEG;
            v[2] += 180;
        }

        static Home of(ModelPart part, float[] first, float[] last) {
            Home best = null;
            float least = Float.MAX_VALUE;
            for (int k = 0; k < 2; k++) {
                float[] v = last.clone();
                if (k == 1) over(part, v);
                float off = 0;
                for (int j = 0; j < 3; j++) {
                    float turns = -360 * Math.round((v[j] - first[j]) / 360);
                    off += Math.abs(v[j] + turns - first[j]);
                    v[j] = turns;
                }
                if (off < least - 1) {
                    least = off;
                    best = new Home(k == 1, v[0], v[1], v[2]);
                }
            }
            return best;
        }
    }

    private Home @Nullable [] home;

    private Home[] homes() {
        Home[] out = new Home[clip.channels().length];
        float[] first = new float[3];
        float[] last = new float[3];
        for (int i = 0; i < out.length; i++) {
            BodyFile.Channel c = clip.channels()[i];
            if (c.what() != BodyFile.TURN || parts[c.bone()] == null) continue;
            c.value(0, first);
            c.value(clip.frame(clip.seconds()), last);
            out[i] = Home.of(parts[c.bone()], first, last);
        }
        return out;
    }

    private void wings(BodyFile.Wings wings, boolean spread) {
        for (int i : wings.spread()) {
            if (parts[i] instanceof ModelPart part) {
                if (spread) part.visible = true;
                float size = spread ? 1 : 0;
                part.xScale = part.yScale = part.zScale = size;
            }
        }
        if (spread) {
            for (int i : wings.folded()) {
                if (parts[i] instanceof ModelPart part) part.xScale = part.yScale = part.zScale = 0;
            }
        }
    }
}
