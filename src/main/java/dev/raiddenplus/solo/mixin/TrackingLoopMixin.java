package dev.raiddenplus.solo.mixin;

import dev.raiddenplus.solo.TrackingHold;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks vanilla's loops over tracked entities that can end a player's view of one (TrackingHold): the tracking tick, a player's
 * move, and a player leaving the level.
 */
@Mixin(ChunkMap.class)
public abstract class TrackingLoopMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void raid_den_plus$tickStart(CallbackInfo info) {
        TrackingHold.enter();
    }

    @Inject(method = "tick()V", at = @At("RETURN"))
    private void raid_den_plus$tickEnd(CallbackInfo info) {
        TrackingHold.exit();
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void raid_den_plus$moveStart(ServerPlayer player, CallbackInfo info) {
        TrackingHold.enter();
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void raid_den_plus$moveEnd(ServerPlayer player, CallbackInfo info) {
        TrackingHold.exit();
    }

    @Inject(method = "removeEntity", at = @At("HEAD"))
    private void raid_den_plus$leaveStart(Entity entity, CallbackInfo info) {
        if (entity instanceof ServerPlayer) TrackingHold.enter();
    }

    @Inject(method = "removeEntity", at = @At("RETURN"))
    private void raid_den_plus$leaveEnd(Entity entity, CallbackInfo info) {
        if (entity instanceof ServerPlayer) TrackingHold.exit();
    }
}
