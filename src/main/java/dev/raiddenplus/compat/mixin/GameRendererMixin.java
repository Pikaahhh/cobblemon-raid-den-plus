package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$maxDenPick(Entity camera, double blockRange, double entityRange, float partial,
            CallbackInfoReturnable<HitResult> info) {
        HitResult hit = MegaDenSpot.pick(camera, partial, blockRange,
                MaxDenSpot.pickDen(camera, partial, blockRange, info.getReturnValue()));
        if (hit != info.getReturnValue()) info.setReturnValue(hit);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getToasts()Lnet/minecraft/client/gui/components/toasts/ToastComponent;"))
    private void raid_den_plus$raidHandoff(CallbackInfo info, @Local GuiGraphics graphics) {
        SvRaidHandoff.draw(graphics);
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void raid_den_plus$afterPack(CallbackInfo info) { AfterPack.drawOverPack(); }
}
