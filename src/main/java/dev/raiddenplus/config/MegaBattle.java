package dev.raiddenplus.config;

import java.util.Locale;

public enum MegaBattle {
    ENABLE, DISABLE, FORCE_ENABLE, FORCE_DISABLE;

    public static MegaBattle read(String text) {
        try {
            return valueOf(text.trim().replaceAll("[\\s-]+", "_").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public boolean isOn() { return this == ENABLE || this == FORCE_ENABLE; }
    public boolean isForced() { return this == FORCE_ENABLE || this == FORCE_DISABLE; }
    public String toConfigText() { return name().toLowerCase(Locale.ROOT); }
}
