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

/**
 * Applies a player trainer's battle stance, throw, recall and gestures (BattleAnims.posePlayer) on top of vanilla's pose. The sleeves,
 * jacket, trousers and hat are separate parts that setupAnim copies from the arms, body, legs and head, so they are copied again from
 * the posed parts.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerPoseMixin {
    /** Puts every part back at its rest pose first. Vanilla's setupAnim leaves some offsets alone (the legs' x, the body's and head's
     *  x, z and roll), and the model is shared by every player and helper drawn, so a stance would otherwise build up frame on frame
     *  and carry over to the next body drawn. */
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void raid_den_plus$restPose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch,
                                        CallbackInfo ci) {
        PlayerModel<?> m = (PlayerModel<?>) (Object) this;
        for (ModelPart part : new ModelPart[]{m.head, m.hat, m.body, m.jacket, m.rightArm, m.rightSleeve, m.leftArm, m.leftSleeve,
                m.rightLeg, m.rightPants, m.leftLeg, m.leftPants}) part.resetPose();
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void raid_den_plus$battlePose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch,
                                          CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player)) return;
        PlayerModel<?> m = (PlayerModel<?>) (Object) this;
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        if (!BattleAnims.posePlayer(m, player, partial)) return;
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightPants.copyFrom(m.rightLeg);
    }
}
