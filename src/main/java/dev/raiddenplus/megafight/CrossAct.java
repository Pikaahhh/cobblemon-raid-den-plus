package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class CrossAct extends LeapAct {
    static final int OUT = 1;
    static final int AIM = 2;
    static final int CROSS = 3;
    static final int BACK = 4;

    record Style(int passes, int firstAimTicks, int aimTicks, int lockedTicks, double speed, double halfWidth, double trainerDamage,
            double partnerDamageScale, double distanceOutside, double outsideHeight, double crossHeight, double leapHeight,
            double circleAngle, double recoilHpShare, boolean usesSecondEffect, PoseType pose) {}

    static final Style BRAVE_BIRD = new Style(3, 50, 40, 20, 1.7, 1.8, 45, 1.1, 7, 4.5, 0.6, 2, 0, 0, false, PoseType.FLY);
    static final Style AQUA_JET = new Style(3, 36, 32, 0, 4.0, 1.7, 38, 0.95, 6, 1.4, 0.15, 5, 0, 0, true, PoseType.WALK);
    static final Style TAKE_DOWN = new Style(3, 58, 52, 20, 1.9, 1.8, 52, 1.2, 6, 1.0, 0.3, 3, 1.3, 0.015, true, PoseType.WALK);
    static final Style DRILL_RUN = new Style(4, 48, 32, 20, 1.45, 1.6, 36, 0.8, 5, 0, 0, 5, 0, 0, true, PoseType.WALK);
    private static final int SPEED_UP_TICKS = 4;
    private static final int MARK_FILL_TICKS = 20;
    private static final int MIN_MOVE_TICKS = 26;
    private static final double CRUISE_SPEED = 0.85;
    private static final double PULL_BACK_DISTANCE = 1.2;

    private final Style style;
    private final Vec3 arenaCentre = fight.wallCentre;
    private final double floorY = fight.arena.getFloorY(arenaCentre);
    private Vec3 entryPoint = Vec3.ZERO;
    private double crossDistance;
    private double startAngle;
    private int passesDone;
    private int phaseLength;
    private int circleDirection = 1;

    CrossAct(MegaFight fight, ZaMoves.Move move, Style style) {
        super(fight, move, style.partnerDamageScale);
        this.style = style;
        startPhase(OUT);
    }

    @Override boolean isAway() {
        return phase != OFF && horizontalDistance(bossPos(), arenaCentre) > fight.wallRadius - 1;
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case OUT -> {
                boss.stopSlide();
                fight.phases.bossRoar();
                playPose("out", -1, 0, true);
                Vec3 targetPos = findTargetPos();
                Vec3 outwards = directionOr(targetPos == null ? Vec3.ZERO : horizontalOffset(targetPos, phaseStartPos), 0.25,
                        boss.forward().scale(-1));
                moveTo(findArenaEdge(onFloor(phaseStartPos), outwards).add(outwards.scale(style.distanceOutside)),
                        floorY + style.outsideHeight);
            }
            case AIM -> {
                phaseLength = passesDone == 0 ? style.firstAimTicks : style.aimTicks;
                target = fight.turns.pickFocus();
                Vec3 fromCentre = phaseStartPos.subtract(arenaCentre);
                startAngle = Mth.atan2(fromCentre.z, fromCentre.x);
                crossDistance = 0;
                circleDirection = fight.random.nextBoolean() ? 1 : -1;
                aimAcross();
                playPose(style == BRAVE_BIRD && passesDone > 0 ? "again" : "ready", -1, 0, true);
                showCharge(style.usesSecondEffect, -1, onFloor(arenaCentre), style.halfWidth, phaseLength);
                playChargeSound(move);
                sendPhase(AIM, phaseStartPos, dashDirection, style.halfWidth, phaseLength, 0, 0);
            }
            case CROSS -> {
                if (passesDone++ == 0) logMove(move);
                dashLength = horizontalDistance(phaseStartPos, entryPoint) + crossDistance + style.distanceOutside;
                dashedDistance = 0;
                boss.faceYaw(Combatant.yawOf(dashDirection));
                int crossTicks = (int) Math.ceil(dashLength / style.speed) + SPEED_UP_TICKS;
                playPose("dash", style.pose == PoseType.FLY ? -1 : MegaActs.packLook(MegaActs.RUSH, crossTicks), 2, true);
                releaseDash(style.usesSecondEffect, -1, phaseStartPos.add(dashDirection.scale(dashLength)), style.halfWidth, crossTicks,
                        FLAG_STILL);
                startSweep(style.halfWidth, style.trainerDamage, 4 * crossTicks);
            }
            default -> {
                stopShot();
                playPose("back", -1, 0, false);
                moveTo(arenaCentre.add(horizontalOffset(arenaCentre, phaseStartPos).normalize().scale(fight.wallRadius * 0.4)), floorY);
            }
        }
    }

    private void moveTo(Vec3 pos, double y) {
        goalPos = new Vec3(pos.x, y, pos.z);
        phaseLength = Math.max(MIN_MOVE_TICKS, (int) Math.ceil(phaseStartPos.distanceTo(goalPos) / CRUISE_SPEED));
        sendPhase(phase, goalPos, 0, phaseLength);
    }

    @Override
    boolean step() {
        switch (phase) {
            case AIM -> {
                int freeTicks = phaseLength - style.lockedTicks;
                if (phaseTicks < freeTicks) {
                    if (style.circleAngle > 0) circleAround(easeInOut(phaseTicks / (double) freeTicks));
                    aimAcross();
                }
                moveTo(phaseStartPos.add(dashDirection.scale(-PULL_BACK_DISTANCE * easeInOut((phaseTicks - phaseLength + 12) / 12.0))),
                        style.pose);
                if (style.circleAngle == 0 || phaseTicks >= freeTicks) boss.turnTo(phaseStartPos.add(dashDirection.scale(10)), 4);
                if (phaseTicks >= phaseLength) startPhase(CROSS);
            }
            case CROSS -> {
                dashedDistance += Math.min(style.speed * Math.min(1, phaseTicks / (double) SPEED_UP_TICKS),
                        Math.max(0.5, (dashLength - dashedDistance) * 0.35));
                Vec3 pos = phaseStartPos.add(dashDirection.scale(Math.min(dashedDistance, dashLength)));
                double shareOutside = (horizontalDistance(pos, arenaCentre) - fight.wallRadius + 1) / style.distanceOutside;
                moveTo(new Vec3(pos.x, floorY + Mth.lerp(easeInOut(shareOutside), style.crossHeight, style.outsideHeight), pos.z),
                        style.pose);
                updateSweep();
                if (hasHitSomeoneNew()) sendEffect(MegaFightNet.FX_SHOT, style.usesSecondEffect, 0, pos.add(0, 1, 0), style.halfWidth, 6);
                if (dashedDistance >= dashLength) {
                    takeRecoil();
                    stopShot();
                    startPhase(passesDone < style.passes && findTargetPos() != null ? AIM : BACK);
                }
            }
            default -> {
                double progress = easeInOut(phaseTicks / (double) phaseLength);
                double leapHeight;
                if (phase == BACK && style.pose == PoseType.FLY) leapHeight = 0;
                else leapHeight = style.leapHeight;
                moveTo(phaseStartPos.lerp(goalPos, progress).add(0, 4 * leapHeight * progress * (1 - progress), 0), style.pose);
                boss.turnTo(phaseTicks < phaseLength - 8 ? goalPos : arenaCentre, 3);
                if (phaseTicks < phaseLength) return false;
                if (phase == BACK) {
                    landAt(goalPos);
                    return finish();
                }
                startPhase(AIM);
            }
        }
        return false;
    }

    private void circleAround(double progress) {
        double angle = startAngle + circleDirection * style.circleAngle * progress;
        double radius = fight.wallRadius + style.distanceOutside;
        phaseStartPos = arenaCentre.add(Math.cos(angle) * radius, phaseStartPos.y - arenaCentre.y, Math.sin(angle) * radius);
        boss.turnTo(phaseStartPos.add(-circleDirection * Math.sin(angle) * 10, 0, circleDirection * Math.cos(angle) * 10), 3);
    }

    private void takeRecoil() {
        if (style.recoilHpShare <= 0 || action.trainersHit.isEmpty() && (shot == null || shot.hitCombatants.isEmpty())) return;
        fight.damage.payBossHp(style.recoilHpShare);
        fight.packets.sendBodyAnimation(boss, MegaFightAnims.FLINCH);
        playSound(boss.centre(), MegaFightSounds.getImpactSound(move, true));
    }

    private void aimAcross() {
        Vec3 targetPos = findTargetPos();
        targetPos = targetPos == null ? arenaCentre : onFloor(targetPos);
        dashDirection = horizontalOffset(phaseStartPos, targetPos).normalize();
        entryPoint = findArenaEdge(targetPos, dashDirection.scale(-1));
        crossDistance = horizontalDistance(entryPoint, findArenaEdge(targetPos, dashDirection));
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != AIM && phase != CROSS) return List.of();
        int markTicks = MARK_FILL_TICKS;
        if (phase != CROSS) markTicks = MARK_FILL_TICKS - phaseLength + phaseTicks;
        return List.of(createLaneMark(entryPoint, dashDirection, crossDistance, style.halfWidth, markTicks,
                markTicks < 0 ? 0 : MARK_FILL_TICKS));
    }
}
