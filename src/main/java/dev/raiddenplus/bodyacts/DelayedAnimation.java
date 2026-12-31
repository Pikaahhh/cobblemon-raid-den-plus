package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import kotlin.jvm.functions.Function1;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

public final class DelayedAnimation implements ActiveAnimation, Function1<Float, Float> {
    private final BedrockActiveAnimation clip;
    private final float delay;
    private final float skippedSeconds;
    private final float totalSeconds;
    private final boolean skipsFadeIn;
    private float startedAt = -1;
    private boolean hasStarted;

    private DelayedAnimation(BedrockActiveAnimation clip, float delay, float skippedSeconds, boolean skipsFadeIn) {
        this.clip = clip;
        this.delay = delay;
        this.skippedSeconds = skippedSeconds;
        this.skipsFadeIn = skipsFadeIn;
        totalSeconds = delay + clip.getDuration() - skippedSeconds;
    }

    static ActiveAnimation createTimed(ActiveAnimation original, float strikeSeconds, float secondsUntilHit, boolean skipsFadeIn) {
        if (!(original instanceof PrimaryAnimation primary) || !(primary.getAnimation() instanceof BedrockActiveAnimation clip)) {
            return original;
        }
        DelayedAnimation lateClip = new DelayedAnimation(clip, Math.max(0, secondsUntilHit - strikeSeconds),
                Math.clamp(strikeSeconds - secondsUntilHit, 0, strikeSeconds), skipsFadeIn);
        return new PrimaryAnimation(lateClip, lateClip, Set.of(), false);
    }

    @Override public boolean isTransition() { return false; }
    @Override public float getDuration() { return totalSeconds; }
    @Override public boolean getEnduresPrimaryAnimations() { return false; }
    @Override public void start(PosableState state) { startedAt = state.getAnimationSeconds(); }

    @Override
    public Float invoke(Float progress) {
        float seconds = progress * totalSeconds - delay;
        float strength = Math.min(skipsFadeIn ? 1 : Mth.clamp(seconds / 0.12f, 0, 1),
                Mth.clamp((totalSeconds - delay - seconds) / 0.25f, 0, 1));
        return strength * strength * (3 - 2 * strength);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        return getStartedClip(state) == null
                || clip.run(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
    }

    public @Nullable BedrockActiveAnimation getStartedClip(PosableState state) {
        if (state.getAnimationSeconds() - startedAt < delay) return null;
        if (!hasStarted) {
            hasStarted = true;
            clip.start(state);
            clip.setStartedSeconds(startedAt + delay - skippedSeconds);
        }
        return clip;
    }
}
