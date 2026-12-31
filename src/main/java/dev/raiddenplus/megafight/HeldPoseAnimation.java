package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class HeldPoseAnimation extends BedrockActiveAnimation {
    private static final float BLEND_IN_SECONDS = 0.12f;
    private static final float BLEND_OUT_SECONDS = 0.3f;
    private static final float STOP_SECONDS = 0.15f;
    private static final float CATCH_UP_SHARE = 0.6f;
    private static final float MAX_BEHIND_SECONDS = 0.03f;

    private @Nullable HeldPoseAnimation previous;
    private @Nullable BedrockActiveAnimation previousModelAnimation; // Only set if the last one was one of the model's own
    private @Nullable PoseType currentPose;

    private final List<String> shownBones;
    private final Map<String, float[]> corrections = new HashMap<>();
    private final float length;

    private float previousWeight;
    private float seconds;
    private float lastStateSeconds = -1;
    private float secondsSinceStop = -1;
    private float shareAtStop;
    private float secondsSinceStart;
    private long startedAtMillis;

    private HeldPoseAnimation(BedrockAnimation clip, @Nullable HeldPoseAnimation previous, List<String> shownBones) {
        super(clip);
        this.previous = previous;
        this.shownBones = shownBones;
        length = (float) clip.getAnimationLength();
    }

    static void play(PosableState state, BedrockAnimation clip, List<String> shownBones) {
        HeldPoseAnimation previous = getCurrent(state);
        HeldPoseAnimation next = new HeldPoseAnimation(clip, previous, shownBones);
        if (previous != null) previous.previous = null;
        else if (state.getPrimaryAnimation() instanceof PrimaryAnimation primary
                && primary.getAnimation() instanceof BedrockActiveAnimation animation && !MegaFightAnims.isCry(primary)) {
            next.previousModelAnimation = animation;
            next.previousWeight = Mth.clamp(primary.getCurve()
                    .invoke(Mth.clamp((state.getAnimationSeconds() - primary.getStarted()) / primary.getDuration(), 0, 1)), 0, 1);
        }
        state.addPrimaryAnimation(new PrimaryAnimation(next, part -> next.updateShare(state), Set.of(), false));
    }

    static @Nullable HeldPoseAnimation getCurrent(PosableState state) {
        if (state.getPrimaryAnimation() instanceof PrimaryAnimation animation
                && animation.getAnimation() instanceof HeldPoseAnimation posing) {
            return posing;
        }
        return null;
    }

    static void stop(PosableState state) {
        HeldPoseAnimation posing = getCurrent(state);
        if (posing == null || posing.isStopped()) return;
        posing.shareAtStop = posing.getShare();
        posing.previousModelAnimation = null;
        posing.secondsSinceStop = 0;
    }

    boolean isStopped() { return secondsSinceStop >= 0; }
    @Override public float getDuration() { return length + BLEND_OUT_SECONDS; }

    @Override
    public void start(PosableState state) {
        super.start(state);
        startedAtMillis = MegaFightClock.getMillis();
    }

    private float updateShare(PosableState state) {
        advance(state);
        float share = getShare();
        // Swaps the pose underneath, but only while nobody can see it
        if (share >= 1 && !IdleSway.isShowing(state) && MegaFightAnims.getEntity(state) instanceof PokemonEntity entity
                && entity.getCurrentPoseType() != currentPose) {
            currentPose = entity.getCurrentPoseType();
            state.setPoseToFirstSuitable(currentPose);
        }
        return share;
    }

    float getSeconds() { return seconds; }

    float getFadeOut() {
        if (isStopped()) return 1 - smooth(secondsSinceStop / STOP_SECONDS);
        return 1 - smooth((seconds - length) / BLEND_OUT_SECONDS);
    }

    private float getShare() {
        if (isStopped()) return shareAtStop * getFadeOut();
        float blendIn = previous == null ? smooth(secondsSinceStart / BLEND_IN_SECONDS) : 1;
        if (previousModelAnimation != null) blendIn += (1 - blendIn) * previousWeight;
        return blendIn * getFadeOut();
    }

    // Models that weren't on screen fall behind the fight so they catch up a bit every frame
    private void advance(PosableState state) {
        float now = state.getAnimationSeconds();
        float elapsed = lastStateSeconds < 0 ? 0 : Math.max(0, now - lastStateSeconds);
        lastStateSeconds = now;
        secondsSinceStart += elapsed;
        if (isStopped()) secondsSinceStop += elapsed;
        float secondsBehind = (MegaFightClock.getMillis() - startedAtMillis) / 1000f - seconds - elapsed;
        seconds += elapsed + (secondsBehind > MAX_BEHIND_SECONDS ? Math.min(secondsBehind, elapsed * CATCH_UP_SHARE) : 0);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float headYaw, float headPitch, float intensity) {
        float blendIn = smooth(secondsSinceStart / BLEND_IN_SECONDS);
        if (blendIn >= 1) {
            previous = null;
            previousModelAnimation = null;
        }

        if (previousModelAnimation != null) {
            BedrockAnimation previousClip = previousModelAnimation.getAnimation();
            float previousSeconds = Mth.clamp(state.getAnimationSeconds() - previousModelAnimation.getStartedSeconds(), 0,
                    (float) previousClip.getAnimationLength() - 0.001f);
            previousClip.run(model, state, previousSeconds, limbSwing, limbSwingAmount, age, (1 - blendIn) * previousWeight);
            draw(model, state, limbSwing, limbSwingAmount, age, blendIn);
            return true;
        }

        boolean isEnding = isStopped() || seconds >= length;
        if (previous == null && !isEnding) {
            draw(model, state, limbSwing, limbSwingAmount, age, intensity);
            return true;
        }
        // This can start at 0 and then the last pose has nothing to turn towards
        if (previous != null && MegaStands.getMatchingIdle(model, state) != null) blendIn = Math.max(blendIn, 0.002f);
        float share = previous == null ? intensity : intensity * blendIn;
        Map<String, float[]> rotations = drawAndGetRotations(model, state, limbSwing, limbSwingAmount, age, share);
        if (isEnding) applyCorrections(model, rotations, Map.of(), share);
        if (previous != null) {
            previous.advance(state);
            share = intensity * (1 - blendIn);
            previous.applyCorrections(model, previous.drawAndGetRotations(model, state, limbSwing, limbSwingAmount, age, share),
                    rotations, share);
        }
        return secondsSinceStop < STOP_SECONDS && seconds < length + BLEND_OUT_SECONDS;
    }

    private static @Nullable ModelPart getPart(PosableModel model, String name) {
        if (model.getRelevantPartsByName().get(name) instanceof ModelPart part) return part;
        return null;
    }

    private Map<String, float[]> drawAndGetRotations(PosableModel model, PosableState state, float limbSwing, float limbSwingAmount,
            float age, float share) {
        Map<String, float[]> rotations = new HashMap<>();
        getAnimation().getBoneTimelines().forEach((name, bone) -> {
            ModelPart part = getPart(model, name);
            if (part != null && !bone.getRotation().isEmpty()) rotations.put(name, new float[]{part.xRot, part.yRot, part.zRot});
        });
        draw(model, state, limbSwing, limbSwingAmount, age, share);
        if (share <= 0.001f) return Map.of();
        rotations.replaceAll((name, before) -> {
            ModelPart part = getPart(model, name);
            return new float[]{(part.xRot - before[0]) / share, (part.yRot - before[1]) / share, (part.zRot - before[2]) / share};
        });
        return rotations;
    }

    // An arm that's turned a lot would go right through the body
    private void applyCorrections(PosableModel model, Map<String, float[]> rotations, Map<String, float[]> nextRotations, float share) {
        rotations.forEach((name, rotation) -> {
            ModelPart part = getPart(model, name);
            float[] correction = corrections.computeIfAbsent(name,
                    n -> findShortestWay(part, rotation, nextRotations.getOrDefault(name, new float[3])));
            if (correction[0] == 0 && correction[1] == 0 && correction[2] == 0 && correction[3] == 0) return;
            part.xRot += correction[0] * share;
            part.yRot += ((correction[3] == 0 ? rotation[1] : getFlippedYaw(part, rotation)) + correction[1] - rotation[1]) * share;
            part.zRot += correction[2] * share;
        });
    }

    // You can write the same rotation with x and z half a turn further. This is what the yaw has to be for that one
    private static float getFlippedYaw(ModelPart part, float[] rotation) {
        return Mth.PI - rotation[1] - 2 * part.getInitialPose().yRot;
    }

    // Finds the shortest way for a bone to turn to the next pose. What to add to x, y and z, then 1 if it used the flipped one
    private static float[] findShortestWay(ModelPart part, float[] rotation, float[] targetRotation) {
        float[] shortest = new float[4];
        float shortestDistance = Float.MAX_VALUE;
        for (int flip = 0; flip < 2; flip++) {
            float halfTurn = flip * Mth.PI;
            float distance = 0;
            float[] candidate = {rotation[0] + halfTurn, flip == 0 ? rotation[1] : getFlippedYaw(part, rotation), rotation[2] + halfTurn};
            float[] correction = {halfTurn, 0, halfTurn, flip};
            for (int i = 0; i < 3; i++) {
                float fullTurns = -Mth.TWO_PI * Math.round((candidate[i] - targetRotation[i]) / Mth.TWO_PI);
                correction[i] += fullTurns;
                distance += Math.abs(candidate[i] + fullTurns - targetRotation[i]);
            }
            if (distance < shortestDistance - 0.02f) {
                shortestDistance = distance;
                shortest = correction;
            }
        }
        return shortest;
    }

    private void draw(PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age, float intensity) {
        if (intensity <= 0) return;
        for (String name : shownBones) if (getPart(model, name) instanceof ModelPart part) part.visible = true;
        getAnimation().run(model, state, Mth.clamp(seconds, 0, length - 0.001f), limbSwing, limbSwingAmount, age, intensity);
    }

    private static float smooth(float progress) {
        progress = Mth.clamp(progress, 0, 1);
        return progress * progress * (3 - 2 * progress);
    }
}
