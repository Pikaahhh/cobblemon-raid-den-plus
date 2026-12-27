package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import dev.raiddenplus.RaidDenPlus;

import java.util.Map;
import java.util.Set;

/** Skips attacks and faints that a resource pack made for a different model. */
public final class OtherModel {
    private static final int FEW = 10;

    private OtherModel() {
    }

    public static boolean madeFor(PosableModel model, ActiveAnimation animation) {
        if (!(animation instanceof PrimaryAnimation whole) || !(whole.getAnimation() instanceof BedrockActiveAnimation clip)) return false;
        Map<String, ?> parts = model.getRelevantPartsByName();
        Set<String> moved = clip.getAnimation().getBoneTimelines().keySet();
        long without = moved.stream().filter(part -> !parts.containsKey(part)).count();
        if (parts.isEmpty() || without < FEW || without * 2 <= moved.size()) return false;
        RaidDenPlus.LOGGER.debug("{} is for another model: {} of its {} parts aren't there", clip.getAnimation().getName(), without,
                moved.size());
        return true;
    }
}
