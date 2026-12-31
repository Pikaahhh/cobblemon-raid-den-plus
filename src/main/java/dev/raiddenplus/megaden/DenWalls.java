package dev.raiddenplus.megaden;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

// Finds a wall for a red distortion. It needs 3 by 3 blocks of wall with solid ground in front
final class DenWalls {
    private static final int SEARCH = 24;
    private static final int SEARCH_UP = 6;

    record Wall(BlockPos pos, Direction facing) {}

    private DenWalls() {}

    static boolean isWhole(ServerLevel level, BlockPos middle, Direction facing) {
        BlockPos behind = middle.relative(facing.getOpposite());
        Direction side = facing.getClockWise();
        for (int across = -1; across <= 1; across++) {
            for (int up = -1; up <= 1; up++) {
                BlockPos pos = behind.relative(side, across).above(up);
                BlockState block = level.getBlockState(pos);
                if (block.is(BlockTags.LEAVES) || !block.isFaceSturdy(level, pos, facing)) return false;
            }
        }
        return true;
    }

    private static boolean hasSpaceInFront(ServerLevel level, BlockPos middle, Direction facing) {
        BlockPos floor = middle.below(2);
        BlockState ground = level.getBlockState(floor);
        if (ground.is(BlockTags.LEAVES) || !ground.isFaceSturdy(level, floor, Direction.UP)) return false;
        if (!level.getBlockState(middle).canBeReplaced()) return false;

        Direction side = facing.getClockWise();
        AABB space = AABB.encapsulatingFullBlocks(middle.relative(side, -1).below(), middle.relative(side, 1).relative(facing).above())
                .deflate(0.001);
        // Other distortions have no collision so noCollision doesn't see them
        return level.noCollision(space) && !level.containsAnyLiquid(space)
                && level.getBlockStates(space).noneMatch(block -> block.getBlock() instanceof RaidCrystalBlock);
    }

    static boolean isAreaLoaded(ServerLevel level, BlockPos den) {
        int reach = SEARCH + 2;
        for (int x = den.getX() - reach >> 4; x <= den.getX() + reach >> 4; x++) {
            for (int z = den.getZ() - reach >> 4; z <= den.getZ() + reach >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    static @Nullable Wall findNearest(ServerLevel level, BlockPos den) {
        BlockPos.MutableBlockPos middle = new BlockPos.MutableBlockPos();
        for (int ring = 0; ring <= SEARCH; ring++) {
            for (int x = -ring; x <= ring; x++) {
                // Searches outwards in squares. Only checks the edge of each one because the inside was already done
                int step = Math.abs(x) == ring ? 1 : Math.max(1, ring * 2);
                for (int z = -ring; z <= ring; z += step) {
                    for (int i = 0; i <= SEARCH_UP * 2; i++) {
                        int up = i % 2 == 0 ? -i / 2 : (i + 1) / 2;
                        middle.setWithOffset(den, x, up + 1, z);
                        Wall wall = findWallAt(level, middle, den);
                        if (wall != null) return wall;
                    }
                }
            }
        }
        return null;
    }

    private static @Nullable Wall findWallAt(ServerLevel level, BlockPos middle, BlockPos den) {
        if (!level.getBlockState(middle).getCollisionShape(level, middle, CollisionContext.empty()).isEmpty()) return null;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            if (isWhole(level, middle, facing) && hasSpaceInFront(level, middle, facing)
                    && isReachable(level, den, middle.relative(facing))) {
                return new Wall(middle.immutable(), facing);
            }
        }
        return null;
    }

    // Keeps it out of closed caves under the den
    private static boolean isReachable(ServerLevel level, BlockPos den, BlockPos front) {
        if (level.canSeeSky(front)) return true;
        return level.clip(new ClipContext(Vec3.atCenterOf(den.above()), Vec3.atCenterOf(front), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }
}
