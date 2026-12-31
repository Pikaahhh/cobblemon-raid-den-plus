package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class LeafStormAct extends GuardAct {
    static final int WARN = 1;
    static final int STORM = 2;
    static final int END = 3;
    static final int STORM_COUNT = 3;

    static final int WARN_TICKS = 58;
    static final int STORM_TICKS = 130;
    static final int END_TICKS = 14;
    static final int HIT_EVERY_TICKS = 14;

    static final double TRAINER_DAMAGE = 9;
    static final double STORM_SPACING = 1.6;
    private static final double PARTNER_DAMAGE_SCALE = 0.28;
    private static final double EDGE_LENIENCY = 0.3;

    private final List<Vec3> spots = new ArrayList<>();

    LeafStormAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        for (Vec3 trainerPos : getTrainerPositions()) if (spots.size() < STORM_COUNT) addSpot(trainerPos);
        for (int tries = 0; tries < 400 && spots.size() < STORM_COUNT; tries++) addSpot(randomArenaPos(fight.wallRadius));
        startBigMove();
        logMove(move);
        playChargeSound(move);
        playPose("leafstorm", MegaActs.FIRED, STORM_TICKS, WARN_TICKS);
        beginStormPhase(WARN, WARN_TICKS);
    }

    private double getRadius() { return FieldShape.leafStormRadius(fight.wallRadius); }

    private void addSpot(Vec3 to) {
        addIfSpaced(spots, fight.arena.keepInArena(to, getRadius() * 0.75), 2 * getRadius() + STORM_SPACING);
    }

    private void beginStormPhase(int newPhase, int ticks) {
        beginPhaseAtAll(newPhase, spots, getRadius(), ticks, 0);
    }

    @Override
    boolean step() {
        standFacing(null);
        switch (phase) {
            case WARN -> {
                if (phaseTicks < WARN_TICKS) return false;
                playReleaseSound(move);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1);
                playStrikePose("leafstorm", MegaFightAnims.RELEASE_SPECIAL);
                MoveAction stormAction = createAction(move, PARTNER_DAMAGE_SCALE);
                for (Vec3 pos : spots) {
                    addLastingHit(stormAction, pos, getRadius() - EDGE_LENIENCY, STORM_TICKS, TRAINER_DAMAGE, HIT_EVERY_TICKS);
                }
                beginStormPhase(STORM, STORM_TICKS);
            }
            case STORM -> {
                if (phaseTicks == 10) playPose("leafstormhold", -1, 0, 0);
                if (phaseTicks % 30 == 0) {
                    for (Vec3 pos : spots) playSound(pos.add(0, 1, 0), MegaFightSounds.getReleaseSound(move, true), 0.4, 0.9);
                }
                if (phaseTicks < STORM_TICKS) return false;
                stopHits();
                beginStormPhase(END, END_TICKS);
            }
        }
        return phase == END && phaseTicks >= END_TICKS && finish();
    }
}
