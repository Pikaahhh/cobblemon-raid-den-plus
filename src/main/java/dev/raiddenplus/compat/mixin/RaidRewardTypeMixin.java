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

// The type in the boss file is just a placeholder. The pouch uses the reward's own Tera type
@Mixin(value = RewardHandler.class, remap = false)
public abstract class RaidRewardTypeMixin {
    @Shadow private Pokemon pokemonReward;

    @Inject(method = "buildRaidPouch", at = @At("HEAD"))
    private void raid_den_plus$typeOn(RaidBoss boss, boolean bonus, CallbackInfoReturnable<ItemStack> info) {
        if (!StandardDens.isStandard(boss)) SvRaidTypes.setFromPokemon(pokemonReward);
    }

    @Inject(method = "buildRaidPouch", at = @At("RETURN"))
    private void raid_den_plus$typeOff(CallbackInfoReturnable<ItemStack> info) { SvRaidTypes.setTera(null); }
}
