package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Meganium's Leaf Storm. */
final class LeafStormAct extends GuardAct {
    static final int WARN = 1;
    static final int STORMS = 2;
    static final int ENDS = 3;
    static final int MANY = 3;
    static final int WARNS = 58;
    static final int LASTS = 130;
    static final int GOES = 14;
    static final double HURTS = 9;
    private static final double PARTNER = 0.28;
    private static final double LENIENT = 0.3;
    static final int EVERY = 14;
    static final double APART = 1.6;

    private final List<Vec3> spots = new ArrayList<>();

    LeafStormAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        phase = WARN;
        picks();
        fight.bigStarted();
        fight.bossRoars();
        says(move);
        charges(move);
        poses("leafstorm", MegaActs.FIRED, LASTS, WARNS);
        shows(WARNS);
    }

    private double wide() {
        return FieldShape.storm(fight.wallRadius);
    }

    private void picks() {
        for (Fighter f : fight.fighters.values()) {
            if (spots.size() < MANY && fight.standing(f) instanceof Vec3 p) fits(p);
        }
        for (int tries = 0; tries < 400 && spots.size() < MANY; tries++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * fight.wallRadius;
            fits(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out));
        }
    }

    private void fits(Vec3 to) {
        Vec3 at = fight.inside(to, wide() * 0.75);
        for (Vec3 o : spots) {
            if (Math.hypot(o.x - at.x, o.z - at.z) < 2 * wide() + APART) return;
        }
        spots.add(at);
    }

    private void shows(int ticks) {
        for (int i = 0; i < spots.size(); i++) {
            tell(phase, spots.get(i), boss.centre(), wide(), ticks, i, 0);
        }
    }

    @Override
    boolean step() {
        age++;
        boss.stand(null, 0.05, fight.tick);
        switch (phase) {
            case WARN -> {
                if (age < WARNS) return false;
                phase = STORMS;
                age = 0;
                releases(move, boss.centre());
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1);
                struck("leafstorm", MegaFightAnims.RELEASE_SPECIAL);
                MoveAction one = use(move, PARTNER);
                for (Vec3 at : spots) {
                    Shot s = hit(one, at.add(0, 0.5, 0), Vec3.ZERO, wide() - LENIENT, LASTS, HURTS);
                    s.repeatEvery = EVERY;
                    s.soft = true;
                }
                shows(LASTS);
            }
            case STORMS -> {
                if (age == 10) poses("leafstormhold", -1, 0, 0);
                if (age % 30 == 0) {
                    for (Vec3 at : spots) {
                        sound(at.add(0, 1, 0), MegaFightSounds.release(move, true), 0.4, 0.9);
                    }
                }
                if (age < LASTS) return false;
                stopHits();
                phase = ENDS;
                age = 0;
                shows(GOES);
            }
            default -> {
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }
}
