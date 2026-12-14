package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Stretches a Dynamaxed Pokémon's culling box up over its head, so Mega Showdown's clouds (mega.DynamaxCloud) stay drawn while
 *  only they are in view. Client only. */
@Mixin(EntityRenderer.class)
public abstract class DynamaxCullMixin {
    @WrapOperation(method = "shouldRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBoxForCulling()Lnet/minecraft/world/phys/AABB;"))
    private AABB raid_den_plus$cloudsInView(Entity entity, Operation<AABB> original) {
        AABB box = original.call(entity);
        return box != null && DynamaxCloud.dynamaxed(entity) ? box.expandTowards(0, box.getYsize() * 0.6, 0) : box;
    }
}
