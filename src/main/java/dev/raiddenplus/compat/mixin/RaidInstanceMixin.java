package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidDens;
import dev.raiddenplus.compat.SvRaidHud;
import dev.raiddenplus.compat.SvRaidTera;
import dev.raiddenplus.compat.SvRaidTimer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks Raid Dens' RaidInstance (a raid's boss fight) for Tera raids (SvRaidTimer, SvRaidHud, SvRaidTera):
 * <ul>
 *   <li>addBattle: the first battle starts our timer, and the boss Terastallizes in every battle. A boss file's force_dynamax and
 *       dynamax or tera raid_feature are ignored in our dens.</li>
 *   <li>removePlayer: notes the Pokémon a faint took out, so the life it would cost (RaidSessionMixin on loseLife) costs time instead.</li>
 *   <li>stopInstance: a time-out failure waits for the out of time message.</li>
 *   <li>addToBossEvent: Raid Dens' boss and timer bars are hidden while our own bar is shown.</li>
 * </ul>
 * Max raids hand addBattle to MaxRaids instead.
 */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidInstanceMixin {
    private RaidInstance raid_den_plus$self() {
        return (RaidInstance) (Object) this;
    }

    // In our dens the den decides Tera or Max, so Raid Dens' start of battle doesn't Dynamax or Terastallize the boss for its
    // boss file's force_dynamax or raid_feature (SvRaidDens.feature).
    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getForceDynamax()Ljava/lang/Boolean;"))
    private Boolean raid_den_plus$noForcedDynamax(Boolean force) {
        return SvRaidAccess.ours(raid_den_plus$self()) ? Boolean.FALSE : force;
    }

    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getFeature()Ljava/lang/String;"))
    private String raid_den_plus$denFeature(String feature) {
        return SvRaidAccess.ours(raid_den_plus$self()) ? SvRaidDens.feature(feature) : feature;
    }

    @Inject(method = "addBattle", at = @At("TAIL"))
    private void raid_den_plus$svTimer(ServerPlayer player, PokemonBattle battle, CallbackInfo info) {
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

    @Inject(method = "stopInstance", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svStop(boolean success, CallbackInfo info) {
        if (SvRaidTimer.holdStop(raid_den_plus$self(), success)) info.cancel();
    }

    @Inject(method = "addToBossEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svBossBars(ServerPlayer player, CallbackInfo info) {
        if (SvRaidHud.hidesBossBars(raid_den_plus$self())) info.cancel();
    }
}
