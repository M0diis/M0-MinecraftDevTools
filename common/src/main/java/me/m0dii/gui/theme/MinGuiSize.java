package me.m0dii.gui.theme;

import net.minecraft.client.Minecraft;

/**
 * Implemented by screens that need a minimum amount of room to lay out cleanly. While such a screen is open, the GUI
 * scale is lowered, as automatic GUI scale does for the game itself (which keeps 320 x 240), until the screen fits; the
 * scale returns to the player's choice when it closes. Every {@link ThemedScreen} gets at least the automatic scale's
 * room, so a large manual GUI scale cannot squeeze a page below what it was designed for.
 */
public interface MinGuiSize {
    int BASE_WIDTH = 320;
    int BASE_HEIGHT = 240;

    /** Width in GUI pixels. */
    int minGuiWidth();

    /** Height in GUI pixels. */
    int minGuiHeight();

    /** Whether the screen needs room guaranteed at all; false for a screen that must show the real GUI scale. */
    static boolean limits(Object screen) {
        return screen instanceof MinGuiSize || screen instanceof ThemedScreen;
    }

    /** The largest scale for a window of this size at which {@code screen} still gets its room. */
    static int limit(Object screen, int framebufferWidth, int framebufferHeight, int scale) {
        int width = BASE_WIDTH;
        int height = BASE_HEIGHT;
        if (screen instanceof MinGuiSize size) {
            width = size.minGuiWidth();
            height = size.minGuiHeight();
        } else if (!(screen instanceof ThemedScreen)) {
            return scale;
        }
        int fits = Math.min(framebufferWidth / Math.max(1, width), framebufferHeight / Math.max(1, height));
        return Math.min(scale, Math.max(1, fits));
    }

    /** Applies the open screen's needs now, for a screen whose needs changed while it stays open. */
    static void refresh() {
        Minecraft minecraft = Minecraft.getInstance();
        int wanted = minecraft.getWindow().calculateScale(minecraft.options.guiScale().get(),
                minecraft.isEnforceUnicode());
        if (wanted != minecraft.getWindow().getGuiScale()) {
            // Sets the scale and lays the screen out again for the new size.
            minecraft.resizeGui();
        }
    }
}
