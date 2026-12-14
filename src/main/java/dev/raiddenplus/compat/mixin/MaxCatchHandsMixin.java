package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.MaxCatchClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides held items during the Max Raid capture scene until its second cut (compat.MaxCatchClient.hidesHands). Client only. */
@Mixin(ItemInHandLayer.class)
public abstract class MaxCatchHandsMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$maxCatchHands(PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity, float limbSwing,
                                             float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (MaxCatchClient.hidesHands(entity.getId())) ci.cancel();
    }
}
