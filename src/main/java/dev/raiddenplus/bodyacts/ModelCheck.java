package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;

import java.util.Map;
import java.util.Set;

// Packs can have animations made for a different model and then most of the bones are missing
public final class ModelCheck {
    private ModelCheck() {}

    public static boolean isForOtherModel(PosableModel model, ActiveAnimation animation) {
        if (!(animation instanceof PrimaryAnimation primary) || !(primary.getAnimation() instanceof BedrockActiveAnimation clip)) {
            return false;
        }
        Map<String, ?> parts = model.getRelevantPartsByName();
        Set<String> movedBones = clip.getAnimation().getBoneTimelines().keySet();
        long missing = movedBones.stream().filter(part -> !parts.containsKey(part)).count();
        return !parts.isEmpty() && missing >= 10 && missing * 2 > movedBones.size();
    }
}
