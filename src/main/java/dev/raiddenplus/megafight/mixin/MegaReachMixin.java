package dev.raiddenplus.megafight.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets players reach a Mega that hangs in the air. */
@Mixin(Player.class)
public abstract class MegaReachMixin {
    @ModifyReturnValue(method = "canInteractWithEntity(Lnet/minecraft/world/entity/Entity;D)Z", at = @At("RETURN"))
    private boolean raid_den_plus$body(boolean reaches, Entity entity, double more) {
        Player self = (Player) (Object) this;
        return reaches || MegaBody.near(entity, self.getEyePosition(), self.entityInteractionRange() + more);
    }
}
