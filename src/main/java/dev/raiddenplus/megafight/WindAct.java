package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Mega Drampa's Icy Wind. */
final class WindAct extends GuardAct {
    static final int BREATHES = 1;
    static final int BLOWS = 2;
    static final int DROPS = 3;
    static final int FROST = 4;
    static final int BREATH = 24;
    static final int BLOW = 200;
    static final int LASTS = 60;
    static final double FRONT = 0.9;
    static final double PACE = 0.72;
    static final int ROLL_WAIT = 12;

    private final Map<Fighter, Long> chilled = new HashMap<>();
    private Vec3 from = Vec3.ZERO;
    private Vec3 way = Vec3.ZERO;

    WindAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = BREATHES;
        from = onFloor(boss.entity.position());
        way = new Vec3(boss.forward().x, 0, boss.forward().z).normalize();
        charges(move);
        poses("icywind", MegaActs.FIRED, 20, BREATH);
        tell(BREATHES, from, way, fight.wallRadius, BREATH, 0, 0);
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case BREATHES -> {
                if (age < BREATH) return false;
                phase = BLOWS;
                age = 0;
                from = onFloor(boss.entity.position());
                says(move);
                releases(move, boss.centre());
                tell(BLOWS, from, way, fight.wallRadius, BLOW, 0, FRONT);
            }
            case BLOWS -> {
                chills();
                if (age % 50 == 0 && age < BLOW) sound(fight.wallCentre.add(0, 2, 0), MegaFightSounds.release(move, true), 0.45, 0.8);
                if (age < BLOW) return false;
                phase = DROPS;
                age = 0;
                tell(DROPS, from, way, fight.wallRadius, 30, 0, 0);
            }
            default -> {
                if (age < LASTS) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void chills() {
        for (Fighter f : fight.fighters.values()) {
            Vec3 p = fight.standing(f);
            if (p == null || chilled.containsKey(f) || p.subtract(from).horizontalDistance() > age * FRONT) continue;
            int ticks = BLOW - age + LASTS;
            chilled.put(f, fight.tick + ticks);
            fight.chill(f, PACE, ticks, ROLL_WAIT);
            tell(FROST, p, Vec3.ZERO, 0, ticks, 0, fight.player(f).getId());
        }
    }

    @Override
    void drop() {
        chilled.forEach((f, until) -> {
            if (f.chilledUntil == until) f.chilledUntil = Math.min(until, fight.tick);
        });
        chilled.clear();
        super.drop();
    }
}
