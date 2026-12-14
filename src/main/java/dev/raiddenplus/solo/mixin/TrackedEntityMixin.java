package dev.raiddenplus.solo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.solo.SoloEntities;
import dev.raiddenplus.solo.SoloTracked;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Where vanilla decides whether a player is sent an entity: SoloEntities is asked too, so a solo copy goes to its own player only. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin implements SoloTracked {
    @Shadow
    @Final
    Entity entity;

    @Shadow
    public abstract void updatePlayer(ServerPlayer player);

    @ModifyExpressionValue(method = "updatePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean raid_den_plus$solo(boolean sent, @Local(argsOnly = true) ServerPlayer player) {
        return sent && SoloEntities.sentTo(entity, player);
    }

    @Override
    public void raid_den_plus$update(ServerPlayer player) {
        updatePlayer(player);
    }
}
