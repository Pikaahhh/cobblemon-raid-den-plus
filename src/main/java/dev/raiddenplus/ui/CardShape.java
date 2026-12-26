package dev.raiddenplus.ui;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The raid card's look, shared by the card screens and the talk box: the slate wash texture, the round corners' pixel curve and the spaced
 * bold heading. */
public final class CardShape {
    private CardShape() {
    }

    public static final ResourceLocation WASH = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash.png");
    public static final int WASH_W = 320;
    public static final int WASH_H = 186;

    public static int[] insets(int h, int radius) {
        int[] out = new int[Math.max(0, h)];
        radius = Math.max(0, Math.min(radius, h / 2));
        for (int y = 0; y < h; y++) {
            double yy = y + 0.5;
            double cy = Math.clamp(yy, radius, h - radius);
            int x = 0;
            while (x < radius) {
                double xx = x + 0.5;
                double cx = Math.max(xx, radius);
                if ((xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) <= radius * radius + 0.25) break;
                x++;
            }
            out[y] = x;
        }
        return out;
    }

    public static float heading(GuiGraphics graphics, Font font, String text, float x, float y, int colour, float scale) {
        return heading(graphics, font, text, x, y, colour, scale, 0);
    }

    public static float heading(GuiGraphics graphics, Font font, String text, float x, float y, int colour, float scale, int tighter) {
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
            x += (advance(font, c) - tighter) * scale;
        }
        return x - start;
    }

    public static int headingWidth(Font font, String text) {
        int w = 0;
        for (char c : text.toCharArray()) {
            w += advance(font, c);
        }
        return w;
    }

    private static int advance(Font font, char c) {
        return font.width(String.valueOf(c)) + (c == ' ' ? 0 : 1) + 1;
    }
}
