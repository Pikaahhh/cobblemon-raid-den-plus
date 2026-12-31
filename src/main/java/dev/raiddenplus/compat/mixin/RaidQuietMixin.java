package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidTimer;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class RaidQuietMixin {
    @Inject(method = "displayClientMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideMessage(Component message, boolean overlay, CallbackInfo info) {
        if (overlay && (SvRaidTimer.isStoppingQuietly() || MegaRaids.isQuiet())) info.cancel();
    }
}
