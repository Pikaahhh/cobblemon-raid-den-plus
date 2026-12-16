package dev.raiddenplus.maps.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.raiddenplus.maps.XaeroMinimapDens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets XaeroMinimapDens draw the raid dens on Xaero's Minimap at the end of each of its element passes (it only draws in the pass
 * over the map), in the same place on screen as the minimap's own icons. Without Xaero's Minimap nothing applies.
 */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.element.render.MinimapElementRendererHandler", remap = false)
public class XaeroMinimapDensMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/phys/Vec3;FLcom/mojang/blaze3d/pipeline/RenderTarget;DLnet/minecraft/resources/ResourceKey;)V",
            at = @At("RETURN"), require = 0)
    private void raid_den_plus$dens(GuiGraphics graphics, Vec3 renderPos, float partialTick, RenderTarget framebuffer, double backgroundCoordinateScale,
                                    ResourceKey<Level> mapDimension, CallbackInfo ci) {
        XaeroMinimapDens.render(this, graphics, renderPos, mapDimension);
    }
}
