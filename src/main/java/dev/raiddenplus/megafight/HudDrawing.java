package dev.raiddenplus.megafight;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

final class HudDrawing {
    private HudDrawing() {}

    static ResourceLocation getTexture(String name) {
        return RaidDenPlus.id("textures/gui/megafight/" + name + ".png");
    }

    static ResourceLocation getCobblemonTexture(String name) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "textures/gui/battle/" + name + ".png");
    }

    static MutableComponent formatSeconds(float secondsLeft) {
        return Component.literal(String.valueOf((int) Math.ceil(secondsLeft)));
    }

    static void drawText(GuiGraphics graphics, Font font, Component text, float x, float y, float scale, int offsetX, int colour,
            boolean shadow) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1f);
        graphics.drawString(font, text, offsetX, 0, colour, shadow);
        pose.popPose();
    }

    static void drawGlowingText(GuiGraphics graphics, Font font, Component text, float x, float y, int colour, int glowColour) {
        float[] alphas = {0.45f, 0.24f, 0.10f};
        for (int ring = 0; ring < alphas.length; ring++) {
            float distance = 0.5f * (ring + 1);
            for (int step = 0; step < 8; step++) {
                double angle = Math.PI / 4 * step;
                drawText(graphics, font, text, x + (float) Math.cos(angle) * distance, y + (float) Math.sin(angle) * distance, 1, 0,
                        Math.round(alphas[ring] * 255) << 24 | glowColour, false);
            }
        }
        drawText(graphics, font, text, x, y, 1, 0, colour, true);
    }

    static void drawGlow(GuiGraphics graphics, ResourceLocation texture, float x, float y, float width, float height,
            int regionWidth, int textureHeight, int textureWidth, int glowColour, float[] alphas) {
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        for (int ring = 0; ring < alphas.length; ring++) {
            float spread = ring + 1;
            graphics.setColor((glowColour >> 16 & 255) / 255f, (glowColour >> 8 & 255) / 255f, (glowColour & 255) / 255f, alphas[ring]);
            drawTexture(graphics, texture, x - spread, y - spread, width + 2 * spread, height + 2 * spread, 0, regionWidth, textureHeight,
                    textureWidth);
        }
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
    }

    // Bar textures have the empty bar at the top and the fills under it, this draws part of one of them.
    // Each row starts 1px further right than the one below it so the end of a fill slants like the bar does
    static void drawBar(GuiGraphics graphics, ResourceLocation texture, int strip, int stripCount, int x, int y, int width, int height,
            float from, float to) {
        int start = Math.round(width * from), end = Math.round(width * to);
        if (end <= start) return;
        RenderSystem.enableBlend();
        for (int row = 0; row < height; row++) {
            int slant = height - 1 - row;
            graphics.blit(texture, x + slant + start, y + row, slant + start, height * strip + row, end - start, 1,
                    width + height - 1, height * stripCount);
        }
    }

    // The game's own blit can't draw in between pixels
    static void drawTexture(GuiGraphics graphics, ResourceLocation texture, float x, float y, float width, float height, int u,
            int regionWidth, int textureHeight, int textureWidth) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(width / regionWidth, height / textureHeight, 1f);
        graphics.blit(texture, 0, 0, regionWidth, textureHeight, u, 0, regionWidth, textureHeight, textureWidth, textureHeight);
        pose.popPose();
    }
}
