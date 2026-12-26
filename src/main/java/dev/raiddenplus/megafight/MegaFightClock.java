package dev.raiddenplus.megafight;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;

/** The clock the fight's effects run on, which stops while a solo fight is paused. */
final class MegaFightClock {
    private static long lost, since;
    private static boolean paused;

    private MegaFightClock() {
    }

    static long millis() {
        return (paused ? since : Util.getMillis()) - lost;
    }

    static boolean paused() {
        return paused;
    }

    static void pause(boolean on) {
        if (on == paused) return;
        paused = on;
        if (on) {
            since = Util.getMillis();
        } else {
            lost += Util.getMillis() - since;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) mc.level.tickRateManager().setFrozen(on);
    }
}
