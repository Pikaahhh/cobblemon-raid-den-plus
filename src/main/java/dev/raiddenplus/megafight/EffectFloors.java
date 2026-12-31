package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

import java.util.*;
import java.util.function.DoubleBinaryOperator;

// Finds the ground for effects to land on
final class EffectFloors {
    private static final int MAX_CLIMB = 4;
    private static final int MAX_DROP = 8;

    private EffectFloors() {}

    static HandFx.Use findShotFloors(HandFx.Use use) {
        use.shots.replaceAll(shot -> {
            double[] from = shot.from;
            if (fallsStraightDown(shot.velocity)) {
                return shot.withFloor(findFloor(new double[]{from[0], from[1] + shot.velocity[1] * shot.life + 1, from[2]}, 32));
            }
            if (!shot.isMoving()) return shot.withFloor(findFloor(from, 32));
            return shot.withFloor(findFloor(from, 6 + Math.max(0, (int) Math.ceil(2 * (from[1] - shot.floorY))),
                    Math.min(shot.floorY, from[1] - 0.5)));
        });
        return use;
    }

    static boolean fallsStraightDown(double[] velocity) {
        return velocity[1] < 0 && Math.abs(velocity[0]) + Math.abs(velocity[2]) < 1e-3;
    }

    static double findLandingFloor(double[] from, double[] velocity, double life) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 start = EffectBodies.toVec3(from);
        Vec3 end = start.add(velocity[0] * life, velocity[1] * life, velocity[2] * life);
        if (mc.level != null && mc.player != null) {
            BlockHitResult hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() != HitResult.Type.MISS) return hit.getLocation().y;
        }
        return findFloor(new double[]{end.x, end.y + 1, end.z}, 6);
    }

    private static boolean isEmpty(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    static boolean isFloating(Body body) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return false;
        for (int i = 0; i < 4; i++) if (!isEmpty(level, BlockPos.containing(body.x(), body.y() + 0.2 - i * 0.4, body.z()))) return false;
        return true;
    }

    // Finds the floor under an effect, NaN if it's too far up or down. Effects ask a lot so it remembers what it found
    static DoubleBinaryOperator createFloorLookup(List<Body> bodies) {
        Map<Long, Double> knownFloors = new HashMap<>();
        return (x, z) -> knownFloors.computeIfAbsent(BlockPos.asLong(Mth.floor(x), 0, Mth.floor(z)), key -> {
            Body nearest = bodies.getFirst();
            for (Body body : bodies) {
                if (Math.hypot(body.x() - x, body.z() - z) < Math.hypot(nearest.x() - x, nearest.z() - z)) nearest = body;
            }
            Level level = Minecraft.getInstance().level;
            if (level == null) return nearest.y();
            BlockPos.MutableBlockPos blockPos = BlockPos.containing(x, nearest.y() + 0.01, z).mutable();
            for (int steps = 0; !isEmpty(level, blockPos); blockPos.move(Direction.UP)) if (++steps > MAX_CLIMB) return Double.NaN;
            for (int i = 0; i < MAX_DROP; i++) {
                blockPos.move(Direction.DOWN);
                if (!isEmpty(level, blockPos)) {
                    return blockPos.getY() + level.getBlockState(blockPos).getCollisionShape(level, blockPos).max(Direction.Axis.Y);
                }
            }
            return Double.NaN;
        });
    }

    static double findFloor(double[] from, int halfBlocks) {
        return findFloor(from, halfBlocks, from[1] - 0.5);
    }

    private static double findFloor(double[] from, int halfBlocks, double fallback) {
        Level level = Minecraft.getInstance().level;
        if (level != null) {
            for (int i = 0; i < halfBlocks; i++) {
                BlockPos below = BlockPos.containing(from[0], from[1] - i * 0.5 - 0.01, from[2]);
                if (!isEmpty(level, below)) return below.getY() + 1;
            }
        }
        return fallback;
    }
}
