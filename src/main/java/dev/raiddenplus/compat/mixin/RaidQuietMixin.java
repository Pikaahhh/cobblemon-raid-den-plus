package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidTimer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses Raid Dens' "The raid boss was too strong!" action bar message when the failure follows our own out of time message.
 * SvRaidTimer.quiet is only true during that one call. Raid Dens sends it from RaidInstance.handleFailed as
 * displayClientMessage(message, true).
 */
@Mixin(ServerPlayer.class)
public abstract class RaidQuietMixin {
    @Inject(method = "displayClientMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svQuiet(Component message, boolean overlay, CallbackInfo info) {
        if (overlay && SvRaidTimer.quiet()) info.cancel();
    }
}
