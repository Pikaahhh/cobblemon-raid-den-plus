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

/**
 * Keeps Mega Showdown's belt and chest accessories (the Tera Orb, and the pendants and charms) on the torso while a battle pose moves
 * it. Its other accessory renderers place items on the model's arm, head or leg parts, which already carry the pose; these two draw in
 * the body's own frame, so they get the torso's move from BattleAnims.followTorso right after their pushPose.
 */
@Mixin(value = {BeltRenderer.class, ChestRenderer.class}, remap = false)
public abstract class TorsoAccessoryMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER, remap = true),
            remap = false)
    private void raid_den_plus$followTorso(ItemStack stack, SlotReference slot, PoseStack poseStack, EntityModel<?> model, MultiBufferSource buffers,
                                           int light, float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                                           float headPitch, CallbackInfo ci) {
        BattleAnims.followTorso(poseStack, model, slot.entity());
    }
}
