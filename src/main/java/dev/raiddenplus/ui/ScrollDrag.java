package dev.raiddenplus.ui;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Click and drag for the mod's scroll bars, one per scrolling list. */
public final class ScrollDrag {
    public static final float REACH = 2f;

    private final IntSupplier get;
    private final IntConsumer set;
    private final float reachLeft, reachRight;
    private boolean shown, held;
    private float x0, x1, top, bottom, thumb;
    private int span;
    private double grab;

    public ScrollDrag(IntSupplier get, IntConsumer set) {
        this(get, set, REACH, REACH);
    }

    public ScrollDrag(IntSupplier get, IntConsumer set, float reachLeft, float reachRight) {
        this.get = get;
        this.set = set;
        this.reachLeft = reachLeft;
        this.reachRight = reachRight;
    }

    public void hide() {
        shown = false;
    }

    public void bar(float x0, float x1, float top, float bottom, float thumb, int span) {
        this.x0 = x0;
        this.x1 = x1;
        this.top = top;
        this.bottom = bottom;
        this.thumb = thumb;
        this.span = span;
        shown = span > 0 && bottom - top > thumb;
    }

    public boolean held() {
        return held;
    }

    public boolean press(double mx, double my) {
        if (!shown || mx < x0 - reachLeft || mx >= x1 + reachRight || my < top || my >= bottom) return false;
        float at = top + (bottom - top - thumb) * Math.clamp(get.getAsInt(), 0, span) / (float) span;
        grab = my >= at && my < at + thumb ? my - at : thumb / 2.0;
        held = true;
        drag(my);
        return true;
    }

    public boolean drag(double my) {
        if (!held) return false;
        if (!shown) return true;
        double room = bottom - top - thumb;
        int value = (int) Math.clamp(Math.round((my - grab - top) / room * span), 0, span);
        if (value != get.getAsInt()) set.accept(value);
        return true;
    }

    public boolean release() {
        if (!held) return false;
        held = false;
        return true;
    }
}
