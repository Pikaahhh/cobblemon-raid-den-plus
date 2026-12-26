package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Mega Chandelure's Overheat, from the middle of the arena. */
final class FireAct extends GuardAct {
    static final int BURN = 1;
    static final int FLARES = 2;
    static final int FLARE = 3;
    static final int OUT = 4;
    static final int SEEK = 5;
    static final int SPREADS = 300;
    static final int WARNS = 44;
    static final int HITS = 5;
    static final int GOES = 24;
    static final double EDGE = 3.5;
    static final double STARTS = 1.6;
    static final double HURTS = 5;
    static final double FLARE_HURTS = 45;
    static final double PARTNER = 0.35;
    static final double FLARE_PARTNER = 1.2;
    static final int EVERY = 16;
    private static final double LENIENT = 0.35;
    private static final double WALKS = 0.3;
    private static final int WALK = 80;

    private static final int TURNS = 16;

    private boolean there;
    private int turned;
    private Shot fire;

    FireAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        action.damageScale = PARTNER;
        phase = SEEK;
    }

    private void begins() {
        phase = BURN;
        age = 0;
        fight.bigStarted();
        fight.bossRoars();
        poses("overheat", -1, 0, 0);
        says(move);
        releases(move, boss.centre());
        fire = hit(action, onFloor(boss.entity.position()).add(0, 0.5, 0), Vec3.ZERO, radius(), 20, HURTS);
        fire.repeatEvery = EVERY;
        fire.soft = true;
        fight.check("");
        shows();
    }

    private double radius() {
        double from = boss.halfWidth() + STARTS;
        double most = GuardShape.burnt(fight.wallRadius);
        return phase == BURN ? Mth.lerp(Math.min(1, age / (double) SPREADS), from, most) : most;
    }

    private void shows() {
        tell(phase, onFloor(boss.entity.position()), Vec3.ZERO, radius(), phase == BURN ? SPREADS : phase == FLARES ? WARNS : GOES, 0,
                fight.wallRadius);
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case SEEK -> {
                if (!there && !walked(middle(), WALKS, WALK)) return false;
                there = true;
                if (turned++ >= TURNS || faced()) begins();
            }
            case BURN -> {
                faces();
                burns();
                if (age % 80 == 0) sound(boss.centre(), MegaFightSounds.release(move, true), 0.5, 0.85);
                if (age >= SPREADS) {
                    phase = FLARES;
                    age = 0;
                    charges(move);
                    sound(boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE, 1, 1);
                    poses("overheat_flare", MegaActs.CLOSE, 0, WARNS);
                    shows();
                } else if (age % 2 == 0) {
                    shows();
                }
            }
            case FLARES -> {
                faces();
                burns();
                if (age < WARNS) return false;
                stopHits();
                fight.checkOver();
                phase = FLARE;
                age = 0;
                hit(use(move, FLARE_PARTNER), onFloor(boss.entity.position()).add(0, 0.5, 0), Vec3.ZERO, radius() - LENIENT, HITS,
                        FLARE_HURTS);
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 1, 1);
                releases(move, boss.centre());
                shows();
            }
            default -> {
                faces();
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void burns() {
        fire.pos = onFloor(boss.entity.position()).add(0, 0.5, 0);
        fire.until = fight.tick + 20;
        fire.radius = Math.max(0.5, radius() - LENIENT);
    }
}
