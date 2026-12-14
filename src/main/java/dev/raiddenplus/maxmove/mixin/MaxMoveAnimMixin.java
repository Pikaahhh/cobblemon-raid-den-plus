package dev.raiddenplus.maxmove.mixin;

import com.cobblemon.mod.common.client.net.animation.PlayPosableAnimationHandler;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import dev.raiddenplus.maxmove.MaxMovesClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops Cobblemon's own attack and hurt animations during a Max Move (maxmove.MaxMovesClient.swallow). The Max Move plays them
 *  itself on its launch and hit beats; Cobblemon's would land off the beat, about 1.2 s into the action and again after it. */
@Mixin(value = PlayPosableAnimationHandler.class, remap = false)
public abstract class MaxMoveAnimMixin {
    // dev and production descriptors (Cobblemon ships intermediary names), but not the bridge handle(NetworkPacket, Minecraft)
    @Inject(method = {"handle(Lcom/cobblemon/mod/common/net/messages/client/animation/PlayPosableAnimationPacket;Lnet/minecraft/client/Minecraft;)V",
            "handle(Lcom/cobblemon/mod/common/net/messages/client/animation/PlayPosableAnimationPacket;Lnet/minecraft/class_310;)V"},
            at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxMoveAnims(PlayPosableAnimationPacket packet, Minecraft client, CallbackInfo info) {
        if (MaxMovesClient.swallow(packet.getEntityId(), packet.getAnimation())) info.cancel();
    }
}
