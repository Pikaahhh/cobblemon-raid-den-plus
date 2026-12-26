package dev.raiddenplus.megafight;

import net.minecraft.Util;

import java.util.HashMap;
import java.util.Map;

/** The boss's white hit flash: for FLASH_MS after a hit the boss is drawn with a white copy of its texture. */
public final class MegaFightFlash {
    static final long FLASH_MS = 60;
    static final long FLASH_BIG_MS = 110;
    private static final Map<Integer, Long> UNTIL = new HashMap<>();

    private MegaFightFlash() {
    }

    static void flash(int entity, boolean big) {
        UNTIL.merge(entity, Util.getMillis() + (big ? FLASH_BIG_MS : FLASH_MS), Math::max);
    }

    static void clear() {
        UNTIL.clear();
    }

    public static boolean flashing(int entity) {
        if (UNTIL.isEmpty()) return false;
        Long until = UNTIL.get(entity);
        if (until == null) return false;
        if (Util.getMillis() < until) return true;
        UNTIL.remove(entity);
        return false;
    }
}
