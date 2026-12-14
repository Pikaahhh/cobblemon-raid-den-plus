package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.network.packets.RewardResponsePacket;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sends the answer to Raid Dens' reward pop-up to our capture in our dens, instead of Raid Dens' instant catch or pouch. */
@Mixin(value = RewardResponsePacket.class, remap = false)
public abstract class RewardResponseMixin {
    @Shadow
    @Final
    private boolean catchPokemon;

    @Inject(method = "handleServer", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ourCatch(ServerPlayer player, CallbackInfo info) {
        if (SvRaidWin.respond(player, catchPokemon)) info.cancel();
    }
}
