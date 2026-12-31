package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidUtils.class, remap = false)
public abstract class RaidTeleportMixin {
    @Inject(method = "teleportPlayerToRaid", at = @At("HEAD"))
    private static void raid_den_plus$beforeTeleport(ServerPlayer player, MinecraftServer server, RaidRegion region, CallbackInfo info) {
        MegaRaids.onPlayerEntering(player, region);
        OtherDens.onPlayerEntering(player, region);
        if (!StandardDens.onPlayerEntering(player, region)) SvRaidReturn.beforeEntering(player);
    }

    @Inject(method = "teleportPlayerToRaid", at = @At("TAIL"))
    private static void raid_den_plus$afterTeleport(ServerPlayer player, MinecraftServer server, RaidRegion region, CallbackInfo info) {
        SvRaidReturn.afterEntering(player);
        SvRaidIntro.onArrived(player);
    }
}
