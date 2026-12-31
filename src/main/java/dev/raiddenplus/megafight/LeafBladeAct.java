package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class LeafBladeAct extends LeapAct {
    static final int CUE = 1;
    static final int HIDE = 2;
    static final int WIND_UP = 3;
    static final int CUT = 4;
    static final int REST = 5;

    static final int CUT_COUNT = 3;
    static final int CUE_TICKS = 18;
    static final int HIDDEN_TICKS = 9;
    static final int WIND_UP_TICKS = 15;
    static final int AFTER_CUT_TICKS = 6;
    static final int REST_TICKS = 30;
    static final int AIM_LOCKED_TICKS = 5;
    static final int HIT_TICKS = 2;

    static final double RADIUS = 2.3;
    static final double TRAINER_DAMAGE = 30;
    private static final double PARTNER_DAMAGE_SCALE = 0.7;
    private static final double BESIDE_DISTANCE = 3.2;
    private static final double CLOSE_IN_SPEED = 1.2;
    private static final float[] SIDE_ANGLES = {38, -38, 80, -80, 125, -125, 180};

    private int cutsDone;
    private int side = 1;

    LeafBladeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startPhase(CUE);
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case CUE -> {
                boss.stopSlide();
                fight.phases.bossRoar();
                fight.packets.sendPose(boss, "leafblade_ready", -1);
                showCharge(false, targetId(), phaseStartPos, RADIUS, CUE_TICKS);
                playChargeSound(move);
                logMove(move);
                sendPhase(CUE, phaseStartPos, RADIUS, CUE_TICKS);
            }
            case HIDE -> {
                side = fight.random.nextBoolean() ? 1 : -1;
                fight.packets.sendPose(boss, cutsDone == 0 ? "leafblade" : "leafblade" + (cutsDone + 1), MegaFightAnims.RELEASE_PHYSICAL);
                showCharge(true, -1, phaseStartPos, RADIUS, 1);
                showPuff(phaseStartPos);
                setHidden(true);
                sendPhase(HIDE, phaseStartPos, Vec3.ZERO, RADIUS, HIDDEN_TICKS, FLAG_STILL, 0);
            }
            case WIND_UP -> {
                setHidden(false);
                showCharge(true, targetId(), phaseStartPos, RADIUS, WIND_UP_TICKS);
                showPuff(phaseStartPos);
                playChargeSound(move);
                followTarget();
                sendPhase(WIND_UP, phaseStartPos, RADIUS, WIND_UP_TICKS);
            }
            case CUT -> {
                cutsDone++;
                addStrike(strikePos, RADIUS, TRAINER_DAMAGE, 0, HIT_TICKS, 0);
                showBurst(true, strikePos, RADIUS, 4);
                playReleaseSound(move, strikePos);
                sendPhase(CUT, strikePos, RADIUS, AFTER_CUT_TICKS);
            }
            default -> sendPhase(phase, phaseStartPos, RADIUS, REST_TICKS);
        }
    }

    @Override
    boolean step() {
        Vec3 pos = findTargetPos();
        switch (phase) {
            case CUE -> {
                standFacing(pos);
                if (phaseTicks >= CUE_TICKS) startPhase(pos == null ? REST : HIDE);
            }
            case HIDE -> {
                if (pos != null && phaseTicks >= 2) {
                    landAt(findSpotBeside(pos));
                    boss.face(pos);
                }
                if (phaseTicks >= HIDDEN_TICKS) startPhase(WIND_UP);
            }
            case WIND_UP -> {
                double distance = horizontalDistance(bossPos(), strikePos);
                if (phaseTicks <= WIND_UP_TICKS - AIM_LOCKED_TICKS) followTarget();
                else if (distance > BESIDE_DISTANCE) {
                    landAt(stepTowards(bossPos(), strikePos, Math.min(CLOSE_IN_SPEED, distance - BESIDE_DISTANCE)));
                }
                boss.turnTo(strikePos, 4);
                if (phaseTicks >= WIND_UP_TICKS) startPhase(CUT);
            }
            case CUT -> {
                if (phaseTicks >= AFTER_CUT_TICKS) startPhase(cutsDone < CUT_COUNT && pos != null ? HIDE : REST);
            }
            default -> standFacing(pos);
        }
        return phase == REST && phaseTicks >= REST_TICKS && finish();
    }

    private void followTarget() {
        Vec3 pos = findTargetPos();
        strikePos = onFloor(pos == null ? bossPos().add(boss.forward().scale(BESIDE_DISTANCE)) : pos);
    }

    private Vec3 findSpotBeside(Vec3 pos) {
        ServerPlayer player = target == null ? null : fight.getPlayer(target);
        float yaw = player == null ? boss.entity.getYRot() + 180 : player.getYRot();
        Vec3 best = pos;
        for (float angle : SIDE_ANGLES) {
            Vec3 spotThere = fight.arena.keepInArena(pos.add(Vec3.directionFromRotation(0, yaw + side * angle).scale(BESIDE_DISTANCE)),
                    boss.halfWidth());
            if (horizontalDistance(spotThere, pos) > BESIDE_DISTANCE - 0.3) return spotThere;
            if (horizontalDistance(spotThere, pos) > horizontalDistance(best, pos)) best = spotThere;
        }
        return best;
    }

    @Override List<MegaFightNet.Mark> getMarks() {
        if (phase == WIND_UP) return List.of(createRingMark(strikePos, RADIUS, phaseTicks, WIND_UP_TICKS));
        return List.of();
    }
}
