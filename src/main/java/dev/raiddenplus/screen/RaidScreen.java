package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.List;

public abstract class RaidScreen extends Screen {
    private static final SoundEvent MOVE_SOUND = getCobblemonSound("item.pokedex.click_short");
    private static final SoundEvent PICK_SOUND = getCobblemonSound("gui.click");
    private static final SoundEvent BACK_SOUND = getCobblemonSound("item.pokedex.close");

    record ClickSpot(float x, float y, float width, float height, Runnable action, boolean quiet) {}

    final List<ClickSpot> clickSpots = new ArrayList<>();
    float designScale = 1f;

    RaidScreen(Component title) { super(title); }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(mouseX, mouseY, button);
        for (ClickSpot spot : List.copyOf(clickSpots)) {
            if (!isOver(mouseX / designScale, mouseY / designScale, spot.x, spot.y, spot.width, spot.height)) continue;
            if (!spot.quiet) playClickSound();
            spot.action.run();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    static SoundEvent getCobblemonSound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", name));
    }

    void playClickSound() { playSound(PICK_SOUND); }
    void playMoveSound() { playSound(MOVE_SOUND); }
    void playBackSound() { playSound(BACK_SOUND); }

    void playSound(SoundEvent event) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, 1f));
    }

    static boolean isOver(double mouseX, double mouseY, float x, float y, float areaWidth, float areaHeight) {
        return mouseX >= x && mouseX < x + areaWidth && mouseY >= y && mouseY < y + areaHeight;
    }

    private static void fill(GuiGraphics graphics, float x0, float y0, float x1, float y1, int colour) {
        if (x1 <= x0 || y1 <= y0) return;
        if (x0 == (int) x0 && y0 == (int) y0 && x1 == (int) x1 && y1 == (int) y1) {
            graphics.fill((int) x0, (int) y0, (int) x1, (int) y1, colour);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x0, y0, 0);
        graphics.pose().scale((x1 - x0) / 64f, (y1 - y0) / 64f, 1f);
        graphics.fill(0, 0, 64, 64, colour);
        graphics.pose().popPose();
    }

    public static void drawBox(GuiGraphics graphics, int x0, int y0, int x1, int y1, int colour, int... cornerInsets) {
        int cornerRows = cornerInsets.length;
        for (int row = 0; row < cornerRows; row++) {
            fill(graphics, x0 + cornerInsets[row], y0 + row, x1 - cornerInsets[row], y0 + row + 1, colour);
            fill(graphics, x0 + cornerInsets[row], y1 - 1 - row, x1 - cornerInsets[row], y1 - row, colour);
        }
        fill(graphics, x0, y0 + cornerRows, x1, y1 - cornerRows, colour);
    }

    public static void drawPixels(GuiGraphics graphics, String[] rows, float x, float y, float pixelSize, int colour) {
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < rows[row].length(); column++) {
                if (rows[row].charAt(column) == '#') {
                    fill(graphics, x + column * pixelSize, y + row * pixelSize, x + (column + 1) * pixelSize,
                            y + (row + 1) * pixelSize, colour);
                }
            }
        }
    }

    void drawText(GuiGraphics graphics, Component text, float x, float y, int colour, boolean shadow, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1f);
        graphics.drawString(font, text, 0, 0, colour, shadow);
        graphics.pose().popPose();
    }
}
