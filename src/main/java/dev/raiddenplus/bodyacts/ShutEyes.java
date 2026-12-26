package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockBoneTimeline;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Holds a model's eyes shut while it's hit or knocked out. */
final class ShutEyes {
    private static final int LOOKS = 24;
    private final BedrockAnimation blink;
    private float shut = -1;

    private ShutEyes(BedrockAnimation blink) {
        this.blink = blink;
    }

    static @Nullable ShutEyes of(Iterable<String> groups) {
        for (String group : groups) {
            BedrockAnimation blink = BedrockAnimationRepository.INSTANCE.tryGetAnimation(group, "blink");
            if (blink != null) return new ShutEyes(blink);
        }
        return null;
    }

    void run(PosableModel model, PosableState state, float at, BodyFile.Clip clip, float strength) {
        boolean faint = clip.name().equals("faint");
        float closed = faint ? Mth.clamp((at - clip.strike() + 0.1f) / 0.1f, 0, 1)
                : Math.min(Mth.clamp(at / 0.06f, 0, 1), Mth.clamp((clip.seconds() * 0.75f - at) / 0.1f, 0, 1));
        if (closed <= 0) return;
        if (shut < 0) shut = furthest(state);
        blink.run(model, state, shut, 0, 0, 0, closed * strength);
    }

    private float furthest(PosableState state) {
        double best = -1;
        double length = blink.getAnimationLength();
        float when = 0;
        for (int i = 1; i < LOOKS; i++) {
            double t = length * i / LOOKS;
            double far = 0;
            for (BedrockBoneTimeline bone : blink.getBoneTimelines().values()) {
                if (!bone.getPosition().isEmpty()) far += bone.getPosition().resolve(t, state.getRuntime()).length();
                if (!bone.getRotation().isEmpty()) far += bone.getRotation().resolve(t, state.getRuntime()).length() / 10;
                if (!bone.getScale().isEmpty()) {
                    far += bone.getScale().resolve(t, state.getRuntime()).subtract(new Vec3(1, 1, 1)).length() * 3;
                }
            }
            if (far > best) {
                best = far;
                when = (float) t;
            }
        }
        return when;
    }
}
