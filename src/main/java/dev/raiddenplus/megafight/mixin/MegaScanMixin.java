package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokedex.scanner.PokemonScanner;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.megafight.MegaBody;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(value = PokemonScanner.class, remap = false)
public abstract class MegaScanMixin {
    @WrapOperation(method = "detectEntity", at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<Entity> raid_den_plus$leaveOutHanging(Level level, Class<Entity> entityClass, AABB searchBox,
            Predicate<? super Entity> filter, Operation<List<Entity>> original) {
        return MegaBody.withoutHanging(level, original.call(level, entityClass, searchBox, filter));
    }

    @ModifyReturnValue(method = "detectEntity", at = @At("RETURN"))
    private Entity raid_den_plus$scanBody(Entity found, Entity looker, int zoom) {
        Vec3 from = looker.getEyePosition(1);
        double range = Cobblemon.INSTANCE.getConfig().getMaxPokedexScanningDetectionRange() + zoom;
        MegaBody.Hit body = MegaBody.findFirstHit(looker.level(), looker, from, from.add(looker.getViewVector(1).scale(range)), null,
                entity -> true, 0, true);
        if (body == null || found != null && body.distanceSqr() >= found.getBoundingBox().distanceToSqr(from)) return found;
        boolean isBlocked = looker.level().clip(new ClipContext(from, body.pos(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                looker)).getType() == HitResult.Type.BLOCK;
        return isBlocked ? found : body.entity();
    }

    @ModifyReturnValue(method = "isEntityInRange", at = @At("RETURN"))
    private boolean raid_den_plus$isBodyNear(boolean near, Entity looker, Entity target, int zoom) {
        return near || MegaBody.isWithin(target, looker.getEyePosition(),
                Cobblemon.INSTANCE.getConfig().getMaxPokedexScanningDetectionRange() + zoom * 2);
    }
}
