package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.raiddenplus.compat.MaxGlow;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Pokémon, trainers and players in a Max den aren't black with a shader pack on. */
@Mixin(EntityRenderDispatcher.class)
public abstract class MaxDenLightMixin {
    @ModifyReturnValue(method = "getPackedLightCoords", at = @At("RETURN"))
    private int raid_den_plus$light(int light) {
        return MaxGlow.light(light);
    }
}
