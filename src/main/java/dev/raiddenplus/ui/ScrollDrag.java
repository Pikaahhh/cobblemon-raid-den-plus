package dev.raiddenplus.ui;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Click and drag for the mod's scroll bars, one per scrolling list. Each frame the screen says where it drew the bar (bar, in the
 * pixels it draws and reads the mouse in; hide when there is none) and passes on the left button's press, drags and release before its
 * own handling. A press on the thumb grabs it where it was pressed; a press elsewhere on the track first jumps the thumb's middle
 * there. Until the button is released the list follows the mouse 1:1, even off the bar, clamped to its ends. Only a press that starts
 * on the bar does anything, so the screen's other drags, the wheel and the keys are untouched. The bars are 1 to 3 pixels wide, so a
 * press within reach pixels either side also counts (REACH unless a row or panel edge is closer). It draws nothing itself.
 */
public final class ScrollDrag {
    /** Pixels either side of the drawn bar that still take the press. */
    public static final float REACH = 2f;

    private final IntSupplier get;
    private final IntConsumer set;
    private final float reachLeft, reachRight;
    private boolean shown, held;
    private float x0, x1, top, bottom, thumb;
    private int span;
    private double grab;

    /** get and set: the list's scroll, in whatever steps it counts (rows or pixels). */
    public ScrollDrag(IntSupplier get, IntConsumer set) {
        this(get, set, REACH, REACH);
    }

    public ScrollDrag(IntSupplier get, IntConsumer set, float reachLeft, float reachRight) {
        this.get = get;
        this.set = set;
        this.reachLeft = reachLeft;
        this.reachRight = reachRight;
    }

    /** No bar this frame (nothing to scroll, or the list isn't up). */
    public void hide() {
        shown = false;
    }

    /**
     * The bar as drawn this frame: x0 to x1 its drawn width, top to bottom the track the thumb moves along, thumb the thumb's length,
     * and span the scroll at which the thumb sits at the bottom (the divisor the drawing uses, normally the most it scrolls).
     */
    public void bar(float x0, float x1, float top, float bottom, float thumb, int span) {
        this.x0 = x0;
        this.x1 = x1;
        this.top = top;
        this.bottom = bottom;
        this.thumb = thumb;
        this.span = span;
        shown = span > 0 && bottom - top > thumb;
    }

    /** Whether the thumb is held (the screen may skip hovers and picks under the mouse meanwhile). */
    public boolean held() {
        return held;
    }

    /** The left button pressed at (mx, my): true when it was on the bar, which then holds the thumb (and jumps it there). */
    public boolean press(double mx, double my) {
        if (!shown || mx < x0 - reachLeft || mx >= x1 + reachRight || my < top || my >= bottom) return false;
        float at = top + (bottom - top - thumb) * Math.clamp(get.getAsInt(), 0, span) / (float) span;
        grab = my >= at && my < at + thumb ? my - at : thumb / 2.0;
        held = true;
        drag(my);
        return true;
    }

    /** The mouse moved to height my with the button down: true while the thumb is held (the list follows it). */
    public boolean drag(double my) {
        if (!held) return false;
        if (!shown) return true;
        double room = bottom - top - thumb;
        int value = (int) Math.clamp(Math.round((my - grab - top) / room * span), 0, span);
        if (value != get.getAsInt()) set.accept(value);
        return true;
    }

    /** The button let go: true when it was holding the thumb. */
    public boolean release() {
        if (!held) return false;
        held = false;
        return true;
    }
}
