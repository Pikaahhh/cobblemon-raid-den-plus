package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HydroAct extends BeamAct {
    static final int JUMP_OUT = 1;
    static final int AIM = 2;
    static final int FIRE = 3;
    static final int JUMP_BACK = 4;

    private static final int SHOT_COUNT = 3;
    private static final int JUMP_TICKS = 28;
    private static final int FIRST_AIM_TICKS = 48;
    private static final int NEXT_AIM_TICKS = 38;
    private static final int AIM_LOCKED_TICKS = 24;
    private static final int FIRE_TICKS = 26;
    private static final int REST_TICKS = 8;
    private static final int HIT_DELAY_TICKS = 2;

    static final double HALF_WIDTH = 1.7;
    private static final double DISTANCE_OUTSIDE = 6.5;
    private static final double JUMP_HEIGHT = 7;
    private static final double TRAINER_DAMAGE = 32;
    private static final double PARTNER_DAMAGE_SCALE = 0.8;

    private Vec3 jumpStart;
    private Vec3 jumpEnd;
    private Vec3 entryPoint = Vec3.ZERO;
    private Vec3 beamDirection = Vec3.ZERO;
    private double beamLength;
    private int shotsFired;
    private int aimTicks;
    private @Nullable Fighter target;

    HydroAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startBigMove();
        jumpStart = bossPos();
        Vec3 outwards = directionTo(findTargetPos(), jumpStart);
        Vec3 edgePos = onFloor(jumpStart).add(outwards.scale(distanceToWall(onFloor(jumpStart), outwards)));
        jumpEnd = findStandingSpot(fight.wallCentre.add(horizontalOffset(fight.wallCentre, edgePos).normalize()
                .scale(fight.wallRadius + DISTANCE_OUTSIDE)));
        startJump(JUMP_OUT, "hydropump_out");
    }

    private Vec3 findStandingSpot(Vec3 pos) {
        double y = fight.arena.getFloorY(pos);
        return new Vec3(pos.x, Math.abs(y - floorY) <= 1.5 ? y : floorY, pos.z);
    }

    private void startJump(int newPhase, String pose) {
        boss.stopSlide();
        fight.packets.sendPose(boss, pose, MegaFightAnims.RELEASE_PHYSICAL);
        beginPhase(newPhase, jumpEnd, 0, JUMP_TICKS);
    }

    @Override boolean isAway() {
        return phase != OFF && horizontalDistance(bossPos(), fight.wallCentre) > fight.wallRadius - 1;
    }

    @Override
    boolean step() {
        switch (phase) {
            case JUMP_OUT, JUMP_BACK -> {
                double progress = Mth.clamp((phaseTicks - 6) / (double) (JUMP_TICKS - 6), 0, 1);
                holdAt(jumpStart.lerp(jumpEnd, progress).add(0, JUMP_HEIGHT * 4 * progress * (1 - progress), 0));
                boss.turnTo(phase == JUMP_OUT ? fight.wallCentre : jumpEnd.add(jumpEnd.subtract(jumpStart)), 6);
                if (phaseTicks < JUMP_TICKS) return false;
                if (phase == JUMP_BACK) return finish();
                takeAim();
            }
            case AIM -> {
                holdAt(jumpEnd);
                if (phaseTicks < aimTicks - AIM_LOCKED_TICKS) updateAim();
                boss.turnTo(bossPos().add(beamDirection.scale(10)), 5);
                if (phaseTicks >= aimTicks) fireShot();
            }
            default -> {
                holdAt(jumpEnd);
                if (phaseTicks == FIRE_TICKS) stop();
                if (phaseTicks < FIRE_TICKS + REST_TICKS) return false;
                if (shotsFired < SHOT_COUNT && fight.turns.pickFocus() != null) {
                    takeAim();
                    return false;
                }
                jumpStart = bossPos();
                jumpEnd = onFloor(fight.wallCentre.add(horizontalOffset(fight.wallCentre, jumpStart).normalize()
                        .scale(fight.wallRadius * 0.45)));
                startJump(JUMP_BACK, "hydropump_back");
            }
        }
        return false;
    }

    private void holdAt(Vec3 pos) {
        fight.arena.moveTo(boss, pos);
        boss.aloft = true;
    }

    private void takeAim() {
        aimTicks = shotsFired == 0 ? FIRST_AIM_TICKS : NEXT_AIM_TICKS;
        target = fight.turns.pickFocus();
        updateAim();
        fight.packets.sendPose(boss, "hydropump_aim", -1);
        playChargeSound(move);
        beginPhase(AIM, entryPoint, beamDirection, HALF_WIDTH, aimTicks, 0, beamLength);
    }

    private void updateAim() {
        Vec3 targetPos = positionOf(target);
        Vec3 beamTarget = onFloor(targetPos == null ? fight.wallCentre : targetPos);
        beamDirection = directionTo(bossPos(), beamTarget);
        entryPoint = beamTarget.subtract(beamDirection.scale(distanceToWall(beamTarget, beamDirection.scale(-1))));
        beamLength = distanceToWall(entryPoint.add(beamDirection.scale(0.01)), beamDirection);
    }

    private void fireShot() {
        if (shotsFired++ == 0) logMove(move);
        fight.packets.sendPose(boss, "hydropump_fire", MegaFightAnims.RELEASE_SPECIAL);
        playReleaseSound(move);
        activeShot = addAreaShot(action, entryPoint, HALF_WIDTH, TRAINER_DAMAGE, FIRE_TICKS, HIT_ONCE_TICKS,
                box -> isInLane(box, entryPoint, beamDirection, 0, beamLength, HALF_WIDTH));
        activeShot.startsAt += HIT_DELAY_TICKS;
        activeShot.pos = bossPos();
        beginPhase(FIRE, entryPoint, beamDirection, HALF_WIDTH, FIRE_TICKS, 0, beamLength);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        int lockedTicks = phaseTicks - aimTicks + AIM_LOCKED_TICKS;
        if (phase != AIM) return List.of();
        return List.of(createLaneMark(0, entryPoint, beamDirection, beamLength, HALF_WIDTH, lockedTicks,
                lockedTicks < 0 ? NEVER_TICKS : AIM_LOCKED_TICKS));
    }

    @Override
    void cleanUp() {
        stop();
        ActsShot.landBoss(fight, boss);
        sendOff();
    }
}
