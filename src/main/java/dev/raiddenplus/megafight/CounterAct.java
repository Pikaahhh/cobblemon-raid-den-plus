package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Mega Lucario's Aura Sphere. */
final class CounterAct extends GuardAct {
    static final int SEEK = 1;
    static final int TAKES = 2;
    static final int SET = 3;
    static final int BLAST = 4;
    static final int WALK = 80;
    static final int HOLDS = 140;
    static final int WARNS = 54;
    static final int HITS = 5;
    static final int OVER = 24;
    static final double SMALL = 4.5;
    static final double LARGE = 13;
    static final double HURTS = 20;
    static final double HURTS_MOST = 70;
    static final double PARTNER = 0.3;
    static final double PARTNER_MOST = 1.2;
    private static final double FULL = 0.06;
    private static final double WALKS = 0.34;

    private double taken;

    CounterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        begin(SEEK);
    }

    private double full() {
        return Mth.clamp(taken / Math.max(1, boss.maxHp * FULL * in()), 0, 1);
    }

    private void begin(int next) {
        phase = next;
        age = 0;
        switch (next) {
            case TAKES -> {
                fight.bigStarted();
                says(move);
                charges(move);
                poses("aurasphere", MegaActs.FIRED, HOLDS + WARNS, 14);
            }
            case SET -> {
                charges(move);
                poses("aurasphere_blast", -1, 0, 0);
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, 1, 1.15);
            }
            case BLAST -> {
                double full = full();
                action.damageScale = Mth.lerp(full, PARTNER, PARTNER_MOST);
                hit(action, boss.entity.position().add(0, 0.5, 0), Vec3.ZERO, GuardShape.blast(full), HITS,
                        Mth.lerp(full, HURTS, HURTS_MOST));
                struck("aurasphere_blast", MegaFightAnims.RELEASE_SPECIAL);
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.6 + 0.4 * full, 1.2 - 0.3 * full);
                releases(move, boss.centre());
            }
            default -> {
            }
        }
        if (next != SEEK) shows();
    }

    private void shows() {
        double full = full();
        tell(phase, boss.entity.position(), Vec3.ZERO, GuardShape.blast(full), phase == TAKES ? HOLDS : phase == SET ? WARNS : OVER, 0,
                full);
    }

    @Override
    double taken(Shot hit, Combatant by, double damage) {
        if (phase == TAKES) taken += damage;
        return damage;
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case SEEK -> {
                if (walked(middle(), WALKS, WALK)) begin(TAKES);
            }
            case TAKES -> {
                faces();
                if (age >= HOLDS) {
                    begin(SET);
                } else if (age % 2 == 0) {
                    shows();
                }
            }
            case SET -> {
                faces();
                if (age >= WARNS) begin(BLAST);
            }
            default -> {
                boss.stand(null, 0.05, fight.tick);
                if (age >= OVER) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }
}
