package dev.raiddenplus.ui;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public final class ScrollDrag {
    // The bars are thin so clicking right next to them counts too
    public static final float CLICK_REACH = 2f;

    private final IntSupplier getScroll;
    private final IntConsumer setScroll;
    private final float reachLeft, reachRight;
    private boolean visible;
    private boolean dragging;
    private float x0;
    private float x1;
    private float top, bottom;
    private float thumbHeight;
    private int maxScroll;
    private double grabOffset;

    public ScrollDrag(IntSupplier getScroll, IntConsumer setScroll) {
        this(getScroll, setScroll, CLICK_REACH, CLICK_REACH);
    }

    public ScrollDrag(IntSupplier getScroll, IntConsumer setScroll, float reachLeft, float reachRight) {
        this.getScroll = getScroll;
        this.setScroll = setScroll;
        this.reachLeft = reachLeft;
        this.reachRight = reachRight;
    }

    public void hide() { visible = false; }

    public void setBar(float x0, float x1, float top, float bottom, float thumbHeight, int maxScroll) {
        this.x0 = x0;
        this.x1 = x1;
        this.top = top;
        this.bottom = bottom;
        this.thumbHeight = thumbHeight;
        this.maxScroll = maxScroll;
        visible = maxScroll > 0 && bottom - top > thumbHeight;
    }

    public boolean isDragging() { return dragging; }

    public boolean press(double mouseX, double mouseY) {
        if (!visible || mouseX < x0 - reachLeft || mouseX >= x1 + reachRight || mouseY < top || mouseY >= bottom) return false;
        float thumbTop = top + (bottom - top - thumbHeight) * Math.clamp(getScroll.getAsInt(), 0, maxScroll) / (float) maxScroll;
        if (mouseY >= thumbTop && mouseY < thumbTop + thumbHeight) grabOffset = mouseY - thumbTop;
        else grabOffset = thumbHeight / 2.0;
        dragging = true;
        return drag(mouseY);
    }

    public boolean drag(double mouseY) {
        if (!dragging || !visible) return dragging;
        double freeHeight = bottom - top - thumbHeight;
        int value = (int) Math.clamp(Math.round((mouseY - grabOffset - top) / freeHeight * maxScroll), 0, maxScroll);
        if (value != getScroll.getAsInt()) setScroll.accept(value);
        return true;
    }

    public boolean release() {
        boolean wasDragging = dragging;
        dragging = false;
        return wasDragging;
    }
}
