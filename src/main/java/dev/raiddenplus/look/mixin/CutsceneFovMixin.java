package dev.raiddenplus.look.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.raiddenplus.look.CutsceneFov;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The single hook for the world camera's FOV during cutscenes (CutsceneFov). The world projection comes from
 * GameRenderer.getFov(camera, partialTick, true); false is the hand's. The lens is applied to the returned value (the player's FOV with
 * its effects, or another mod's lens) at RETURN, so other mods' hooks there have already run.
 */
@Mixin(GameRenderer.class)
public abstract class CutsceneFovMixin {
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double raid_den_plus$cutsceneFov(double fov, Camera camera, float partialTick, boolean useFovSetting) {
        return useFovSetting ? CutsceneFov.apply(fov) : fov;
    }
}
