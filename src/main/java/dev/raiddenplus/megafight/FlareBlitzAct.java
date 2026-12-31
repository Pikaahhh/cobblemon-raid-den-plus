package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;

final class FlareBlitzAct extends LeapAct {
    static final int WARN = 1;
    static final int CHARGE = 2;
    static final int REST = 3;
    static final int LOW_HP_DASHES = 5;

    static final int NORMAL_DASHES = 4;
    static final int FIRST_WARNING_TICKS = 46;
    static final int AIM_LOCKED_TICKS = 20;
    static final int TURN_TICKS = 17;
    static final int REST_TICKS = 50;
    private static final int SPEED_UP_TICKS = 3;

    static final double DASH_SPEED = 1.45;
    static final double HOVER_HEIGHT = 0.6;
    static final double WALL_MARGIN = 1.2;
    static final double DASH_RADIUS = 1.7;
    static final double TRAINER_DAMAGE = 34;
    static final double MIN_DISTANCE = 9;
    private static final double PARTNER_DAMAGE_SCALE = 0.8;

    private Vec3 nextDirection = Vec3.ZERO;
    private double nextLength;
    private int dashCount;
    private int warningTicks;
    private int lockedTicks;

    FlareBlitzAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startPhase(WARN);
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case WARN -> {
                boolean isFirst = dashCount == 0;
                if (isFirst) {
                    warningTicks = FIRST_WARNING_TICKS;
                    lockedTicks = AIM_LOCKED_TICKS;
                } else {
                    warningTicks = TURN_TICKS;
                    lockedTicks = TURN_TICKS;
                }
                showCharge(false, -1, phaseStartPos, DASH_RADIUS, warningTicks);
                playChargeSound(move);
                if (isFirst) {
                    boss.stopSlide();
                    fight.phases.bossRoar();
                    aimDash();
                } else {
                    dashDirection = nextDirection;
                    dashLength = nextLength;
                    nextLength = 0;
                    boss.faceYaw(Combatant.yawOf(dashDirection));
                }
                playPose(isFirst ? "ready" : "turn", -1, 0, true);
                sendPhase(WARN, phaseStartPos, dashDirection, DASH_RADIUS, warningTicks, 0, 0);
            }
            case CHARGE -> {
                if (dashCount++ == 0) logMove(move);
                dashedDistance = 0;
                boss.faceYaw(Combatant.yawOf(dashDirection));
                int dashTicks = (int) Math.ceil(dashLength / DASH_SPEED) + SPEED_UP_TICKS;
                playPose("dash", -1, 0, true);
                releaseDash(false, -1, goalPos, DASH_RADIUS, dashTicks, 0);
                startSweep(DASH_RADIUS, TRAINER_DAMAGE, 4 * dashTicks);
            }
            default -> {
                playPose("land", -1, 0, true);
                sendPhase(REST, phaseStartPos, DASH_RADIUS, REST_TICKS);
            }
        }
    }

    @Override
    boolean step() {
        switch (phase) {
            case WARN -> {
                if (dashCount == 0 && phaseTicks < warningTicks - lockedTicks) {
                    aimDash();
                    boss.turnTo(goalPos, 3);
                }
                double height = HOVER_HEIGHT;
                if (dashCount == 0) height = HOVER_HEIGHT * easeInOut(phaseTicks / 14.0);
                flyOver(phaseStartPos.add(dashDirection.scale(-0.8 * easeInOut((phaseTicks - warningTicks + 9) / 9.0))), height);
                if (phaseTicks >= warningTicks) startPhase(CHARGE);
            }
            case CHARGE -> {
                Vec3 pos = advanceDash(DASH_SPEED, SPEED_UP_TICKS);
                flyOver(pos, HOVER_HEIGHT);
                updateSweep();
                if (hasHitSomeoneNew()) sendEffect(MegaFightNet.FX_SHOT, false, 0, pos.add(0, 1, 0), DASH_RADIUS, 6);
                if (hasAnotherDash()) planNextDash();
                if (dashedDistance >= dashLength) {
                    boolean goesOn = hasAnotherDash();
                    stopShot();
                    startPhase(goesOn ? WARN : REST);
                }
            }
            default -> descend(HOVER_HEIGHT, 10);
        }
        return phase == REST && phaseTicks >= REST_TICKS && finish();
    }

    private boolean hasAnotherDash() {
        return dashCount < (boss.hp < boss.maxHp / 2 ? LOW_HP_DASHES : NORMAL_DASHES) && findTargetPos() != null;
    }

    private void aimDash() {
        Vec3 pos = findTargetFloorPos();
        dashDirection = directionOr(pos == null ? Vec3.ZERO : horizontalOffset(phaseStartPos, pos), 0.25, boss.forward());
        dashLength = lengthToWall(phaseStartPos, dashDirection);
        goalPos = phaseStartPos.add(dashDirection.scale(dashLength));
    }

    private void planNextDash() {
        Vec3 pos = findTargetFloorPos();
        Vec3 dashEnd = phaseStartPos.add(dashDirection.scale(dashLength));
        if (pos == null) return;
        nextDirection = directionOr(horizontalOffset(dashEnd, pos), 0.25, dashDirection.scale(-1));
        nextLength = lengthToWall(dashEnd, nextDirection);
        if (nextLength < MIN_DISTANCE) {
            nextDirection = nextDirection.add(horizontalOffset(dashEnd, fight.wallCentre).normalize()).normalize();
            nextLength = lengthToWall(dashEnd, nextDirection);
        }
        goalPos = dashEnd.add(nextDirection.scale(nextLength));
    }

    private double lengthToWall(Vec3 here, Vec3 direction) {
        return Math.max(1, horizontalDistance(here, findArenaEdge(onFloor(here), direction)) - WALL_MARGIN - boss.halfWidth());
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        int laneIndex = dashCount % 2;
        if (phase == WARN) {
            return List.of(createLaneMark(laneIndex, phaseStartPos, dashDirection, dashLength, DASH_RADIUS,
                    phaseTicks - warningTicks + lockedTicks, phaseTicks <= warningTicks - lockedTicks ? 0 : lockedTicks));
        }
        if (phase != CHARGE) return List.of();
        MegaFightNet.Mark currentLane = createLaneMark(1 - laneIndex, phaseStartPos, dashDirection, dashLength, DASH_RADIUS,
                AIM_LOCKED_TICKS, AIM_LOCKED_TICKS);
        if (nextLength <= 0 || !hasAnotherDash()) return List.of(currentLane);
        return List.of(currentLane, createLaneMark(laneIndex, phaseStartPos.add(dashDirection.scale(dashLength)), nextDirection,
                nextLength, DASH_RADIUS, 0, 0));
    }
}
