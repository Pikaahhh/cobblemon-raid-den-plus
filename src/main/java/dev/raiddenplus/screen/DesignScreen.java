package dev.raiddenplus.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.raiddenplus.ui.ScrollDrag;
import dev.raiddenplus.ui.UiColours;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Shared drawing for the raid screens (RaidCardScreen for the lobby and rewards, maps.DenCard): a 427x240 design box at the largest
 * whole scale the window holds (fit), the palette, and three-quarter "small" text. Click areas are collected while drawing (Spot). The
 * screens sound like the games' menus: open, a tick when the cursor moves, pick and back. Scroll bars made with scrollDrag
 * can be dragged (ScrollDrag): a left press on one goes to it before any Spot, and it keeps the drags and the release until the button
 * is let go.
 *
 * <p>Subclasses draw in design pixels in draw(graphics, mx, my, partialTick); render scales the pose by fit around it.
 */
public abstract class DesignScreen extends Screen {
    static final int DESIGN_W = 427, DESIGN_H = 240;
    /** The width the layout needs (one less than the box: a 16:9 window fills it). */
    private static final int NEEDED_W = 426;
    static final int DIM = 0xFF000000 | UiColours.DIM;
    static final String STAR = "★";

    /** Cobblemon's own interface sounds. */
    static final SoundEvent OPEN = cobblemonSound("item.pokedex.open"), MOVE = cobblemonSound("item.pokedex.click_short"),
            PICK = cobblemonSound("gui.click"), BACK = cobblemonSound("item.pokedex.close");

    /** A click area; quiet ones make their own sound instead of the pick. */
    record Spot(float x, float y, float w, float h, Runnable action, boolean quiet) {
        Spot(float x, float y, float w, float h, Runnable action) {
            this(x, y, w, h, action, false);
        }

        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    final List<Spot> spots = new ArrayList<>();
    private final List<ScrollDrag> bars = new ArrayList<>();
    float fit = 1f, small = 0.75f;
    int designW = DESIGN_W, designH = DESIGN_H;

    DesignScreen(Component title) {
        super(title);
    }

    /** A draggable scroll bar over the scroll get and set; the screen tells it where it drew the bar each frame (ScrollDrag.bar). */
    ScrollDrag scrollDrag(IntSupplier get, IntConsumer set) {
        return scrollDrag(get, set, ScrollDrag.REACH, ScrollDrag.REACH);
    }

    /** The same, taking presses only reachLeft and reachRight pixels beside the drawn bar (where rows come closer than REACH). */
    ScrollDrag scrollDrag(IntSupplier get, IntConsumer set, float reachLeft, float reachRight) {
        ScrollDrag bar = new ScrollDrag(get, set, reachLeft, reachRight);
        bars.add(bar);
        return bar;
    }

    @Override
    protected void init() {
        Window window = minecraft.getWindow();
        fit = fit(width, height, (int) window.getGuiScale(), window.getWidth(), window.getHeight());
        designW = Math.round(width / fit);
        designH = Math.round(height / fit);
    }

    /** The largest whole number of window pixels per design pixel at which the box fits, returned in GUI pixels. Also sets small: one
     *  window pixel less than a design pixel per font pixel, so three quarters at 4 window pixels a design pixel. */
    private float fit(int width, int height, int guiScale, int windowWidth, int windowHeight) {
        for (int scale = windowWidth / NEEDED_W; scale >= 1; scale--) {
            if (windowWidth / scale >= NEEDED_W && windowHeight / scale >= DESIGN_H) {
                small = scale >= 2 ? (scale - 1) / (float) scale : 1f;
                return scale / (float) guiScale;
            }
        }
        small = 0.75f;
        return Math.min(width / (float) DESIGN_W, height / (float) DESIGN_H);
    }

    int left() {
        return (designW - DESIGN_W) / 2;
    }

    int top() {
        return Math.max(0, (designH - DESIGN_H) / 2);
    }

    /** A card screen: a smaller card over the game, no blur, dimming or wash outside it (the raid lobby and rewards). */
    boolean card() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (card()) return;   // a card screen draws its own background inside the card
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        spots.clear();
        for (ScrollDrag bar : bars) bar.hide();
        int mx = (int) Math.floor(mouseX / fit), my = (int) Math.floor(mouseY / fit);
        graphics.pose().pushPose();
        graphics.pose().scale(fit, fit, 1f);
        draw(graphics, mx, my, partialTick);
        graphics.pose().popPose();
    }

    /** Draws the screen in design pixels (mx, my too), adding a Spot for everything clickable. */
    abstract void draw(GuiGraphics graphics, int mx, int my, float partialTick);

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(mouseX, mouseY, button);
        double mx = mouseX / fit, my = mouseY / fit;
        for (ScrollDrag bar : bars) if (bar.press(mx, my)) return true;
        for (Spot spot : List.copyOf(spots)) {
            if (!spot.over(mx, my)) continue;
            if (!spot.quiet()) click();
            spot.action().run();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        for (ScrollDrag bar : bars) if (bar.drag(mouseY / fit)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean held = false;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) for (ScrollDrag bar : bars) held |= bar.release();
        return held || super.mouseReleased(mouseX, mouseY, button);
    }

    private static SoundEvent cobblemonSound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", name));
    }

    /** Something chosen. */
    void click() {
        sound(PICK);
    }

    /** The cursor moved to another row or tab. */
    void move() {
        sound(MOVE);
    }

    /** Leaving a screen. */
    void back() {
        sound(BACK);
    }

    void sound(SoundEvent event) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, 1f));
    }

    static boolean over(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static void fill(GuiGraphics graphics, float x0, float y0, float x1, float y1, int colour) {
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

    /** A box with its corners stepped in: steps[r] pixels on row r from the top and bottom (2, 1 rounds a little more than 1). */
    public static void box(GuiGraphics graphics, int x0, int y0, int x1, int y1, int colour, int... steps) {
        int n = steps.length;
        for (int r = 0; r < n; r++) {
            fill(graphics, x0 + steps[r], y0 + r, x1 - steps[r], y0 + r + 1, colour);
            fill(graphics, x0 + steps[r], y1 - 1 - r, x1 - steps[r], y1 - r, colour);
        }
        fill(graphics, x0, y0 + n, x1, y1 - n, colour);
    }

    /** Hand-placed pixels: each # is a px by px square. */
    public static void sprite(GuiGraphics graphics, String[] rows, float x, float y, float px, int colour) {
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                if (rows[r].charAt(c) == '#') fill(graphics, x + c * px, y + r * px, x + (c + 1) * px, y + (r + 1) * px, colour);
            }
        }
    }

    void text(GuiGraphics graphics, Component text, float x, float y, int colour, boolean shadow, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1f);
        graphics.drawString(font, text, 0, 0, colour, shadow);
        graphics.pose().popPose();
    }

    float width(Component text, float scale) {
        return font.width(text) * scale;
    }

    /** Text and the scale to draw it at (shrink). */
    record Fitted(Component text, float scale) {
    }

    /** The smallest shrink() goes for a name, as a share of its normal scale. */
    static final float MIN_SHRINK = 0.6f;

    /**
     * A name that fits room: at scale when it fits, otherwise at just the scale that fits, down to MIN_SHRINK of scale. A name that
     * doesn't fit even at MIN_SHRINK is cut with an ellipsis at that size. Draw it with capsTop(middle, fitted.scale()) to keep it
     * centred on its line.
     */
    Fitted shrink(Component text, float room, float scale) {
        float w = font.width(text);
        if (w * scale <= room || w <= 0) return new Fitted(text, scale);
        float need = room / w, min = scale * MIN_SHRINK;
        if (need >= min) return new Fitted(text, need);
        String cut = font.plainSubstrByWidth(text.getString(), (int) Math.max(0, room / min - font.width("…")));
        return new Fitted(Component.literal(cut + "…"), min);
    }

    /** Where text at this scale sits so its capitals (7 font pixels) are centred on a line. */
    static float capsTop(float middle, float scale) {
        return middle - 3.5f * scale;
    }
}
