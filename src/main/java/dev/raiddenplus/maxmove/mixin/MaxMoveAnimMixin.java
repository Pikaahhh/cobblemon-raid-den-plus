package dev.raiddenplus.maxmove.mixin;

import com.cobblemon.mod.common.client.net.animation.PlayPosableAnimationHandler;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import dev.raiddenplus.maxmove.MaxMovesClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops Cobblemon's own attack and hurt animations during a Max Move. */
@Mixin(value = PlayPosableAnimationHandler.class, remap = false)
public abstract class MaxMoveAnimMixin {
    @Inject(method = {
            "handle(Lcom/cobblemon/mod/common/net/messages/client/animation/PlayPosableAnimationPacket;Lnet/minecraft/client/Minecraft;)V",
            "handle(Lcom/cobblemon/mod/common/net/messages/client/animation/PlayPosableAnimationPacket;Lnet/minecraft/class_310;)V"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxMoveAnims(PlayPosableAnimationPacket packet, Minecraft client, CallbackInfo info) {
        if (MaxMovesClient.swallow(packet.getEntityId(), packet.getAnimation())) info.cancel();
    }
}
