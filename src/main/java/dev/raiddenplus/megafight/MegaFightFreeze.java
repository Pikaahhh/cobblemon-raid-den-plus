package dev.raiddenplus.megafight;

import java.util.HashMap;
import java.util.Map;

/** The client's hit-stop: a super-effective hit freezes the hitter and the one hit for a few ticks. */
public final class MegaFightFreeze {
    private record Held(long until, float partial) {
    }

    private static final Map<Integer, Held> FROZEN = new HashMap<>();
    private static long now;

    private MegaFightFreeze() {
    }

    static void freeze(int entity, int ticks) {
        Held held = FROZEN.get(entity);
        FROZEN.put(entity, new Held(now + ticks, held == null ? Float.NaN : held.partial));
    }

    static void tick() {
        now++;
        FROZEN.values().removeIf(h -> h.until <= now);
    }

    static void clear() {
        FROZEN.clear();
    }

    public static boolean frozen(int entity) {
        return !FROZEN.isEmpty() && FROZEN.containsKey(entity);
    }

    public static float partial(int entity, float partial) {
        Held held = FROZEN.get(entity);
        if (held == null) return partial;
        if (Float.isNaN(held.partial)) {
            FROZEN.put(entity, new Held(held.until, partial));
            return partial;
        }
        return held.partial;
    }
}
