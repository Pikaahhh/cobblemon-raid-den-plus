package dev.raiddenplus.compat;

import net.minecraft.client.Minecraft;

/**
 * The clock the raid's scenes, intro, cheer shot and action shots run on: System.nanoTime without the time the game spent paused
 * (singleplayer's pause screen), so a scene holds with the paused music and server instead of running on underneath. In
 * multiplayer the game never pauses and this is plain nanoTime. SvRaidFxClient ticks it, so a pause is noticed even when nothing
 * reads the clock meanwhile.
 */
public final class SceneClock {
    private static long pausedFor, pausedAt = -1;

    private SceneClock() {
    }

    /** Nanoseconds, like System.nanoTime, less every pause so far. */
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

    /** nanos() in seconds. */
    public static double seconds() {
        return nanos() / 1e9;
    }
}
