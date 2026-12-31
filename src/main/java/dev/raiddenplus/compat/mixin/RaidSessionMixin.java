package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidTimer;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(value = RaidSession.class, remap = false)
public abstract class RaidSessionMixin {
    @Unique
    private RaidSession raid_den_plus$self() { return (RaidSession) (Object) this; }

    @Inject(method = {"removePlayer(Lnet/minecraft/server/level/ServerPlayer;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V",
            "removePlayer(Lnet/minecraft/class_3222;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V"}, at = @At("HEAD"))
    private void raid_den_plus$saveFainted(ServerPlayer player, PokemonBattle battle, boolean ignoreLives, CallbackInfo info) {
        RaidInstance raid = raid_den_plus$self().getActive();
        if (raid != null) SvRaidTimer.saveFainted(raid, player, battle, ignoreLives);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$megaWin(CallbackInfo info) {
        if (MegaRaids.isHeld(raid_den_plus$self())) info.cancel();
    }

    @Inject(method = "closeRaid(Lnet/minecraft/server/MinecraftServer;Z)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$megaWinCloses(MinecraftServer server, boolean cancelled, CallbackInfo info) {
        UUID raid = raid_den_plus$self().getRaid();
        if (!MegaRaids.shouldKeepRegion(raid)) return;
        if (cancelled) MegaRaids.onRaidCancelled(raid);
        info.cancel();
    }

    @Inject(method = "loseLife", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$onFaint(UUID player, CallbackInfoReturnable<Boolean> info) {
        RaidInstance raid = raid_den_plus$self().getActive();
        if (raid != null && SvRaidTimer.handleKnockout(raid, player)) info.setReturnValue(false);
    }

    @Inject(method = {"canUsePC", "canUseHealingItems"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$allowPC(CallbackInfoReturnable<Boolean> info) {
        if (SvRaidAccess.isInOurDen(raid_den_plus$self()) || MegaRaids.isMegaRaid(raid_den_plus$self())) info.setReturnValue(true);
    }
}
