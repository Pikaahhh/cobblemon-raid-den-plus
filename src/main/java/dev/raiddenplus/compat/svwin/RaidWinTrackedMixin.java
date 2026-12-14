package dev.raiddenplus.compat.svwin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides entities from players who shouldn't see them after a won raid (SvRaidWin.hiddenFrom): the real boss from each player who
 * sees their own copy, and a ball thrown at a copy from everyone but the thrower. This is where vanilla decides whether to send
 * an entity to a player, the same spot solo.mixin.TrackedEntityMixin uses.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class RaidWinTrackedMixin {
    @Shadow
    @Final
    Entity entity;

    @ModifyExpressionValue(method = "updatePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean raid_den_plus$raidWin(boolean sent, @Local(argsOnly = true) ServerPlayer player) {
        return sent && !SvRaidWin.hiddenFrom(entity, player);
    }
}
