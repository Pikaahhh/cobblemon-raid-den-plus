package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops Cobblemon drawing the thrown ball of a held send-out in beam mode 1, since BattleAnims.drawBalls draws our own on its own path
 *  (BattleAnims.ownsFlight). Targeted by name only, since the descriptor's Minecraft types are intermediary at runtime; there is one
 *  renderTransition. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class SendOutBallMixin {
    @Inject(method = "renderTransition", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$ownBall(PosableModel model, int beamMode, PokemonEntity entity, float partial, PoseStack poseStack,
                                       MultiBufferSource buffer, int light, PokemonClientDelegate delegate, CallbackInfo ci) {
        if (beamMode == 1 && BattleAnims.ownsFlight(entity)) ci.cancel();
    }
}
