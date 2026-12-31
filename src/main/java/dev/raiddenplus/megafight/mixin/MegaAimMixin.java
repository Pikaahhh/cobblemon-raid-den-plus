package dev.raiddenplus.megafight.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(ProjectileUtil.class)
public abstract class MegaAimMixin {
    private static final String FIND_LOOKED_AT = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String FIND_IN_FLIGHT = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String GET_ENTITIES = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;";

    @WrapOperation(method = {FIND_LOOKED_AT, FIND_IN_FLIGHT}, at = @At(value = "INVOKE", target = GET_ENTITIES))
    private static List<Entity> raid_den_plus$leaveOutHanging(Level level, Entity looker, AABB searchBox, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return MegaBody.withoutHanging(level, original.call(level, looker, searchBox, filter));
    }

    @ModifyReturnValue(method = FIND_LOOKED_AT, at = @At("RETURN"))
    private static EntityHitResult raid_den_plus$aimAtBody(EntityHitResult hit, Entity looker, Vec3 from, Vec3 to, AABB searchBox,
            Predicate<Entity> filter, double maxDistanceSqr) {
        MegaBody.Hit body = MegaBody.findFirstHit(looker.level(), looker, from, to, searchBox, filter, 0, true);
        if (body == null || body.distanceSqr() >= (hit == null ? maxDistanceSqr : hit.getLocation().distanceToSqr(from))) {
            return hit;
        }
        return new EntityHitResult(body.entity(), body.pos());
    }

    @ModifyReturnValue(method = FIND_IN_FLIGHT, at = @At("RETURN"))
    private static EntityHitResult raid_den_plus$hitBody(EntityHitResult hit, Level level, Entity looker, Vec3 from, Vec3 to,
            AABB searchBox, Predicate<Entity> filter, float extraSize) {
        MegaBody.Hit body = MegaBody.findFirstHit(level, looker, from, to, searchBox, filter, extraSize, false);
        if (body == null || hit != null && body.distanceSqr() >= hit.getEntity().getBoundingBox().inflate(extraSize).clip(from, to)
                .map(from::distanceToSqr).orElse(0.0)) {
            return hit;
        }
        return new EntityHitResult(body.entity());
    }
}
