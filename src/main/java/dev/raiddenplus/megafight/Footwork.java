package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.MoveAction.Phase;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.megafight.MoveShape.*;

// Walks, lunges or rushes the user to where its move needs it
final class Footwork {
    static final int APPROACH_TICKS = 80;
    static final int STUCK_TICKS = 10;
    static final int LUNGE_MAX_TICKS = 6;
    static final double LUNGE_SPEED = 1.2;
    static final double LUNGE_STOP_SHORT = 0.2;
    static final double BOSS_LUNGE_REACH = 8;

    private final MegaFight fight;

    Footwork(MegaFight fight) { this.fight = fight; }

    // Bosses don't walk up to anyone, they either lunge or give up on the move
    void approach(Combatant combatant, MoveAction action) {
        boolean isActMove = combatant.isBoss() && fight.tickingAct != null && fight.reach.isTargetAlive(action);
        if (isActMove && BossStage.isRush(getFirstBullet(true, action.move))) action.isLunging = true;
        else if (!isInPlace(action)) {
            if (combatant.isBoss()) {
                if (!(isActMove && (action.placement == Placement.AT_TARGET || action.placement == Placement.FLYING))) {
                    action.isLunging = fight.reach.isTargetAlive(action) && canLunge(action);
                    if (!action.isLunging && !(isActMove && fight.reach.getGapToTarget(action) < action.move.rangeMin)) {
                        combatant.action = null;
                        return;
                    }
                }
            } else if (fight.tick - action.phaseStartedAt <= APPROACH_TICKS) {
                runToTarget(action);
                return;
            } else if (!fight.reach.isInReach(action)) {
                fight.moves.cancelMove(combatant, true);
                fight.orders.deny(combatant.owner, action.slot, MegaFightNet.DENIED_LOST);
                return;
            }
        }
        fight.moves.startCharge(action);
    }

    void holdInPlace(Combatant combatant, @Nullable Vec3 faceTowards) {
        combatant.velocity = Vec3.ZERO;
        combatant.moveWithPhysics(0, 0, fight.tick);
        if (faceTowards != null) combatant.turnTo(faceTowards, combatant.isBoss() ? 1f : 2f);
    }

    boolean canLunge(MoveAction action) {
        if (!action.user.isBoss() || fight.tickingAct == null && fight.specialMoves.isBossPinned() || action.placement == Placement.LINE) {
            return false;
        }
        boolean isCloseMove = action.move.approach == ZaMoves.MOVE_RUN_IN || action.placement == Placement.IN_FRONT
                || action.move.origin == ZaMoves.ORIGIN_RUSH;
        double gap = fight.reach.getGapToTarget(action);
        return isCloseMove && gap <= action.move.getReach()
                && gap <= (fight.isHeated ? MegaFight.BOSS_LUNGE_REACH_HEATED : BOSS_LUNGE_REACH);
    }

    private Vec3 findStandSpot(MoveAction action) {
        Combatant user = action.user;
        Vec3 targetPos = fight.reach.getTargetPos(action);
        double gap = fight.reach.getGapToTarget(action);
        double minRange = action.move.rangeMin;
        double wantedGap;
        if (USER_CENTRED_MOVES.contains(action.move.id)) wantedGap = MoveReach.getBlastReach(action) * 0.6;
        else if (!MoveReach.isRanged(action) && action.move.approach == ZaMoves.MOVE_RUN_IN && action.move.rangeMax > 0
                && action.placement != Placement.LINE) {
            wantedGap = Math.max(minRange + 0.1, Math.min(gap,
                    minRange + (Math.min(action.move.rangeMax, MegaFight.RANGED_REACH) - minRange) * 0.5));
        } else if (!MoveReach.isRanged(action) && (action.placement == Placement.IN_FRONT || action.placement == Placement.AROUND_USER)) {
            wantedGap = Math.max(0.2, Math.min(action.move.getReach(), action.radius * (action.placement == Placement.IN_FRONT ? 1.4 : 0.8))
                    * 0.6);
        } else if (gap < minRange) wantedGap = minRange + 0.6;
        else wantedGap = Math.max(minRange + 0.3,
                Math.min(gap, fight.reach.getMaxReach(action) * (MoveReach.isRanged(action) ? 0.95 : 0.8)));

        Vec3 direction = user.directionTo(targetPos).scale(-1);
        double standDistance = fight.reach.getTargetHalfWidth(action) + user.halfWidth() + wantedGap;
        Vec3 bestSpot = targetPos.add(direction.scale(standDistance));
        if (user.isBoss()) return fight.arena.keepInArena(bestSpot, user.halfWidth());
        double leastHidden = fight.partnerSpots.getHiddenAmount(user, bestSpot);
        boolean isInArena = fight.partnerSpots.isInsideWall(bestSpot, user.halfWidth());
        boolean isFree = isInArena && isSpotFree(action, bestSpot);
        if (isFree && leastHidden <= PartnerPlace.MAX_HIDDEN) return bestSpot;
        for (int i = 1; i <= (leastHidden > 0 || !isInArena ? 6 : 4); i++) {
            for (int side = -1; side <= 1; side += 2) {
                Vec3 spot = targetPos.add(direction.yRot((float) Math.toRadians(PartnerSpots.RING_STEP_DEGREES * i * side))
                        .scale(standDistance));
                if (!isSpotFree(action, spot) || !fight.partnerSpots.isInsideWall(spot, user.halfWidth())) continue;
                double hiddenAmount = fight.partnerSpots.getHiddenAmount(user, spot);
                if (hiddenAmount <= PartnerPlace.MAX_HIDDEN) return spot;
                if (isFree && hiddenAmount >= leastHidden) continue;
                isFree = true;
                leastHidden = hiddenAmount;
                bestSpot = spot;
            }
        }
        return fight.arena.keepInArena(bestSpot, user.halfWidth());
    }

    private Vec3 getGoal(MoveAction action) {
        return fight.arena.keepInArena(fight.reach.getTargetPos(action).add(action.standOffset), action.user.halfWidth());
    }

    private boolean shouldStepAside(MoveAction action) {
        if (action.user.isBoss() || fight.tick - action.phaseStartedAt >= 16) return false;
        double hiddenAmount = fight.partnerSpots.getHiddenAmount(action.user, action.user.entity.position());
        return hiddenAmount > 0.35 && fight.partnerSpots.getHiddenAmount(action.user, findStandSpot(action)) < hiddenAmount / 2;
    }

    private boolean isSpotFree(MoveAction action, Vec3 spot) {
        for (Fighter other : fight.fighters.values()) {
            Combatant combatant = other == action.user.owner ? null : other.activePartner();
            if (combatant == null || combatant.action == null && !other.holdingPosition) continue;
            Vec3 otherSpot = combatant.entity.position();
            if (combatant.action != null && combatant.action.phase == Phase.APPROACH) {
                if (combatant.action.destination == null || combatant.action.id > action.id) continue;
                otherSpot = combatant.action.destination;
            }
            if (!PartnerSpots.areApart(otherSpot, combatant.halfWidth(), spot, action.user.halfWidth())) return false;
        }
        return true;
    }

    private boolean hasArrived(MoveAction action) {
        double distance = action.user.horizontalDistance(getGoal(action));
        if (distance < action.nearestDistance - 0.05 || distance > action.nearestDistance + 0.75) {
            action.nearestDistance = distance;
            action.nearestSince = fight.tick;
        }
        return distance <= 0.3 || fight.tick - action.nearestSince > STUCK_TICKS;
    }

    private void runToTarget(MoveAction action) {
        Combatant user = action.user;
        if (action.standOffset == null || fight.tick - action.nearestSince > STUCK_TICKS
                || !fight.partnerSpots.isInsideWall(fight.reach.getTargetPos(action).add(action.standOffset), user.halfWidth() - 0.3)) {
            action.standOffset = findStandSpot(action).subtract(fight.reach.getTargetPos(action));
            action.nearestDistance = Double.MAX_VALUE;
            action.nearestSince = fight.tick;
        }

        Vec3 goal = getGoal(action);
        Vec3 pos = user.entity.position();
        action.destination = ArenaSpots.findGround(fight.level, goal, pos.y);
        Vec3 toGoal = user.horizontalOffset(goal);
        double distance = toGoal.length();
        Vec3 direction = distance > 1.0E-3 ? toGoal.scale(1 / distance) : user.forward();
        if (user.isBlocked(goal, fight.tick)) {
            Vec3 pathStep = user.findPathDirection(goal, fight.tick);
            if (pathStep != null) direction = pathStep;
        }

        boolean isNear = distance < 1.5 && !user.isBlocked(goal, fight.tick);
        Vec3 stride = direction.scale(Math.min(PartnerSpots.getRunSpeed(user) * 1.3, isNear ? distance : Math.max(0.1, distance)));
        Vec3 wantedVelocity = isNear ? stride : PartnerSpots.slowWhileTurning(user, stride);
        double acceleration = isNear ? 1 : 0.12;
        user.steer(wantedVelocity, acceleration, null, fight.tick);
        if (!action.dashShown) {
            action.dashShown = true;
            fight.packets.sendEffect(MegaFightNet.FX_DASH, action, fight.packets.getEffectTargetId(action), goal, Vec3.ZERO, 0,
                    APPROACH_TICKS, 0);
        }
    }

    // Hits anything the user runs into on the way
    void startRideShot(MoveAction action, int rideTicks) {
        Shot rideShot = new Shot(action, action.user.entity.position().add(0, 0.5, 0), fight.tick + rideTicks + MegaFight.RUSH_HIT_DELAY,
                action.radius);
        rideShot.rider = action.user;
        rideShot.lastRiderPos = rideShot.pos;
        fight.shots.live.add(rideShot);
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, rideShot.id, rideShot.pos,
                action.aim.scale(Math.max(0.5, action.lineLength) / rideTicks), action.radius, rideTicks, 0);
    }

    private boolean isInPlace(MoveAction action) {
        if (action.standOffset == null) return fight.reach.isInReach(action) && !shouldStepAside(action);
        return hasArrived(action) && fight.reach.isInReach(action);
    }

    static boolean shouldRush(MoveAction action) {
        return !action.isBigMove && (action.move.origin == ZaMoves.ORIGIN_RUSH
                || action.usesFullZaEffect && action.placement == Placement.AT_TARGET && getDashDistance(action.move) > 0);
    }

    double getRushDistance(MoveAction action) {
        return action.user.horizontalDistance(action.spot) - action.user.halfWidth() - fight.reach.getTargetHalfWidth(action)
                - LUNGE_STOP_SHORT;
    }

    static int getRushTicks(MoveAction action, double distance) {
        if (distance < 0.5) return 0;
        return Mth.clamp((int) Math.ceil(distance / LUNGE_SPEED), 2,
                Math.max(LUNGE_MAX_TICKS, (int) Math.ceil(getDashDistance(action.move) / LUNGE_SPEED)));
    }

    int startLunge(MoveAction action) {
        Combatant user = action.user;
        double distance = action.isLunging ? getLungeDistance(action) : getRushDistance(action);
        int ticks = action.isLunging ? getLungeTicks(action) : getRushTicks(action, distance);
        if (ticks == 0) return 0;
        Vec3 direction = action.isLunging ? action.aim.normalize() : user.horizontalOffset(action.spot);
        user.slide(direction, distance, ticks, fight.tick);
        if (!user.isBoss()) {
            action.destination = ArenaSpots.findGround(fight.level, user.entity.position().add(direction.normalize().scale(distance)),
                    user.entity.getY());
            action.destinationUntil = fight.tick + ticks;
        }

        fight.packets.sendEffect(MegaFightNet.FX_DASH, action, fight.packets.getEffectTargetId(action), action.spot, Vec3.ZERO,
                0, ticks, 0);
        return ticks;
    }

    private static double getLungeDistance(MoveAction action) {
        return Mth.clamp(action.user.horizontalDistance(action.spot) - action.user.halfWidth() * 0.3, 0,
                BOSS_LUNGE_REACH + action.user.halfWidth());
    }

    static int getLungeTicks(MoveAction action) {
        double distance = getLungeDistance(action);
        if (distance < 0.5) return 0;
        return Mth.clamp((int) Math.ceil(distance), 3, 14);
    }

    void cancelLunge() {
        fight.isChasing = false;
        MoveAction action = fight.boss.action;
        if (fight.currentAct == null && fight.tickingAct == null && action != null && action.stage == null && action.isLunging
                && action.phase == Phase.CHARGE) {
            fight.moves.cancelMove(fight.boss, false);
        }
    }
}
