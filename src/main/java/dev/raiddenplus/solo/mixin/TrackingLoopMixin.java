package dev.raiddenplus.solo.mixin;

import dev.raiddenplus.solo.DelayedPokemonRemoval;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public abstract class TrackingLoopMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void raid_den_plus$tickStart(CallbackInfo info) { DelayedPokemonRemoval.startLoop(); }

    @Inject(method = "tick()V", at = @At("RETURN"))
    private void raid_den_plus$tickEnd(CallbackInfo info) { DelayedPokemonRemoval.endLoop(); }

    @Inject(method = "move", at = @At("HEAD"))
    private void raid_den_plus$moveStart(CallbackInfo info) { DelayedPokemonRemoval.startLoop(); }

    @Inject(method = "move", at = @At("RETURN"))
    private void raid_den_plus$moveEnd(CallbackInfo info) { DelayedPokemonRemoval.endLoop(); }

    @Inject(method = "removeEntity", at = @At("HEAD"))
    private void raid_den_plus$leaveStart(Entity entity, CallbackInfo info) {
        if (entity instanceof ServerPlayer) DelayedPokemonRemoval.startLoop();
    }

    @Inject(method = "removeEntity", at = @At("RETURN"))
    private void raid_den_plus$leaveEnd(Entity entity, CallbackInfo info) {
        if (entity instanceof ServerPlayer) DelayedPokemonRemoval.endLoop();
    }
}
