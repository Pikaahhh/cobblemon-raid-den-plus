package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mega Raichu's Thunder, beside its attacks. */
final class ThunderAct extends GuardAct {
    static final int CALLS = 1;
    static final int MARK = 2;
    static final int STRIKE = 3;
    static final int STORMS = 4;
    static final int CALL = 24;
    static final int LASTS = 260;
    static final int EVERY = 3;
    static final int WARNS = 26;
    static final double WIDE = 1.7;
    static final double ROOM = 1.2;
    static final int HITS = 3;
    private static final int AT_TRAINER = 40;
    private static final double HURTS = 22;
    private static final double PARTNER = 0.8;

    private record Bolt(int id, Vec3 at, int due) {
    }

    private final List<Bolt> marked = new ArrayList<>();
    private final Map<Fighter, Integer> nextAt = new HashMap<>();
    private int ids;

    ThunderAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        phase = CALLS;
        charges(move);
        poses("thunder", MegaActs.THROWN, 0, CALL - 4);
        tell(CALLS, boss.entity.position(), Vec3.ZERO, fight.wallRadius, CALL, 0, 0);
    }

    @Override
    boolean step() {
        age++;
        if (phase == CALLS) {
            if (age < CALL) return false;
            phase = STORMS;
            age = 0;
            says(move);
            releases(move, boss.centre());
            struck("thunder", MegaFightAnims.RELEASE_SPECIAL);
            tell(STORMS, middle(), Vec3.ZERO, fight.wallRadius, LASTS + WARNS, 0, 0);
            return false;
        }
        for (Bolt b : List.copyOf(marked)) {
            if (age >= b.due) {
                marked.remove(b);
                hit(use(move, PARTNER), b.at.add(0, 0.5, 0), Vec3.ZERO, WIDE, HITS, HURTS);
                tell(STRIKE, b.at, Vec3.ZERO, WIDE, 10, 0, b.id);
                if (b.id % 2 == 0) {
                    sound(b.at, MegaFightSounds.impact(move, true), 0.45, 0.9 + 0.2 * fight.random.nextDouble());
                }
            }
        }
        if (age < LASTS && age % EVERY == 0) marksOne();
        if (age < LASTS + WARNS + 8) return false;
        drop();
        return true;
    }

    private void marksOne() {
        for (Fighter f : fight.fighters.values()) {
            if (age < nextAt.getOrDefault(f, 12) || !(fight.standing(f) instanceof Vec3 p) || !strikes(p)) continue;
            nextAt.put(f, age + AT_TRAINER);
            return;
        }
        for (int tries = 0; tries < 12; tries++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * (fight.wallRadius - 1);
            if (strikes(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out))) return;
        }
    }

    private boolean strikes(Vec3 to) {
        Vec3 at = fight.inside(to, 0.5);
        for (Bolt b : marked) {
            if (Math.hypot(b.at.x - at.x, b.at.z - at.z) < 2 * WIDE + ROOM) return false;
        }
        marked.add(new Bolt(++ids, at, age + WARNS));
        tell(MARK, at, Vec3.ZERO, WIDE, WARNS, 0, ids);
        return true;
    }
}
