package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.battleanim.SendOuts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PokemonEntity.class, remap = false)
public abstract class BeamModeHoldMixin {
    @Inject(method = "getBeamMode()I", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$heldThrow(CallbackInfoReturnable<Integer> info) {
        if (SendOuts.isBeamHeld((PokemonEntity) (Object) this)) info.setReturnValue(1);
    }
}
