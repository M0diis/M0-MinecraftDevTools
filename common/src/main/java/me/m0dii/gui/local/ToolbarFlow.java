package me.m0dii.gui.local;

import net.minecraft.client.gui.components.AbstractWidget;

/**
 * Lays toolbar widgets out left to right and starts a new row when the next one would not fit, so that a toolbar never
 * runs off the screen on a small window.
 */
public final class ToolbarFlow {
    private final int left;
    private final int right;
    private final int rowHeight;
    private final int gap;
    private final int widgetHeight;
    private int x;
    private int y;

    public ToolbarFlow(int left, int right, int top, int widgetHeight, int gap) {
        this.left = left;
        this.right = right;
        this.y = top;
        this.x = left;
        this.widgetHeight = widgetHeight;
        this.gap = gap;
        this.rowHeight = widgetHeight + gap;
    }

    /** Puts the widget in the next free place, wrapping to a new row if needed. Returns it for chaining. */
    public <T extends AbstractWidget> T place(T widget, int width) {
        int w = Math.min(width, right - left);
        if (x > left && x + w > right) {
            x = left;
            y += rowHeight;
        }
        widget.setX(x);
        widget.setY(y);
        widget.setWidth(w);
        widget.setHeight(widgetHeight);
        x += w + gap;
        return widget;
    }

    /** The first free y below everything placed so far. */
    public int bottom() {
        return y + widgetHeight;
    }
}
