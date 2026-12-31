package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MegaFightFade;
import dev.raiddenplus.megafight.UserMovesDraw;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "getRenderType", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$fadeOut(LivingEntity entity, boolean visible, boolean seeThrough, boolean glowing,
            CallbackInfoReturnable<RenderType> info) {
        if (!visible || info.getReturnValue() == null || !(entity instanceof PokemonEntity)) return;
        RenderType thinned = MegaFightFade.getRenderType(entity.getId(), ((EntityRenderer) (Object) this).getTextureLocation(entity),
                info.getReturnValue(), false);
        if (thinned != null) info.setReturnValue(thinned);
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noNameOnItsWay(LivingEntity entity, CallbackInfoReturnable<Boolean> info) {
        if (UserMovesDraw.isMoved(entity)) info.setReturnValue(false);
    }
}
