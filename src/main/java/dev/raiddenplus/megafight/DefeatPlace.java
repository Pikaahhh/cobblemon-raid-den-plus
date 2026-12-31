package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

record DefeatPlace(Level level) {
    private static final double[] CAMERA_DISTANCES = {2.4, 2.1, 1.8, 1.5};
    private static final double[] CAMERA_ANGLES = {35, 28, 42, 20, 50, 10};
    private static final double[] STONE_CAMERA_DISTANCES = {3.5, 3, 2.5, 2.1};
    private static final double[] STONE_HEIGHTS = {4.5, 3.8, 3.2, 2.6, 2.1};
    private static final int FACING_COUNT = 24;
    private static final double FACING_OFFSET = -50;
    private static final double CAMERA_HALF_SIZE = 0.22;

    private record StoneSpot(@Nullable Vec3 point, @Nullable Vec3 camera) {}

    DefeatScene.TrainerSpot createStage(Vec3 feet, @Nullable Vec3 den, boolean isRightHanded) {
        int handSide = isRightHanded ? -1 : 1;
        double toDenX = 0;
        double toDenZ = 1;
        if (den != null) {
            toDenX = den.x - feet.x;
            toDenZ = den.z - feet.z;
        }

        double denAngle;
        if (Math.hypot(toDenX, toDenZ) < 0.3) denAngle = 0;
        else denAngle = Math.toDegrees(Math.atan2(toDenX, toDenZ));
        Vec3 head = feet.add(0, 1.4, 0);
        Vec3 crown = feet.add(0, 1.75, 0);
        double facingX = 0, facingZ = 1;
        double cameraAngle = 0;
        double cameraDistance = 0;
        double cameraDrop = 0;
        double stoneFall = 0;
        double bestScore = -1e9;
        for (int i = 0; i < FACING_COUNT; i++) {
            double turn = 360.0 * i / FACING_COUNT;
            double facing = Math.toRadians(denAngle + handSide * (FACING_OFFSET + turn));
            double x = Math.sin(facing), z = Math.cos(facing);
            for (int option = 0; option < CAMERA_DISTANCES.length * CAMERA_ANGLES.length; option++) {
                int distanceIndex = option / CAMERA_ANGLES.length;
                int angleIndex = option % CAMERA_ANGLES.length;
                double angle = Math.toRadians(handSide * CAMERA_ANGLES[angleIndex]);
                double cameraX = x * Math.cos(angle) - z * Math.sin(angle);
                double cameraZ = z * Math.cos(angle) + x * Math.sin(angle);
                Vec3 eye = feet.add(cameraX * CAMERA_DISTANCES[distanceIndex], 1.36, cameraZ * CAMERA_DISTANCES[distanceIndex]);
                if (!isOpen(den, eye) || !isClear(eye, head) || !isClear(eye, crown)) continue;
                double dropRoom = DefeatScene.MAX_CAMERA_DROP
                        * getClearAmount(eye, eye.add(0, DefeatScene.MAX_CAMERA_DROP + CAMERA_HALF_SIZE, 0)) - CAMERA_HALF_SIZE;
                dropRoom = Math.max(0, Math.min(DefeatScene.MAX_CAMERA_DROP, dropRoom));
                double roomAbove = 3.4 * getClearAmount(feet.add(x * 0.5, 1.5, z * 0.5), feet.add(x * 0.5, 4.9, z * 0.5));
                double roomBehind = getClearAmount(head, feet.add(-cameraX * 9, 1.6, -cameraZ * 9));
                double score = -1.2 * distanceIndex - 0.12 * angleIndex + 0.5 * dropRoom + 0.8 * roomBehind;
                if (den != null) score -= Math.min(1.8, Math.abs(Math.IEEEremainder(turn, 360)) / 60);
                if (score > bestScore) {
                    bestScore = score;
                    facingX = x;
                    facingZ = z;
                    cameraAngle = handSide * CAMERA_ANGLES[angleIndex];
                    cameraDistance = CAMERA_DISTANCES[distanceIndex];
                    cameraDrop = dropRoom;
                    stoneFall = Math.max(0.3, Math.min(dropRoom + 0.95, roomAbove - 0.1));
                }
                break;
            }
        }

        StoneSpot stoneSpot = null;
        if (den != null && Math.hypot(toDenX, toDenZ) < 20 && Math.abs(den.y - feet.y) < 12) stoneSpot = findStoneSpot(den, 0, feet, den);
        if (stoneSpot == null) stoneSpot = findStoneSpot(feet.add(2.5 * facingX, 0, 2.5 * facingZ), 0.6, feet, den);
        if (stoneSpot == null) stoneSpot = new StoneSpot(null, null);
        return new DefeatScene.TrainerSpot(feet, facingX, facingZ, stoneSpot.point, stoneSpot.camera, cameraAngle, cameraDistance,
                cameraDrop, stoneFall);
    }

    private @Nullable StoneSpot findStoneSpot(Vec3 base, double lowerBy, Vec3 feet, @Nullable Vec3 den) {
        StoneSpot best = null;
        double bestScore = -1e9;
        for (double height : STONE_HEIGHTS) {
            Vec3 point = base.add(0, height - lowerBy, 0);
            if (!isFree(point, height > 3 ? 0.6 : 0.35)) continue;
            double toFeetX = feet.x - point.x, toFeetZ = feet.z - point.z;
            double toFeetLength = Math.hypot(toFeetX, toFeetZ);
            for (int j = 0; j < STONE_CAMERA_DISTANCES.length; j++) {
                for (int i = 0; i < 16; i++) {
                    double x = Math.sin(Math.PI * 2 * i / 16), z = Math.cos(Math.PI * 2 * i / 16);
                    Vec3 eye = point.add(x * STONE_CAMERA_DISTANCES[j], 0.12, z * STONE_CAMERA_DISTANCES[j]);
                    if (!isOpen(den, eye) || !isClear(eye, point) || !isClear(eye, point.add(0, 0.4, 0))
                            || !isClear(eye, point.add(0, -0.4, 0))) {
                        continue;
                    }
                    double facesFeet = 0;
                    if (toFeetLength >= 0.5) facesFeet = 0.7 * (toFeetX * x + toFeetZ * z) / toFeetLength;
                    double score = 1.4 * getClearAmount(point, point.add(-x * 24, 0, -z * 24)) + facesFeet - 0.6 * j + 0.15 * height;
                    if (score <= bestScore) continue;
                    bestScore = score;
                    best = new StoneSpot(point, eye);
                }
            }
        }
        return best;
    }

    int findWayBack(DefeatScene.TrainerSpot stage, SceneCamera ownCamera) {
        if (stage.cameraDistance() <= 0) return 0;
        Vec3 eyePos = stage.feet().add(0, DefeatScene.EYE_HEIGHT, 0);
        Vec3 ownPos = ownCamera.pos();
        for (int side = stage.cameraAngle() < 0 ? -1 : 1, i = 0; i < 2; side = -side, i++) {
            boolean isWayClear = true;
            for (double progress = 0.04; isWayClear && progress < 1; progress += 0.04) {
                Vec3 cameraPos = DefeatScene.getReturnCamera(progress, stage, ownCamera, side).pos();
                isWayClear = isClear(eyePos, cameraPos)
                        && (Math.hypot(cameraPos.x - ownPos.x, cameraPos.z - ownPos.z) < 0.3 || isFree(cameraPos, 0.12));
            }
            if (isWayClear) return side;
        }
        return 0;
    }

    private boolean isOpen(@Nullable Vec3 den, Vec3 pos) {
        boolean isInsideDen = den != null && Math.hypot(pos.x - den.x, pos.z - den.z) < 1.25 && pos.y > den.y - 0.3
                && pos.y < den.y + 1.9;
        return !isInsideDen && isFree(pos, CAMERA_HALF_SIZE);
    }

    private boolean isFree(Vec3 centre, double halfSize) {
        AABB box = AABB.ofSize(centre, halfSize * 2, halfSize * 2, halfSize * 2);
        return level.noCollision(box) && BlockPos.betweenClosedStream(box).noneMatch(pos -> level.getFluidState(pos).is(FluidTags.LAVA));
    }

    private boolean isClear(Vec3 from, Vec3 to) { return getClearAmount(from, to) >= 0.999; }

    double getClearAmount(Vec3 start, Vec3 end) {
        double distance = start.distanceTo(end);
        if (distance < 1e-4) return 1;
        HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return 1;
        return Mth.clamp(hit.getLocation().distanceTo(start) / distance, 0, 1);
    }
}
