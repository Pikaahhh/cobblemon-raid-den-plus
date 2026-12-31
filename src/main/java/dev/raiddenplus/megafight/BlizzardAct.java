package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;

final class BlizzardAct extends GuardAct {
    static final int WARN = 1;
    static final int BLOW = 2;
    static final int END = 3;
    static final int SEEK = 4;

    static final int WARN_TICKS = 76;
    static final int SPOT_TICKS = 100;
    static final int NEXT_SPOT_WARNING_TICKS = 66;
    static final int SPOT_COUNT = 4;

    static final int END_TICKS = 20;
    static final int HIT_EVERY_TICKS = 16;
    private static final int MAX_WALK_TICKS = 70;
    private static final int CHILL_TICKS = 14;
    private static final int ROLL_WAIT_TICKS = 8;

    static final double TRAINER_DAMAGE = 4;
    static final double MIN_SPOT_DISTANCE = 9;
    static final double MAX_SPOT_DISTANCE = 12.5;
    static final double EDGE_LENIENCY = 0.4;
    static final double CHILLED_SPEED = 0.75;
    private static final double ROOM_TO_TRAINER = 6;
    private static final double WALK_SPEED = 0.36;
    private static final double PARTNER_DAMAGE_SCALE = 0.45;

    private int spotIndex;
    private Vec3 safeSpot;
    private Vec3 nextSpot;
    private Vec3 startPos;

    BlizzardAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
        startPos = getArenaCentre();
        Vec3 nearestTrainer = findNearestTrainerPos();
        if (nearestTrainer == null || !(nearestTrainer.subtract(startPos).horizontalDistance() < getFrontLength() + ROOM_TO_TRAINER)) {
            return;
        }
        Vec3 awayFromTrainer = directionOr(horizontalOffset(nearestTrainer, startPos), 1,
                directionOr(horizontalOffset(nearestTrainer, bossPos()), 0.01, boss.forward().scale(-1)));
        startPos = fight.arena.keepInArena(nearestTrainer.add(awayFromTrainer.scale(getFrontLength() + ROOM_TO_TRAINER)), boss.halfWidth());
    }

    private void startWarning() {
        List<Vec3> trainerPositions = getTrainerPositions();
        Vec3 centre;
        if (trainerPositions.isEmpty()) centre = getArenaCentre();
        else centre = trainerPositions.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / trainerPositions.size());
        safeSpot = spotAround(centre, fight.random.nextDouble() * Math.PI * 2, 6);
        nextSpot = pickNextSpot(safeSpot);
        startBigMove();
        logMove(move);
        playChargeSound(move);
        playPose("blizzard", MegaActs.CLOSE, 0, WARN_TICKS);
        beginPhase(WARN, safeSpot, getSafeRadius(), WARN_TICKS);
    }

    private double getSafeRadius() { return FieldShape.safeRadius(fight.wallRadius); }

    private Vec3 spotAround(Vec3 start, double angle, double distance) {
        return fight.arena.keepInArena(start.add(directionFromAngle(angle).scale(distance)), getSafeRadius() - 0.5);
    }

    private Vec3 pickNextSpot(Vec3 start) {
        Vec3 best = start;
        for (int i = 0; i < 40; i++) {
            Vec3 spot = spotAround(start, fight.random.nextDouble() * Math.PI * 2,
                    MIN_SPOT_DISTANCE + (MAX_SPOT_DISTANCE - MIN_SPOT_DISTANCE) * fight.random.nextDouble());
            double distance = spot.subtract(start).horizontalDistance();
            if (distance > best.subtract(start).horizontalDistance()) best = spot;
            if (distance >= MIN_SPOT_DISTANCE) return spot;
        }
        return best;
    }

    private void startBlowing() {
        beginPhase(BLOW, safeSpot, spotIndex + 1 < SPOT_COUNT ? nextSpot.subtract(safeSpot) : Vec3.ZERO, getSafeRadius(), SPOT_TICKS,
                spotIndex, 0);
    }

    @Override
    boolean step() {
        if (phase != SEEK) faceNearestTrainer();
        switch (phase) {
            case SEEK -> {
                if (walkToOrGiveUp(startPos, WALK_SPEED, MAX_WALK_TICKS)) startWarning();
            }
            case WARN -> {
                if (phaseTicks < WARN_TICKS) return false;
                playReleaseSound(move);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1);
                playStrikePose("blizzard", MegaFightAnims.RELEASE_SPECIAL);
                Shot shot = addLastingHit(createAction(move, PARTNER_DAMAGE_SCALE), getArenaCentre(), fight.wallRadius + 3,
                        SPOT_COUNT * SPOT_TICKS, TRAINER_DAMAGE, HIT_EVERY_TICKS);
                shot.hitTest = box -> isOutsideSafeSpot(bottomCentre(box));
                startBlowing();
            }
            case BLOW -> {
                if (phaseTicks % 5 == 0) chillTrainers();
                if (phaseTicks == 12 && spotIndex == 0) playPose("blizzardhold", -1, 0, 0);
                if (phaseTicks % 34 == 0) playSound(fight.wallCentre.add(0, 2, 0), MegaFightSounds.getReleaseSound(move, true), 0.5, 0.8);
                if (phaseTicks < SPOT_TICKS) return false;
                if (++spotIndex < SPOT_COUNT) {
                    safeSpot = nextSpot;
                    nextSpot = pickNextSpot(safeSpot);
                    startBlowing();
                } else {
                    stopHits();
                    beginPhase(END, safeSpot, getSafeRadius(), END_TICKS);
                }
            }
        }
        return phase == END && phaseTicks >= END_TICKS && finish();
    }

    private boolean isOutsideSafeSpot(Vec3 pos) {
        return horizontalDistance(pos, safeSpot) > getSafeRadius() + EDGE_LENIENCY;
    }

    private void chillTrainers() {
        for (Fighter fighter : fight.fighters.values()) {
            if (fight.trainers.getTrainerPos(fighter) instanceof Vec3 trainerPos && isOutsideSafeSpot(trainerPos)) {
                fight.trainers.chillTrainer(fighter, CHILLED_SPEED, CHILL_TICKS, ROLL_WAIT_TICKS);
            }
        }
    }
}
