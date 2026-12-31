package dev.raiddenplus.megafight;

import net.minecraft.core.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Finds places in the arena to put or move things to
final class ArenaSpots {
    private static final double ZA_ARENA_RADIUS = 21.75;
    private static final Pattern NUMBERED_POINT = Pattern.compile(".*_(\\d+)");

    private final MegaFight fight;

    ArenaSpots(MegaFight fight) { this.fight = fight; }

    static Vec3 findGround(Level level, Vec3 pos, double fromY) {
        int x = Mth.floor(pos.x), z = Mth.floor(pos.z);
        int topY = Mth.floor(fromY) + 6;
        BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();
        for (int y = topY; y > topY - 16; y--) {
            if (!isClear(level, blockPos.set(x, y - 1, z)) && isClear(level, blockPos.set(x, y, z))
                    && isClear(level, blockPos.set(x, y + 1, z))) {
                return new Vec3(pos.x, y, pos.z);
            }
        }
        return new Vec3(pos.x, fromY, pos.z);
    }

    private static boolean isClear(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    void returnToArena() {
        if (fight.phases.brain == null || !fight.phases.hasBossTag(MegaFight.INVINCIBLE_TAG)) return;
        fight.phases.brain.removeTag(MegaFight.INVINCIBLE_TAG);
        fight.boss.aloft = false;
        if (fight.boss.entity.position().subtract(fight.wallCentre).horizontalDistance() > fight.wallRadius) {
            placeAt(fight.boss, fight.wallCentre);
        }
    }

    List<Vec3> getArenaPoints(String point) {
        if (!point.startsWith("@")) return List.of();
        return ZaBosses.getGroup(fight.bossArena, point.substring(1)).stream().map(name -> getArenaPoint("", name)).toList();
    }

    Vec3 keepInArena(Vec3 pos, double halfWidth) { return moveToFloor(limitToWall(pos, halfWidth)); }

    double getStageRushDistance(MoveAction action, Vec3 targetPos) {
        Combatant user = action.user;
        Vec3 toTarget = user.horizontalOffset(targetPos);
        double distance = toTarget.length();
        Vec3 direction = distance < 0.1 ? user.forward() : toTarget.scale(1 / distance);
        double fromCentreX = user.entity.getX() - fight.wallCentre.x;
        double fromCentreZ = user.entity.getZ() - fight.wallCentre.z;
        double maxDistance = Math.max(1, fight.wallRadius - user.halfWidth() - 0.5);
        double centreOffset = fromCentreX * direction.x + fromCentreZ * direction.z;
        double distanceToWall = -centreOffset + Math.sqrt(Math.max(0,
                centreOffset * centreOffset - fromCentreX * fromCentreX - fromCentreZ * fromCentreZ + maxDistance * maxDistance));
        double frontOffset = getFrontOffset(action);
        if (action.move.number == MegaFight.TAKE_DOWN) return distanceToWall;
        return Math.min(distanceToWall, frontOffset > 0 ? Math.max(1, distance - frontOffset) : distance + 7);
    }

    double getFrontOffset(MoveAction action) {
        PartnerPlace.Size size = PartnerPlace.getSize(action.user.entity);
        if (action.move.number != MegaFight.TAKE_DOWN && size.front() + size.back() > 8) return size.front();
        return 0;
    }

    private Vec3 limitToWall(Vec3 pos, double halfWidth) {
        Vec3 fromCentre = new Vec3(pos.x - fight.wallCentre.x, 0, pos.z - fight.wallCentre.z);
        double maxDistance = Math.max(1, fight.wallRadius - halfWidth - 0.5);
        if (fromCentre.length() > maxDistance) {
            return fight.wallCentre.add(fromCentre.normalize().scale(maxDistance)).add(0, pos.y - fight.wallCentre.y, 0);
        }
        return pos;
    }

    Vec3 getLandingPos(Combatant combatant, Vec3 pos) {
        if (combatant != fight.boss || !fight.damage.isBossUntouchable()) pos = limitToWall(pos, combatant.halfWidth());
        double floorY = getFloorY(pos);
        return pos.y > floorY + 3 ? pos : new Vec3(pos.x, floorY, pos.z);
    }

    void placeAt(Combatant combatant, Vec3 pos) {
        pos = getLandingPos(combatant, pos);
        double floorY = getFloorY(pos);
        combatant.aloft = pos.y > floorY + 3;
        combatant.teleport(pos);
    }

    double getFloorY(Vec3 pos) {
        return findGround(fight.level, new Vec3(pos.x, fight.wallCentre.y, pos.z), fight.wallCentre.y).y;
    }

    Vec3 getArenaPoint(String arena, String name) {
        String pointName = name.startsWith("@") ? name.substring(1) : name;
        Vec3 point = ZaBosses.getPoint(arena.isEmpty() ? fight.bossArena : arena, pointName);
        double scale = fight.wallRadius / ZA_ARENA_RADIUS;
        if (point == null) {
            Matcher matcher = NUMBERED_POINT.matcher(pointName);
            int number = matcher.matches() ? Integer.parseInt(matcher.group(1)) : 0;
            double angle = Math.toRadians(45 + 90 * (number - 1));
            double distance = 14;
            if (number == 0) distance = 0;
            else if (number <= 4) distance = 10;
            point = new Vec3(Math.sin(angle) * distance, 0, Math.cos(angle) * distance);
        }
        Vec3 pos = MegaArena.getSpot(fight.wallCentre, point.z * scale, point.x * scale);
        return new Vec3(pos.x, point.y > 3 ? fight.wallCentre.y + point.y * scale : getFloorY(pos), pos.z);
    }

    Vec3 getPosBesideTarget(MoveAction action) {
        Combatant user = action.user;
        Vec3 pos = fight.reach.getTargetPos(action);
        double distance = user.horizontalOffset(pos).length();
        double offset = user.halfWidth() * 0.6;
        if (distance < offset) return user.entity.position();
        return pos.add(user.horizontalOffset(pos).scale(-offset / distance));
    }

    Vec3 getArenaSpot(double forward, double sideways) {
        Direction forwardDirection = Direction.fromYRot(MegaArena.YAW);
        Direction sideDirection = forwardDirection.getClockWise();
        return Vec3.atBottomCenterOf(BlockPos.containing(fight.wallCentre))
                .add(forwardDirection.getStepX() * forward + sideDirection.getStepX() * sideways, 0,
                forwardDirection.getStepZ() * forward + sideDirection.getStepZ() * sideways);
    }

    Vec3 moveToFloor(Vec3 pos) { return new Vec3(pos.x, getFloorY(pos), pos.z); }
    Vec3 lowerToFloor(Vec3 pos) { return new Vec3(pos.x, Math.min(pos.y, getFloorY(pos)), pos.z); }
    double getBlocksPerMetre() { return fight.wallRadius / ZA_ARENA_RADIUS; }

    Vec3 getStepPos(Vec3 start, Vec3 step, boolean fromStart) {
        Vec3 target = MegaArena.getSpot(fromStart ? start : fight.wallCentre, step.z * getBlocksPerMetre(), step.x * getBlocksPerMetre());
        Vec3 fromCentre = new Vec3(target.x - fight.wallCentre.x, 0, target.z - fight.wallCentre.z);
        double maxDistance = fight.wallRadius * 0.9;
        if (fromCentre.length() > maxDistance && !fight.damage.isBossUntouchable()) fromCentre = fromCentre.normalize().scale(maxDistance);
        return new Vec3(fight.wallCentre.x + fromCentre.x,
                Math.max(getFloorY(target), (fromStart ? start.y : fight.wallCentre.y) + step.y * getBlocksPerMetre()),
                fight.wallCentre.z + fromCentre.z);
    }

    void moveTo(Combatant combatant, Vec3 pos) {
        combatant.aloft = pos.y > getFloorY(pos) + 0.3;
        combatant.teleport(pos);
        combatant.entity.hasImpulse = true;
    }
}
