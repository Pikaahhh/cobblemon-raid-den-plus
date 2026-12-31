package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.mega.DynamaxCloud;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    // Without this the clouds vanish when they're the only thing in view
    @WrapOperation(method = "shouldRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBoxForCulling()Lnet/minecraft/world/phys/AABB;"))
    private AABB raid_den_plus$cloudsInView(Entity entity, Operation<AABB> original) {
        AABB box = original.call(entity);
        if (box != null && DynamaxCloud.isDynamaxed(entity)) return box.expandTowards(0, box.getYsize() * 0.6, 0);
        return box;
    }

    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidNoNames(CallbackInfo info) {
        if (SvRaidDensClient.getDenType() != null || MegaDuelClient.isActive()) info.cancel();
    }
}
