package dev.raiddenplus.megafight.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.megafight.MegaFightFog;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides vanilla clouds over the Rogue Mega arenas. */
@Mixin(LevelRenderer.class)
public abstract class MegaCloudsMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noMegaClouds(PoseStack pose, Matrix4f view, Matrix4f projection, float partialTick, double x, double y,
            double z, CallbackInfo ci) {
        if (MegaFightFog.active()) ci.cancel();
    }
}
