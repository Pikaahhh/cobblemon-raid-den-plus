package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.*;

final class ThunderAct extends GuardAct {
    static final int CALL_STORM = 1;
    static final int MARK = 2;
    static final int STRIKE = 3;
    static final int STORM = 4;

    static final int CALL_TICKS = 24;
    static final int STORM_TICKS = 260;
    static final int MARK_EVERY_TICKS = 3;
    static final int WARNING_TICKS = 26;
    static final int HIT_TICKS = 3;
    private static final int TRAINER_BOLT_EVERY_TICKS = 40;

    static final double RADIUS = 1.7;
    static final double GAP_BETWEEN_BOLTS = 1.2;
    private static final double TRAINER_DAMAGE = 22;
    private static final double PARTNER_DAMAGE_SCALE = 0.8;

    private record Bolt(int id, Vec3 pos, int strikesAt) {}

    private final List<Bolt> markedBolts = new ArrayList<>();
    private final Map<Fighter, Integer> nextBoltAt = new HashMap<>();
    private int lastBoltId;

    ThunderAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        playChargeSound(move);
        playPose("thunder", MegaActs.THROWN, 0, CALL_TICKS - 4);
        beginPhase(CALL_STORM, bossPos(), fight.wallRadius, CALL_TICKS);
    }

    @Override
    boolean step() {
        if (phase == CALL_STORM) {
            if (phaseTicks < CALL_TICKS) return false;
            logMove(move);
            playReleaseSound(move);
            playStrikePose("thunder", MegaFightAnims.RELEASE_SPECIAL);
            beginPhase(STORM, getArenaCentre(), fight.wallRadius, STORM_TICKS + WARNING_TICKS);
            return false;
        }
        for (Bolt bolt : List.copyOf(markedBolts)) if (phaseTicks >= bolt.strikesAt) strike(bolt);
        if (phaseTicks < STORM_TICKS && phaseTicks % MARK_EVERY_TICKS == 0) markNextBolt();
        return phaseTicks >= STORM_TICKS + WARNING_TICKS + 8 && finish();
    }

    private void strike(Bolt bolt) {
        markedBolts.remove(bolt);
        addHit(createAction(move, PARTNER_DAMAGE_SCALE), bolt.pos, RADIUS, HIT_TICKS, TRAINER_DAMAGE);
        sendPhase(STRIKE, bolt.pos, Vec3.ZERO, RADIUS, 10, 0, bolt.id);
        if (bolt.id % 2 == 0) playSound(bolt.pos, MegaFightSounds.getImpactSound(move, true), 0.45, 0.9 + 0.2 * fight.random.nextDouble());
    }

    private void markNextBolt() {
        for (Fighter fighter : fight.fighters.values()) {
            if (phaseTicks < nextBoltAt.getOrDefault(fighter, 12) || !(fight.trainers.getTrainerPos(fighter) instanceof Vec3 trainerPos)
                    || !tryMarkBolt(trainerPos)) {
                continue;
            }
            nextBoltAt.put(fighter, phaseTicks + TRAINER_BOLT_EVERY_TICKS);
            return;
        }
        for (int tries = 0; tries < 12; tries++) if (tryMarkBolt(randomArenaPos(fight.wallRadius - 1))) return;
    }

    private boolean tryMarkBolt(Vec3 wantedPos) {
        Vec3 pos = fight.arena.keepInArena(wantedPos, 0.5);
        if (isAnyNear(markedBolts.stream().map(Bolt::pos).toList(), pos, 2 * RADIUS + GAP_BETWEEN_BOLTS)) return false;
        markedBolts.add(new Bolt(++lastBoltId, pos, phaseTicks + WARNING_TICKS));
        sendPhase(MARK, pos, Vec3.ZERO, RADIUS, WARNING_TICKS, 0, lastBoltId);
        return true;
    }
}
