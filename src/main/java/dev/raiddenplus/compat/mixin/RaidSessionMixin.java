package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidTimer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Hooks Raid Dens' RaidSession, which keeps a raid's players and lives:
 * <ul>
 * <li>removePlayer: notes which of a leaving raider's Pokémon fainted (SvRaidTimer.leaving) before a life is taken. Raid
 *     Dens versions differ in whether that happens before or after RaidInstance.removePlayer.</li>
 * <li>loseLife: a faint in our dens costs time instead of a life (SvRaidTimer.knockedOut).</li>
 * <li>canUsePC and canUseHealingItems: Raid Dens blocks both until a raider loses a life. Our raids have no lives, so both
 *     stay open in our dens. A knocked out raider would otherwise count as in battle and their revival would be
 *     refused.</li>
 * </ul>
 */
@Mixin(value = RaidSession.class, remap = false)
public abstract class RaidSessionMixin {
    // Raid Dens ships with intermediary names (class_3222 is ServerPlayer) but runs on Mojang names in dev. The selector isn't
    // remapped, so both spellings are listed and only one matches in each environment.
    @Inject(method = {"removePlayer(Lnet/minecraft/server/level/ServerPlayer;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V",
            "removePlayer(Lnet/minecraft/class_3222;Lcom/cobblemon/mod/common/api/battles/model/PokemonBattle;Z)V"},
            at = @At("HEAD"))
    private void raid_den_plus$svLeaving(ServerPlayer player, PokemonBattle battle, boolean ignoreLives, CallbackInfo info) {
        RaidInstance raid = ((RaidSession) (Object) this).getActive();
        if (raid != null) SvRaidTimer.leaving(raid, player, battle, ignoreLives);
    }

    @Inject(method = "loseLife", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svFaint(UUID player, CallbackInfoReturnable<Boolean> info) {
        RaidInstance raid = ((RaidSession) (Object) this).getActive();
        if (raid != null && SvRaidTimer.knockedOut(raid, player)) info.setReturnValue(false);
    }

    @Inject(method = {"canUsePC", "canUseHealingItems"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svOpen(ServerPlayer player, CallbackInfoReturnable<Boolean> info) {
        if (SvRaidAccess.ours((RaidSession) (Object) this)) info.setReturnValue(true);
    }
}
