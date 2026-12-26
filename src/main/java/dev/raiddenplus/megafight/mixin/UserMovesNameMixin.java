package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.UserMovesDraw;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hides a Pokémon's name while its move has it off its spot. */
@Mixin(LivingEntityRenderer.class)
public abstract class UserMovesNameMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noNameOnItsWay(LivingEntity entity, CallbackInfoReturnable<Boolean> info) {
        if (UserMovesDraw.moved(entity)) info.setReturnValue(false);
    }
}
