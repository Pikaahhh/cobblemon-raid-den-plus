package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.rewards.RewardHandler;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidTypes;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Types the reward pouch by the reward Pokémon's own Tera type rather than the boss file's placeholder. */
@Mixin(value = RewardHandler.class, remap = false)
public abstract class RaidRewardTypeMixin {
    @Shadow
    private Pokemon pokemonReward;

    @Inject(method = "buildRaidPouch", at = @At("HEAD"))
    private void raid_den_plus$typeOn(RaidBoss boss, boolean bonus, CallbackInfoReturnable<ItemStack> info) {
        if (!StandardDens.is(boss)) SvRaidTypes.fromPokemon(pokemonReward);
    }

    @Inject(method = "buildRaidPouch", at = @At("RETURN"))
    private void raid_den_plus$typeOff(RaidBoss boss, boolean bonus, CallbackInfoReturnable<ItemStack> info) {
        SvRaidTypes.set(null);
    }
}
