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
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hooks Raid Dens' RaidInstance for our raids' timer, boss and shared HP. */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidInstanceMixin {
    private RaidInstance raid_den_plus$self() {
        return (RaidInstance) (Object) this;
    }

    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getForceDynamax()Ljava/lang/Boolean;"))
    private Boolean raid_den_plus$noForcedDynamax(Boolean force) {
        return SvRaidAccess.ours(raid_den_plus$self()) ? Boolean.FALSE : force;
    }

    @ModifyExpressionValue(method = "addBattle", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/data/raid/RaidBoss;getFeature()Ljava/lang/String;"))
    private String raid_den_plus$denFeature(String feature) {
        return SvRaidAccess.ours(raid_den_plus$self()) ? SvRaidDens.feature(feature) : feature;
    }

    @Inject(method = "addBattle", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noBattle(CallbackInfo info) {
        if (MegaRaids.is(raid_den_plus$self()) && !MegaRaids.regular(raid_den_plus$self())) info.cancel();
    }

    @Inject(method = "initTimer", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noTimer(CallbackInfo info) {
        if (MegaRaids.is(raid_den_plus$self())) info.cancel();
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

    @Inject(method = "stopInstance", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svStop(boolean success, CallbackInfo info) {
        if (SvRaidTimer.holdStop(raid_den_plus$self(), success) || MegaRaids.holdsStop(raid_den_plus$self(), success)) info.cancel();
    }

    @Inject(method = "addToBossEvent", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svBossBars(ServerPlayer player, CallbackInfo info) {
        if (SvRaidHud.hidesBossBars(raid_den_plus$self())) info.cancel();
    }
}
