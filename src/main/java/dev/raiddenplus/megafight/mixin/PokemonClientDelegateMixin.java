package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.HitStop;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class PokemonClientDelegateMixin {
    @Inject(method = "tick(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$hitStop(PokemonEntity entity, CallbackInfo info) {
        if (HitStop.isFrozen(entity.getId())) info.cancel();
    }

    @ModifyVariable(method = "updatePartialTicks(F)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private float raid_den_plus$holdPartial(float partial) {
        Entity entity;
        try {
            entity = ((PosableState) (Object) this).getEntity();
        } catch (RuntimeException e) {
            return partial;
        }
        if (entity != null && HitStop.isFrozen(entity.getId())) return HitStop.getPartial(entity.getId(), partial);
        return partial;
    }
}
