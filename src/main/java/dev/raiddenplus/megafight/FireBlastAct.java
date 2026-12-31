package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.*;

final class FireBlastAct extends BeamAct {
    static final int AIM = 1;
    static final int BALL = 2;
    static final int ARMS = 3;

    static final int BURN_TICKS = 22;
    private static final int AIM_TICKS = 44;
    private static final int AIM_LOCKED_TICKS = 28;
    private static final int BALL_TICKS = 16;
    private static final int REST_TICKS = 12;
    private static final int HIT_INTERVAL = 25;

    static final double[] ARM_ANGLES = {0, 80, -80, 145, -145};
    static final double ARM_SPEED = 0.9;
    static final double ARM_WIDTH = 1.5;

    static final double BLAST_RADIUS = 3.2;
    private static final double TRAINER_DAMAGE = 30;
    private static final double PARTNER_DAMAGE_SCALE = 0.6;

    private Vec3 targetPos;
    private Vec3 headDirection;
    private int armTicks;

    FireBlastAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        updateAim();
        startBigMove();
        fight.packets.sendPose(boss, "fireblast_gather", -1);
        playChargeSound(move);
        beginPhase(AIM, targetPos, headDirection, BLAST_RADIUS, AIM_TICKS, 0, 0);
    }

    private void updateAim() {
        targetPos = findTargetPos();
        headDirection = directionTo(bossPos(), targetPos);
    }

    private Vec3[] armDirections() {
        return Arrays.stream(ARM_ANGLES).mapToObj(arm -> rotate(headDirection, arm)).toArray(Vec3[]::new);
    }

    @Override
    boolean step() {
        boss.stand(targetPos, 0.1, fight.tick);
        switch (phase) {
            case AIM -> {
                if (phaseTicks < AIM_TICKS - AIM_LOCKED_TICKS) updateAim();
                if (phaseTicks < AIM_TICKS) return false;
                logMove(move);
                fight.packets.sendPose(boss, "fireblast_throw", MegaFightAnims.RELEASE_SPECIAL);
                playReleaseSound(move);
                beginPhase(BALL, targetPos, headDirection, BLAST_RADIUS, BALL_TICKS, 0, 0);
            }
            case BALL -> {
                if (phaseTicks >= BALL_TICKS) landBall();
            }
        }
        return phase == ARMS && phaseTicks >= armTicks + REST_TICKS && finish();
    }

    private void landBall() {
        long landedAt = fight.tick;
        Vec3[] directions = armDirections();
        armTicks = getWaveTicks(targetPos, directions, ARM_SPEED, BURN_TICKS);
        activeShot = addAreaShot(action, targetPos, ARM_WIDTH, TRAINER_DAMAGE, armTicks, HIT_INTERVAL, box -> fight.tick - landedAt < 3
                && isInLane(box, targetPos, headDirection, 0, 0.01, BLAST_RADIUS)
                || isInWaves(box, targetPos, directions, landedAt, ARM_SPEED, BURN_TICKS, ARM_WIDTH));
        playSound(targetPos, MegaFightSounds.getImpactSound(move, true));
        beginPhase(ARMS, targetPos, headDirection, ARM_WIDTH, armTicks, 0, 0);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != AIM && phase != BALL) return List.of();
        int shownTicks;
        if (phase == BALL) shownTicks = AIM_LOCKED_TICKS + phaseTicks;
        else shownTicks = phaseTicks - AIM_TICKS + AIM_LOCKED_TICKS;
        int totalTicks = NEVER_TICKS;
        if (shownTicks >= 0) totalTicks = AIM_LOCKED_TICKS + BALL_TICKS;
        Vec3[] directions = armDirections();
        List<MegaFightNet.Mark> marks = new ArrayList<>();
        marks.add(createRingMark(0, targetPos, BLAST_RADIUS, shownTicks, totalTicks));
        for (int i = 0; i < directions.length; i++) {
            marks.add(createLaneMark(1 + i, targetPos, directions[i], distanceToWall(targetPos, directions[i]), ARM_WIDTH, shownTicks,
                    totalTicks));
        }
        return marks;
    }
}
