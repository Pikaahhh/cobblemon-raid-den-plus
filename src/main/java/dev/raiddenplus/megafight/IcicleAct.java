package dev.raiddenplus.megafight;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class IcicleAct extends GuardAct {
    static final int MARK = 1;
    static final int LAND = 2;
    static final int BREAK = 3;
    static final int WAVE_COUNT = 6;

    static final int ICICLES_PER_WAVE = 13;
    static final int WARN_TICKS = 32;
    static final int FALL_TICKS = 9;
    static final int WAVE_GAP_TICKS = 14;
    static final int STAND_TICKS = 34;

    static final double HIT_RADIUS = 2.2;
    static final double MIN_SPACING = 5.6;
    static final double BASE_HALF_WIDTH = 0.95;
    static final double BASE_HEIGHT = 1.2;
    static final double TOP_HALF_WIDTH = 0.5;
    static final double TOP_HEIGHT = 4;
    private static final double TRAINER_DAMAGE = 28;
    private static final double PARTNER_DAMAGE_SCALE = 1.6;

    private record StandingIcicle(List<Integer> solidIds, Vec3 pos, int endTick) {}

    private final Map<Integer, Vec3> fallingIcicles = new HashMap<>();
    private final Map<Integer, StandingIcicle> standingIcicles = new HashMap<>();
    private int wave;
    private int lastId;
    private int actTicks;

    IcicleAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        startBigMove();
        logMove(move);
        warnNextWave();
    }

    private void warnNextWave() {
        enterPhase(MARK);
        getTrainerPositions().forEach(this::addIcicle);
        for (int tries = 0; tries < 120 && fallingIcicles.size() < ICICLES_PER_WAVE; tries++) {
            addIcicle(randomArenaPos(fight.wallRadius - 1.5));
        }
        playChargeSound(move);
        playPose("iciclecrash", MegaActs.THROWN, 0, WARN_TICKS - FALL_TICKS);
    }

    private void addIcicle(Vec3 wantedPos) {
        Vec3 pos = fight.arena.keepInArena(wantedPos, 1);
        if (isAnyNear(fallingIcicles.values(), pos, MIN_SPACING)
                || isAnyNear(standingIcicles.values().stream().map(StandingIcicle::pos).toList(), pos, 2 * BASE_HALF_WIDTH + 0.8)) {
            return;
        }
        fallingIcicles.put(++lastId, pos);
        sendPhase(MARK, pos, Vec3.ZERO, HIT_RADIUS, WARN_TICKS, 0, lastId);
    }

    @Override
    boolean step() {
        actTicks++;
        standFacing(null);
        standingIcicles.entrySet().removeIf(entry -> {
            if (actTicks < entry.getValue().endTick) return false;
            breakIcicle(entry.getKey(), entry.getValue());
            return true;
        });

        if (phase == MARK) {
            if (phaseTicks == WARN_TICKS - FALL_TICKS) {
                playReleaseSound(move);
                playStrikePose("iciclecrash", MegaFightAnims.RELEASE_SPECIAL);
            }
            if (phaseTicks < WARN_TICKS) return false;
            fallingIcicles.forEach(this::landIcicle);
            playSound(getArenaCentre(), MegaFightSounds.getImpactSound(move, true), 1, 0.9);
            fallingIcicles.clear();
            wave++;
            enterPhase(LAND);
        } else if (wave < WAVE_COUNT) {
            if (phaseTicks >= WAVE_GAP_TICKS) warnNextWave();
        } else if (standingIcicles.isEmpty()) return finish();
        return false;
    }

    private void landIcicle(int id, Vec3 pos) {
        addHit(createAction(move, PARTNER_DAMAGE_SCALE), pos, HIT_RADIUS, 2, TRAINER_DAMAGE);
        List<Integer> solidIds = List.of(fight.solids.add(pos, BASE_HALF_WIDTH, BASE_HEIGHT),
                fight.solids.add(pos, TOP_HALF_WIDTH, TOP_HEIGHT));
        standingIcicles.put(id, new StandingIcicle(solidIds, pos, actTicks + STAND_TICKS));
        sendPhase(LAND, pos, Vec3.ZERO, HIT_RADIUS, STAND_TICKS, 0, id);
    }

    private void breakIcicle(int id, StandingIcicle icicle) {
        fight.solids.remove(icicle.solidIds);
        sendPhase(BREAK, icicle.pos, Vec3.ZERO, HIT_RADIUS, 10, 0, id);
        if (id % 4 == 0) playSound(icicle.pos.add(0, 1, 0), SoundEvents.GLASS_BREAK, 0.7, 0.7);
    }

    @Override
    void cleanUp() {
        standingIcicles.forEach(this::breakIcicle);
        standingIcicles.clear();
        fallingIcicles.clear();
        super.cleanUp();
    }
}
