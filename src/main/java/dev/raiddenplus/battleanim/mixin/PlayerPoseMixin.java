package dev.raiddenplus.battleanim.mixin;

import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void raid_den_plus$restPose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
            float headPitch, CallbackInfo info) {
        PlayerModel<?> model = (PlayerModel<?>) (Object) this; // Vanilla only resets the parts it moves itself
        for (ModelPart part : new ModelPart[]{model.head, model.hat, model.body, model.jacket, model.rightArm, model.rightSleeve,
                model.leftArm, model.leftSleeve, model.rightLeg, model.rightPants, model.leftLeg, model.leftPants}) part.resetPose();
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void raid_den_plus$battlePose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
            float headPitch, CallbackInfo info) {
        if (!(entity instanceof AbstractClientPlayer player)) return;
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        if (!BattleAnims.pose(model, player, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))) return;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }
}
