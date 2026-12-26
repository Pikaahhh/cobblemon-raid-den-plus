package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaSolids;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the arenas' walls and rocks solid. */
@Mixin(Entity.class)
public abstract class EntityCollideMixin {
    @Inject(method = "getLightProbePosition", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$lit(float partial, CallbackInfoReturnable<Vec3> cir) {
        Vec3 at = cir.getReturnValue();
        Vec3 lit = MegaSolids.lit((Entity) (Object) this, at);
        if (lit != at) cir.setReturnValue(lit);
    }

    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$solids(Vec3 move, CallbackInfoReturnable<Vec3> cir) {
        Vec3 got = cir.getReturnValue();
        Vec3 held = MegaSolids.held((Entity) (Object) this, got);
        if (held != got) cir.setReturnValue(held);
    }
}
