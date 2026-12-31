package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Shadow private @Nullable Component overlayMessageString;

    @Inject(method = {"renderHotbar", "maybeRenderJumpMeter", "maybeRenderExperienceBar", "maybeRenderVehicleHealth",
            "maybeRenderSelectedItemName", "maybeRenderSpectatorTooltip", "renderHealthLevel", "renderArmorLevel",
            "renderFoodLevel", "renderAirLevel", "renderChat", "renderCrosshair",
            "renderExperienceLevel"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$noVanillaHud(CallbackInfo info) {
        if (MegaFightCamera.isActive()) info.cancel();
    }

    // Long messages would run into the Pokemon and the moves at the sides
    @ModifyArg(method = "renderOverlayMessage", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"),
            index = 1)
    private float raid_den_plus$higherMessage(float y) {
        Minecraft mc = Minecraft.getInstance();
        if (MegaFightCamera.isActive() && mc.font.width(overlayMessageString) > mc.getWindow().getGuiScaledWidth() - 360) {
            return y - 30;
        }
        return y;
    }
}
