package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lights everything fully in the Mega arenas. */
@Mixin(LightTexture.class)
public abstract class MegaLightMixin {
    @Inject(method = "getBrightness", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$lit(DimensionType type, int light, CallbackInfoReturnable<Float> info) {
        if (MegaArena.in(Minecraft.getInstance().level)) info.setReturnValue(1f);
    }
}
