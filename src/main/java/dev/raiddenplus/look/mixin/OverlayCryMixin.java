package dev.raiddenplus.look.mixin;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidFxClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;
import java.util.regex.Pattern;

/** In our dens, a battle cry clip made to go on top of the battle idle is played on top of it, not in its place. */
@Mixin(value = PosableModel.class, remap = false)
public abstract class OverlayCryMixin {
    @Unique
    private static final Set<String> OVERLAY = Set.of("animation.pikachu.battle_cry");
    @Unique
    private static final Pattern BODY = Pattern.compile("arm|leg|torso|body|foot|hip|chest|spine", Pattern.CASE_INSENSITIVE);

    @Inject(method = "getAnimation(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;Ljava/lang/String;Lcom/bedrockk/molang/runtime/MoLangRuntime;)"
            + "Lcom/cobblemon/mod/common/client/render/models/blockbench/animation/ActiveAnimation;", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$overlayCry(PosableState state, String name, MoLangRuntime runtime,
            CallbackInfoReturnable<ActiveAnimation> info) {
        if (!(info.getReturnValue() instanceof PrimaryAnimation primary)
                || !(primary.getAnimation() instanceof BedrockActiveAnimation clip))
            return;
        BedrockAnimation animation = clip.getAnimation();
        if (!OVERLAY.contains(animation.getName()) || !SvRaidFxClient.inDen()) return;
        for (String bone : animation.getBoneTimelines().keySet()) {
            if (BODY.matcher(bone).find()) return;
        }
        RaidDenPlus.LOGGER.debug("{} (\"{}\" in pose {}) moves none of the body: played over the pose's idle", animation.getName(), name,
                state.getCurrentPose());
        info.setReturnValue(clip);
    }
}
