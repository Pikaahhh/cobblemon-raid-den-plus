package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.*;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import dev.raiddenplus.megafight.MegaCries;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Pokemon on a screen aren't entities so this tells MegaCries which one it is
@Mixin(value = VaryingModelRepository.class, remap = false)
public abstract class DrawnMixin {
    @Inject(method = "getPoser", at = @At("HEAD"), require = 0)
    private void raid_den_plus$setCrySpecies(ResourceLocation name, PosableState state, CallbackInfoReturnable<PosableModel> info) {
        if (state instanceof FloatingState) MegaCries.setSpecies(state, name);
    }
}
