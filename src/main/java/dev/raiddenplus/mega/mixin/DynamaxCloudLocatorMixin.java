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

@Mixin(value = PosableModel.class, remap = false)
public abstract class DynamaxCloudLocatorMixin {
    @Inject(method = "updateLocators", at = @At("RETURN"), remap = false)
    private void raid_den_plus$dynamaxCloud(Entity entity, PosableState state, CallbackInfo info, @Local PoseStack matrixStack) {
        DynamaxCloud.updateLocator((PosableModel) (Object) this, entity, state, matrixStack);
    }
}
