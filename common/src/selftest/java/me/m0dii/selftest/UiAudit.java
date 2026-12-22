package me.m0dii.selftest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;

/**
 * Looks for layout problems that show up at the sizes players really get: automatic GUI scale ends at 320x240 or a
 * little more, a large manual scale at 320x180. It finds widgets that leave the screen, cut off their label, or lie on
 * top of each other; text drawn by hand is checked on the screenshots instead.
 */
final class UiAudit {
    /** The GUI sizes checked, smallest first. */
    static final int[][] SIZES = {{320, 180}, {320, 240}, {384, 216}, {427, 240}, {480, 270}, {540, 300}, {640, 360},
            {720, 400}, {800, 450}};
    private static final int MIN_OVERLAP = 3;

    private UiAudit() {
    }

    /** True when the game would never give the screen a window this small: it asks for more room. */
    static boolean belowMinimum(Screen screen, int width, int height) {
        int minWidth = 1;
        int minHeight = 1;
        if (screen instanceof me.m0dii.gui.theme.MinGuiSize size) {
            minWidth = size.minGuiWidth();
            minHeight = size.minGuiHeight();
        } else if (screen instanceof me.m0dii.gui.theme.ThemedScreen) {
            minWidth = me.m0dii.gui.theme.MinGuiSize.BASE_WIDTH;
            minHeight = me.m0dii.gui.theme.MinGuiSize.BASE_HEIGHT;
        }
        return width < minWidth || height < minHeight;
    }

    /** Everything wrong with the screen at its current size. */
    static List<String> check(Screen screen) {
        Font font = Minecraft.getInstance().font;
        List<AbstractWidget> widgets = new ArrayList<>();
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.getWidth() > 0 && widget.getHeight() > 0
                    && widget.getX() > -9000) {
                widgets.add(widget);
            }
        }
        List<String> problems = new ArrayList<>();
        for (AbstractWidget widget : widgets) {
            String name = describe(widget);
            if (widget.getX() < 0 || widget.getY() < 0 || widget.getRight() > screen.width
                    || widget.getBottom() > screen.height) {
                problems.add("off screen: " + name + " " + bounds(widget));
            }
            // The rail shows icons only, and image buttons draw no text.
            if (widget instanceof AbstractButton button && !(widget instanceof me.m0dii.gui.theme.SidebarNavButton)
                    && !(widget instanceof net.minecraft.client.gui.components.ImageButton)
                    && !widget.getClass().getSimpleName().contains("Image")
                    && !(button.getWidth() < 52 && me.m0dii.gui.theme.ThemedWidgets.iconOf(button) != null)) {
                int needed = needed(font, button);
                if (needed > button.getWidth()) {
                    problems.add("label cut: " + name + " needs " + needed + " has " + button.getWidth());
                }
            }
            if (widget instanceof EditBox && widget.getWidth() < 24) {
                problems.add("tiny field: " + name + " " + bounds(widget));
            }
        }
        for (int i = 0; i < widgets.size(); i++) {
            for (int j = i + 1; j < widgets.size(); j++) {
                AbstractWidget a = widgets.get(i);
                AbstractWidget b = widgets.get(j);
                int overlapX = Math.min(a.getRight(), b.getRight()) - Math.max(a.getX(), b.getX());
                int overlapY = Math.min(a.getBottom(), b.getBottom()) - Math.max(a.getY(), b.getY());
                if (overlapX >= MIN_OVERLAP && overlapY >= MIN_OVERLAP) {
                    problems.add("overlap: " + describe(a) + " " + bounds(a) + " and " + describe(b) + " " + bounds(b));
                }
            }
        }
        return problems;
    }

    /** Width a button needs: toggles are drawn as a label and a switch, or the label alone when narrow. */
    private static int needed(Font font, AbstractButton button) {
        String text = button.getMessage().getString();
        if (text.isEmpty()) {
            return 0;
        }
        java.util.regex.Matcher toggle = TOGGLE.matcher(text);
        if (toggle.matches()) {
            int label = font.width(toggle.group(1).trim());
            return button.getWidth() < SWITCH_BREAKPOINT ? label + 4 : label + 34;
        }
        return font.width(text) + 4;
    }

    private static final java.util.regex.Pattern TOGGLE = java.util.regex.Pattern.compile("^(.*?):\s*(ON|OFF|YES|NO)$");
    private static final int SWITCH_BREAKPOINT = 46;

    private static String describe(AbstractWidget widget) {
        String text = widget.getMessage().getString();
        return widget.getClass().getSimpleName() + (text.isEmpty() ? "" : " \"" + text + "\"");
    }

    private static String bounds(AbstractWidget widget) {
        return "[" + widget.getX() + "," + widget.getY() + " " + widget.getWidth() + "x" + widget.getHeight() + "]";
    }
}
