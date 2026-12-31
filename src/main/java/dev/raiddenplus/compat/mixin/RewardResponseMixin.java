package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.network.packets.RewardResponsePacket;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RewardResponsePacket.class, remap = false)
public abstract class RewardResponseMixin {
    @Shadow @Final private boolean catchPokemon;

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ourCatch(ServerPlayer player, CallbackInfo info) {
        if (SvRaidWin.answerCatchPrompt(player, catchPokemon)) info.cancel();
    }
}
