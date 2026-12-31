package dev.raiddenplus.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Setting them the normal way makes the server load the next chunk over
public final class DenBlocks {
    public static boolean setBlock(Level level, BlockPos pos, BlockState state, int flags) {
        return level.setBlock(pos, state, getUpdateFlags(level, pos, flags));
    }

    public static int getUpdateFlags(Level level, BlockPos pos, int flags) {
        if (areChunksLoaded(level, pos)) return flags;
        return flags & ~Block.UPDATE_NEIGHBORS | Block.UPDATE_KNOWN_SHAPE;
    }

    public static void markChanged(BlockEntity crystal, Runnable markNormally) {
        Level level = crystal.getLevel();
        if (level == null || areChunksLoaded(level, crystal.getBlockPos())) markNormally.run();
        else level.blockEntityChanged(crystal.getBlockPos());
    }

    private static boolean areChunksLoaded(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel)) return true;
        for (int x = pos.getX() - 2 >> 4; x <= pos.getX() + 2 >> 4; x++) {
            for (int z = pos.getZ() - 2 >> 4; z <= pos.getZ() + 2 >> 4; z++) {
                if (serverLevel.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }
}
