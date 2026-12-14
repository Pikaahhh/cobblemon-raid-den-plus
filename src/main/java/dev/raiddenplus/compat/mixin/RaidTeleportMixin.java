package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.compat.SvRaidIntro;
import dev.raiddenplus.compat.SvRaidReturn;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks RaidUtils.teleportPlayerToRaid, which Raid Dens uses for the host, for joiners and for rejoins. Before the teleport we
 * remember a safe spot to send the player back to (SvRaidReturn: the ground under where they stood, not mid-air). After it, a
 * player in one of the Scarlet/Violet dens takes their place in the line, gets the raid intro and the battle starts on its own
 * (SvRaidIntro).
 */
@Mixin(value = RaidUtils.class, remap = false)
public abstract class RaidTeleportMixin {
    @Inject(method = "teleportPlayerToRaid", at = @At("HEAD"))
    private static void raid_den_plus$homeBefore(ServerPlayer player, MinecraftServer server, RaidRegion region, CallbackInfo info) {
        SvRaidReturn.entering(player);
    }

    @Inject(method = "teleportPlayerToRaid", at = @At("TAIL"))
    private static void raid_den_plus$svIntro(ServerPlayer player, MinecraftServer server, RaidRegion region, CallbackInfo info) {
        SvRaidReturn.entered(player);
        SvRaidIntro.arrived(player);
    }
}
