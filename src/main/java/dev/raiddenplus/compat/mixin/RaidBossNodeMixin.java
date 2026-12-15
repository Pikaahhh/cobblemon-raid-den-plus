package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.adventure.BossNode;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidTypes;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Raid Dens brings a raid's boss out in BossNode.startRaid, once the den is placed and the host is in it, three seconds after the
 * raid starts. In our dens it comes out on the next tick, behind the hand-off's white, so the intro isn't kept waiting. While it is
 * created, the boss's type reads as the one rolled on the crystal when the raid was started (SvRaidTypes.forRaid), so its Tera type
 * and den match the crystal.
 */
@Mixin(value = BossNode.class, remap = false)
public abstract class RaidBossNodeMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/adventure/BossNode;delay()I"))
    private int raid_den_plus$svNoWait(int delay, @Local(argsOnly = true) RaidSession session) {
        return SvRaidAccess.ours(session) ? 0 : delay;
    }

    @Inject(method = "startRaid", at = @At("HEAD"))
    private void raid_den_plus$typeOn(RaidSession session, MinecraftServer server, CallbackInfo info) {
        SvRaidTypes.forRaid(session.getRaid());
    }

    @Inject(method = "startRaid", at = @At("RETURN"))
    private void raid_den_plus$typeOff(RaidSession session, MinecraftServer server, CallbackInfo info) {
        SvRaidTypes.set(null);
    }
}
