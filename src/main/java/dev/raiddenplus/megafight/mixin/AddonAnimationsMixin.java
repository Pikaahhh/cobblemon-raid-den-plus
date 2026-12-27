package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationGroup;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Adds an addon's animations to the mod's own. */
@Mixin(value = BedrockAnimationRepository.class, remap = false)
public abstract class AddonAnimationsMixin {
    @Shadow
    @Final
    private static Map<String, BedrockAnimationGroup> animationGroups;

    @Inject(method = "loadAnimations", at = @At("TAIL"))
    private void raid_den_plus$addons(ResourceManager resources, List<String> directories, CallbackInfo info) {
        for (String ours : List.of("raid_den_plus_acts", "raid_den_plus_cries_1", "raid_den_plus_poses", "raid_den_plus_knocked")) {
            BedrockAnimationGroup group = animationGroups.get(ours);
            if (group == null) continue;
            Map<String, BedrockAnimation> all = new HashMap<>(group.getAnimations());
            animationGroups.forEach((name, theirs) -> {
                if (name.startsWith(ours + "_")) theirs.getAnimations().forEach(all::putIfAbsent);
            });
            animationGroups.put(ours, new BedrockAnimationGroup(group.getFormatVersion(), all));
        }
    }
}
