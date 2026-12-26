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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

/** Lets Cobblemon's targeting find a Mega that hangs in the air. */
@Mixin(value = PlayerExtensionsKt.class, remap = false)
public abstract class MegaTraceMixin {
    private static final String TRACE = "traceEntityCollision(Lnet/minecraft/world/entity/LivingEntity;FFLjava/lang/Class;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/ClipContext$Fluid;Lnet/minecraft/world/phys/Vec3;)Lcom/cobblemon/mod/common/util/EntityTraceResult;";
    private static final String TRACE_LIVE = "traceEntityCollision(Lnet/minecraft/class_1309;FFLjava/lang/Class;Lnet/minecraft/class_1297;Lnet/minecraft/class_3959$class_242;Lnet/minecraft/class_243;)Lcom/cobblemon/mod/common/util/EntityTraceResult;";

    @WrapOperation(method = {TRACE,
            TRACE_LIVE}, at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> raid_den_plus$others(Level level, Entity asks, AABB in, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return MegaBody.others(level, original.call(level, asks, in, filter));
    }

    @ModifyReturnValue(method = {TRACE, TRACE_LIVE}, at = @At("RETURN"))
    private static EntityTraceResult<?> raid_den_plus$body(EntityTraceResult<?> hit, LivingEntity looks, float most, float step,
            Class<?> kind, Entity not, ClipContext.Fluid wet, Vec3 way) {
        Vec3 from = looks.getEyePosition();
        MegaBody.Hit body = MegaBody.first(looks.level(), looks, from, from.add(way.scale(most)), null,
                e -> e != not && !e.isSpectator() && kind.isAssignableFrom(e.getClass()), 0, true);
        if (body == null || hit != null && body.far() >= hit.getLocation().distanceToSqr(from)) return hit;
        if (wet != null && looks.level()
                .clip(new ClipContext(from, body.at(), ClipContext.Block.COLLIDER, wet, looks))
                .getType() == HitResult.Type.BLOCK)
            return hit;
        return new EntityTraceResult<>(body.at(), List.of(body.entity()));
    }

    @ModifyReturnValue(method = "isLookingAt", at = @At("RETURN"))
    private static boolean raid_den_plus$looked(boolean at, Entity looks, Entity other, float most, float step) {
        if (!MegaBody.hangs(other)) return at;
        Vec3 from = looks.getEyePosition();
        return MegaBody.first(looks.level(), looks, from, from.add(looks.getLookAngle().scale(most)), null, e -> e == other, 0,
                true) != null;
    }
}
