package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battleanim.SendOutFx;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Stops Cobblemon's send-out particles for a send-out we throw, since SendOutFx plays its own as our ball opens. */
@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class SendOutFxMixin {
    private static final String OPEN = "onSyncedDataUpdated$lambda$5";

    @WrapOperation(method = OPEN, remap = false, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, remap = false, target = "Lcom/cobblemon/mod/common/client/entity/PokemonClientDelegate;sendOutPosition"))
    private static Vec3 raid_den_plus$ourEffect(PokemonClientDelegate delegate, Operation<Vec3> original) {
        if (SendOutFx.ours(delegate)) return null;
        return original.call(delegate);
    }
}
