package dev.raiddenplus.megafight;

import net.minecraft.Util;

import java.util.HashMap;
import java.util.Map;

public final class MegaFightFlash {
    private static final long SHORT_FLASH_MS = 60;
    private static final long LONG_FLASH_MS = 110;
    private static final Map<Integer, Long> FLASH_UNTIL = new HashMap<>();

    static void flash(int entityId, boolean isBigHit) {
        FLASH_UNTIL.merge(entityId, Util.getMillis() + (isBigHit ? LONG_FLASH_MS : SHORT_FLASH_MS), Math::max);
    }

    static void clear() { FLASH_UNTIL.clear(); }

    public static boolean isFlashing(int entityId) {
        Long flashUntil = FLASH_UNTIL.get(entityId);
        if (flashUntil == null) return false;
        if (Util.getMillis() < flashUntil) return true;
        FLASH_UNTIL.remove(entityId);
        return false;
    }
}
