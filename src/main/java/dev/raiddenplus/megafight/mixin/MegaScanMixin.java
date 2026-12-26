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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

/** Lets the Pokédex scan a Mega that hangs in the air. */
@Mixin(value = PokemonScanner.class, remap = false)
public abstract class MegaScanMixin {
    @WrapOperation(method = "detectEntity", at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<Entity> raid_den_plus$others(Level level, Class<Entity> kind, AABB in, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return MegaBody.others(level, original.call(level, kind, in, filter));
    }

    @ModifyReturnValue(method = "detectEntity", at = @At("RETURN"))
    private Entity raid_den_plus$body(Entity found, Entity looks, int zoom) {
        Vec3 from = looks.getEyePosition(1);
        double far = Cobblemon.INSTANCE.getConfig().getMaxPokedexScanningDetectionRange() + zoom;
        MegaBody.Hit body = MegaBody.first(looks.level(), looks, from, from.add(looks.getViewVector(1).scale(far)), null, e -> true, 0,
                true);
        if (body == null || found != null && body.far() >= found.getBoundingBox().distanceToSqr(from)) return found;
        boolean wall = looks.level()
                .clip(new ClipContext(from, body.at(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, looks))
                .getType() == HitResult.Type.BLOCK;
        return wall ? found : body.entity();
    }

    @ModifyReturnValue(method = "isEntityInRange", at = @At("RETURN"))
    private boolean raid_den_plus$near(boolean near, Entity looks, Entity target, int zoom) {
        return near || MegaBody.near(target, looks.getEyePosition(),
                Cobblemon.INSTANCE.getConfig().getMaxPokedexScanningDetectionRange() + zoom * 2);
    }
}
