package dev.raiddenplus.solo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.SoloTrackedEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin implements SoloTrackedEntity {
    @Shadow @Final Entity entity;
    @Shadow public abstract void updatePlayer(ServerPlayer player);

    @ModifyExpressionValue(method = "updatePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean raid_den_plus$onlySendToOwner(boolean sent, @Local(argsOnly = true) ServerPlayer player) {
        return sent && SoloEntities.isSentTo(entity, player);
    }

    @Override public void raid_den_plus$update(ServerPlayer player) { updatePlayer(player); }
}
