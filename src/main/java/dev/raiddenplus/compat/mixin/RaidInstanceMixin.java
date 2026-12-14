package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidHud;
import dev.raiddenplus.compat.SvRaidTera;
import dev.raiddenplus.compat.SvRaidTimer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Hooks Raid Dens' RaidInstance for Tera raids (SvRaidTimer, SvRaidHud, SvRaidTera):
 * <ul>
 *   <li>addBattle: the first battle starts our timer, and the boss Terastallizes in every battle.</li>
 *   <li>removePlayer and loseLife: a faint costs time instead of a life.</li>
 *   <li>stopRaid: a time-out failure waits for the out of time message.</li>
 *   <li>addToBossEvent: Raid Dens' boss and timer bars are hidden while our own bar is shown.</li>
 * </ul>
 * Max raids hand addBattle to MaxRaids instead.
 */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidInstanceMixin {
    private RaidInstance raid_den_plus$self() {
        return (RaidInstance) (Object) this;
    }

    @Inject(method = "addBattle", at = @At("TAIL"))
    private void raid_den_plus$svTimer(PokemonBattle battle, CallbackInfo info) {
        RaidInstance raid = raid_den_plus$self();
        if (MaxRaids.isMax(raid)) {
            MaxRaids.battleAdded(raid, battle);
            return;
        }
        SvRaidTimer.battleAdded(raid);
        SvRaidTera.battleAdded(raid, battle);
    }

    // Raid Dens ships with intermediary names (class_3222 is ServerPlayer) but runs on Mojang names in dev. The selector isn't
    // remapped, so both spellings are listed and only one matches in each environment.
    @Inject(method = {"removePlayer(Lnet/minecraft/server/level/ServerPlayer;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V",
            "removePlayer(Lnet/minecraft/class_3222;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V"},
            at = @At("HEAD"))
    private void raid_den_plus$svLeaving(ServerPlayer player, PokemonBattle battle, boolean ignoreLives, CallbackInfo info) {
        SvRaidTimer.leaving(raid_den_plus$self(), player, battle, ignoreLives);
    }

    @Inject(method = "loseLife", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svFaint(UUID player, CallbackInfoReturnable<Boolean> info) {
        if (SvRaidTimer.knockedOut(raid_den_plus$self(), player)) info.setReturnValue(false);
    }

    @Inject(method = "stopRaid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svStop(boolean success, CallbackInfo info) {
        if (SvRaidTimer.holdStop(raid_den_plus$self(), success)) info.cancel();
    }

    @Inject(method = "addToBossEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svBossBars(ServerPlayer player, CallbackInfo info) {
        if (SvRaidHud.hidesBossBars(raid_den_plus$self())) info.cancel();
    }
}
