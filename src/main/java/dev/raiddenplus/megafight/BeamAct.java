package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.function.Predicate;

abstract class BeamAct extends BossAct {
    private static final int GRACE_TICKS = 2;
    private static final double MAX_HIT_HEIGHT = 2.6;

    final double floorY = fight.arena.getFloorY(fight.wallCentre);
    @Nullable Shot activeShot;

    BeamAct(MegaFight fight, ZaMoves.Move move, double partnerDamageScale) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = partnerDamageScale;
    }

    final Vec3 onFloor(Vec3 pos) {
        Vec3 inside = fight.arena.keepInArena(pos, 0.5);
        return new Vec3(inside.x, floorY, inside.z);
    }

    final Vec3 findTargetPos() {
        Vec3 pos = positionOf(fight.turns.pickFocus());
        return onFloor(pos == null ? fight.wallCentre : pos);
    }

    final double distanceToWall(Vec3 from, Vec3 direction) {
        return ShurikenAct.getBarrierDistance(from.x - fight.wallCentre.x, from.z - fight.wallCentre.z, direction.x, direction.z,
                fight.wallRadius);
    }

    final Vec3 directionTo(Vec3 from, Vec3 to) {
        return directionOr(horizontalOffset(from, to), 0.25, boss.forward());
    }

    static Vec3 rotate(Vec3 direction, double degrees) {
        double angle = Math.toRadians(degrees);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new Vec3(direction.x * cos - direction.z * sin, 0, direction.x * sin + direction.z * cos);
    }

    final Shot addAreaShot(MoveAction shotAction, Vec3 pos, double radius, double trainerDamage, int ticks, int repeatTicks,
            @Nullable Predicate<AABB> hitArea) {
        Shot shot = addShot(shotAction, pos.add(0, 0.5, 0), radius, ticks, trainerDamage, repeatTicks);
        shot.quiet = true;
        shot.graceTicks = GRACE_TICKS;
        shot.hitTest = hitArea;
        return shot;
    }

    final int getWaveTicks(Vec3 from, Vec3[] directions, double speed, int lingerTicks) {
        return (int) Math.ceil(Arrays.stream(directions).mapToDouble(direction -> distanceToWall(from, direction))
                .reduce(0, Math::max) / speed) + lingerTicks;
    }

    final boolean isInWaves(AABB box, Vec3 from, Vec3[] directions, long startTick, double speed, int lingerTicks, double halfWidth) {
        double frontDistance = (fight.tick - startTick) * speed;
        return Arrays.stream(directions).anyMatch(direction ->
                isInLane(box, from, direction, Math.max(0, frontDistance - lingerTicks * speed),
                Math.min(distanceToWall(from, direction), frontDistance), halfWidth));
    }

    final boolean isInLane(AABB box, Vec3 from, Vec3 direction, double near, double far, double halfWidth) {
        if (far <= near || box.minY > floorY + MAX_HIT_HEIGHT) return false;
        Vec3 boxPos = bottomCentre(box);
        return distanceToLane(boxPos.x - from.x, boxPos.z - from.z, direction.x, direction.z, near, far) <= halfWidth + halfWidthOf(box);
    }

    static double distanceToLane(double x, double z, double directionX, double directionZ, double near, double far) {
        double along = Mth.clamp(x * directionX + z * directionZ, near, far);
        return Math.hypot(x - directionX * along, z - directionZ * along);
    }

    final MegaFightNet.Mark createLaneMark(int index, Vec3 from, Vec3 direction, double length, double halfWidth, int age, int totalTicks) {
        return createLaneMark(-(action.id * 64 + index), from, floorY, direction, Math.max(0.1, length), halfWidth, Math.max(0, age),
                totalTicks);
    }

    final MegaFightNet.Mark createRingMark(int index, Vec3 pos, double radius, int age, int totalTicks) {
        return createRingMark(-(action.id * 64 + index), pos, floorY, radius, Math.max(0, age), totalTicks);
    }

    void stop() {
        endShot(activeShot);
        activeShot = null;
    }

    @Override
    void cleanUp() {
        stop();
        sendOff();
    }
}
