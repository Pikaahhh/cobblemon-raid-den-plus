package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.ui.ScrollDrag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

abstract class RaidListScreen extends RaidCardScreen {
    static final int TRACK_WIDTH = 2;
    private static final int MIN_THUMB_HEIGHT = 6;

    int scroll;
    final ScrollDrag listBar = new ScrollDrag(() -> scroll, value -> scroll = value);
    private final int listTop, listBottom;

    RaidListScreen(Component title, int listTop, int listBottom) {
        super(title);
        this.listTop = listTop;
        this.listBottom = listBottom;
    }

    abstract int getRowCount();

    int getMaxScroll() { return Math.max(0, getRowCount() * ROW_HEIGHT - (listBottom - listTop)); }

    void scrollBy(int pixels) {
        int oldScroll = scroll;
        scroll = Math.clamp(scroll + pixels, 0, getMaxScroll());
        if (scroll != oldScroll) playMoveSound();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) scrollBy(scrollY > 0 ? -ROW_HEIGHT : ROW_HEIGHT);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return button == InputConstants.MOUSE_BUTTON_LEFT && listBar.press(mouseX / designScale, mouseY / designScale)
                || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return listBar.drag(mouseY / designScale) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return button == InputConstants.MOUSE_BUTTON_LEFT && listBar.release() || super.mouseReleased(mouseX, mouseY, button);
    }

    void drawScrollBar(GuiGraphics graphics, int x) {
        listBar.hide();
        int maxScroll = getMaxScroll();
        if (maxScroll == 0) return;
        int viewHeight = listBottom - listTop;
        int thumbHeight = Math.max(MIN_THUMB_HEIGHT, Math.round(viewHeight * viewHeight / (float) (getRowCount() * ROW_HEIGHT)));
        int thumbY = listTop + Math.round((viewHeight - thumbHeight) * scroll / (float) maxScroll);
        graphics.fill(x, listTop, x + TRACK_WIDTH, listBottom, look.scrollTrackColour());
        graphics.fill(x, thumbY, x + TRACK_WIDTH, thumbY + thumbHeight, look.textColour());
        listBar.setBar(cardX + x, cardX + x + TRACK_WIDTH, cardY + listTop, cardY + listBottom, thumbHeight, maxScroll);
    }
}
