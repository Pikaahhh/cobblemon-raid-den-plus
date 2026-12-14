package dev.raiddenplus.battleanim.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the items in both hands while one of our battle poses is on a player or raid helper (BattleAnims.hidesHeld). */
@Mixin(ItemInHandLayer.class)
public abstract class HeldItemHideMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideHeld(PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity, float limbSwing, float limbSwingAmount,
                                        float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (BattleAnims.hidesHeld(entity.getId())) ci.cancel();
    }
}
