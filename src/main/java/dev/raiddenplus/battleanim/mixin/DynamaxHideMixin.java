package dev.raiddenplus.battleanim.mixin;

import dev.raiddenplus.arena.DynamaxShow;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skips drawing a Pokémon while it is inside the arena Dynamax's ball (arena.DynamaxShow.hides, from its recall until the ball bursts):
 *  no body, shadow, name or Cobblemon ball. */
@Mixin(EntityRenderDispatcher.class)
public abstract class DynamaxHideMixin {
    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$inTheBall(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (DynamaxShow.hides(entity)) cir.setReturnValue(false);
    }
}
