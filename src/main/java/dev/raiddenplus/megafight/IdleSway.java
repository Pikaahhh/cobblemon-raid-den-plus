package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import dev.raiddenplus.bodyacts.DelayedAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.BooleanSupplier;

// Some Megas' moves start and end on the first frame of their idle.
// The idle has moved on by then, so this makes up the difference
public final class IdleSway {
    private static final float FADE_OUT_SECONDS = 0.35f;
    private static final float FADE_IN_SECONDS = 0.4f;
    private static final float BLEND_SECONDS = 0.12f;
    private static final float LOOP_BLEND_SECONDS = 0.15f;
    private static final float LATE_START_SECONDS = 0.1f;
    private static final float MAX_GAP_SECONDS = 0.25f;

    private record Ends(boolean startsOnIdle, boolean endsOnIdle) {}

    private static final Map<String, Ends> ENDS_BY_CLIP = new HashMap<>();
    private static final Map<PosableState, PlayingMove> PLAYING_MOVES = new WeakHashMap<>();

    private IdleSway() {}

    // Draws moves that start and end on the idle without a jump. Empty if it has to be drawn the normal way
    public static Optional<Boolean> draw(PrimaryAnimation primary, PosableModel model, PosableState state, Runnable drawIdle,
            BooleanSupplier drawMove) {
        BedrockActiveAnimation animation = getClip(primary.getAnimation(), state);
        BedrockAnimation idleClip = MegaStands.getMatchingIdle(model, state);
        if (animation == null || idleClip == null || !animation.getAnimation().getName().contains("raid_den_plus")) {
            PLAYING_MOVES.remove(state);
            return Optional.empty();
        }

        BedrockAnimation clip = animation.getAnimation();
        Map<String, ModelPart> parts = model.getRelevantPartsByName();
        Map<String, Joint> resting = Joint.readAll(parts);
        Map<String, Joint> idleStart = Joint.pose(model, state, resting, idleClip, 0);
        float now = state.getAnimationSeconds();
        float seconds = animation instanceof HeldPoseAnimation posing ? posing.getSeconds() : now - animation.getStartedSeconds();
        PlayingMove move = PLAYING_MOVES.get(state);
        if (move != null && move.model != model) move = null;
        if (move == null || move.animation != animation) {
            Ends ends = ENDS_BY_CLIP.computeIfAbsent(clip.getName(), name -> {
                float length = (float) clip.getAnimationLength();
                return new Ends(isOnIdle(clip, Joint.pose(model, state, resting, clip, 0), idleStart),
                        isOnIdle(clip, Joint.pose(model, state, resting, clip, length - 0.001f), idleStart));
            });
            move = new PlayingMove(model, animation, ends, seconds, now, move);
            PLAYING_MOVES.put(state, move);
        }
        move.update(seconds, now);

        Joint.writeAll(parts, resting);
        state.setPoseIntensity(1);
        drawIdle.run();
        Map<String, Joint> idle = Joint.readAll(parts);
        BedrockAnimation movingIdle = MegaStands.getMovingIdle(state);
        if (move.sway > 0 && move.needsDirections()) {
            float joinedAt = now + (move.isEnding ? move.getSecondsLeft(seconds) : -seconds);
            move.setDirections(idleStart, movingIdle == null ? idle : Joint.pose(model, state, resting, movingIdle, joinedAt));
        }
        Joint.writeAll(parts, resting);
        if (!drawMove.getAsBoolean()) {
            Joint.writeAll(parts, resting);
            return Optional.of(false);
        }
        if (primary.getCurve() instanceof MegaActs.Pace pace && pace.getLoopSpan() instanceof float[] span) {
            blendLoop(model, state, resting, clip, seconds, span);
        }

        for (Map.Entry<String, ModelPart> entry : parts.entrySet()) {
            String bone = entry.getKey();
            Joint joint = Joint.read(entry.getValue());
            Joint idleJoint = idle.get(bone);
            BedrockBoneTimeline timeline = clip.getBoneTimelines().get(bone);
            if (timeline != null) {
                joint = move.addSway(bone, joint, idleJoint, idleStart.get(bone)).withUnmoved(timeline, idleJoint);
                joint = idleJoint.mix(joint, move.strength);
            } else joint = idleJoint;
            if (move.lastPose != null && (timeline == null || !(animation instanceof HeldPoseAnimation))) {
                joint = move.lastPose.get(bone).mix(joint, move.blend);
            }
            joint.write(entry.getValue());
        }
        move.drawnPose = Joint.readAll(parts);
        state.setPoseIntensity(0);
        return Optional.of(true);
    }

    // If a move is still being mixed with the idle. You'd see the pose underneath change while it is
    static boolean isShowing(PosableState state) {
        return PLAYING_MOVES.get(state) instanceof PlayingMove move && (move.sway > 0 || move.strength < 1);
    }

    private static @Nullable BedrockActiveAnimation getClip(ActiveAnimation animation, PosableState state) {
        if (animation instanceof DelayedAnimation delayed) return delayed.getStartedClip(state);
        return animation instanceof BedrockActiveAnimation clip ? clip : null;
    }

    private static boolean isOnIdle(BedrockAnimation clip, Map<String, Joint> pose, Map<String, Joint> idleStart) {
        return clip.getBoneTimelines().keySet().stream().filter(pose::containsKey)
                .allMatch(bone -> pose.get(bone).isCloseTo(idleStart.get(bone)));
    }

    // Long moves repeat their middle. This blends the end of it into the start because they don't match up
    private static void blendLoop(PosableModel model, PosableState state, Map<String, Joint> resting, BedrockAnimation clip,
            float seconds, float[] span) {
        float amount = smooth((seconds - span[1] + LOOP_BLEND_SECONDS) / LOOP_BLEND_SECONDS);
        if (amount <= 0) return;
        Map<String, Joint> loopEnd = Joint.readAll(model.getRelevantPartsByName());
        Joint.pose(model, state, resting, clip, seconds - span[1] + span[0]);
        model.getRelevantPartsByName().forEach((bone, part) -> loopEnd.get(bone).mix(Joint.read(part), amount).write(part));
    }

    private static float smooth(float progress) {
        progress = Mth.clamp(progress, 0, 1);
        return progress * progress * (3 - 2 * progress);
    }

    private static final class PlayingMove {
        final PosableModel model;
        final BedrockActiveAnimation animation;
        private final Ends ends;
        private final boolean fadesIn;
        private final float startedAt;
        private final float extraSway;
        private final Map<String, Quaternionf> directions = new HashMap<>();
        final @Nullable Map<String, Joint> lastPose; // What the new move takes over from
        private Map<String, Joint> drawnPose = Map.of();
        private float lastDrawnAt;
        private boolean isEnding;
        float blend;
        float sway;
        float strength;

        PlayingMove(PosableModel model, BedrockActiveAnimation animation, Ends ends, float seconds, float now,
                @Nullable PlayingMove last) {
            this.model = model;
            this.animation = animation;
            this.ends = ends;
            startedAt = now;
            boolean continuesLast = last != null && now - last.lastDrawnAt < MAX_GAP_SECONDS && !last.drawnPose.isEmpty();
            lastPose = continuesLast ? last.drawnPose : null;
            extraSway = continuesLast && animation instanceof HeldPoseAnimation ? last.sway - getStartSway(seconds) : 0;
            fadesIn = !continuesLast && (!ends.startsOnIdle || seconds > LATE_START_SECONDS);
        }

        void update(float seconds, float now) {
            lastDrawnAt = now;
            blend = smooth((now - startedAt) / BLEND_SECONDS);
            strength = fadesIn ? blend : 1;
            if (animation instanceof HeldPoseAnimation posing) strength *= posing.getFadeOut();
            sway = getStartSway(seconds) + extraSway * (1 - blend);
            if (ends.endsOnIdle) sway = Math.max(sway, smooth(1 - getSecondsLeft(seconds) / FADE_IN_SECONDS));
            boolean wasEnding = isEnding;
            isEnding = ends.endsOnIdle && (!ends.startsOnIdle || getSecondsLeft(seconds) < seconds);
            if (sway <= 0 || isEnding != wasEnding) directions.clear();
        }

        private float getSecondsLeft(float seconds) { return (float) animation.getAnimation().getAnimationLength() - seconds; }
        private boolean needsDirections() { return directions.isEmpty(); }

        // A full roll could go either way, so it's picked once
        private void setDirections(Map<String, Joint> idleStart, Map<String, Joint> idle) {
            idle.forEach((bone, joint) -> {
                Quaternionf turn = idleStart.get(bone).getTurnTo(joint);
                directions.put(bone, turn.w < 0 ? negate(turn) : turn);
            });
        }

        private static Quaternionf negate(Quaternionf turn) { return turn.set(-turn.x, -turn.y, -turn.z, -turn.w); }

        private float getStartSway(float seconds) { return ends.startsOnIdle ? 1 - smooth(seconds / FADE_OUT_SECONDS) : 0; }

        Joint addSway(String bone, Joint joint, Joint idle, Joint idleStart) {
            if (sway <= 0) return joint;
            Quaternionf turn = idleStart.getTurnTo(idle);
            if (turn.dot(directions.get(bone)) < 0) negate(turn);
            Quaternionf rotation = joint.getRotation();
            float angle = 2 * (float) Math.acos(Mth.clamp(turn.w, -1, 1));
            if (turn.x * turn.x + turn.y * turn.y + turn.z * turn.z > 1e-10f) rotation.rotateAxis(angle * sway, turn.x, turn.y, turn.z);
            Vector3f position = new Vector3f(idle.position).sub(idleStart.position).mul(sway).add(joint.position);
            return new Joint(position, Joint.toAngles(rotation), new Vector3f(joint.scale).lerp(idle.scale, sway));
        }
    }

    private record Joint(Vector3f position, Vector3f angles, Vector3f scale) {
        static Joint read(ModelPart part) {
            return new Joint(new Vector3f(part.x, part.y, part.z), new Vector3f(part.xRot, part.yRot, part.zRot),
                    new Vector3f(part.xScale, part.yScale, part.zScale));
        }

        static Map<String, Joint> readAll(Map<String, ModelPart> parts) {
            Map<String, Joint> joints = new HashMap<>();
            parts.forEach((bone, part) -> joints.put(bone, read(part)));
            return joints;
        }

        static void writeAll(Map<String, ModelPart> parts, Map<String, Joint> joints) {
            parts.forEach((bone, part) -> joints.get(bone).write(part));
        }

        static Map<String, Joint> pose(PosableModel model, PosableState state, Map<String, Joint> resting, BedrockAnimation clip,
                float seconds) {
            writeAll(model.getRelevantPartsByName(), resting);
            clip.run(model, state, seconds, 0, 0, 0, 1);
            return readAll(model.getRelevantPartsByName());
        }

        // Turns a rotation back into angles for a bone. Quaternionf's own version of this gives the wrong ones
        static Vector3f toAngles(Quaternionf rotation) { return new Matrix3f().set(rotation).getEulerAnglesZYX(new Vector3f()); }

        Quaternionf getTurnTo(Joint other) { return getRotation().conjugate().mul(other.getRotation()); }
        Quaternionf getRotation() { return new Quaternionf().rotationZYX(angles.z, angles.y, angles.x); }

        void write(ModelPart part) {
            part.setPos(position.x, position.y, position.z);
            part.setRotation(angles.x, angles.y, angles.z);
            part.xScale = scale.x;
            part.yScale = scale.y;
            part.zScale = scale.z;
        }

        Joint mix(Joint other, float amount) {
            if (amount <= 0) return this;
            if (amount >= 1) return other;
            return new Joint(new Vector3f(position).lerp(other.position, amount),
                    toAngles(getRotation().slerp(other.getRotation(), amount)), new Vector3f(scale).lerp(other.scale, amount));
        }

        Joint withUnmoved(BedrockBoneTimeline timeline, Joint idle) {
            return new Joint(timeline.getPosition().isEmpty() ? idle.position : position,
                    timeline.getRotation().isEmpty() ? idle.angles : angles, timeline.getScale().isEmpty() ? idle.scale : scale);
        }

        boolean isCloseTo(Joint other) {
            return Math.abs(getRotation().dot(other.getRotation())) > 0.9999f && position.distance(other.position) < 0.3f
                    && scale.distance(other.scale) < 0.1f;
        }
    }
}
