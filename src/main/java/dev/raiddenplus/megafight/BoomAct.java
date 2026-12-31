package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.stream.IntStream;

final class BoomAct extends BeamAct {
    static final int AIM = 1;
    static final int BOOM = 2;
    static final int WAVE_COUNT = 5;
    static final int WAVE_LINGER_TICKS = 18;
    private static final int AIM_TICKS = 46;
    private static final int LOCKED_TICKS = 30;
    private static final int REST_TICKS = 14;
    static final double WAVE_SPEED = 0.75;
    static final double WAVE_HALF_WIDTH = 2.1;
    private static final double TRAINER_DAMAGE = 40;
    private static final double PARTNER_DAMAGE_SCALE = 0.6;

    private Vec3 origin;
    private Vec3 direction;
    private int waveTicks;

    BoomAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        aimAtTarget();
        fight.turns.onBigMoveStart();
        fight.packets.sendPose(boss, "boomburst_breathe", -1);
        playChargeSound(move);
        beginPhase(AIM, origin, direction, WAVE_HALF_WIDTH, AIM_TICKS, 0, 0);
    }

    private void aimAtTarget() {
        origin = onFloor(bossPos());
        direction = directionTo(origin, findTargetPos());
    }

    private Vec3[] getWaveDirections() {
        Vec3[] directions = new Vec3[WAVE_COUNT];
        for (int i = 0; i < WAVE_COUNT; i++) directions[i] = rotate(direction, 360.0 / WAVE_COUNT * i);
        return directions;
    }

    @Override
    boolean step() {
        boss.stand(origin.add(direction.scale(10)), 0.1, fight.tick);
        if (phase == AIM) {
            if (phaseTicks < AIM_TICKS - LOCKED_TICKS) aimAtTarget();
            if (phaseTicks >= AIM_TICKS) boom();
            return false;
        }
        return phaseTicks >= waveTicks + REST_TICKS && finish();
    }

    private void boom() {
        logMove(move);
        boss.entity.cry();
        fight.packets.sendPose(boss, "boomburst_ring", MegaFightAnims.ROAR);
        playReleaseSound(move);
        long startTick = fight.tick;
        Vec3 waveOrigin = origin;
        Vec3[] directions = getWaveDirections();
        waveTicks = getWaveTicks(waveOrigin, directions, WAVE_SPEED, WAVE_LINGER_TICKS);
        activeShot = addAreaShot(action, waveOrigin, WAVE_HALF_WIDTH, TRAINER_DAMAGE, waveTicks, HIT_ONCE_TICKS,
                box -> isInWaves(box, waveOrigin, directions, startTick, WAVE_SPEED, WAVE_LINGER_TICKS, WAVE_HALF_WIDTH));
        beginPhase(BOOM, origin, direction, WAVE_HALF_WIDTH, waveTicks, 0, 0);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != AIM) return List.of();
        int lockedTicks = phaseTicks - AIM_TICKS + LOCKED_TICKS;
        Vec3[] directions = getWaveDirections();
        return IntStream.range(0, WAVE_COUNT).mapToObj(i -> createLaneMark(i, origin, directions[i], distanceToWall(origin, directions[i]),
                WAVE_HALF_WIDTH, lockedTicks, lockedTicks < 0 ? NEVER_TICKS : LOCKED_TICKS)).toList();
    }
}
