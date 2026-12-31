package dev.raiddenplus.megafight;

final class HyperBeamAct extends BossAct {
    private static final int BOUNCE_MOVE = 2340;
    private static final int FLY_MOVE = 2019;
    private static final int BEAM_MOVE = 2063;
    private static final int DRAGON_RUSH_MOVE = 2407;
    private static final int GAP_TICKS = 8;
    private static final int MAX_TICKS = 1400;
    private static final int MAX_WALK_TICKS = 40;
    private static final String AT_CENTRE = "@center";
    private static final String CHECK_PASSED_TAG = "DPSCheck_Kai_Success";
    private static final String CHECK_FAILED_TAG = "DPSCheck_Kai_Fail";
    private static final double WALK_SPEED = 0.6;

    private int waitTicks = FightMoves.BOSS_MIN_CHARGE_TICKS;
    private int walkTicks;
    private boolean hasPassedCheck;

    HyperBeamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        phase = 1;
        clearTags(CHECK_PASSED_TAG, CHECK_FAILED_TAG, MegaFight.INVINCIBLE_TAG);
        fight.phases.bossRoar();
    }

    @Override
    boolean step() {
        if (boss.action != null) {
            fight.moves.tickAction(boss);
            if (boss.action == null) waitTicks = GAP_TICKS;
            return false;
        }

        if (phase != 2 || waitTicks > 1) boss.stand(null, 0.1, fight.tick);
        if (--waitTicks > 0) return false;
        if (phase == 2 && walkTicks++ < MAX_WALK_TICKS && !walkTo(fight.wallCentre, fight.wallCentre, WALK_SPEED)) return false;

        Fighter target = fight.turns.pickFocus();
        if (phase > 4 || target == null || phaseTicks > MAX_TICKS) return finish();
        boolean passed = fight.phases.hasBossTag(CHECK_PASSED_TAG);
        switch (phase++) {
            case 1 -> {
                if (bossPos().subtract(fight.wallCentre).horizontalDistance() > 1) useStagedMove(BOUNCE_MOVE, "", target);
            }
            case 2 -> useStagedMove(FLY_MOVE, "", target);
            case 3 -> {
                hasPassedCheck = passed;
                useStagedMove(BEAM_MOVE, passed ? "" : AT_CENTRE, target);
            }
            default -> useStagedMove(hasPassedCheck ? BOUNCE_MOVE : DRAGON_RUSH_MOVE, "", target);
        }
        return false;
    }

    private void useStagedMove(int moveNumber, String destination, Fighter target) {
        fight.turns.startHelperMove(boss, moveNumber, destination, null, target);
        if (boss.action != null) boss.action.damageScale = 1;
    }

    @Override void cleanUp() { cleanUpStage(CHECK_PASSED_TAG, CHECK_FAILED_TAG, MegaFight.INVINCIBLE_TAG); }
}
