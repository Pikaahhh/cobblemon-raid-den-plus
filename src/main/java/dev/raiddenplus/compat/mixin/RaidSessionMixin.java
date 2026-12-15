package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidTimer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Hooks Raid Dens' RaidSession, which keeps a raid's players and lives:
 * <ul>
 *   <li>loseLife: a faint in our dens costs time instead of a life (SvRaidTimer.knockedOut).</li>
 *   <li>canUsePC and canUseHealingItems: Raid Dens shuts the PC and healing items for a raider until they lose a life, through
 *       PCLink.isPermitted and Cobblemon's isInBattle. Our raids have no lives and revive knocked out Pokémon themselves, so in our
 *       dens both stay open as they are outside a raid. A knocked out raider would otherwise count as in battle and their revival
 *       challenge be refused.</li>
 * </ul>
 */
@Mixin(value = RaidSession.class, remap = false)
public abstract class RaidSessionMixin {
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
