package dev.raiddenplus.megafight;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;

final class MegaFightClock {
    private static long pausedMillis;
    private static long pausedAt;
    private static boolean isPaused;

    private MegaFightClock() {}

    static long getMillis() { return (isPaused ? pausedAt : Util.getMillis()) - pausedMillis; }
    static boolean isPaused() { return isPaused; }

    static void setPaused(boolean shouldPause) {
        if (shouldPause == isPaused) return;
        isPaused = shouldPause;
        if (shouldPause) pausedAt = Util.getMillis();
        else pausedMillis += Util.getMillis() - pausedAt;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) mc.level.tickRateManager().setFrozen(shouldPause);
    }
}
