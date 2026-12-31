package dev.raiddenplus.compat;

import java.util.Locale;

// Same odds as Sword and Shield
record CheerRoll(Kind kind, Stat stat) {
    enum Kind {
        NOTHING, HEAL, STATUS, STAT, REFLECT, LIGHTSCREEN
    }

    enum Stat {
        ATTACK("atk", 2), DEFENCE("def", 2), SPATTACK("spa", 2), SPDEFENCE("spd", 2), SPEED("spe", 2), EVASION("evasion", 1),
        CRIT("crit", 1);

        final String id;
        final int stages;

        Stat(String id, int stages) {
            this.id = id;
            this.stages = stages;
        }
    }

    static CheerRoll fromRolls(int percent, int stat) {
        return new CheerRoll(Kind.values()[percent < 20 ? 0 : 1 + (percent - 20) / 16], Stat.values()[stat]);
    }

    String getShowdownCheer() {
        if (kind == Kind.NOTHING) return "";
        if (kind == Kind.STAT) return "stat:" + stat.id + ":" + stat.stages;
        return getKindName();
    }

    String getEffectName() {
        if (kind == Kind.NOTHING) return "feeble";
        if (kind == Kind.STAT) return "stat_" + stat.id;
        return getKindName();
    }

    private String getKindName() { return kind.name().toLowerCase(Locale.ROOT); }
}
