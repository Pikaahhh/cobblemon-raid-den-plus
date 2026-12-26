package dev.raiddenplus.megafight.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

/** Lets the crosshair and projectiles hit a Mega that hangs in the air. */
@Mixin(ProjectileUtil.class)
public abstract class MegaAimMixin {
    private static final String LOOK = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String FLIGHT = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String FIND = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;";

    @WrapOperation(method = {LOOK, FLIGHT}, at = @At(value = "INVOKE", target = FIND))
    private static List<Entity> raid_den_plus$others(Level level, Entity asks, AABB in, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return MegaBody.others(level, original.call(level, asks, in, filter));
    }

    @ModifyReturnValue(method = LOOK, at = @At("RETURN"))
    private static EntityHitResult raid_den_plus$look(EntityHitResult hit, Entity asks, Vec3 from, Vec3 to, AABB in,
            Predicate<Entity> filter, double most) {
        MegaBody.Hit body = MegaBody.first(asks.level(), asks, from, to, in, filter, 0, true);
        return body == null || body.far() >= (hit == null ? most : hit.getLocation().distanceToSqr(from)) ? hit
                : new EntityHitResult(body.entity(), body.at());
    }

    @ModifyReturnValue(method = FLIGHT, at = @At("RETURN"))
    private static EntityHitResult raid_den_plus$flight(EntityHitResult hit, Level level, Entity asks, Vec3 from, Vec3 to, AABB in,
            Predicate<Entity> filter, float more) {
        MegaBody.Hit body = MegaBody.first(level, asks, from, to, in, filter, more, false);
        if (body == null || hit != null
                && body.far() >= hit.getEntity().getBoundingBox().inflate(more).clip(from, to).map(from::distanceToSqr).orElse(0.0))
            return hit;
        return new EntityHitResult(body.entity());
    }
}
