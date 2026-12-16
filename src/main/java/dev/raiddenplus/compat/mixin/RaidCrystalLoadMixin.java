package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.maps.MapDens;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/**
 * Tells maps.MapDens about each block entity that joins a server world's chunk (loaded with its chunk, placed or generated), so it
 * can record the raid crystals among them. A block entity that only replaces itself isn't passed again.
 */
@Mixin(LevelChunk.class)
public abstract class RaidCrystalLoadMixin {
    @Shadow
    public abstract Level getLevel();

    @WrapOperation(method = "setBlockEntity", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object raid_den_plus$crystalLoaded(Map<Object, Object> map, Object pos, Object entity, Operation<Object> put) {
        Object old = put.call(map, pos, entity);
        if (entity != old && getLevel() instanceof ServerLevel level) MapDens.loaded((BlockEntity) entity, level);
        return old;
    }
}
