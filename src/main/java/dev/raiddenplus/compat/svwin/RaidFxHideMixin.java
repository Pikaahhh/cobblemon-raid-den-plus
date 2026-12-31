package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class RaidFxHideMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxHide(Entity entity, Frustum frustum, double x, double y, double z,
            CallbackInfoReturnable<Boolean> info) {
        if (SvRaidFxClient.shouldHide(entity)) info.setReturnValue(false);
        else if (MaxCatchClient.mustRender(entity) || TeraCatchClient.isShown(entity)) info.setReturnValue(true);
    }
}
