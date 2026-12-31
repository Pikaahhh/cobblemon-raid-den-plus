package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

final class RaiseAct extends MindAct {
    static final int RAISED = 1;
    static final int SHRINK = 2;
    static final int GROW_TICKS = 20;
    static final int RAISED_TICKS = 600;

    enum Kind {
        FALINKS("bulkup", 1.3, new int[]{2, 2}), BULK_UP("bulkup", 1.1, new int[]{1, 1}, new int[]{2, 1}),
        CALM_MIND("calmmind", 1, new int[]{3, 1}, new int[]{4, 1});

        final String clip;
        final double scale;
        final int[][] statStages; // Which stat goes up and by how many stages

        Kind(String clip, double scale, int[]... statStages) {
            this.clip = clip;
            this.scale = scale;
            this.statStages = statStages;
        }
    }

    private final Kind kind;
    private final float originalScale = boss.pokemon.getScaleModifier();
    private boolean hasStages = true;

    RaiseAct(MegaFight fight, ZaMoves.Move move, Kind kind) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.kind = kind;
        for (int[] statStage : kind.statStages) boss.addStage(statStage[0], statStage[1], fight.tick, (RAISED_TICKS + GROW_TICKS) / 20.0);
        logMove(move);
        playReleaseSound(move);
        fight.packets.sendPose(boss, kind.clip, MegaFightAnims.STATUS);
        beginPhase(RAISED, bossPos(), Vec3.ZERO, 0, RAISED_TICKS, 0, kind.scale);
    }

    @Override boolean outlastsStun() { return true; }

    @Override
    boolean step() {
        if (phase == RAISED) {
            if (phaseTicks <= GROW_TICKS) setGrowth(phaseTicks / (double) GROW_TICKS);
            if (phaseTicks >= RAISED_TICKS || boss.isStunned(fight.tick)) {
                endStages();
                beginPhase(SHRINK, bossPos(), Vec3.ZERO, 0, GROW_TICKS, 0, kind.scale);
            }
            return false;
        }
        setGrowth(1 - phaseTicks / (double) GROW_TICKS);
        return phaseTicks >= GROW_TICKS && finish();
    }

    private void setGrowth(double growth) {
        if (kind.scale == 1) return;
        growth = Math.clamp(growth, 0, 1);
        boss.pokemon.setScaleModifier((float) (originalScale * (1 + (kind.scale - 1) * growth * growth * (3 - 2 * growth))));
        boss.entity.refreshDimensions();
    }

    private void endStages() {
        if (hasStages) for (int[] statStage : kind.statStages) boss.removeStage(statStage[0], statStage[1]);
        hasStages = false;
    }

    @Override
    void cleanUp() {
        endStages();
        setGrowth(0);
        super.cleanUp();
    }
}
