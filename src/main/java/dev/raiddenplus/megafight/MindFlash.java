package dev.raiddenplus.megafight;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** The white flash of Dazzling Gleam. */
final class MindFlash {
    private static final long SOFT_IN = 500;
    private static final float SOFT = 0.5f;
    private static final long WHOLE = 150;
    private static final long APART = 10000;
    private static long at = Long.MIN_VALUE / 2;
    private static long lasts;

    private MindFlash() {
    }

    static void start(int ticks) {
        long now = Util.getMillis();
        if (now - at < APART) return;
        at = now;
        lasts = ticks * 50L;
    }

    static void clear() {
        lasts = 0;
    }

    static float white(long age, long lasts, boolean soft) {
        if (age < 0 || age >= lasts) return 0;
        if (soft && age < SOFT_IN) return SOFT * age / SOFT_IN;
        long from = soft ? SOFT_IN : WHOLE;
        if (age < from) return 1;
        float left = 1 - (age - from) / (float) (lasts - from);
        return (soft ? SOFT : 1) * left * left * (3 - 2 * left);
    }

    static void draw(GuiGraphics graphics) {
        float white = white(Util.getMillis() - at, lasts, Minecraft.getInstance().options.hideLightningFlash().get());
        int alpha = Mth.clamp(Math.round(white * 255), 0, 255);
        if (alpha > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | 0xFFFFFF);
    }
}
