package me.m0dii.gui.local;

import net.minecraft.client.Minecraft;

/**
 * Click-and-hold dragging for a hand-drawn scrollbar. The screen calls {@link #press} when the bar is clicked and
 * {@link #drag} while rendering; the mouse is polled, so the screen needs no drag or release forwarding.
 */
public final class ScrollbarDrag {
    /**
     * The left button's state, kept by {@code MouseMixin}: MouseHandler#isLeftPressed only updates while no screen
     * is open (26.x), so it cannot tell a drag from a release inside a GUI.
     */
    private static volatile boolean leftDown;

    public static void onMouseButton(int button, int action) {
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            leftDown = action != com.mojang.blaze3d.platform.InputConstants.RELEASE;
        }
    }

    public static boolean leftDown() {
        return leftDown;
    }

    /** Thumb colour: lighter while the pointer is over the thumb (a little slack either side) or it is being dragged. */
    public static int thumbColor(boolean dragging, int x, int y, int w, int h) {
        if (!dragging) {
            Minecraft mc = Minecraft.getInstance();
            double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth()
                    / Math.max(1, mc.getWindow().getScreenWidth());
            double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight()
                    / Math.max(1, mc.getWindow().getScreenHeight());
            dragging = mx >= x - 3 && mx < x + w + 3 && my >= y && my < y + h;
        }
        return dragging ? me.m0dii.gui.theme.Theme.TEXT_DIM : me.m0dii.gui.theme.Theme.BORDER_STRONG;
    }

    /** The pointer's Y in GUI coordinates, for drags that are not scrollbars (splitters). */
    public static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight());
    }

    private boolean active;
    private int grab;

    public boolean active() {
        return this.active;
    }

    /** Starts a drag: grabbing the thumb keeps the offset, clicking the track centres the thumb on the pointer. */
    public void press(double mouseY, int thumbTop, int thumbH) {
        this.active = true;
        this.grab = mouseY >= thumbTop && mouseY <= thumbTop + thumbH ? (int) mouseY - thumbTop : thumbH / 2;
    }

    /** The scroll position for the pointer while dragging; {@code current} when not dragging or the button is up. */
    public int drag(int trackTop, int trackH, int thumbH, int maxScroll, int current) {
        if (!this.active) {
            return current;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!leftDown) {
            this.active = false;
            return current;
        }
        double mouseY = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight()
                / Math.max(1, mc.getWindow().getScreenHeight());
        int room = Math.max(1, trackH - thumbH);
        return Math.clamp((int) Math.round((mouseY - this.grab - trackTop) / room * maxScroll), 0, Math.max(0, maxScroll));
    }

    /** Scroll position for a press at {@code mouseY}, as {@link #press} followed by one {@link #drag} step. */
    public int pressAndScroll(double mouseY, int trackTop, int trackH, int thumbH, int thumbTop, int maxScroll) {
        press(mouseY, thumbTop, thumbH);
        int room = Math.max(1, trackH - thumbH);
        return Math.clamp((int) Math.round((mouseY - this.grab - trackTop) / room * maxScroll), 0, Math.max(0, maxScroll));
    }
}
