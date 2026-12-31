package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MixinAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityCollideMixin {
    @Inject(method = "getLightProbePosition", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$moveLightPos(CallbackInfoReturnable<Vec3> info) {
        Vec3 pos = info.getReturnValue();
        Vec3 litPos = MixinAccess.getLightPos((Entity) (Object) this, pos);
        if (litPos != pos) info.setReturnValue(litPos);
    }

    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$keepInArena(CallbackInfoReturnable<Vec3> info) {
        Vec3 movement = info.getReturnValue();
        Vec3 allowedMovement = MixinAccess.keepInArena((Entity) (Object) this, movement);
        if (allowedMovement != movement) info.setReturnValue(allowedMovement);
    }
}
