package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.MaxGlow;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Turns off Mega Showdown's outline because MaxGlow has its own halo
@Mixin(Entity.class)
public abstract class MaxGlowMixin {
    @Inject(method = "isCurrentlyGlowing", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$noOutline(CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValueZ() && MaxGlow.isDynamaxed((Entity) (Object) this)) info.setReturnValue(false);
    }
}
