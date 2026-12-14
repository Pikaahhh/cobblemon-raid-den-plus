package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.compat.MaxDenShape;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives a Max den's crystal the whole den's low 2 x 2 outline, click shape and collision (compat.MaxDenShape). Raid Dens ships
 *  intermediary names, so its getShape and getCollisionShape overrides are "method_9530" and "method_9549" in production; both
 *  names are listed. */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public abstract class MaxDenShapeMixin {
    @Inject(method = {"getShape", "method_9530"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                               CallbackInfoReturnable<VoxelShape> info) {
        if (MaxDenShape.isMax(state)) info.setReturnValue(MaxDenShape.SHAPE);
    }

    /** Collides as the same whole-den box, half a block high so it is stepped onto. */
    @Inject(method = {"getCollisionShape", "method_9549"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$maxDenCollision(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                               CallbackInfoReturnable<VoxelShape> info) {
        if (MaxDenShape.isMax(state)) info.setReturnValue(MaxDenShape.SHAPE);
    }
}
