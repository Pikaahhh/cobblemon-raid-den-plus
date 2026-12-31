package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.*;

final class SpikesAct extends GuardAct {
    static final int READY = 1;
    static final int THROWN = 2;
    static final int STAY = 3;
    static final int CLEAR = 4;
    static final int POISONED = 5;

    static final int READY_TICKS = 14;
    static final int FLY_TICKS = 30;
    static final int STAY_TICKS = 400;
    static final int CLEAR_TICKS = 16;

    static final int TOXIC_COUNT = 15;
    static final int SHARP_COUNT = 14;
    static final int HURT_EVERY_TICKS = 10;
    private static final int POISON_TICKS = 600;
    private static final int POISON_EVERY_TICKS = 40;

    static final double TOXIC_RADIUS = 3.7;
    static final double SHARP_RADIUS = 3.9;
    static final double MIN_GAP = 1.6;
    static final double MIN_TRAINER_GAP = 1.2;
    private static final double POISON_DAMAGE = 10;
    private static final double POISON_MIN_HP = 1;
    private static final double TRAINER_DAMAGE = 6;
    private static final double MIN_WALK_SPEED = 0.06;
    private static final double SPIKE_HEIGHT = 0.5;

    private final boolean isToxic;
    private final String clip;
    private final double radius;
    private final List<Vec3> spots = new ArrayList<>();
    private final Map<Fighter, Long> nextHurtAt = new HashMap<>();

    static SpikesAct createToxic(MegaFight fight, ZaMoves.Move move) {
        return new SpikesAct(fight, move, true);
    }

    static SpikesAct createSharp(MegaFight fight, ZaMoves.Move move) {
        return new SpikesAct(fight, move, false);
    }

    private SpikesAct(MegaFight fight, ZaMoves.Move move, boolean isToxic) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        this.isToxic = isToxic;
        if (isToxic) {
            clip = "toxicspikes";
            radius = TOXIC_RADIUS;
        } else {
            clip = "spikes";
            radius = SHARP_RADIUS;
        }
        phase = READY;
        playChargeSound(move);
        playPose(clip, MegaActs.THROWN, 0, READY_TICKS);
    }

    private void pickSpots() {
        for (int tries = 0; tries < 1500 && spots.size() < (isToxic ? TOXIC_COUNT : SHARP_COUNT); tries++) {
            Vec3 pos = randomArenaPos(fight.wallRadius - radius - 1);
            if (spots.stream().allMatch(other -> horizontalDistance(other, pos) >= 2 * radius + MIN_GAP)
                    && getTrainerPositions().stream().allMatch(trainerPos ->
                    horizontalDistance(trainerPos, pos) >= radius + MIN_TRAINER_GAP)) {
                spots.add(onFloor(pos));
            }
        }
    }

    private void beginPhaseAtSpots(int newPhase, int ticks) {
        beginPhaseAtAll(newPhase, spots, radius, ticks, isToxic ? 1 : 0);
    }

    @Override
    boolean step() {
        switch (phase) {
            case READY -> {
                if (phaseTicks < READY_TICKS) return false;
                pickSpots();
                logMove(move);
                playReleaseSound(move);
                playStrikePose(clip, MegaFightAnims.RELEASE_SPECIAL);
                beginPhaseAtSpots(THROWN, FLY_TICKS);
            }
            case THROWN -> {
                if (phaseTicks < FLY_TICKS) return false;
                for (Vec3 pos : spots) playSound(pos, MegaFightSounds.getImpactSound(move, true), 0.5, 1);
                beginPhaseAtSpots(STAY, STAY_TICKS);
            }
            case STAY -> {
                for (Fighter fighter : fight.fighters.values()) {
                    if (fight.trainers.getTrainerPos(fighter) instanceof Vec3 trainerPos && !fighter.isInvulnerable(fight.tick)
                            && isOnSpikes(trainerPos)) {
                        hurtOnSpikes(fighter, trainerPos);
                    }
                }
                if (phaseTicks >= STAY_TICKS) beginPhaseAtSpots(CLEAR, CLEAR_TICKS);
            }
        }
        return phase == CLEAR && phaseTicks >= CLEAR_TICKS && finish();
    }

    private boolean isOnSpikes(Vec3 trainerPos) {
        return spots.stream().anyMatch(pos -> trainerPos.y < pos.y + SPIKE_HEIGHT && horizontalDistance(trainerPos, pos) <= radius);
    }

    private void hurtOnSpikes(Fighter fighter, Vec3 trainerPos) {
        if (fight.tick < nextHurtAt.getOrDefault(fighter, 0L)) return;
        if (isToxic) {
            nextHurtAt.put(fighter, fight.tick + 20);
            fighter.ailments.addDamageOverTime(TrainerStatuses.POISON, fight.tick, POISON_TICKS, POISON_DAMAGE, POISON_EVERY_TICKS,
                    POISON_MIN_HP);
            playSound(trainerPos, MegaFightSounds.getImpactSound(move, true), 0.7, 1.1);
            sendPhase(POISONED, trainerPos, Vec3.ZERO, 0, POISON_TICKS, 0, fight.getPlayer(fighter).getId());
        } else if (fighter.trainerVelocity.horizontalDistance() > MIN_WALK_SPEED) {
            nextHurtAt.put(fighter, fight.tick + HURT_EVERY_TICKS);
            fight.trainers.hurtTrainer(fighter, action, TRAINER_DAMAGE, trainerPos, true, 1);
        }
    }
}
