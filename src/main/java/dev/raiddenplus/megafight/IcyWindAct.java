package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

final class IcyWindAct extends GuardAct {
    static final int BREATHE_IN = 1;
    static final int BLOW_WIND = 2;
    static final int DIE_DOWN = 3;
    static final int CHILLED = 4;
    static final int BREATHE_IN_TICKS = 24;
    static final int BLOW_TICKS = 200;
    static final int DIE_DOWN_TICKS = 60;
    static final int ROLL_WAIT_TICKS = 12;
    static final double FRONT_SPEED = 0.9;
    static final double CHILLED_SPEED = 0.72;

    private final Map<Fighter, Long> chilled = new HashMap<>();
    private Vec3 origin = onFloor(bossPos());
    private final Vec3 direction = getFacing();

    IcyWindAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        playChargeSound(move);
        playPose("icywind", MegaActs.FIRED, 20, BREATHE_IN_TICKS);
        beginPhase(BREATHE_IN, origin, direction, fight.wallRadius, BREATHE_IN_TICKS, 0, 0);
    }

    @Override
    boolean step() {
        switch (phase) {
            case BREATHE_IN -> {
                if (phaseTicks < BREATHE_IN_TICKS) return false;
                origin = onFloor(bossPos());
                logMove(move);
                playReleaseSound(move);
                beginPhase(BLOW_WIND, origin, direction, fight.wallRadius, BLOW_TICKS, 0, FRONT_SPEED);
            }
            case BLOW_WIND -> {
                chillTrainers();
                if (phaseTicks % 50 == 0 && phaseTicks < BLOW_TICKS) {
                    playSound(fight.wallCentre.add(0, 2, 0), MegaFightSounds.getReleaseSound(move, true), 0.45, 0.8);
                }
                if (phaseTicks >= BLOW_TICKS) beginPhase(DIE_DOWN, origin, direction, fight.wallRadius, 30, 0, 0);
            }
        }
        return phase == DIE_DOWN && phaseTicks >= DIE_DOWN_TICKS && finish();
    }

    private void chillTrainers() {
        for (Fighter fighter : fight.fighters.values()) {
            Vec3 trainerPos = fight.trainers.getTrainerPos(fighter);
            if (trainerPos == null || chilled.containsKey(fighter)
                    || trainerPos.subtract(origin).horizontalDistance() > phaseTicks * FRONT_SPEED) {
                continue;
            }
            int ticks = BLOW_TICKS - phaseTicks + DIE_DOWN_TICKS;
            chilled.put(fighter, fight.tick + ticks);
            fight.trainers.chillTrainer(fighter, CHILLED_SPEED, ticks, ROLL_WAIT_TICKS);
            sendPhase(CHILLED, trainerPos, Vec3.ZERO, 0, ticks, 0, fight.getPlayer(fighter).getId());
        }
    }

    @Override
    void cleanUp() {
        chilled.forEach((fighter, until) -> {
            if (fighter.chilledUntil == until) fighter.chilledUntil = Math.min(until, fight.tick);
        });
        chilled.clear();
        super.cleanUp();
    }
}
