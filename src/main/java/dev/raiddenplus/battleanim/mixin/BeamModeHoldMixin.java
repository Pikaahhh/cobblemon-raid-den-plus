package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.battleanim.BattleAnims;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps a held battle send-out in beam mode 1 on the client through the trainer's wind-up and the ball's flight (BattleAnims.beamHeld). */
@Mixin(value = PokemonEntity.class, remap = false)
public abstract class BeamModeHoldMixin {
    @Inject(method = "getBeamMode()I", at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$heldThrow(CallbackInfoReturnable<Integer> cir) {
        if (BattleAnims.beamHeld((PokemonEntity) (Object) this)) cir.setReturnValue(1);
    }
}
