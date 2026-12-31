package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class CloseCombatAct extends LeapAct {
    static final int WARN = 1;
    static final int FLIGHT = 2;
    static final int FLURRY = 3;
    static final int REST = 4;
    static final int TURN = 5;

    static final int WARN_TICKS = 34;
    static final int LOCKED_TICKS = 14;
    static final int REST_TICKS = 30;
    static final int FIRST_HIT_TICK = 3;

    static final int HIT_EVERY_TICKS = 7;
    static final int FLURRY_TICKS = 22;
    private static final int MAX_TURN_TICKS = 24;
    private static final int LIFT_OFF_TICKS = 6;
    private static final int SPEED_UP_TICKS = 2;
    private static final int ANIMATION_STRIKE_TICK = 21;

    static final double FLY_SPEED = 1.8;
    static final double FLY_HEIGHT = 0.5;
    static final double LANE_HALF_WIDTH = 1.4;
    static final double FLURRY_RADIUS = 2.6;
    static final double FLIGHT_DAMAGE = 20;
    static final double BLOW_DAMAGE = 18;
    private static final double ROOM_TO_TARGET = 2.5;
    private static final double TRAINER_CHANCE = 0.6;
    private static final double PARTNER_DAMAGE_SCALE = 0.45;

    private final boolean targetsTrainer;

    CloseCombatAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        targetsTrainer = target == null || target.activePartner() == null || fight.random.nextDouble() < TRAINER_CHANCE;
        phase = TURN;
    }

    private @Nullable Vec3 getTargetPos() {
        Vec3 trainerPos = findTargetPos();
        Combatant partner;
        if (targetsTrainer || target == null) partner = null;
        else partner = target.activePartner();
        if (partner == null) return trainerPos;
        return partner.entity.position();
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case WARN -> {
                boss.stopSlide();
                boss.entity.cry();
                fight.packets.sendPose(boss, "closecombat_wind", -1);
                aimAtTarget();
                showCharge(true, -1, strikePos, FLURRY_RADIUS, WARN_TICKS);
                playChargeSound(move);
                sendPhase(WARN, phaseStartPos, dashDirection, FLURRY_RADIUS, WARN_TICKS, 0, 0);
            }
            case FLIGHT -> {
                logMove(move);
                fight.packets.sendPose(boss, "closecombat_dash", -1);
                int flightTicks = (int) Math.ceil(dashLength / FLY_SPEED) + SPEED_UP_TICKS;
                boss.faceYaw(Combatant.yawOf(dashDirection));
                releaseDash(true, -1, strikePos, FLURRY_RADIUS, flightTicks, 0);
                startSweep(LANE_HALF_WIDTH, FLIGHT_DAMAGE, 4 * flightTicks);
            }
            case FLURRY -> {
                fight.packets.sendPose(boss, "closecombat", -1);
                addStrike(strikePos, FLURRY_RADIUS, BLOW_DAMAGE, FIRST_HIT_TICK, FLURRY_TICKS - FIRST_HIT_TICK, HIT_EVERY_TICKS);
                showBurst(true, strikePos, FLURRY_RADIUS, FLURRY_TICKS);
                sendPhase(FLURRY, strikePos, dashDirection, FLURRY_RADIUS, FLURRY_TICKS, 0, 0);
            }
            default -> sendPhase(phase, phaseStartPos, FLURRY_RADIUS, REST_TICKS);
        }
    }

    @Override
    boolean step() {
        switch (phase) {
            case TURN -> {
                if (walkIntoRange(getTargetPos(), ROOM_TO_TARGET, MAX_TURN_TICKS)) startPhase(WARN);
            }
            case WARN -> {
                if (phaseTicks < WARN_TICKS - LOCKED_TICKS) aimAtTarget();
                Vec3 hoverPos = new Vec3(phaseStartPos.x, fight.arena.getFloorY(phaseStartPos) + FLY_HEIGHT * easeInOut(phaseTicks / 12.0),
                        phaseStartPos.z).add(dashDirection.scale(-0.8 * easeInOut((phaseTicks - WARN_TICKS
                        + LOCKED_TICKS) / (double) LOCKED_TICKS)));
                fight.arena.moveTo(boss, hoverPos);
                boss.aloft = true;
                if (phaseTicks > LIFT_OFF_TICKS) setMovingPose(PoseType.FLY);
                boss.turnTo(strikePos, 3);
                if (phaseTicks == Math.max(1, WARN_TICKS + (int) (dashLength / FLY_SPEED) + FIRST_HIT_TICK - ANIMATION_STRIKE_TICK)) {
                    fight.packets.sendPose(boss, "closecombat", MegaFightAnims.RELEASE_PHYSICAL, -1);
                }
                if (phaseTicks >= WARN_TICKS) startPhase(FLIGHT);
            }
            case FLIGHT -> {
                flyOver(advanceDash(FLY_SPEED, SPEED_UP_TICKS), FLY_HEIGHT);
                updateSweep();
                if (dashedDistance >= dashLength) startPhase(FLURRY);
            }
            case FLURRY -> {
                if (phaseTicks > 1 && (phaseTicks - FIRST_HIT_TICK) % HIT_EVERY_TICKS == 0) {
                    playSound(strikePos.add(0, 1, 0), MegaFightSounds.getImpactSound(move, true));
                }
                if (phaseTicks < FLURRY_TICKS) return false;
                stopShot();
                startPhase(REST);
            }
            default -> descend(FLY_HEIGHT, 8);
        }
        return phase == REST && phaseTicks >= REST_TICKS && finish();
    }

    private void aimAtTarget() {
        aimDash(phaseStartPos, getTargetPos(), 6);
        dashLength = Math.max(0, dashLength - boss.halfWidth() - 0.9);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        int lockedTicks = LOCKED_TICKS;
        if (phase == WARN) lockedTicks = phaseTicks - WARN_TICKS + LOCKED_TICKS;
        int totalTicks = lockedTicks < 0 ? 0 : LOCKED_TICKS;
        return switch (phase) {
            case WARN, FLIGHT -> List.of(createLaneMark(phaseStartPos, dashDirection, dashLength, LANE_HALF_WIDTH, lockedTicks, totalTicks),
                    createRingMark(strikePos, FLURRY_RADIUS, lockedTicks, totalTicks));
            case FLURRY -> List.of(createRingMark(strikePos, FLURRY_RADIUS, 1, 1));
            default -> List.of();
        };
    }
}
