package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class SeedAct extends GuardAct {
    static final int THROW = 1;
    static final int GROW = 2;
    static final int WITHER = 3;
    static final int FEED = 4;

    static final int FLY_TICKS = 28;
    static final int GROW_TICKS = 320;
    static final int WITHER_TICKS = 30;
    static final int SEED_COUNT = 11;
    private static final int FEED_EVERY_TICKS = 10;

    static final double RADIUS = 3.8;
    static final double MIN_GAP = 1.2;
    private static final double HEAL_PER_SECOND = 0.0008;
    private static final double MAX_HEALED_SHARE = 0.4;

    private final List<Vec3> spots = new ArrayList<>();
    private final double startHp = boss.hp;
    private double healed;

    SeedAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant != null && spots.size() < SEED_COUNT - 1) {
                addSpot(combatant.entity.position().add(directionFromAngle(fight.random.nextDouble() * Math.PI * 2).scale(1.2)));
            }
        }
        for (int tries = 0; tries < 600 && spots.size() < SEED_COUNT; tries++) addSpot(randomArenaPos(fight.wallRadius - RADIUS - 2));
        logMove(move);
        playReleaseSound(move);
        playPose("leechseed", MegaActs.THROWN, 0, 6);
        beginPhaseAtSpots(THROW, FLY_TICKS);
    }

    private void addSpot(Vec3 pos) {
        addIfSpaced(spots, fight.arena.keepInArena(pos, RADIUS), 2 * RADIUS + MIN_GAP);
    }

    private void beginPhaseAtSpots(int newPhase, int ticks) {
        beginPhaseAtAll(newPhase, spots, RADIUS, ticks, 0);
    }

    @Override
    boolean step() {
        switch (phase) {
            case THROW -> {
                if (phaseTicks < FLY_TICKS) return false;
                for (Vec3 pos : spots) playSound(pos, MegaFightSounds.getImpactSound(move, true), 0.5, 1);
                beginPhaseAtSpots(GROW, GROW_TICKS);
            }
            case GROW -> {
                if (phaseTicks % FEED_EVERY_TICKS == 0) feed();
                if (phaseTicks >= GROW_TICKS) beginPhaseAtSpots(WITHER, WITHER_TICKS);
            }
        }
        return phase == WITHER && phaseTicks >= WITHER_TICKS && finish();
    }

    private void feed() {
        double maxShare = Math.max(0, (startHp - boss.hp + healed) / boss.maxHp) * MAX_HEALED_SHARE - healed / boss.maxHp;
        double share = Math.min(HEAL_PER_SECOND * FEED_EVERY_TICKS / 20, maxShare);
        if (share <= 0) return;

        boolean isFeeding = false;
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant == null) continue;
            Vec3 combatantPos = combatant.entity.position();
            if (spots.stream().noneMatch(pos -> GuardShape.isInSeeds(horizontalDistance(combatantPos, pos), combatant.halfWidth())
                    && combatantPos.y < pos.y + 2.5)) {
                continue;
            }
            isFeeding = true;
            sendPhase(FEED, combatant.centre(), boss.centre(), 0, FEED_EVERY_TICKS, 0, combatant.entity.getId());
        }

        if (!isFeeding) return;
        double hpBefore = boss.hp;
        fight.damage.healBoss(share);
        healed += boss.hp - hpBefore;
    }
}
