package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.SendOuts;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class SendOutBallMixin {
    @Inject(method = "renderTransition", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$ownBall(PosableModel model, int beamMode, PokemonEntity entity, float partial, PoseStack poseStack,
            MultiBufferSource buffer, int light, PokemonClientDelegate delegate, CallbackInfo info) {
        if (beamMode == 1 && SendOuts.drawsFlight(entity)) info.cancel();
    }
}
