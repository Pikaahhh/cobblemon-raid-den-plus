package dev.raiddenplus.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Changes a den's crystal without making the server wait for the chunk beside it. */
public final class DenBlocks {
    private static final int REACH = 2;

    private DenBlocks() {
    }

    public static boolean set(Level level, BlockPos pos, BlockState state, int flags) {
        return level.setBlock(pos, state, flags(level, pos, flags));
    }

    public static int flags(Level level, BlockPos pos, int flags) {
        return chunksLoaded(level, pos) ? flags : flags & ~Block.UPDATE_NEIGHBORS | Block.UPDATE_KNOWN_SHAPE;
    }

    public static void changed(BlockEntity crystal, Runnable own) {
        Level level = crystal.getLevel();
        if (level == null || chunksLoaded(level, crystal.getBlockPos())) {
            own.run();
        } else {
            level.blockEntityChanged(crystal.getBlockPos());
        }
    }

    private static boolean chunksLoaded(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return true;
        for (int x = pos.getX() - REACH >> 4; x <= pos.getX() + REACH >> 4; x++) {
            for (int z = pos.getZ() - REACH >> 4; z <= pos.getZ() + REACH >> 4; z++) {
                if (server.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }
}
