package dev.raiddenplus.megafight;

import java.util.HashMap;
import java.util.Map;

public final class HitStop {
    private record HeldFrame(long until, float heldPartial) {}

    private static final Map<Integer, HeldFrame> FROZEN = new HashMap<>();
    private static long now;

    static void freeze(int entityId, int ticks) {
        HeldFrame held = FROZEN.get(entityId);
        FROZEN.put(entityId, new HeldFrame(now + ticks, held == null ? Float.NaN : held.heldPartial));
    }

    static void tick() {
        now++;
        FROZEN.values().removeIf(held -> held.until <= now);
    }

    static void clear() { FROZEN.clear(); }
    public static boolean isFrozen(int entityId) { return FROZEN.containsKey(entityId); }

    public static float getPartial(int entityId, float partial) {
        HeldFrame held = FROZEN.get(entityId);
        if (held == null) return partial;
        if (!Float.isNaN(held.heldPartial)) return held.heldPartial;
        FROZEN.put(entityId, new HeldFrame(held.until, partial));
        return partial;
    }
}
