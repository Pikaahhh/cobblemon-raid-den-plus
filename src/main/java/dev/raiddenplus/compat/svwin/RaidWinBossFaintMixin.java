package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidWin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Pokemon.class, remap = false)
public abstract class RaidWinBossFaintMixin {
    @WrapOperation(method = "setCurrentHealth(I)V", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;setHealth(F)V", remap = true))
    private void raid_den_plus$noBossFaint(PokemonEntity entity, float health, Operation<Void> original) {
        if (health <= 0 && SvRaidWin.keepsBoss(entity)) return;
        original.call(entity, health);
    }
}
