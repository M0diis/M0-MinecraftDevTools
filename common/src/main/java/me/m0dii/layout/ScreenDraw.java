package me.m0dii.layout;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws a screen onto the given graphics with the mouse at the given position. */
@FunctionalInterface
public interface ScreenDraw {
    void at(GuiGraphicsExtractor graphics, int mouseX, int mouseY);
}
