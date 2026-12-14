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

/**
 * In our dens, a battle cry clip made to go on top of the battle idle is played on top of it, not in its place. Cobblemon's Pikachu
 * poser (posers/0025_pikachu/pikachu.json, used by plain Pikachu and every variation without a poser of its own) maps its
 * "battle-standing" pose's "cry" to q.bedrock_primary('pikachu', 'battle_cry', q.curve('symmetrical_wide')). Cobblemon plays "cry"
 * as a Pokémon comes out of its ball in battle, and a primary animation fades the pose's own animations out (to nothing from 0.6 s
 * to 2.4 s of the 3 s clip). But pikachu.battle_cry only moves the head, neck, ears, eyelids, mouth and tail, by small amounts meant
 * to be added to battle_idle: its arms, legs and torso stay at the model's rest, arms straight out, so Pikachu stands in a T-pose
 * for about two seconds each time it is sent out. Pikachu's other battle cries (the cap's, the captain's, the Alolan bias form's)
 * move the whole body and are left alone.
 * <p>
 * A clip in OVERLAY that PosableModel.getAnimation hands back as a primary animation comes back as the plain clip instead, so
 * Cobblemon's callers run it as an active animation over the pose's idle, as Pikachu's non-battle cry already is. Only while the
 * clip moves none of the body (no bone named like BODY), so a later Cobblemon that gives it a body keeps its own primary.
 */
@Mixin(value = PosableModel.class, remap = false)
public abstract class OverlayCryMixin {
    @Unique
    private static final Set<String> OVERLAY = Set.of("animation.pikachu.battle_cry");
    @Unique
    private static final Pattern BODY = Pattern.compile("arm|leg|torso|body|foot|hip|chest|spine", Pattern.CASE_INSENSITIVE);

    @Inject(method = "getAnimation(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;Ljava/lang/String;Lcom/bedrockk/molang/runtime/MoLangRuntime;)"
            + "Lcom/cobblemon/mod/common/client/render/models/blockbench/animation/ActiveAnimation;", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$overlayCry(PosableState state, String name, MoLangRuntime runtime, CallbackInfoReturnable<ActiveAnimation> info) {
        if (!(info.getReturnValue() instanceof PrimaryAnimation primary) || !(primary.getAnimation() instanceof BedrockActiveAnimation clip)) return;
        BedrockAnimation animation = clip.getAnimation();
        if (!OVERLAY.contains(animation.getName()) || !SvRaidFxClient.inDen()) return;
        for (String bone : animation.getBoneTimelines().keySet()) {
            if (BODY.matcher(bone).find()) return;
        }
        RaidDenPlus.LOGGER.debug("{} (\"{}\" in pose {}) moves none of the body: played over the pose's idle", animation.getName(), name, state.getCurrentPose());
        info.setReturnValue(clip);
    }
}
