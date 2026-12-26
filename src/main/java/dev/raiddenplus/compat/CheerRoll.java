package dev.raiddenplus.compat;

import java.util.Locale;

/** What a knocked out raider's cheer does in a Max raid, with Sword and Shield's odds. */
record CheerRoll(Kind kind, Stat stat) {
    static final int NOTHING = 20;
    static final int EACH = 16;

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

    static CheerRoll of(int percent, int stat) {
        Kind kind = percent < NOTHING ? Kind.NOTHING : Kind.values()[1 + (percent - NOTHING) / EACH];
        return new CheerRoll(kind, Stat.values()[stat]);
    }

    String asked() {
        return switch (kind) {
            case NOTHING -> "";
            case STAT -> "stat:" + stat.id + ":" + stat.stages;
            default -> kind.name().toLowerCase(Locale.ROOT);
        };
    }

    String effect() {
        return switch (kind) {
            case NOTHING -> "feeble";
            case STAT -> "stat_" + stat.id;
            default -> kind.name().toLowerCase(Locale.ROOT);
        };
    }
}
