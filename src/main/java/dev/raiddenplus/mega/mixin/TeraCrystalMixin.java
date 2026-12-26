package dev.raiddenplus.mega.mixin;

import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import dev.raiddenplus.mega.TeraCrystal;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps Mega Showdown's Tera crystal for ours. */
@Mixin(value = MSDRenderTypes.class, remap = false)
public abstract class TeraCrystalMixin {
    @Inject(method = "pokemonShader", at = @At("HEAD"), cancellable = true, remap = false)
    private static void raid_den_plus$crystal(ResourceLocation texture, String aspect, CallbackInfoReturnable<RenderType> info) {
        RenderType type = TeraCrystal.renderType(texture, aspect);
        if (type != null) info.setReturnValue(type);
    }
}
