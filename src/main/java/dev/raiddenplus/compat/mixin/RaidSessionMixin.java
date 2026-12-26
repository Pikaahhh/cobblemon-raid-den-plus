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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** Hooks Raid Dens' RaidSession, which keeps a raid's players and lives. */
@Mixin(value = RaidSession.class, remap = false)
public abstract class RaidSessionMixin {
    @Inject(method = {"removePlayer(Lnet/minecraft/server/level/ServerPlayer;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V",
            "removePlayer(Lnet/minecraft/class_3222;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V"}, at = @At("HEAD"))
    private void raid_den_plus$svLeaving(ServerPlayer player, PokemonBattle battle, boolean ignoreLives, CallbackInfo info) {
        RaidInstance raid = ((RaidSession) (Object) this).getActive();
        if (raid != null) SvRaidTimer.leaving(raid, player, battle, ignoreLives);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$megaWin(CallbackInfo info) {
        if (MegaRaids.holds((RaidSession) (Object) this)) info.cancel();
    }

    @Inject(method = "closeRaid(Lnet/minecraft/server/MinecraftServer;Z)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$megaWinCloses(MinecraftServer server, boolean cancelled, CallbackInfo info) {
        UUID raid = ((RaidSession) (Object) this).getRaid();
        if (!MegaRaids.keeps(raid)) return;
        if (cancelled) MegaRaids.broken(raid);
        info.cancel();
    }

    @Inject(method = "loseLife", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svFaint(UUID player, CallbackInfoReturnable<Boolean> info) {
        RaidInstance raid = ((RaidSession) (Object) this).getActive();
        if (raid != null && SvRaidTimer.knockedOut(raid, player)) info.setReturnValue(false);
    }

    @Inject(method = {"canUsePC", "canUseHealingItems"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svOpen(ServerPlayer player, CallbackInfoReturnable<Boolean> info) {
        if (SvRaidAccess.ours((RaidSession) (Object) this) || MegaRaids.is((RaidSession) (Object) this)) info.setReturnValue(true);
    }
}
