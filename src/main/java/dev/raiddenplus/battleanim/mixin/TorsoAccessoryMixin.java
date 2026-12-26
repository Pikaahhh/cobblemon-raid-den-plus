package dev.raiddenplus.battleanim.mixin;

import com.github.yajatkaul.mega_showdown.render.accessories.BeltRenderer;
import com.github.yajatkaul.mega_showdown.render.accessories.ChestRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.BattleAnims;
import io.wispforest.accessories.api.slot.SlotReference;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps Mega Showdown's belt and chest accessories on the torso while a battle pose moves it. */
@Mixin(value = {BeltRenderer.class, ChestRenderer.class}, remap = false)
public abstract class TorsoAccessoryMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER, remap = true), remap = false)
    private void raid_den_plus$followTorso(ItemStack stack, SlotReference slot, PoseStack poseStack, EntityModel<?> model,
            MultiBufferSource buffers, int light, float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci) {
        BattleAnims.followTorso(poseStack, model, slot.entity());
    }
}
