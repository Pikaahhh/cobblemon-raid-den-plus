package dev.raiddenplus.megafight;

import org.jetbrains.annotations.Nullable;

import java.util.Set;

final class BattleParts {
    static final Set<String> READYING_MOVES = Set.of("focuspunch", "beakblast", "shelltrap");
    static final Set<String> STORING_MOVES = Set.of("bide");
    static final Set<String> DELAYED_STRIKES = Set.of("futuresight", "doomdesire");
    static final Set<String> DELAYED_EFFECTS = Set.of("wish", "yawn");
    static final double HOLD_SECONDS = 0.35;
    static final double SETTLE_SECONDS = 0.45;
    static final double FADE_IN_SECONDS = 0.15;
    static final double DEFAULT_STRIKE_TIME = 1;
    private static final double MIN_GATHER_TIME = 0.9;
    private static final double MAX_GATHER_TIME = 2.7;
    private static final double GATHER_END_TIME = 0.25;

    private BattleParts() {}

    static boolean hasSeparateParts(String move) {
        return DELAYED_STRIKES.contains(move) || DELAYED_EFFECTS.contains(move);
    }

    static double getGatherTime(@Nullable BattleMove move, @Nullable ZaMoves.Move zaMove) {
        if (move != null && move.gatherTime > 0) return Math.min(MAX_GATHER_TIME, move.gatherTime);
        double seconds;
        if (move == null) {
            seconds = zaMove == null ? MIN_GATHER_TIME : zaMove.chargeFrames / 30.0;
        } else if (move.releaseTime >= 0) {
            seconds = move.releaseTime;
        } else {
            seconds = move.hitTime - 0.3;
        }
        return Math.clamp(seconds, MIN_GATHER_TIME, MAX_GATHER_TIME);
    }

    static double getStrikeTime(@Nullable BattleMove move) {
        if (move == null) return DEFAULT_STRIKE_TIME;
        return move.strikeTime;
    }

    static double getLeadTime(double gatherTime) { return Math.max(0, gatherTime - GATHER_END_TIME); }
}
