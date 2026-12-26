package dev.raiddenplus.megafight;

import java.util.Set;

/** The moves a battle uses in two parts, and how long each part takes. */
final class BattleParts {
    static final Set<String> READIES = Set.of("focuspunch", "beakblast", "shelltrap");
    static final Set<String> STORES = Set.of("bide");
    static final Set<String> STRIKES = Set.of("futuresight", "doomdesire");
    static final Set<String> LINGERS = Set.of("wish", "yawn");
    static final double HOLD = 0.35;
    static final double SETTLE = 0.45;
    static final double ENDS = 0.25;
    static final double SOON = 0.15;
    static final double DOWN = 1;
    private static final double LEAST = 0.9;
    private static final double MOST = 2.7;

    private BattleParts() {
    }

    static boolean apart(String move) {
        return STRIKES.contains(move) || LINGERS.contains(move);
    }

    static double gathers(BattleMove m, ZaMoves.Move za) {
        if (m != null && m.gather() > 0) return Math.min(MOST, m.gather());
        return Math.max(LEAST,
                Math.min(MOST, m != null ? m.release() >= 0 ? m.release() : m.hit() - 0.3 : za != null ? za.chargeFrames() / 30.0 : LEAST));
    }

    static double down(BattleMove m) {
        return m == null ? DOWN : m.down();
    }

    static double lead(double gathers) {
        return Math.max(0, gathers - ENDS);
    }
}
