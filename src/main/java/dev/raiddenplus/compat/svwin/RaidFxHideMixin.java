package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.MaxCatchClient;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hides what the raid scenes leave out (SvRaidFxClient.hides): the boss once No has taken it, and any Pokémon standing in a shot. */
@Mixin(EntityRenderDispatcher.class)
public abstract class RaidFxHideMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxHide(Entity entity, Frustum frustum, double x, double y, double z,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (SvRaidFxClient.hides(entity)) cir.setReturnValue(false);
        else if (MaxCatchClient.shows(entity)) cir.setReturnValue(true);   // drawn shrunk onto the ball, away from its own box
    }
}
