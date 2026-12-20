package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides entities for this player's view only (SvRaidIntroClient.hides): during the Tera raid intro, trainers and Pokémon
 * before their own shots, and in battle, whoever blocks the camera (RaidClearView).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class RaidHideTrainersMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidHideTrainers(Entity entity, Frustum frustum, double x, double y, double z,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if (SvRaidIntroClient.hides(entity)) cir.setReturnValue(false);
    }
}
