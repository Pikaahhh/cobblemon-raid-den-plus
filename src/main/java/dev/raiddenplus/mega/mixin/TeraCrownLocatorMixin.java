package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.mega.TeraCrown;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds mega.TeraCrown's stand-in "head" locator for a Terastallized Pokémon, worked out right after Cobblemon's own locators from
 *  the same pose stack so any offset already applied to it carries over. */
@Mixin(value = PosableModel.class, remap = false)
public abstract class TeraCrownLocatorMixin {
    // targeted by name: there is one overload, and its descriptor holds Minecraft's Entity, which is intermediary in production
    @Inject(method = "updateLocators",
            at = @At("RETURN"), remap = false)
    private void raid_den_plus$teraCrown(Entity entity, PosableState state, CallbackInfo info, @Local PoseStack matrixStack) {
        TeraCrown.updated((PosableModel) (Object) this, entity, state, matrixStack);
    }
}
