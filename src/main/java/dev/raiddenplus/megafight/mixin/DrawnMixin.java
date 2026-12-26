package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import dev.raiddenplus.megafight.MegaCries;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes which species a Cobblemon screen is drawing. */
@Mixin(value = VaryingModelRepository.class, remap = false)
public abstract class DrawnMixin {
    @Inject(method = "getPoser", at = @At("HEAD"), require = 0)
    private void raid_den_plus$drawn(ResourceLocation name, PosableState state, CallbackInfoReturnable<PosableModel> cir) {
        if (state instanceof FloatingState) MegaCries.drawn(state, name);
    }
}
