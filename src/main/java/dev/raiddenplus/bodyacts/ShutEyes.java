package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class ShutEyes {
    private final BedrockAnimation blink;
    private float shutTime = -1;

    private ShutEyes(BedrockAnimation blink) { this.blink = blink; }

    static @Nullable ShutEyes findBlink(String... groups) {
        for (String group : groups) {
            BedrockAnimation blink = BedrockAnimationRepository.INSTANCE.tryGetAnimation(group, "blink");
            if (blink != null) return new ShutEyes(blink);
        }
        return null;
    }

    void run(PosableModel model, PosableState state, float seconds, BodyFile.Clip clip, float length, float strength) {
        float closedAmount;
        if (clip.name().equals("faint")) closedAmount = Mth.clamp((seconds - clip.strikeSeconds() + 0.1f) / 0.1f, 0, 1);
        else closedAmount = Math.min(Mth.clamp(seconds / 0.06f, 0, 1), Mth.clamp((length * 0.75f - seconds) / 0.1f, 0, 1));
        if (closedAmount <= 0) return;
        if (shutTime < 0) shutTime = findShutTime(state);
        blink.run(model, state, shutTime, 0, 0, 0, closedAmount * strength);
    }

    private float findShutTime(PosableState state) {
        double mostDifferent = -1;
        float shutTime = 0;
        for (int i = 1; i < 24; i++) {
            double time = blink.getAnimationLength() * i / 24;
            double difference = 0;
            for (BedrockBoneTimeline bone : blink.getBoneTimelines().values()) {
                difference += getDifference(bone.getPosition(), time, state, Vec3.ZERO);
                difference += getDifference(bone.getRotation(), time, state, Vec3.ZERO) / 10;
                difference += getDifference(bone.getScale(), time, state, new Vec3(1, 1, 1)) * 3;
            }
            if (difference > mostDifferent) {
                mostDifferent = difference;
                shutTime = (float) time;
            }
        }
        return shutTime;
    }

    private static double getDifference(BedrockBoneValue value, double time, PosableState state, Vec3 restValue) {
        if (value.isEmpty()) return 0;
        return value.resolve(time, state.getRuntime()).subtract(restValue).length();
    }
}
