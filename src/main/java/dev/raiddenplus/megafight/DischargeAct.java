package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class DischargeAct extends GuardAct {
    static final int CHARGE = 1;
    static final int FIELD = 2;
    static final int FADE = 3;
    static final int SEEK = 4;

    static final int CHARGE_TICKS = 64;
    static final int FIELD_TICKS = 170;
    static final int FADE_TICKS = 12;
    static final int HIT_EVERY_TICKS = 14;
    private static final int MAX_SEEK_TICKS = 40;

    static final double TRAINER_DAMAGE = 7;
    static final double WALK_SPEED = 0.1;
    private static final double ROOM_TO_TRAINER = 4;
    private static final double BACK_SPEED = 0.34;
    private static final double PARTNER_DAMAGE_SCALE = 1.8;
    private static final double EDGE_LENIENCY = 0.3;
    private static final double MIN_STOP_DISTANCE = 3;
    private static final double GAP_TO_TRAINER = 1.5;

    private Shot fieldShot;
    private @Nullable Fighter followedTrainer;

    DischargeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
    }

    private double getFieldRadius() { return FieldShape.electricRadius(fight.wallRadius); }
    private void showField(int ticks) { sendPhase(phase, onFloor(bossPos()), getFieldRadius(), ticks); }

    @Override
    boolean step() {
        switch (phase) {
            case SEEK -> {
                Vec3 nearestTrainer = findNearestTrainerPos();
                boolean isInPlace = nearestTrainer == null
                        || walkTo(findSpotAwayFrom(nearestTrainer, getFrontLength() + ROOM_TO_TRAINER), nearestTrainer, BACK_SPEED);
                if (!(isInPlace && turnToNearestTrainer()) && phaseTicks < MAX_SEEK_TICKS) return false;
                enterPhase(CHARGE);
                startBigMove();
                logMove(move);
                playChargeSound(move);
                playPose("discharge", MegaActs.CLOSE, 0, CHARGE_TICKS);
                showField(CHARGE_TICKS);
            }
            case CHARGE -> {
                faceNearestTrainer();
                if (phaseTicks < CHARGE_TICKS) return false;
                enterPhase(FIELD);
                playReleaseSound(move);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1.1);
                playStrikePose("discharge", MegaFightAnims.RELEASE_SPECIAL);
                fieldShot = addLastingHit(createAction(move, PARTNER_DAMAGE_SCALE), onFloor(bossPos()), getFieldRadius() - EDGE_LENIENCY,
                        FIELD_TICKS, TRAINER_DAMAGE, HIT_EVERY_TICKS);
                showField(FIELD_TICKS);
            }
            case FIELD -> {
                followTrainer();
                fieldShot.pos = onFloor(bossPos()).add(0, 0.5, 0);
                if (phaseTicks % 26 == 0) playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true), 0.5, 1.1);
                if (phaseTicks >= FIELD_TICKS) {
                    stopHits();
                    enterPhase(FADE);
                    showField(FADE_TICKS);
                } else if (phaseTicks % 2 == 0) showField(FIELD_TICKS);
            }
            default -> faceNearestTrainer();
        }
        return phase == FADE && phaseTicks >= FADE_TICKS && finish();
    }

    private void followTrainer() {
        if (positionOf(followedTrainer) == null || phaseTicks % 60 == 0) followedTrainer = pickTarget();
        Vec3 trainerPos = positionOf(followedTrainer);
        if (phaseTicks < 16 || trainerPos == null
                || trainerPos.subtract(bossPos()).horizontalDistance() < Math.max(MIN_STOP_DISTANCE, getFrontLength() + GAP_TO_TRAINER)) {
            standFacing(trainerPos);
        } else {
            walkToOrGiveUp(trainerPos, WALK_SPEED, FIELD_TICKS);
        }
    }
}
