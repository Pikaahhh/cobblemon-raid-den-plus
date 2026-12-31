package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;

final class FirstImpressionAct extends LeapAct {
    static final int CALM = 1;
    static final int WARN = 2;
    static final int DASH = 3;
    static final int RECOVER = 4;

    static final int CALM_TICKS = 30;
    static final int WARNING_TICKS = 60;
    static final int AIM_LOCKED_TICKS = 22;
    static final int RECOVER_TICKS = 30;
    private static final int SPEED_UP_TICKS = 2;

    static final double DASH_SPEED = 1.6;
    static final double DASH_RADIUS = 1.7;
    static final double OVERSHOOT = 5;
    static final double MIN_DISTANCE = 10;
    static final double TRAINER_DAMAGE = 100;
    private static final double PARTNER_DAMAGE_SCALE = 1.8;

    private boolean hasStruck;

    FirstImpressionAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startPhase(CALM);
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case WARN -> {
                fight.phases.bossRoar();
                aimDash();
                showCharge(false, targetId(), strikePos, DASH_RADIUS, WARNING_TICKS);
                playChargeSound(move);
                fight.packets.sendPose(boss, "firstimpression_wind",
                        MegaActs.packLook(MegaActs.RUSH, (int) Math.ceil(dashLength / DASH_SPEED)), WARNING_TICKS);
                sendPhase(WARN, phaseStartPos, dashDirection, DASH_RADIUS, WARNING_TICKS, 0, 0);
            }
            case DASH -> {
                logMove(move);
                fight.packets.sendPose(boss, "firstimpression_dash", -1);
                int dashTicks = (int) Math.ceil(dashLength / DASH_SPEED) + SPEED_UP_TICKS;
                boss.faceYaw(Combatant.yawOf(dashDirection));
                releaseDash(false, targetId(), phaseStartPos.add(dashDirection.scale(dashLength)), DASH_RADIUS, dashTicks, FLAG_STILL);
                startSweep(DASH_RADIUS, TRAINER_DAMAGE, 4 * dashTicks);
            }
            default -> sendPhase(phase, phaseStartPos, 0, CALM_TICKS);
        }
    }

    @Override
    boolean step() {
        Vec3 pos = findTargetPos();
        switch (phase) {
            case CALM -> {
                standFacing(pos);
                if (pos == null) phaseTicks = 0;
                if (phaseTicks >= CALM_TICKS) startPhase(WARN);
            }
            case WARN -> {
                if (phaseTicks < WARNING_TICKS - AIM_LOCKED_TICKS) aimDash();
                standFacing(bossPos().add(dashDirection.scale(10)));
                if (phaseTicks >= WARNING_TICKS) startPhase(DASH);
            }
            case DASH -> {
                Vec3 dashPos = advanceDash(DASH_SPEED, SPEED_UP_TICKS);
                fight.arena.moveTo(boss, new Vec3(dashPos.x, fight.arena.getFloorY(dashPos), dashPos.z));
                updateSweep();
                if (!hasStruck && dashedDistance >= horizontalDistance(phaseStartPos, strikePos) - boss.halfWidth() - 1) {
                    hasStruck = true;
                    fight.packets.sendPose(boss, "firstimpression", -1);
                    showBurst(false, strikePos, DASH_RADIUS, 4);
                }
                if (dashedDistance >= dashLength) startPhase(RECOVER);
            }
            default -> {
                updateSweep();
                if (phaseTicks > SEEN_TICKS_AGO + 1) stopShot();
                standFacing(phaseTicks > RECOVER_TICKS / 2 ? pos : null);
            }
        }
        return phase == RECOVER && phaseTicks >= RECOVER_TICKS && finish();
    }

    private void aimDash() {
        aimDash(bossPos(), findTargetPos(), MIN_DISTANCE);
        dashLength = horizontalDistance(bossPos(),
                fight.arena.keepInArena(bossPos().add(dashDirection.scale(Math.max(MIN_DISTANCE, dashLength + OVERSHOOT))),
                boss.halfWidth()));
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != WARN && phase != DASH) return List.of();
        int lockedTicks = AIM_LOCKED_TICKS;
        if (phase != DASH) lockedTicks = phaseTicks - WARNING_TICKS + AIM_LOCKED_TICKS;
        return List.of(createLaneMark(phaseStartPos, dashDirection, dashLength + boss.halfWidth(), DASH_RADIUS, lockedTicks,
                lockedTicks < 0 ? 0 : AIM_LOCKED_TICKS));
    }
}
