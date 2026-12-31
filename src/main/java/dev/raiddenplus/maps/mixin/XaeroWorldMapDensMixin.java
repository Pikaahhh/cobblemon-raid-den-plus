package dev.raiddenplus.maps.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.maps.XaeroWorldMapDens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "xaero.map.gui.GuiMap", remap = false)
public abstract class XaeroWorldMapDensMixin {
    @Shadow private double cameraX;
    @Shadow private double cameraZ;
    @Shadow private double scale;
    @Shadow private double screenScale;
    @Shadow private ResourceKey<Level> lastViewedDimensionId;

    @Inject(method = {"method_25394", "render"}, at = @At("TAIL"), require = 0)
    private void raid_den_plus$drawDens(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo info) {
        XaeroWorldMapDens.render(graphics, mouseX, mouseY, cameraX, cameraZ, scale, screenScale, lastViewedDimensionId);
    }

    @Inject(method = {"method_25402", "mouseClicked"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$toggleDen(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> info) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT
                && XaeroWorldMapDens.toggleDenAt(mouseX, mouseY, cameraX, cameraZ, scale, screenScale, lastViewedDimensionId)) {
            info.setReturnValue(true);
        }
    }
}
