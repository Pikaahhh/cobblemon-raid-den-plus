package dev.raiddenplus.battleanim.mixin;

import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The vanilla arm swing shows for a moment at the start of a battle
@Mixin(LivingEntityRenderer.class)
public abstract class TrainerSwingMixin {
    @Inject(method = "getAttackAnim(Lnet/minecraft/world/entity/LivingEntity;F)F", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noSendOutSwing(LivingEntity entity, float partialTick, CallbackInfoReturnable<Float> info) {
        if (entity.attackAnim > 0 && BattleAnims.shouldHideSwing(entity)) info.setReturnValue(0f);
    }
}
