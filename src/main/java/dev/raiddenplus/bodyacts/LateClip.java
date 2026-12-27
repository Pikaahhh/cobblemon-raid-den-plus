package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import kotlin.jvm.functions.Function1;
import net.minecraft.util.Mth;

import java.util.Set;

/** A Cobblemon animation started later or partway in, so it strikes at the right moment. */
final class LateClip implements ActiveAnimation, Function1<Float, Float> {
    private static final float FADE_IN = 0.12f;
    private static final float FADE_OUT = 0.25f;

    private final BedrockActiveAnimation inner;
    private final float wait, from, all;
    private final boolean goesOn;
    private float started = -1;
    private boolean begun;

    private LateClip(BedrockActiveAnimation inner, float wait, float from, boolean goesOn) {
        this.inner = inner;
        this.goesOn = goesOn;
        this.wait = wait;
        this.from = from;
        all = wait + inner.getDuration() - from;
    }

    static ActiveAnimation of(ActiveAnimation whole, float strikes, float left) {
        return of(whole, strikes, left, false);
    }

    static ActiveAnimation of(ActiveAnimation whole, float strikes, float left, boolean goesOn) {
        if (!(whole instanceof PrimaryAnimation p) || !(p.getAnimation() instanceof BedrockActiveAnimation body)) return whole;
        LateClip late = new LateClip(body, Math.max(0, left - strikes), Math.clamp(strikes - left, 0, strikes), goesOn);
        return new PrimaryAnimation(late, late, Set.of(), false);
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
        float k = Math.min(goesOn ? 1 : Mth.clamp(t / FADE_IN, 0, 1), Mth.clamp((all - wait - t) / FADE_OUT, 0, 1));
        return k * k * (3 - 2 * k);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float yaw, float pitch, float strength) {
        if (state.getAnimationSeconds() - started < wait) return true;
        if (!begun) {
            begun = true;
            inner.start(state);
            inner.setStartedSeconds(started + wait - from);
        }
        return inner.run(context, model, state, limbSwing, limbSwingAmount, age, yaw, pitch, strength);
    }
}
