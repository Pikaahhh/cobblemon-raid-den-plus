package dev.raiddenplus.config;

import java.util.Locale;

/** ZA Battle In Mega Raid: whether a Mega raid is fought as in Legends Z-A or as a regular battle. */
public enum MegaBattle {
    ENABLE, DISABLE, FORCE_ENABLE, FORCE_DISABLE;

    public static MegaBattle read(String text) {
        try {
            return valueOf(text.trim().replaceAll("[\\s-]+", "_").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public boolean on() {
        return this == ENABLE || this == FORCE_ENABLE;
    }

    public boolean forced() {
        return this == FORCE_ENABLE || this == FORCE_DISABLE;
    }

    public String written() {
        return name().toLowerCase(Locale.ROOT);
    }
}
