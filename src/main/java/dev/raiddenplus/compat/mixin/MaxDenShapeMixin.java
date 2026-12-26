package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.compat.MaxDenShape;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives a Max den's crystal the whole den's low 2 x 2 outline, click shape and collision, and a Mega den's its petals' outline. */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class MaxDenShapeMixin {
    @Inject(method = {"getShape", "method_9530"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> info) {
        if (raid_den_plus$max(state, level, pos)) {
            info.setReturnValue(MaxDenShape.SHAPE);
        } else if (level.getBlockEntity(pos) instanceof MegaDens.Marked crystal && MegaDens.shown(crystal)) {
            info.setReturnValue(MegaDens.SHAPE);
        }
    }

    @Inject(method = {"getCollisionShape", "method_9549"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenCollision(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> info) {
        if (raid_den_plus$max(state, level, pos)) info.setReturnValue(MaxDenShape.SHAPE);
    }

    @Unique
    private static boolean raid_den_plus$max(BlockState state, BlockGetter level, BlockPos pos) {
        if (!MaxDenShape.isMax(state)) return false;
        BlockEntity crystal = level.getBlockEntity(pos);
        return crystal == null || !StandardDens.is(crystal);
    }
}
