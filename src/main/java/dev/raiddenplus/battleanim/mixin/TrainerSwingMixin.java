package dev.raiddenplus.battleanim.mixin;

import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Removes the vanilla arm swing from a trainer we pose or are about to pose (BattleAnims.quietSwing), so Cobblemon's default throw
 *  doesn't flash up at the start of a battle. The swing reaches the model's attackTime through LivingEntityRenderer.getAttackAnim. */
@Mixin(LivingEntityRenderer.class)
public abstract class TrainerSwingMixin {
    @Inject(method = "getAttackAnim(Lnet/minecraft/world/entity/LivingEntity;F)F", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noSendOutSwing(LivingEntity entity, float partialTick, CallbackInfoReturnable<Float> cir) {
        if (entity.attackAnim > 0 && BattleAnims.quietSwing(entity)) cir.setReturnValue(0f);
    }
}
