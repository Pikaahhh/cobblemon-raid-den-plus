package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.ShowdownInterpreter;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.RaidKnockouts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A knocked out raider's next battle reads as the same one going on: the boss doesn't enter it again. */
@Mixin(value = ShowdownInterpreter.class, remap = false)
public abstract class RaidGoesOnReadMixin {
    @ModifyVariable(method = "interpret", at = @At("HEAD"), argsOnly = true)
    private String raid_den_plus$goesOn(String raw, @Local(argsOnly = true) PokemonBattle battle) {
        return RaidKnockouts.read(battle, raw);
    }
}
