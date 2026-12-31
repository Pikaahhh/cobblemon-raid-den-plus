package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class BodySlamAct extends LeapAct {
    static final int READY = 1;
    static final int RISE = 2;
    static final int HANG = 3;
    static final int FALL = 4;
    static final int DOWN = 5;

    static final int READY_TICKS = 18;
    static final int RISE_TICKS = 24;
    static final int MIN_HANG_TICKS = 24;
    static final int MAX_HANG_TICKS = 100;
    static final int FALL_TICKS = 17;
    static final int REST_TICKS = 40;

    static final int DROP_START_TICK = 6;
    static final int LAND_TICK = 13;
    static final int HIT_TICKS = 2;
    private static final int ANIMATION_STRIKE_TICK = 24;
    private static final int ANIMATION_LEAD_TICKS = ANIMATION_STRIKE_TICK - FALL_TICKS;

    static final double HANG_HEIGHT = 20;
    static final double FAR_FOLLOW_SPEED = 0.55;
    static final double FOLLOW_SPEED = 0.34;
    static final double CAUGHT_DISTANCE = 0.6;
    static final double RADIUS = 3.2;
    static final double TRAINER_DAMAGE = 70;
    private static final double PARTNER_DAMAGE_SCALE = 1.6;

    private int caughtAtTick;

    BodySlamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        strikePos = onFloor(bossPos());
        startPhase(READY);
    }

    @Override boolean isAway() {
        return phase == RISE && phaseTicks > 6 || phase == HANG || phase == FALL && phaseTicks < LAND_TICK;
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.phases.bossRoar();
                fight.packets.sendPose(boss, "bodyslam_rise", -1);
                sendPhase(READY, strikePos, RADIUS, READY_TICKS);
            }
            case RISE -> {
                strikePos = onFloor(phaseStartPos);
                showCharge(true, -1, strikePos, RADIUS, 1);
                showPuff(strikePos);
                playChargeSound(move);
                sendPhase(RISE, strikePos, Vec3.ZERO, RADIUS, RISE_TICKS, FLAG_GROUND, 0);
            }
            case HANG -> sendPhase(HANG, strikePos, Vec3.ZERO, RADIUS, MAX_HANG_TICKS, FLAG_GROUND, 0);
            case FALL -> {
                fight.packets.sendPose(boss, "bodyslam", -1);
                showCharge(true, -1, strikePos, RADIUS, FALL_TICKS);
                playSound(strikePos.add(0, 2, 0), MegaFightSounds.getChargeSound(move, true));
                sendPhase(FALL, strikePos, Vec3.ZERO, RADIUS, FALL_TICKS, FLAG_GROUND, 0);
            }
            default -> {
                landAt(strikePos);
                logMove(move);
                addStrike(strikePos, RADIUS, TRAINER_DAMAGE, 0, HIT_TICKS, 0);
                showBurst(true, strikePos, RADIUS, 8);
                playReleaseSound(move, strikePos);
                playSound(strikePos, MegaFightSounds.BOSS_BIG_RELEASE);
                sendPhase(DOWN, strikePos, RADIUS, REST_TICKS);
            }
        }
    }

    @Override
    boolean step() {
        switch (phase) {
            case READY -> {
                standFacing(findTargetPos());
                if (phaseTicks >= READY_TICKS) startPhase(RISE);
            }
            case RISE -> {
                flyTo(strikePos.add(0, HANG_HEIGHT * Math.pow(phaseTicks / (double) RISE_TICKS, 1.6), 0));
                if (phaseTicks >= RISE_TICKS) startPhase(HANG);
            }
            case HANG -> {
                Vec3 targetPos = findTargetFloorPos();
                if (targetPos != null) {
                    strikePos = stepTowards(strikePos, targetPos,
                            horizontalDistance(strikePos, targetPos) > 4 ? FAR_FOLLOW_SPEED : FOLLOW_SPEED);
                    boss.turnTo(targetPos, 3);
                }
                flyTo(strikePos.add(0, HANG_HEIGHT, 0));
                if (caughtAtTick == 0 && (targetPos == null || phaseTicks >= MAX_HANG_TICKS - ANIMATION_LEAD_TICKS
                        || phaseTicks >= MIN_HANG_TICKS && horizontalDistance(strikePos, targetPos) < CAUGHT_DISTANCE)) {
                    caughtAtTick = phaseTicks;
                    fight.packets.sendPose(boss, "bodyslam", MegaFightAnims.RELEASE_PHYSICAL, -1);
                }
                if (caughtAtTick > 0 && phaseTicks >= caughtAtTick + ANIMATION_LEAD_TICKS) startPhase(FALL);
            }
            case FALL -> {
                double fallProgress = Mth.clamp((phaseTicks - DROP_START_TICK) / (double) (LAND_TICK - DROP_START_TICK), 0, 1);
                if (fallProgress < 1) flyTo(strikePos.add(0, HANG_HEIGHT * (1 - fallProgress * fallProgress), 0));
                else landAt(strikePos);
                if (phaseTicks >= FALL_TICKS) startPhase(DOWN);
            }
            default -> standFacing(null);
        }
        return phase == DOWN && phaseTicks >= REST_TICKS && finish();
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase == HANG || phase == FALL) {
            return List.of(createRingMark(strikePos, RADIUS, phaseTicks, phase == FALL ? FALL_TICKS : 0));
        }
        return List.of();
    }
}
