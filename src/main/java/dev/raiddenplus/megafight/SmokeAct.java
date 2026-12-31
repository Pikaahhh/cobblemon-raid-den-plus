package dev.raiddenplus.megafight;

final class SmokeAct extends GuardAct {
    static final int BREATHE = 1;
    static final int STAY = 2;
    static final int CLEAR = 3;
    static final int BREATHE_TICKS = 16;
    static final int STAY_TICKS = 320;
    static final int CLEAR_TICKS = 30;
    static final double SPREAD_SPEED = 0.9;

    SmokeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        playChargeSound(move);
        playPose("smokescreen", MegaActs.FIRED, 20, BREATHE_TICKS);
        beginPhaseHere(BREATHE, BREATHE_TICKS);
    }

    private void beginPhaseHere(int newPhase, int ticks) {
        beginPhase(newPhase, onFloor(bossPos()), getFacing(), fight.wallRadius, ticks, 0, SPREAD_SPEED);
    }

    @Override boolean hidesBoss() { return phase == STAY; }

    @Override
    boolean step() {
        if (phase == BREATHE && phaseTicks >= BREATHE_TICKS) {
            logMove(move);
            playReleaseSound(move);
            playStrikePose("smokescreen", MegaFightAnims.RELEASE_SPECIAL);
            beginPhaseHere(STAY, STAY_TICKS);
        } else if (phase == STAY && phaseTicks >= STAY_TICKS) beginPhaseHere(CLEAR, CLEAR_TICKS);
        return phase == CLEAR && phaseTicks >= CLEAR_TICKS && finish();
    }
}
