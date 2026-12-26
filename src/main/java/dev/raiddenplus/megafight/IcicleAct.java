package dev.raiddenplus.megafight;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mega Glalie's Icicle Crash. */
final class IcicleAct extends GuardAct {
    static final int MARK = 1;
    static final int LAND = 2;
    static final int BREAK = 3;
    static final int WAVES = 6;
    static final int MANY = 13;
    static final int WARNS = 32;
    static final int FALLS = 9;
    static final int GAP = 14;
    static final int STANDS = 34;
    static final double WIDE = 2.2;
    static final double APART = 5.6;
    static final double FOOT = 0.95;
    static final double FOOT_HIGH = 1.2;
    static final double UPPER = 0.5;
    static final double UPPER_HIGH = 4;
    private static final double HURTS = 28;
    private static final double PARTNER = 1.6;

    private record Stands(List<Integer> solid, Vec3 at, int until) {
    }

    private final Map<Integer, Vec3> coming = new HashMap<>();
    private final Map<Integer, Stands> standing = new HashMap<>();
    private int wave, ids, clock;

    IcicleAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        phase = MARK;
        fight.bigStarted();
        fight.bossRoars();
        says(move);
        marksNext();
    }

    private void marksNext() {
        phase = MARK;
        age = 0;
        for (Fighter f : fight.fighters.values()) {
            if (fight.standing(f) instanceof Vec3 p) comes(p);
        }
        for (int tries = 0; tries < 120 && coming.size() < MANY; tries++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * (fight.wallRadius - 1.5);
            comes(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out));
        }
        charges(move);
        poses("iciclecrash", MegaActs.THROWN, 0, WARNS - FALLS);
    }

    private void comes(Vec3 to) {
        Vec3 at = fight.inside(to, 1);
        for (Vec3 o : coming.values()) {
            if (Math.hypot(o.x - at.x, o.z - at.z) < APART) return;
        }
        for (Stands s : standing.values()) {
            if (Math.hypot(s.at.x - at.x, s.at.z - at.z) < 2 * FOOT + 0.8) return;
        }
        coming.put(++ids, at);
        tell(MARK, at, Vec3.ZERO, WIDE, WARNS, 0, ids);
    }

    @Override
    boolean step() {
        age++;
        clock++;
        boss.stand(null, 0.05, fight.tick);
        standing.entrySet().removeIf(e -> {
            if (clock < e.getValue().until) return false;
            breaks(e.getKey(), e.getValue());
            return true;
        });
        if (phase == MARK) {
            if (age == WARNS - FALLS) {
                releases(move, boss.centre());
                struck("iciclecrash", MegaFightAnims.RELEASE_SPECIAL);
            }
            if (age < WARNS) return false;
            coming.forEach(this::lands);
            sound(middle(), MegaFightSounds.impact(move, true), 1, 0.9);
            coming.clear();
            wave++;
            phase = LAND;
            age = 0;
        } else if (wave < WAVES) {
            if (age >= GAP) marksNext();
        } else if (standing.isEmpty()) {
            drop();
            return true;
        }
        return false;
    }

    private void lands(int id, Vec3 at) {
        hit(use(move, PARTNER), at.add(0, 0.5, 0), Vec3.ZERO, WIDE, 2, HURTS);
        standing.put(id,
                new Stands(List.of(fight.solids.add(at, FOOT, FOOT_HIGH), fight.solids.add(at, UPPER, UPPER_HIGH)), at, clock + STANDS));
        tell(LAND, at, Vec3.ZERO, WIDE, STANDS, 0, id);
    }

    private void breaks(int id, Stands s) {
        fight.solids.remove(s.solid);
        tell(BREAK, s.at, Vec3.ZERO, WIDE, 10, 0, id);
        if (id % 4 == 0) sound(s.at.add(0, 1, 0), SoundEvents.GLASS_BREAK, 0.7, 0.7);
    }

    @Override
    void drop() {
        standing.forEach(this::breaks);
        standing.clear();
        coming.clear();
        super.drop();
    }
}
