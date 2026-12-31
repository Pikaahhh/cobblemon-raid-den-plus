package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockBoneTimeline;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.util.MoLangExtensionsKt;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

final class BodyClip implements ActiveAnimation, Function1<Float, Float> {
    private static final float HIDDEN_SCALE = 0.03f;

    final BodyFile file;
    final BodyFile.Clip clip;
    private final BedrockAnimation animation;
    private final Map<String, ModelPart> parts;
    private final List<MovedBone> movedBones;
    private final float delay;
    private final float startAt;
    private final float length;
    private final float totalSeconds;
    private final float fadeIn;
    private final float fadeOut;
    private final boolean holdsLastFrame;
    private final boolean continues;
    private final @Nullable ShutEyes eyes;

    private float startedAt = -1;
    private float stoppedAt = Float.MAX_VALUE;
    private @Nullable PosableModel startModel;
    private EndTurn @Nullable [] endTurns;
    float frame, shownStrength; // 30 frames a second

    private record MovedBone(ModelPart part, BedrockBoneTimeline timeline) {
        float[] getRotation(float seconds) {
            Vec3 rotation = timeline.getRotation().resolve(seconds, MoLangExtensionsKt.getGenericRuntime());
            return new float[]{(float) rotation.x, (float) rotation.y, (float) rotation.z};
        }
    }

    BodyClip(BodyFile file, BodyFile.Clip clip, Map<String, ModelPart> parts, float delay, float startAt, float minHoldSeconds,
            @Nullable ShutEyes eyes, boolean continues) {
        this.file = file;
        this.clip = clip;
        this.parts = parts;
        this.delay = delay;
        this.startAt = startAt;
        this.holdsLastFrame = minHoldSeconds > 0;
        this.eyes = eyes;
        this.continues = continues;
        animation = file.getAnimation(clip);
        double end = animation.getAnimationLength();
        // Rounding up would go past the end and Cobblemon stops playing there
        length = (float) end > end ? Math.nextDown((float) end) : (float) end;
        movedBones = animation.getBoneTimelines().entrySet().stream().filter(bone -> parts.containsKey(bone.getKey()))
                .map(bone -> new MovedBone(parts.get(bone.getKey()), bone.getValue())).toList();
        boolean air = clip.name().endsWith(BodyActs.AIR_SUFFIX);
        if (air) {
            fadeIn = 0.3f;
            fadeOut = 0.45f;
        } else {
            fadeIn = 0.12f;
            fadeOut = 0.22f;
        }
        totalSeconds = this.holdsLastFrame ? Math.max(minHoldSeconds, length) : delay + length - startAt;
    }

    @Override public boolean isTransition() { return false; }
    @Override public float getDuration() { return totalSeconds; }
    @Override public boolean getEnduresPrimaryAnimations() { return false; }
    @Override public void start(PosableState state) { startedAt = state.getAnimationSeconds(); }
    void stop(PosableState state) { stoppedAt = Math.min(stoppedAt, state.getAnimationSeconds() - startedAt); }
    boolean isClip(String file, String act) { return this.file.name.equals(file) && clip.name().equals(act); }

    @Nullable List<ModelPart> getBonePath(PosableModel model, String bone) {
        return file.getBonePath(model, parts, bone);
    }

    @Nullable ModelPart getPart(PosableModel model, String bone) {
        List<ModelPart> path = getBonePath(model, bone);
        if (path == null) return null;
        return path.getLast();
    }

    @Override
    public Float invoke(Float part) {
        float time = part * totalSeconds - delay;
        float fade = continues ? 1 : Mth.clamp(time / fadeIn, 0, 1);
        if (!holdsLastFrame) fade = Math.min(fade, Mth.clamp((totalSeconds - delay - time) / fadeOut, 0, 1));
        fade = Math.min(fade, Mth.clamp((stoppedAt + fadeOut - part * totalSeconds) / fadeOut, 0, 1));
        return fade * fade * (3 - 2 * fade);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        float time = state.getAnimationSeconds() - startedAt;
        shownStrength = strength;
        if (startModel == null) startModel = model;
        // Stops once it's over or if the model changed, like when it Mega Evolves
        if (time > totalSeconds && !holdsLastFrame || time > stoppedAt + fadeOut || startModel != model) return false;
        if (strength <= 0) return true;
        float clipTime = Math.max(0, time - delay) + startAt;
        float frameTime = Math.min(clipTime, length);
        frame = frameTime * 30;
        boolean ending = !holdsLastFrame && strength < 1 && time > totalSeconds / 2;
        if (ending && endTurns == null) endTurns = movedBones.stream().map(bone -> EndTurn.create(bone, length)).toArray(EndTurn[]::new);
        if (!clip.stopsIdle()) applyIdle(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
        if (clip.wings() != null) {
            showWings(clip.wings(), frame >= clip.wings().startFrame() && frame < clip.wings().endFrame() && strength > 0.97f);
        }
        animation.run(context, parts, model.getRootPart(), state, frameTime, limbSwing, limbSwingAmount, age, strength);
        for (int i = 0; i < movedBones.size(); i++) {
            ModelPart part = movedBones.get(i).part;
            BedrockBoneTimeline timeline = movedBones.get(i).timeline;
            if ((Object) part == model.getRootPart()) BodyActs.MOVED_ROOTS.add(part);
            if (ending) endTurns[i].apply(movedBones.get(i), frameTime, strength);
            if (timeline.getScale().isEmpty()) continue;
            Vec3 size = timeline.getScale().resolve(frameTime, state.getRuntime());
            if (size.x < HIDDEN_SCALE) part.xScale = 0;
            if (size.y < HIDDEN_SCALE) part.yScale = 0;
            if (size.z < HIDDEN_SCALE) part.zScale = 0;
        }

        BeamMouth.turnBones(this, model, state, strength);
        UrsalunaBeam.turnBones(this, model, state, strength);
        Aim.turnBones(this, model, state, strength);
        Boomerang.turnBones(this, model, state);
        if (eyes != null) eyes.run(model, state, clipTime, clip, length, strength);
        HeartTail.hideOwnTail(model, this);
        return true;
    }

    private void applyIdle(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        Pose pose = state.getCurrentPose() == null ? null : model.getPoses().get(state.getCurrentPose());
        if (pose == null) return;

        List<ModelPart> before = movedBones.stream().map(bone -> {
            ModelPart copy = new ModelPart(List.of(), Map.of());
            copy.copyFrom(bone.part);
            return copy;
        }).toList();
        for (PoseAnimation animation : pose.getAnimations()) {
            animation.apply(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
        }
        for (int i = 0; i < before.size(); i++) {
            ModelPart part = movedBones.get(i).part;
            ModelPart old = before.get(i);
            BedrockBoneTimeline timeline = movedBones.get(i).timeline;
            if (!timeline.getRotation().isEmpty()) part.setRotation(old.xRot, old.yRot, old.zRot);
            if (!timeline.getPosition().isEmpty()) part.setPos(old.x, old.y, old.z);
            if (timeline.getScale().isEmpty()) continue;
            part.xScale = old.xScale;
            part.yScale = old.yScale;
            part.zScale = old.zScale;
        }
    }

    private void showWings(BodyFile.Wings wings, boolean spread) {
        for (String wing : wings.spread()) {
            if (spread && parts.get(wing) instanceof ModelPart part) part.visible = true;
            setSize(parts.get(wing), spread ? 1 : 0);
        }
        if (spread) for (String wing : wings.folded()) setSize(parts.get(wing), 0);
    }

    private static void setSize(@Nullable ModelPart part, float size) {
        if (part != null) part.xScale = part.yScale = part.zScale = size;
    }

    float @Nullable [] getTiming(PosableState state) {
        float time = state.getAnimationSeconds() - startedAt;
        if (startedAt < 0 || holdsLastFrame || time < 0 || time > Math.min(totalSeconds - fadeOut, stoppedAt)) return null;
        return new float[]{Math.max(0, delay - time), Math.max(0, time - delay) + startAt};
    }

    float getSize(String bone) {
        BedrockBoneTimeline timeline = animation.getBoneTimelines().get(bone);
        if (timeline == null || timeline.getScale().isEmpty()) return 1;
        Vec3 size = timeline.getScale().resolve(frame / 30, MoLangExtensionsKt.getGenericRuntime());
        return (float) Math.max(0, (size.x + size.z) / 2);
    }

    // Ends on the same pose without spinning all the way back while it fades out. Flipping all three axes looks the same
    private record EndTurn(boolean flipped, float x, float y, float z) {
        void apply(MovedBone bone, float seconds, float strength) {
            float[] current = bone.getRotation(seconds);
            float[] angles = current.clone();
            if (flipped) flip(bone.part, angles);
            bone.part.xRot += (angles[0] + x - current[0]) * Mth.DEG_TO_RAD * strength;
            bone.part.yRot += (angles[1] + y - current[1]) * Mth.DEG_TO_RAD * strength;
            bone.part.zRot += (angles[2] + z - current[2]) * Mth.DEG_TO_RAD * strength;
        }

        private static void flip(ModelPart part, float[] angles) {
            angles[0] += 180;
            angles[1] = 180 - angles[1] - 2 * part.getInitialPose().yRot * Mth.RAD_TO_DEG;
            angles[2] += 180;
        }

        static EndTurn create(MovedBone bone, float length) {
            float[] first = bone.getRotation(0);
            EndTurn best = null;
            float smallestTurn = Float.MAX_VALUE;
            for (boolean flipped : new boolean[]{false, true}) {
                float[] angles = bone.getRotation(length);
                if (flipped) flip(bone.part, angles);
                float totalTurn = 0;
                for (int axis = 0; axis < 3; axis++) {
                    float fullTurns = -360 * Math.round((angles[axis] - first[axis]) / 360);
                    totalTurn += Math.abs(angles[axis] + fullTurns - first[axis]);
                    angles[axis] = fullTurns;
                }
                if (totalTurn < smallestTurn - 1) {
                    smallestTurn = totalTurn;
                    best = new EndTurn(flipped, angles[0], angles[1], angles[2]);
                }
            }
            return best;
        }
    }
}
