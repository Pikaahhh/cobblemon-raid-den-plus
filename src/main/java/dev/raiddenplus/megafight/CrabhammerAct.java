package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.stream.IntStream;

final class CrabhammerAct extends LeapAct {
    static final int COME = 1;
    static final int LIFT = 2;
    static final int SMASH = 3;
    static final int REST = 4;

    static final int SLAM_COUNT = 3;
    static final int ICE_LINE_COUNT = 3;
    static final int LAST_ICE_LINE_COUNT = 5;

    static final int MIN_COME_TICKS = 14;
    static final int STRIDE_TICKS = 10;
    static final int MAX_COME_TICKS = MIN_COME_TICKS + 4 * STRIDE_TICKS;
    static final int LIFT_TICKS = 34;
    static final int LOCKED_TICKS = 22;
    static final int AFTER_SMASH_TICKS = 26;
    static final int REST_TICKS = 44;

    static final double WALK_SPEED = 0.36;
    static final double STOP_DISTANCE = 7;
    static final double FIST_REACH = 1.7;
    static final double RADIUS = 2.6;
    static final double LAST_RADIUS = 3.4;
    static final double ICE_LENGTH = 14;
    static final double LAST_ICE_LENGTH = 18;

    static final double ICE_HALF_WIDTH = 0.9;
    static final double ICE_SPEED = 0.9;
    static final double ICE_LINE_ANGLE = 1.05;

    static final double LAST_ICE_LINE_ANGLE = Math.PI * 2 / LAST_ICE_LINE_COUNT;
    static final double TRAINER_DAMAGE = 45;
    static final double LAST_TRAINER_DAMAGE = 60;
    static final double ICE_TRAINER_DAMAGE = 26;
    private static final double PARTNER_DAMAGE_SCALE = 1.2;
    private static final double SPIRE_SPACING = 1.5;
    private static final double ICE_FRONT_DEPTH = 1.6;
    private static final int HIT_TICKS = 2;

    private int slamsDone;
    private double iceFront;
    private double nextSpireAt;

    CrabhammerAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startPhase(COME);
    }

    private boolean isLastSlam() { return slamsDone == SLAM_COUNT - 1; }
    private double getRadius() {
        return isLastSlam() ? LAST_RADIUS : RADIUS;
    }
    private double getIceLength() {
        return isLastSlam() ? LAST_ICE_LENGTH : ICE_LENGTH;
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case COME -> {
                if (slamsDone == 0) {
                    boss.stopSlide();
                    fight.phases.bossRoar();
                }
                playPose("walk", -1, 0, true);
                sendPhase(COME, phaseStartPos, RADIUS, MAX_COME_TICKS);
            }
            case LIFT -> {
                aimAtTarget();
                showCharge(true, -1, strikePos, getRadius(), LIFT_TICKS);
                playChargeSound(move);
                playPose(isLastSlam() ? "slam" : "smash", MegaActs.packLook(MegaActs.CLOSE, 0), LIFT_TICKS, false);
                sendPhase(LIFT, strikePos, dashDirection, getRadius(), LIFT_TICKS, 0, 0);
            }
            case SMASH -> {
                if (slamsDone == 0) logMove(move);
                iceFront = nextSpireAt = getRadius();
                addStrike(strikePos, getRadius(), isLastSlam() ? LAST_TRAINER_DAMAGE : TRAINER_DAMAGE, 0, HIT_TICKS, 0);
                showBurst(true, strikePos, getRadius(), 6);
                playReleaseSound(move, strikePos);
                if (isLastSlam()) playSound(strikePos, MegaFightSounds.BOSS_BIG_RELEASE);
                sendPhase(SMASH, strikePos, dashDirection, getRadius(), AFTER_SMASH_TICKS, 0, 0);
            }
            default -> {
                playPose("rest", -1, 0, true);
                sendPhase(REST, phaseStartPos, RADIUS, REST_TICKS);
            }
        }
    }

    @Override
    boolean step() {
        Vec3 targetPos = findTargetFloorPos();
        switch (phase) {
            case COME -> {
                if (targetPos == null) {
                    startPhase(REST);
                    return false;
                }
                double distance = horizontalDistance(bossPos(), targetPos);
                if (distance > STOP_DISTANCE) {
                    landAt(fight.arena.keepInArena(stepTowards(bossPos(), targetPos, Math.min(WALK_SPEED, distance - STOP_DISTANCE)),
                            boss.halfWidth()));
                    setMovingPose(PoseType.WALK);
                    boss.turnTo(targetPos, 2);
                } else {
                    standFacing(targetPos);
                }
                if (phaseTicks >= MAX_COME_TICKS || phaseTicks >= MIN_COME_TICKS && (phaseTicks - MIN_COME_TICKS) % STRIDE_TICKS == 0
                        && distance <= STOP_DISTANCE + 0.5) {
                    startPhase(LIFT);
                }
            }
            case LIFT -> {
                standFacing(strikePos);
                if (phaseTicks < LIFT_TICKS - LOCKED_TICKS) aimAtTarget();
                if (phaseTicks >= LIFT_TICKS) startPhase(SMASH);
            }
            case SMASH -> {
                standFacing(null);
                if (phaseTicks > HIT_TICKS) spreadIce();
                if (phaseTicks < AFTER_SMASH_TICKS || iceFront < getRadius() + getIceLength()) return false;
                stopShot();
                slamsDone++;
                startPhase(slamsDone < SLAM_COUNT && targetPos != null ? COME : REST);
            }
            default -> standFacing(targetPos);
        }
        return phase == REST && phaseTicks >= REST_TICKS && finish();
    }

    private void aimAtTarget() {
        Vec3 targetPos = findTargetFloorPos();
        dashDirection = directionOr(targetPos == null ? Vec3.ZERO : horizontalOffset(bossPos(), targetPos), 0.25, boss.forward());
        strikePos = onFloor(bossPos().add(dashDirection.scale(boss.halfWidth() + FIST_REACH)));
    }

    private List<Vec3> getIceDirections() {
        int count = isLastSlam() ? LAST_ICE_LINE_COUNT : ICE_LINE_COUNT;
        double middleAngle = Mth.atan2(dashDirection.z, dashDirection.x);
        double angleBetween = isLastSlam() ? LAST_ICE_LINE_ANGLE : ICE_LINE_ANGLE;
        return IntStream.range(0, count).mapToObj(i -> directionFromAngle(middleAngle + angleBetween * (i - count / 2))).toList();
    }

    private void spreadIce() {
        double iceEnd = getRadius() + getIceLength();
        if (iceFront >= iceEnd) return;

        List<Vec3> iceDirections = getIceDirections();
        if (phaseTicks == HIT_TICKS + 1) {
            Set<UUID> trainersHit = new HashSet<>(action.trainersHit);
            Set<Combatant> pokemonHit = shot == null ? new HashSet<>() : shot.hitCombatants;
            addStrike(strikePos, ICE_HALF_WIDTH, ICE_TRAINER_DAMAGE, 0, (int) Math.ceil(getIceLength() / ICE_SPEED) + 2, 0);
            action.trainersHit.addAll(trainersHit);
            shot.hitCombatants = pokemonHit;
        }

        iceFront = Math.min(iceEnd, iceFront + ICE_SPEED);
        double frontEdge = iceFront;
        double backEdge = Math.max(getRadius(), iceFront - ICE_FRONT_DEPTH);
        shot.hitTest = box -> {
            if (box.maxY < strikePos.y - 1 || box.minY > strikePos.y + 2.5) return false;
            return iceDirections.stream().anyMatch(direction -> distanceToPath(strikePos.add(direction.scale(backEdge)),
                    strikePos.add(direction.scale(frontEdge)), box) <= ICE_HALF_WIDTH);
        };

        for (; nextSpireAt <= iceFront; nextSpireAt += SPIRE_SPACING) {
            for (Vec3 direction : iceDirections) {
                Vec3 pos = strikePos.add(direction.scale(nextSpireAt));
                if (horizontalDistance(pos, fight.wallCentre) < fight.wallRadius - 0.5) {
                    showBurst(true, new Vec3(pos.x, fight.arena.getFloorY(pos), pos.z), ICE_HALF_WIDTH, 6);
                }
            }
        }
        if (phaseTicks % 3 == 0) playSound(strikePos.add(dashDirection.scale(iceFront)), MegaFightSounds.getImpactSound(move, true));
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        boolean isLifting = phase == LIFT;
        if (!isLifting && (phase != SMASH || iceFront >= getRadius() + getIceLength())) return List.of();

        int lockedTicks = 1;
        int totalTicks = 1;
        if (isLifting) {
            lockedTicks = phaseTicks - LIFT_TICKS + LOCKED_TICKS;
            totalTicks = lockedTicks < 0 ? 0 : LOCKED_TICKS;
        }
        List<MegaFightNet.Mark> marks = new ArrayList<>();
        if (isLifting) marks.add(createRingMark(strikePos, getRadius(), lockedTicks, totalTicks));
        List<Vec3> iceDirections = getIceDirections();
        for (int i = 0; i < iceDirections.size(); i++) {
            Vec3 direction = iceDirections.get(i);
            Vec3 pos = strikePos.add(direction.scale(getRadius()));
            marks.add(createLaneMark(i, pos, direction, limitToArena(pos, direction, getIceLength()), ICE_HALF_WIDTH, lockedTicks,
                    totalTicks));
        }
        return marks;
    }
}
