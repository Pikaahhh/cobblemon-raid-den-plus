package dev.raiddenplus.maps.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.maps.XaeroWorldMapDens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws the raid dens on Xaero's World Map (XaeroWorldMapDens) at the end of GuiMap's render, with its camera, zoom, screen scale and
 * shown dimension, so a den's hover card goes over everything as a tooltip would. A left click on a den marks it (DenMark).
 * Xaero's classes aren't remapped and this config has no refmap, so render and mouseClicked are listed under both their
 * intermediary and Mojang names. Without Xaero's World Map the target is missing and nothing applies.
 */
@Pseudo
@Mixin(targets = "xaero.map.gui.GuiMap", remap = false)
public abstract class XaeroWorldMapDensMixin {
    @Shadow private double cameraX;
    @Shadow private double cameraZ;
    @Shadow private double scale;
    @Shadow private double screenScale;
    @Shadow private ResourceKey<Level> lastViewedDimensionId;

    @Inject(method = {"method_25394", "render"}, at = @At("TAIL"), require = 0)
    private void raid_den_plus$dens(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        XaeroWorldMapDens.render(graphics, mouseX, mouseY, cameraX, cameraZ, scale, screenScale, lastViewedDimensionId);
    }

    @Inject(method = {"method_25402", "mouseClicked"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$mark(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT && XaeroWorldMapDens.click(mouseX, mouseY, cameraX, cameraZ, scale, screenScale, lastViewedDimensionId)) {
            cir.setReturnValue(true);
        }
    }
}
