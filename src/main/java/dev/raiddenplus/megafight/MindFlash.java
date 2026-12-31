package dev.raiddenplus.megafight;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

final class MindFlash {
    private static final long SOFT_FADE_IN_MS = 500;
    private static final long FULL_WHITE_MS = 150;
    private static final long MIN_GAP_MS = 10000;
    private static final float SOFT_STRENGTH = 0.5f;
    private static long startedAt = Long.MIN_VALUE / 2;
    private static long durationMs;

    private MindFlash() {}

    static void start(int ticks) {
        long now = Util.getMillis();
        if (now - startedAt < MIN_GAP_MS) return;
        startedAt = now;
        durationMs = ticks * 50L;
    }

    static void clear() { durationMs = 0; }

    // If lightning flashes are turned off it fades in and only goes half white
    static float getWhiteness(long elapsed, long duration, boolean isSoft) {
        if (elapsed < 0 || elapsed >= duration) return 0;
        if (isSoft && elapsed < SOFT_FADE_IN_MS) return SOFT_STRENGTH * elapsed / SOFT_FADE_IN_MS;
        long fadeStart = isSoft ? SOFT_FADE_IN_MS : FULL_WHITE_MS;
        if (elapsed < fadeStart) return 1;
        float remaining = 1 - (elapsed - fadeStart) / (float) (duration - fadeStart);
        return (isSoft ? SOFT_STRENGTH : 1) * remaining * remaining * (3 - 2 * remaining);
    }

    static void draw(GuiGraphics graphics) {
        float whiteness = getWhiteness(Util.getMillis() - startedAt, durationMs,
                Minecraft.getInstance().options.hideLightningFlash().get());
        int alpha = Mth.clamp(Math.round(whiteness * 255), 0, 255);
        if (alpha > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | 0xFFFFFF);
    }
}
