package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.battleanim.BattleBall;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks RecallArmAnimationTracker.renderBall for the balls BattleBall draws: once Cobblemon has posed the model and before it draws it,
 * BattleBall.posed opens it (the Max raid capture) and places the Dynamax ball's energy layers; the texture handed to its render type
 * becomes the Dynamax ball's own for a ball drawn in GiantBall's look. renderBall is targeted by name only, since its descriptor's
 * Minecraft types are intermediary at runtime; the Minecraft methods it calls are remapped.
 */
@Mixin(value = RecallArmAnimationTracker.class, remap = false)
public abstract class BallOpenMixin {
    @Inject(method = "renderBall", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;getFoilBufferDirect(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private void raid_den_plus$openBall(CallbackInfo ci, @Local PosableModel poser) {
        BattleBall.posed(poser);
    }

    @ModifyArg(method = "renderBall", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/renderer/RenderType;entityCutout(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;"))
    private ResourceLocation raid_den_plus$ballTexture(ResourceLocation texture) {
        return BattleBall.ballTexture(texture);
    }
}
