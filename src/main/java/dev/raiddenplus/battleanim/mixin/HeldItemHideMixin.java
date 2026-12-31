package dev.raiddenplus.battleanim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.megafight.MegaDefeatClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class HeldItemHideMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideHeld(PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity, float limbSwing,
            float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo info) {
        if (MegaDefeatClient.hasEmptyHand(entity) || BattleAnims.hidesHeldItem(entity.getId())
                && !MegaDefeatClient.hasStoneInHand(entity)) {
            info.cancel();
        }
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$onlyStone(LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm,
            PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo info) {
        if (arm != entity.getMainArm() && MegaDefeatClient.hasStoneInHand(entity) && BattleAnims.hidesHeldItem(entity.getId())) {
            info.cancel();
        }
    }
}
