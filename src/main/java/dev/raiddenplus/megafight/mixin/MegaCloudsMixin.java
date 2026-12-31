package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightFog;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class MegaCloudsMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noMegaClouds(CallbackInfo info) { if (MegaFightFog.isActive()) info.cancel(); }
}
