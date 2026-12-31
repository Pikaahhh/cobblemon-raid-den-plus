package dev.raiddenplus.ui;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class CardShape {
    public static final ResourceLocation TERA_BACKGROUND = RaidDenPlus.id("textures/gui/sv_raid/ui/card_wash.png");
    public static final int BACKGROUND_WIDTH = 320;
    public static final int BACKGROUND_HEIGHT = 186;

    private CardShape() {}

    public static int[] getCornerInsets(int height, int radius) {
        int[] insets = new int[Math.max(0, height)];
        radius = Math.max(0, Math.min(radius, height / 2));
        for (int y = 0; y < height; y++) {
            double distanceY = y + 0.5 - Math.clamp(y + 0.5, radius, height - radius);
            int x = 0;
            while (x < radius && (x + 0.5 - radius) * (x + 0.5 - radius) + distanceY * distanceY > radius * radius + 0.25) x++;
            insets[y] = x;
        }
        return insets;
    }

    public static float drawHeading(GuiGraphics graphics, Font font, String text, float x, float y, int colour, float scale) {
        return drawHeading(graphics, font, text, x, y, colour, scale, 0);
    }

    public static float drawHeading(GuiGraphics graphics, Font font, String text, float x, float y, int colour, float scale,
            int lessSpacing) {
        float startX = x;
        for (char letter : text.toCharArray()) {
            if (letter != ' ') {
                graphics.pose().pushPose();
                graphics.pose().translate(x, y, 0);
                graphics.pose().scale(scale, scale, 1f);
                graphics.drawString(font, Component.literal(String.valueOf(letter)).withStyle(ChatFormatting.BOLD), 0, 0, colour, true);
                graphics.pose().popPose();
            }
            x += (getLetterWidth(font, letter) - lessSpacing) * scale;
        }
        return x - startX;
    }

    public static int getHeadingWidth(Font font, String text) {
        return text.chars().map(letter -> getLetterWidth(font, (char) letter)).sum();
    }

    private static int getLetterWidth(Font font, char letter) {
        return font.width(String.valueOf(letter)) + (letter == ' ' ? 1 : 2);
    }
}
