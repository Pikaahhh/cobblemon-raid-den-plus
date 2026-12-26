package dev.raiddenplus.megafight.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.megafight.MegaFightRoll;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turns the player's model through the dodge roll. */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRollMixin {
    @Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), require = 0)
    private void raid_den_plus$roll(AbstractClientPlayer player, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
            int light, CallbackInfo ci) {
        MegaFightRoll.spin(player, partial, pose);
    }
}
