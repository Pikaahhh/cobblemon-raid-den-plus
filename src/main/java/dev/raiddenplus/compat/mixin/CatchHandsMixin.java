package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.MaxCatchClient;
import dev.raiddenplus.compat.TeraCatchClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class CatchHandsMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$maxCatchHands(PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch,
            CallbackInfo info) {
        if (MaxCatchClient.shouldHideHands(entity.getId()) || TeraCatchClient.hidesHands(entity)) info.cancel();
    }
}
