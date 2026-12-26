package dev.raiddenplus.megafight;

/** Mega Salamence's Hyper Beam. */
final class HyperBeamAct extends BossAct {
    private static final int BOUNCE = 2340;
    private static final int FLY = 2019;
    private static final int BEAM = 2063;
    private static final int DRAGON_RUSH = 2407;
    private static final String MIDDLE = "@center";
    private static final String PASSED = "DPSCheck_Kai_Success";
    private static final String FAILED = "DPSCheck_Kai_Fail";
    private static final int GAP = 8;
    private static final int LONGEST = 1400;

    private static final double GOES = 0.6;
    private static final int GOING = 40;

    private int wait = MegaFight.BOSS_TELEGRAPH;
    private int going;

    HyperBeamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        phase = 1;
        clear();
        fight.bossRoars();
    }

    @Override
    boolean tick() {
        age++;
        if (boss.action != null) {
            fight.helperAction(boss);
            if (boss.action == null) wait = GAP;
            return false;
        }
        if (phase != 2 || wait > 1) boss.stand(null, 0.1, fight.tick);
        if (--wait > 0) return false;
        if (phase == 2 && going++ < GOING && !stepsTo(fight.wallCentre, fight.wallCentre, GOES)) return false;
        Fighter at = fight.pickFocus();
        if (phase > 4 || at == null || age > LONGEST) {
            drop();
            return true;
        }
        int step = phase++;
        boolean passed = fight.bossTag(PASSED);
        switch (step) {
            case 1 -> {
                if (boss.entity.position().subtract(fight.wallCentre).horizontalDistance() > 1) go(BOUNCE, "", at);
            }
            case 2 -> go(FLY, "", at);
            case 3 -> {
                small = passed;
                go(BEAM, passed ? "" : MIDDLE, at);
            }
            default -> go(small ? BOUNCE : DRAGON_RUSH, "", at);
        }
        return false;
    }

    private boolean small;

    private void go(int waza, String to, Fighter at) {
        fight.helperMove(boss, waza, to, null, at);
        if (boss.action != null) boss.action.damageScale = 1;
    }

    private void clear() {
        for (String tag : new String[]{PASSED, FAILED, MegaFight.UNTOUCHABLE}) {
            fight.bossTag(tag, false);
        }
    }

    @Override
    void drop() {
        phase = 0;
        if (boss.action != null && boss.action.stage != null) {
            BossStage on = boss.action.stage;
            boss.action = null;
            on.drop();
        }
        fight.checkOver();
        clear();
        ActsShot.down(fight, boss);
    }
}
