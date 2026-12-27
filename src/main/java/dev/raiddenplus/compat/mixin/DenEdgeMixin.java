package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.DenBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Gives a den near a chunk's edge its boss without waiting for the next chunk. */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class DenEdgeMixin {
    @WrapOperation(method = "generateRaidBoss", at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean raid_den_plus$set(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        return original.call(level, pos, state, DenBlocks.flags(level, pos, flags));
    }

    @WrapOperation(method = "setRaidBoss", at = {
            @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;setChanged()V"),
            @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;method_5431()V")})
    private void raid_den_plus$changed(RaidCrystalBlockEntity self, Operation<Void> original) {
        DenBlocks.changed((BlockEntity) (Object) self, () -> original.call(self));
    }
}
