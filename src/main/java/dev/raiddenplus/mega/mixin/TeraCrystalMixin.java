package dev.raiddenplus.mega.mixin;

import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import dev.raiddenplus.mega.TeraCrystal;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replaces Mega Showdown's Tera crystal render type (MSDRenderTypes.pokemonShader, used for the body, the crown and
 *  mega.TeraLayers' layers) with mega.TeraCrystal's, which still reads as crystal on the near-grey types. */
@Mixin(value = MSDRenderTypes.class, remap = false)
public abstract class TeraCrystalMixin {
    // targeted by name: one overload, and its descriptor holds Minecraft types (intermediary in production)
    @Inject(method = "pokemonShader",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void raid_den_plus$crystal(ResourceLocation texture, String aspect, CallbackInfoReturnable<RenderType> info) {
        RenderType type = TeraCrystal.renderType(texture, aspect);
        if (type != null) info.setReturnValue(type);
    }
}
