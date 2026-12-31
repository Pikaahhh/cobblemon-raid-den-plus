package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class MegaCullMixin {
    @ModifyReturnValue(method = "getBoundingBoxForCulling", at = @At("RETURN"))
    private AABB raid_den_plus$growRenderBox(AABB box) {
        if ((Object) this instanceof PokemonEntity entity) return MegaBody.growRenderBox(entity, box);
        return box;
    }
}
