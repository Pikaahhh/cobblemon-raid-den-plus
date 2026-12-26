package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

/** Bulk Up and Calm Mind. */
final class RaiseAct extends MindAct {
    static final int RAISED = 1;
    static final int ENDS = 2;
    static final int GROWS = 20;
    static final int LASTS = 600;

    enum Kind {
        FALINKS("bulkup", 1.3, new int[]{2, 2}), BULK_UP("bulkup", 1.1, new int[]{1, 1}, new int[]{2, 1}),
        CALM_MIND("calmmind", 1, new int[]{3, 1}, new int[]{4, 1});

        final String clip;
        final double size;
        final int[][] stats;

        Kind(String clip, double size, int[]... stats) {
            this.clip = clip;
            this.size = size;
            this.stats = stats;
        }
    }

    private final Kind kind;
    private final float own;
    private boolean raised = true;

    RaiseAct(MegaFight fight, ZaMoves.Move move, Kind kind) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.kind = kind;
        own = boss.pokemon.getScaleModifier();
        for (int[] s : kind.stats) {
            boss.addStage(s[0], s[1], fight.tick, (LASTS + GROWS) / 20.0);
        }
        says(move);
        releases(move, boss.centre());
        fight.pose(boss, kind.clip, MegaFightAnims.STATUS);
        begins(RAISED, boss.entity.position(), Vec3.ZERO, 0, LASTS, 0, kind.size);
    }

    @Override
    boolean outlasts() {
        return true;
    }

    @Override
    boolean step() {
        age++;
        if (phase == RAISED) {
            if (age <= GROWS) size(age / (double) GROWS);
            if (age >= LASTS || boss.stunned(fight.tick)) {
                lose();
                begins(ENDS, boss.entity.position(), Vec3.ZERO, 0, GROWS, 0, kind.size);
            }
            return false;
        }
        size(1 - age / (double) GROWS);
        if (age < GROWS) return false;
        drop();
        return true;
    }

    private void size(double k) {
        if (kind.size == 1) return;
        k = Math.clamp(k, 0, 1);
        boss.pokemon.setScaleModifier((float) (own * (1 + (kind.size - 1) * k * k * (3 - 2 * k))));
        boss.entity.refreshDimensions();
    }

    private void lose() {
        if (raised) {
            for (int[] s : kind.stats) {
                boss.endStage(s[0], s[1]);
            }
        }
        raised = false;
    }

    @Override
    void drop() {
        lose();
        size(0);
        super.drop();
    }
}
