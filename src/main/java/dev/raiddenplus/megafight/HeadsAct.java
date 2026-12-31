package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HeadsAct extends BeamAct {
    static final int AIM = 1;
    static final int TURN = 2;
    private static final int AIM_TICKS = 44;
    private static final int TURN_TICKS = 330;
    private static final int REST_TICKS = 14;
    private static final int EASE_IN_TICKS = 24;
    private static final int HIT_EVERY_TICKS = 20;

    static final double ANGLE_BETWEEN_BEAMS = 110;
    static final double DEGREES_PER_TICK = 1.5;
    static final double FIRE_BEAM_HALF_WIDTH = 1.3;
    static final double SOLAR_BEAM_HALF_WIDTH = 1.1;
    private static final double TRAINER_DAMAGE = 20;
    private static final double PARTNER_DAMAGE_SCALE = 0.9;

    private final ZaMoves.@Nullable Move solarBeam = ZaMoves.getForBoss("solarbeam");
    private final int turnDirection = fight.random.nextBoolean() ? 1 : -1;
    private Vec3 middleDirection = directionTo(bossPos(), findTargetPos());
    private @Nullable Shot solarBeamShot;

    HeadsAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startBigMove();
        fight.packets.sendPose(boss, "twobeams_aim", -1);
        playChargeSound(move);
        if (solarBeam != null) playChargeSound(solarBeam);
        faceMiddle();
        beginPhase(AIM, onFloor(bossPos()), middleDirection, fight.wallRadius, AIM_TICKS, 0, 0);
    }

    private void faceMiddle() { boss.faceYaw(Combatant.yawOf(middleDirection)); }

    @Override
    boolean step() {
        boss.stand(null, 0.1, fight.tick);
        if (phase == AIM) {
            faceMiddle();
            if (phaseTicks >= AIM_TICKS) fireBeams();
            return false;
        }

        if (phaseTicks <= TURN_TICKS) {
            double degrees = DEGREES_PER_TICK * turnDirection * Math.min(1, phaseTicks / (double) EASE_IN_TICKS);
            middleDirection = rotate(middleDirection, degrees);
            faceMiddle();
            if (phaseTicks % 10 == 0) {
                sendPhase(TURN, onFloor(bossPos()), middleDirection, fight.wallRadius, TURN_TICKS - phaseTicks, 0, degrees);
            }
            return false;
        }
        if (phaseTicks == TURN_TICKS + 1) stop();
        return phaseTicks >= TURN_TICKS + REST_TICKS && finish();
    }

    private void fireBeams() {
        fight.packets.sendPose(boss, "twobeams_turn", MegaFightAnims.RELEASE_SPECIAL);
        logMove(move);
        playReleaseSound(move);
        if (solarBeam != null) {
            logMove(solarBeam);
            playReleaseSound(solarBeam);
        }

        Vec3 pos = onFloor(bossPos());
        activeShot = addBeam(action, pos, ANGLE_BETWEEN_BEAMS / 2, FIRE_BEAM_HALF_WIDTH);
        MoveAction solarBeamAction = action;
        if (solarBeam != null) {
            solarBeamAction = createAction(solarBeam, PARTNER_DAMAGE_SCALE * move.power / Math.max(1, solarBeam.power),
                    MoveAction.Placement.LINE);
        }
        solarBeamShot = addBeam(solarBeamAction, pos, -ANGLE_BETWEEN_BEAMS / 2, SOLAR_BEAM_HALF_WIDTH);
        beginPhase(TURN, pos, middleDirection, fight.wallRadius, TURN_TICKS, 0, 0);
    }

    private Shot addBeam(MoveAction beamAction, Vec3 pos, double angleOffset, double halfWidth) {
        return addAreaShot(beamAction, pos, halfWidth, TRAINER_DAMAGE, TURN_TICKS + 2, HIT_EVERY_TICKS, box -> {
            Vec3 direction = rotate(middleDirection, angleOffset);
            return isInLane(box, pos, direction, boss.halfWidth() * 0.5, distanceToWall(pos, direction), halfWidth);
        });
    }

    @Override
    void stop() {
        super.stop();
        endShot(solarBeamShot);
        solarBeamShot = null;
        sendPhase(OFF, bossPos(), 0, 0);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != AIM) return List.of();
        Vec3 pos = onFloor(bossPos());
        Vec3 fireDirection = rotate(middleDirection, ANGLE_BETWEEN_BEAMS / 2);
        Vec3 solarDirection = rotate(middleDirection, -ANGLE_BETWEEN_BEAMS / 2);
        return List.of(createLaneMark(0, pos, fireDirection, distanceToWall(pos, fireDirection), FIRE_BEAM_HALF_WIDTH, phaseTicks,
                AIM_TICKS), createLaneMark(1, pos, solarDirection, distanceToWall(pos, solarDirection), SOLAR_BEAM_HALF_WIDTH, phaseTicks,
                AIM_TICKS));
    }

    @Override
    void cleanUp() {
        stop();
        if (phase != OFF) fight.packets.sendPose(boss, "", -1);
        enterPhase(OFF);
    }
}
