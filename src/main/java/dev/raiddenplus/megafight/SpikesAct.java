package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mega Dragalge's Toxic Spikes and Mega Glimmora's Spikes, beside their attacks. */
final class SpikesAct extends GuardAct {
    static final int READY = 1;
    static final int THROWN = 2;
    static final int LIE = 3;
    static final int GO = 4;
    static final int POISONED = 5;
    static final int READIES = 14;
    static final int FLIES = 30;
    static final int LIES = 400;
    static final int GOES = 16;
    static final int TOXIC = 15;
    static final int SHARP = 14;
    static final double TOXIC_WIDE = 3.7;
    static final double SHARP_WIDE = 3.9;
    static final double APART = 1.6;
    static final double ROOM = 1.2;
    private static final int LASTS = 600;
    private static final int POISON_EVERY = 40;
    private static final double POISON = 10;
    private static final double LEAVES = 1;
    private static final double HURTS = 6;
    private static final double MOVES = 0.06;
    static final int EVERY = 10;
    private static final double HIGH = 0.5;

    private final boolean toxic;
    private final List<Vec3> spots = new ArrayList<>();
    private final Map<Fighter, Long> next = new HashMap<>();

    static SpikesAct toxic(MegaFight fight, ZaMoves.Move move) {
        return new SpikesAct(fight, move, true);
    }

    static SpikesAct sharp(MegaFight fight, ZaMoves.Move move) {
        return new SpikesAct(fight, move, false);
    }

    private SpikesAct(MegaFight fight, ZaMoves.Move move, boolean toxic) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        this.toxic = toxic;
        phase = READY;
        charges(move);
        poses(toxic ? "toxicspikes" : "spikes", MegaActs.THROWN, 0, READIES);
    }

    private double wide() {
        return toxic ? TOXIC_WIDE : SHARP_WIDE;
    }

    private void picks() {
        double wide = wide();
        for (int tries = 0; tries < 1500 && spots.size() < (toxic ? TOXIC : SHARP); tries++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * (fight.wallRadius - wide - 1);
            Vec3 at = onFloor(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out));
            boolean free = true;
            for (Vec3 o : spots) {
                free &= Math.hypot(o.x - at.x, o.z - at.z) >= 2 * wide + APART;
            }
            for (Fighter f : fight.fighters.values()) {
                if (fight.standing(f) instanceof Vec3 p) free &= Math.hypot(p.x - at.x, p.z - at.z) >= wide + ROOM;
            }
            if (free) spots.add(at);
        }
    }

    private void shows(int step, int ticks) {
        phase = step;
        age = 0;
        for (int i = 0; i < spots.size(); i++) {
            tell(step, spots.get(i), boss.centre(), wide(), ticks, i, toxic ? 1 : 0);
        }
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case READY -> {
                if (age < READIES) return false;
                picks();
                says(move);
                releases(move, boss.centre());
                struck(toxic ? "toxicspikes" : "spikes", MegaFightAnims.RELEASE_SPECIAL);
                shows(THROWN, FLIES);
            }
            case THROWN -> {
                if (age < FLIES) return false;
                for (Vec3 at : spots) {
                    sound(at, MegaFightSounds.impact(move, true), 0.5, 1);
                }
                shows(LIE, LIES);
            }
            case LIE -> {
                for (Fighter f : fight.fighters.values()) {
                    if (fight.standing(f) instanceof Vec3 p && !f.untouched(fight.tick) && in(p)) steps(f, p);
                }
                if (age >= LIES) shows(GO, GOES);
            }
            default -> {
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private boolean in(Vec3 p) {
        for (Vec3 at : spots) {
            if (p.y < at.y + HIGH && Math.hypot(p.x - at.x, p.z - at.z) <= wide()) return true;
        }
        return false;
    }

    private void steps(Fighter f, Vec3 p) {
        if (fight.tick < next.getOrDefault(f, 0L)) return;
        if (toxic) {
            next.put(f, fight.tick + 20);
            f.ails.dot(TrainerAils.POISON, fight.tick, LASTS, POISON, POISON_EVERY, LEAVES);
            sound(p, MegaFightSounds.impact(move, true), 0.7, 1.1);
            tell(POISONED, p, Vec3.ZERO, 0, Math.min(LASTS, 30000), 0, fight.player(f).getId());
        } else if (f.trainerVelocity.horizontalDistance() > MOVES) {
            next.put(f, fight.tick + EVERY);
            fight.hurtTrainer(f, action, HURTS, p, true);
        }
    }
}
