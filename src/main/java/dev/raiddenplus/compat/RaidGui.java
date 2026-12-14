package dev.raiddenplus.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Tinted GUI blits: GuiGraphics.blit with an ARGB colour set as the shader colour, and blending on, which the plain blit lacks. */
public final class RaidGui {
    private RaidGui() {}

    /** Draws the w x h region at (u, v) unscaled. */
    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int texW, int texH, int argb) {
        blit(g, texture, x, y, u, v, w, h, w, h, texW, texH, argb);
    }

    /** Draws the uw x vh region at (u, v) stretched to w x h. */
    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, float u, float v, int w, int h, int uw, int vh, int texW, int texH,
                            int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        g.blit(texture, x, y, w, h, u, v, uw, vh, texW, texH);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }
}
