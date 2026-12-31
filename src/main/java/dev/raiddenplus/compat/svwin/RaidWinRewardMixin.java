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

@Mixin(value = RewardHandler.class, remap = false)
public abstract class RaidWinRewardMixin {
    @Shadow
    private Pokemon pokemonReward;

    @Inject(method = "sendRewardMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$claimReward(ServerPlayer player, CallbackInfo info) {
        if (SvRaidWin.claimReward(player, pokemonReward)) info.cancel();
    }
}
