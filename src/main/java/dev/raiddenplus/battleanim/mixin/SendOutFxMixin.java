package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battleanim.SendOutFx;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Cobblemon skips its send-out particles if it doesn't get a position
@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class SendOutFxMixin {
    @WrapOperation(method = "onSyncedDataUpdated$lambda$5", remap = false, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, remap = false, target = "Lcom/cobblemon/mod/common/client/entity/PokemonClientDelegate;sendOutPosition"))
    private static Vec3 raid_den_plus$ourEffect(PokemonClientDelegate delegate, Operation<Vec3> original) {
        if (SendOutFx.isOurs(delegate)) return null;
        return original.call(delegate);
    }
}
