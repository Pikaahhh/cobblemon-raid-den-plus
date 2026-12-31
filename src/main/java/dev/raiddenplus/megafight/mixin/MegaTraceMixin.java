package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.util.EntityTraceResult;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(value = PlayerExtensionsKt.class, remap = false)
public abstract class MegaTraceMixin {
    private static final String TRACE = "traceEntityCollision(Lnet/minecraft/world/entity/LivingEntity;FFLjava/lang/Class;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/ClipContext$Fluid;Lnet/minecraft/world/phys/Vec3;)Lcom/cobblemon/mod/common/util/EntityTraceResult;";
    private static final String TRACE_INTERMEDIARY = "traceEntityCollision(Lnet/minecraft/class_1309;FFLjava/lang/Class;Lnet/minecraft/class_1297;Lnet/minecraft/class_3959$class_242;Lnet/minecraft/class_243;)Lcom/cobblemon/mod/common/util/EntityTraceResult;";

    @WrapOperation(method = {TRACE,
            TRACE_INTERMEDIARY}, at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> raid_den_plus$leaveOutHanging(Level level, Entity looker, AABB searchBox, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return MegaBody.withoutHanging(level, original.call(level, looker, searchBox, filter));
    }

    @ModifyReturnValue(method = {TRACE, TRACE_INTERMEDIARY}, at = @At("RETURN"))
    private static EntityTraceResult<?> raid_den_plus$traceBody(EntityTraceResult<?> hit, LivingEntity looker, float maxDistance,
            float step, Class<?> entityClass, Entity ignored, ClipContext.Fluid fluidMode, Vec3 direction) {
        Vec3 from = looker.getEyePosition();
        MegaBody.Hit body = MegaBody.findFirstHit(looker.level(), looker, from, from.add(direction.scale(maxDistance)), null,
                entity -> entity != ignored && !entity.isSpectator() && entityClass.isAssignableFrom(entity.getClass()), 0, true);
        if (body == null || hit != null && body.distanceSqr() >= hit.getLocation().distanceToSqr(from)) return hit;
        if (fluidMode != null && looker.level().clip(new ClipContext(from, body.pos(), ClipContext.Block.COLLIDER, fluidMode, looker))
                .getType() == HitResult.Type.BLOCK) {
            return hit;
        }
        return new EntityTraceResult<>(body.pos(), List.of(body.entity()));
    }

    @ModifyReturnValue(method = "isLookingAt", at = @At("RETURN"))
    private static boolean raid_den_plus$isLookingAtBody(boolean isLookingAt, Entity looker, Entity other, float maxDistance, float step) {
        if (!MegaBody.isHanging(other)) return isLookingAt;
        Vec3 from = looker.getEyePosition();
        return MegaBody.findFirstHit(looker.level(), looker, from, from.add(looker.getLookAngle().scale(maxDistance)), null,
                entity -> entity == other, 0, true) != null;
    }
}
