package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Chimecho's Boomburst. */
final class BoomAct extends BeamAct {
    static final int AIM = 1;
    static final int BOOM = 2;
    static final int MANY = 5;
    private static final int AIMS = 46;
    private static final int FIXED = 30;
    private static final int REST = 14;
    static final double RUNS = 0.75;
    static final double WIDE = 2.1;
    static final int LASTS = 18;
    private static final double TRAINER = 40;
    private static final double PARTNER = 0.6;

    private Vec3 at, way;
    private int lasts;
    private @Nullable Shot hit;

    BoomAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        phase = AIM;
        at = onFloor(boss.entity.position());
        way = way(at, aim());
        fight.bigStarted();
        fight.pose(boss, "boomburst_breathe", -1);
        charges(move);
        tell(AIM, at, way, WIDE, AIMS, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        boss.stand(at.add(way.scale(10)), 0.1, fight.tick);
        if (phase == AIM) {
            if (age < AIMS - FIXED) {
                at = onFloor(boss.entity.position());
                way = way(at, aim());
            }
            if (age >= AIMS) boom();
            return false;
        }
        if (age < lasts + REST) return false;
        drop();
        return true;
    }

    private void boom() {
        phase = BOOM;
        age = 0;
        says(move);
        boss.entity.cry();
        fight.pose(boss, "boomburst_ring", MegaFightAnims.ROAR);
        releases(move);
        long since = fight.tick;
        double longest = 0;
        Vec3 from = at;
        Vec3[] ways = new Vec3[MANY];
        double[] far = new double[MANY];
        for (int i = 0; i < MANY; i++) {
            ways[i] = turned(way, 360.0 / MANY * i);
            far[i] = reach(from, ways[i]);
            longest = Math.max(longest, far[i]);
        }
        hit = covers(action, from, WIDE, TRAINER, (int) Math.ceil(longest / RUNS) + LASTS, 10000, box -> {
            double front = (fight.tick - since) * RUNS;
            for (int i = 0; i < MANY; i++) {
                if (in(box, from, ways[i], Math.max(0, front - LASTS * RUNS), Math.min(far[i], front), WIDE)) return true;
            }
            return false;
        });
        lasts = (int) Math.ceil(longest / RUNS) + LASTS;
        tell(BOOM, at, way, WIDE, lasts, 0, 0);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != AIM) return List.of();
        List<MegaFightNet.Mark> out = new ArrayList<>();
        int on = age - AIMS + FIXED;
        for (int i = 0; i < MANY; i++) {
            Vec3 along = turned(way, 360.0 / MANY * i);
            out.add(lane(i, at, along, reach(at, along), WIDE, on, on < 0 ? 100000 : FIXED));
        }
        return out;
    }

    @Override
    void drop() {
        over(hit);
        hit = null;
        off();
    }
}
