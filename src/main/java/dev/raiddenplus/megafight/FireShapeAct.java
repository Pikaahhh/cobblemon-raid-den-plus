package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Blaziken's Fire Blast. */
final class FireShapeAct extends BeamAct {
    static final int AIM = 1;
    static final int BALL = 2;
    static final int ARMS = 3;
    static final double[] ARM = {0, 80, -80, 145, -145};
    private static final int AIMS = 44;
    private static final int FIXED = 28;
    private static final int FLIES = 16;
    private static final int REST = 12;
    static final int BURNS = 22;
    static final double RUNS = 0.9;
    static final double WIDE = 1.5;
    static final double BLAST = 3.2;
    private static final double TRAINER = 30;
    private static final double PARTNER = 0.6;
    private static final int EVERY = 25;

    private Vec3 spot, head;
    private int lasts;
    private @Nullable Shot hit;

    FireShapeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        phase = AIM;
        spot = aim();
        head = way(boss.entity.position(), spot);
        fight.bigStarted();
        fight.bossRoars();
        fight.pose(boss, "fireblast_gather", -1);
        charges(move);
        tell(AIM, spot, head, BLAST, AIMS, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        boss.stand(spot, 0.1, fight.tick);
        switch (phase) {
            case AIM -> {
                if (age < AIMS - FIXED) {
                    spot = aim();
                    head = way(boss.entity.position(), spot);
                }
                if (age < AIMS) return false;
                phase = BALL;
                age = 0;
                says(move);
                fight.pose(boss, "fireblast_throw", MegaFightAnims.RELEASE_SPECIAL);
                releases(move);
                tell(BALL, spot, head, BLAST, FLIES, 0, 0);
            }
            case BALL -> {
                if (age >= FLIES) land();
            }
            default -> {
                if (age < lasts + REST) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void land() {
        phase = ARMS;
        age = 0;
        long at = fight.tick;
        Vec3 from = spot;
        Vec3[] ways = new Vec3[ARM.length];
        double[] far = new double[ARM.length];
        double longest = 0;
        for (int i = 0; i < ARM.length; i++) {
            ways[i] = turned(head, ARM[i]);
            far[i] = reach(from, ways[i]);
            longest = Math.max(longest, far[i]);
        }
        hit = covers(action, from, WIDE, TRAINER, ticks(longest), EVERY, box -> {
            long gone = fight.tick - at;
            if (gone < 3 && in(box, from, head, 0, 0.01, BLAST)) return true;
            double front = gone * RUNS;
            for (int i = 0; i < ways.length; i++) {
                if (in(box, from, ways[i], Math.max(0, front - BURNS * RUNS), Math.min(far[i], front), WIDE)) return true;
            }
            return false;
        });
        lasts = ticks(longest);
        sound(from, MegaFightSounds.impact(move, true));
        tell(ARMS, from, head, WIDE, lasts, 0, 0);
    }

    private static int ticks(double far) {
        return (int) Math.ceil(far / RUNS) + BURNS;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != AIM && phase != BALL) return List.of();
        int over = FIXED + FLIES;
        int on = phase == BALL ? FIXED + age : age - AIMS + FIXED;
        List<MegaFightNet.Mark> out = new ArrayList<>();
        out.add(ring(0, spot, BLAST, on, on < 0 ? 100000 : over));
        for (int i = 0; i < ARM.length; i++) {
            Vec3 way = turned(head, ARM[i]);
            out.add(lane(1 + i, spot, way, reach(spot, way), WIDE, on, on < 0 ? 100000 : over));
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
