package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightTexture.class)
public abstract class MegaLightMixin {
    @Inject(method = "getBrightness", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$lightUpArena(CallbackInfoReturnable<Float> info) {
        if (MegaArena.isInArena(Minecraft.getInstance().level)) info.setReturnValue(1f);
    }
}
