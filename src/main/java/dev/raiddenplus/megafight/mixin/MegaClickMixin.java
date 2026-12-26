package dev.raiddenplus.megafight.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets the server accept clicks on a Mega that hangs in the air. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MegaClickMixin {
    @WrapOperation(method = "handleInteract", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithEntity(Lnet/minecraft/world/phys/AABB;D)Z"))
    private boolean raid_den_plus$body(ServerPlayer player, AABB box, double more, Operation<Boolean> original, @Local Entity entity) {
        return original.call(player, box, more) || MegaBody.near(entity, player.getEyePosition(), player.entityInteractionRange() + more);
    }
}
