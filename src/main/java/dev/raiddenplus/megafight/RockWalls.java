package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class RockWalls extends BossAct {
    static final double RADIUS = 1.25;
    static final double HEIGHT = BoulderShape.HEIGHT;
    static final int ROCK_STANDS = 11;
    static final int ROCK_CRUMBLES = 12;
    private static final int MAX_ROCKS = 8;
    private static final int RESEND_TICKS = 20;

    private static final double SOLID_RADIUS = 0.85;
    private static final double CLEAR_MIDDLE_RADIUS = 7;
    private static final double MIN_LANE_WIDTH = 4;
    private static final double MAX_LANE_WIDTH = 7.5;
    private static final double MAX_BARRIER_GAP = 0.6;
    private static final double RISE_DISTANCE = 2.5;
    private static final double CLEARANCE = 0.2;
    private static final double MAX_RISE_PER_TICK = 0.6;
    private static final double MAX_SINK_PER_TICK = 0.35;

    private record Rock(int id, int seed, Vec3 pos, int solidId) {}

    private final List<Rock> rocks = new ArrayList<>();
    private int rocksMade;

    RockWalls(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        phase = 1;
        boss.climbPath = this::moveOverRocks;
    }

    boolean isClear(Vec3 pos, double halfWidth) {
        return rocks.stream().noneMatch(rock -> horizontalDistance(rock.pos, pos) < RADIUS + halfWidth);
    }

    @Nullable
    Vec3 findSpot(Vec3 pos, double maxNudge, List<Vec3> comingRocks) {
        if (rocks.size() + comingRocks.size() >= MAX_ROCKS) return null;

        double laneWidth = MIN_LANE_WIDTH;
        for (Fighter fighter : fight.fighters.values()) {
            if (fighter.activePartner() != null) {
                laneWidth = Math.max(laneWidth, Math.min(MAX_LANE_WIDTH, 2.9 * fighter.activePartner().halfWidth() + 0.3));
            }
        }

        Vec3 best = null;
        double nearestSqr = maxNudge * maxNudge;
        BlockPos middleBlock = BlockPos.containing(pos.x, fight.arena.getFloorY(fight.wallCentre) + 0.1, pos.z);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                Vec3 spot = Vec3.atBottomCenterOf(middleBlock.offset(x, 0, z));
                double distanceSqr = (spot.x - pos.x) * (spot.x - pos.x) + (spot.z - pos.z) * (spot.z - pos.z);
                if (distanceSqr > nearestSqr || !canStandAt(spot, laneWidth, comingRocks)) continue;
                nearestSqr = distanceSqr;
                best = spot;
            }
        }
        return best;
    }

    private boolean canStandAt(Vec3 pos, double laneWidth, List<Vec3> comingRocks) {
        double centreDistance = horizontalDistance(pos, fight.wallCentre);
        double barrierGap = fight.wallRadius - centreDistance - SOLID_RADIUS;
        double minDistance = 2 * RADIUS + laneWidth;
        return centreDistance >= CLEAR_MIDDLE_RADIUS && barrierGap >= 0.1
                && (fight.wallRadius - centreDistance - RADIUS >= laneWidth || barrierGap <= MAX_BARRIER_GAP)
                && rocks.stream().noneMatch(rock -> horizontalDistance(rock.pos, pos) < minDistance)
                && !isAnyNear(comingRocks, pos, minDistance);
    }

    void addRock(Vec3 pos, int seed) {
        Rock rock = new Rock(rocksMade++ & 255, seed, pos, fight.solids.add(pos, SOLID_RADIUS, HEIGHT));
        rocks.add(rock);
        sendRock(rock);
    }

    private void sendRock(Rock rock) {
        sendPhase(ROCK_STANDS, rock.pos, Vec3.ZERO, RADIUS, 0, rock.id, rock.seed);
    }

    private @Nullable Vec3 moveOverRocks(Vec3 target) {
        double halfWidth = boss.halfWidth();
        double floor = fight.arena.getFloorY(fight.wallCentre);
        double y = boss.entity.getY();
        double lift = 0;
        boolean isAbove = false;
        boolean isStunned = boss.isStunned(fight.tick);
        if (isStunned) {
            for (Rock rock : rocks) {
                if (horizontalDistance(rock.pos, target) < RADIUS + halfWidth) {
                    target = target.add(horizontalOffset(rock.pos, fight.wallCentre).normalize().scale(0.35));
                }
            }
        }

        for (Rock rock : rocks) {
            double gap = horizontalDistance(rock.pos, target) - SOLID_RADIUS - halfWidth;
            if (gap >= RISE_DISTANCE) continue;
            double closeness = Mth.clamp(1 - gap / RISE_DISTANCE, 0, 1);
            lift = Math.max(lift, (HEIGHT + CLEARANCE) * closeness * closeness * (3 - 2 * closeness));
            isAbove |= gap <= 0.1;
        }

        if (isStunned && !isAbove || lift <= 0 && (y - floor < 0.1 || rocks.isEmpty())) return null;
        double wantedY = floor + lift;
        double nextY;
        if (isAbove) nextY = Math.max(wantedY, y - MAX_SINK_PER_TICK);
        else nextY = y + Mth.clamp(wantedY - y, -MAX_SINK_PER_TICK, MAX_RISE_PER_TICK);
        double centreDistance = horizontalDistance(target, fight.wallCentre);
        double maxDistance = Math.max(1, fight.wallRadius - halfWidth - 0.3);
        Vec3 inside;
        if (centreDistance <= maxDistance) inside = target;
        else inside = fight.wallCentre.add(horizontalOffset(fight.wallCentre, target).scale(maxDistance / centreDistance));
        return new Vec3(inside.x, nextY, inside.z);
    }

    @Override
    boolean tick() {
        if (++phaseTicks % RESEND_TICKS == 0) rocks.forEach(this::sendRock);
        return false;
    }

    @Override boolean outlastsStun() { return true; }

    @Override
    void cleanUp() {
        for (Rock rock : rocks) {
            fight.solids.remove(List.of(rock.solidId));
            sendPhase(ROCK_CRUMBLES, rock.pos, Vec3.ZERO, RADIUS, 0, rock.id, 0);
        }
        rocks.clear();
        boss.climbPath = null;
    }
}
