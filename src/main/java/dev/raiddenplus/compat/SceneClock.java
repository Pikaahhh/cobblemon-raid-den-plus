package dev.raiddenplus.compat;

import net.minecraft.client.Minecraft;

/** The clock the raid's scenes, intro, cheer shot and action shots run on. */
public final class SceneClock {
    private static long pausedFor;
    private static long pausedAt = -1;

    private SceneClock() {
    }

    public static long nanos() {
        long now = System.nanoTime();
        if (Minecraft.getInstance().isPaused()) {
            if (pausedAt < 0) pausedAt = now;
            return pausedAt - pausedFor;
        }
        if (pausedAt >= 0) {
            pausedFor += now - pausedAt;
            pausedAt = -1;
        }
        return now - pausedFor;
    }

    public static double seconds() {
        return nanos() / 1e9;
    }
}
