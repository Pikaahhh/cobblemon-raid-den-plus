package dev.raiddenplus.compat;

import net.minecraft.client.Minecraft;

// A clock that pauses when the game does or you'd miss half the scene
public final class SceneClock {
    private static long totalPaused;
    private static long pausedAt = -1;

    public static long nanos() {
        long now = System.nanoTime();
        if (Minecraft.getInstance().isPaused()) {
            if (pausedAt < 0) pausedAt = now;
            return pausedAt - totalPaused;
        }
        if (pausedAt >= 0) {
            totalPaused += now - pausedAt;
            pausedAt = -1;
        }
        return now - totalPaused;
    }

    public static double seconds() { return nanos() / 1e9; }
}
