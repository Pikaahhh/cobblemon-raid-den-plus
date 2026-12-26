package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MegaFightFade;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fades a Pokémon that's in the way of the camera in a Mega fight. */
@Mixin(LivingEntityRenderer.class)
public abstract class BodyFadeMixin {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "getRenderType", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$thinned(LivingEntity entity, boolean visible, boolean seeThrough, boolean glowing,
            CallbackInfoReturnable<RenderType> cir) {
        if (!visible || cir.getReturnValue() == null || !(entity instanceof PokemonEntity)) return;
        RenderType thinned = MegaFightFade.drawn(entity.getId(), ((EntityRenderer) (Object) this).getTextureLocation(entity),
                cir.getReturnValue(), false);
        if (thinned != null) cir.setReturnValue(thinned);
    }
}
