package dev.raiddenplus.ui;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The raid card's look, shared by the card screens (screen.RaidCardScreen) and the talk box (dialogue.TalkScreen): the slate wash
 * texture, the round corners' pixel curve and the spaced bold heading.
 */
public final class CardShape {
    private CardShape() {}

    /** The slate wash: a dark-to-light fade down the card with a soft diagonal streak, WASH_W x WASH_H. */
    public static final ResourceLocation WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash.png");
    public static final int WASH_W = 320, WASH_H = 186;

    /** Round corners for a shape h rows tall and at least 2 * radius wide (the radius shrinks to fit a shorter one): for each row,
     *  the first pixel whose centre is inside the quarter circle. The row's last pixel is the same distance in from the right. */
    public static int[] insets(int h, int radius) {
        int[] out = new int[Math.max(0, h)];
        radius = Math.max(0, Math.min(radius, h / 2));   // a shape shorter than both corners (an empty answers panel) gets smaller ones
        for (int y = 0; y < h; y++) {
            double yy = y + 0.5, cy = Math.clamp(yy, radius, h - radius);
            int x = 0;
            while (x < radius) {
                double xx = x + 0.5, cx = Math.max(xx, radius);
                if ((xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) <= radius * radius + 0.25) break;
                x++;
            }
            out[y] = x;
        }
        return out;
    }

    /** A spaced bold heading (each letter bold and one font pixel apart, spaces not made bold) with its shadow, at scale. Returns its
     *  width. */
    public static float heading(GuiGraphics graphics, Font font, String text, float x, float y, int colour, float scale) {
        float start = x;
        for (char c : text.toCharArray()) {
            String letter = String.valueOf(c);
            if (c != ' ') {
                graphics.pose().pushPose();
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(scale, scale, 1f);
                graphics.drawString(font, Component.literal(letter).withStyle(ChatFormatting.BOLD), 0, 0, colour, true);
                graphics.pose().popPose();
            }
            x += advance(font, c) * scale;
        }
        return x - start;
    }

    /** A heading's width at 1:1, without drawing it. */
    public static int headingWidth(Font font, String text) {
        int w = 0;
        for (char c : text.toCharArray()) w += advance(font, c);
        return w;
    }

    private static int advance(Font font, char c) {
        return font.width(String.valueOf(c)) + (c == ' ' ? 0 : 1) + 1;
    }
}
