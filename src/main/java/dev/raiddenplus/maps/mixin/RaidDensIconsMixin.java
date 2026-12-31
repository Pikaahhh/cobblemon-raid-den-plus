package dev.raiddenplus.maps.mixin;

import dev.raiddenplus.arena.TransformPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Raid Dens Icons puts its markers in the same spots as ours
@Pseudo
@Mixin(targets = {"com.ludwici.cri.plugins.xaero.XaeroMarkerManager", "com.ludwici.cri.plugins.journey.JourneyMarkerManager"}, remap = false)
public class RaidDensIconsMixin {
    @Inject(method = "registerMarker", at = @At("HEAD"), cancellable = true, require = 0)
    private static void raid_den_plus$useOurs(CallbackInfoReturnable<Boolean> info) {
        // If the server doesn't have our mod then theirs stay
        if (ClientPlayNetworking.canSend(TransformPackets.MegaStyle.TYPE)) info.setReturnValue(false);
    }
}
