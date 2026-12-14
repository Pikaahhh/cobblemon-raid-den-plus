package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.rewards.RewardHandler;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands Raid Dens' reward for a raid won in one of our dens (its catch overlay and raid pouch, RewardHandler.sendRewardMessage)
 * to SvRaidWin, along with the reward Pokémon Raid Dens rolled.
 */
@Mixin(value = RewardHandler.class, remap = false)
public abstract class RaidWinRewardMixin {
    @Shadow
    private Pokemon pokemonReward;

    @Inject(method = "sendRewardMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ours(ServerPlayer player, CallbackInfo info) {
        if (SvRaidWin.claim(player, pokemonReward)) info.cancel();
    }
}
