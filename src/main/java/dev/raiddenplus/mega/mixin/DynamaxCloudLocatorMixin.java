package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Works out mega.DynamaxCloud's clouds locator for a Dynamaxed Pokémon right after Cobblemon's own locators, from the same pose
 *  stack. */
@Mixin(value = PosableModel.class, remap = false)
public abstract class DynamaxCloudLocatorMixin {
    @Inject(method = "updateLocators",   // by name only: its descriptor names Entity, which is intermediary in production
            at = @At("RETURN"), remap = false)
    private void raid_den_plus$dynamaxCloud(Entity entity, PosableState state, CallbackInfo info, @Local PoseStack matrixStack) {
        DynamaxCloud.updated((PosableModel) (Object) this, entity, state, matrixStack);
    }
}
