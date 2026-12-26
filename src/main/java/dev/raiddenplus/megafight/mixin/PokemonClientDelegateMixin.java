package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MegaFightFreeze;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Mega fight's hit-stop on the client. */
@Mixin(value = PokemonClientDelegate.class, remap = false)
public abstract class PokemonClientDelegateMixin {
    @Inject(method = "tick(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$hitStop(PokemonEntity entity, CallbackInfo ci) {
        if (MegaFightFreeze.frozen(entity.getId())) ci.cancel();
    }

    @ModifyVariable(method = "updatePartialTicks(F)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private float raid_den_plus$holdPartial(float partial) {
        Entity entity;
        try {
            entity = ((PosableState) (Object) this).getEntity();
        } catch (RuntimeException e) {
            return partial;
        }
        return entity != null && MegaFightFreeze.frozen(entity.getId()) ? MegaFightFreeze.partial(entity.getId(), partial) : partial;
    }
}
