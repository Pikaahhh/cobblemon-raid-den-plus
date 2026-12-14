package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidWin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No faint for the boss of one of our raids, Max and Tera (SvRaidWin). A Raid Dens battle's boss is the den's boss entity's own
 * Pokémon, so the last hit's damage (the shared HP, at 0) and Cobblemon's FaintInstruction both call Pokemon.setCurrentHealth(0),
 * and that sets the entity's health to 0 directly (not through PokemonServerDelegate.updateHealth, which RaidWinBossHealthMixin
 * holds): the entity would die, every client would play its faint and it would be removed before the player's copy stands in.
 * Here that setHealth(0) is skipped for our bosses. The Pokémon stays at 0 HP for the battle (SvRaidWin.stopped heals it) and the
 * entity stays standing. The battle's own faint packet only slides the boss's tile off the battle HUD and is left alone.
 */
@Mixin(value = Pokemon.class, remap = false)
public abstract class RaidWinBossFaintMixin {
    // setHealth is a Minecraft method, so this target is remapped
    @WrapOperation(method = "setCurrentHealth(I)V",
            at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;setHealth(F)V", remap = true))
    private void raid_den_plus$noBossFaint(PokemonEntity entity, float health, Operation<Void> original) {
        if (health <= 0 && SvRaidWin.skipsFaint(entity, (Pokemon) (Object) this)) return;
        original.call(entity, health);
    }
}
