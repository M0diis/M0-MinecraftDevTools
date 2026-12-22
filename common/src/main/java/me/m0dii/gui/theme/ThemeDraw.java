package me.m0dii.gui.theme;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Drawing primitives for the flat theme: sharp-edged boxes, outlines, switches, tabs, windows and text that never
 * overflows. Every themed screen and widget should build on these so the look stays in one place.
 */
public final class ThemeDraw {
    private static final String ELLIPSIS = "…";

    private ThemeDraw() {
    }

    /** Linear blend of two ARGB colors; {@code t} is clamped to 0..1. */
    public static int mix(int from, int to, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int out = 0;
        for (int shift = 24; shift >= 0; shift -= 8) {
            int a = (from >>> shift) & 0xFF;
            int b = (to >>> shift) & 0xFF;
            out |= (a + Math.round((b - a) * t)) << shift;
        }
        return out;
    }

    /** Hover amount for {@code key} (0..1), eased so that hover tints fade instead of snapping. */
    public static float ease(Object key, boolean hovered) {
        return Motion.to(key, "hover", hovered ? 1f : 0f, Motion.FAST);
    }

    /** Draws a popup a little low the first moments it is up, so that it rises into place. */
    public static void rise(GuiGraphicsExtractor g, Object owner, Object part, Runnable popup) {
        float in = Motion.appear(owner, part, 0.16f);
        if (in >= 1) {
            popup.run();
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(0, Math.round((1 - in) * 8));
        try {
            popup.run();
        } finally {
            g.pose().popMatrix();
        }
    }

    /** Filled rectangle. Corners are hard on purpose: the flat theme is sharp-edged. */
    public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) {
            g.fill(x, y, x + w, y + h, color);
        }
    }

    /** 1px outline drawn inside the given bounds. */
    public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w < 2 || h < 2) {
            return;
        }
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Surface fill with a 1px edge, the base for every panel, button and field. */
    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int face, int edge) {
        box(g, x, y, w, h, edge);
        box(g, x + 1, y + 1, w - 2, h - 2, face);
    }

    /** Raised card: surface fill with a subtle border. */
    public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, Theme.SURFACE, Theme.BORDER);
    }

    /** Button face: edged flat rectangle with a faint 1px highlight along the top inner edge. */
    public static void buttonFace(GuiGraphicsExtractor g, int x, int y, int w, int h, int face, int edge) {
        frame(g, x, y, w, h, face, edge);
        if (w > 4 && h > 4) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, Theme.HIGHLIGHT);
        }
    }

    /** Top-level window or dialog: dark panel with an accent line across the top edge. */
    public static void window(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, Theme.SURFACE, Theme.BORDER);
        g.fill(x, y, x + w, y + 2, Theme.ACCENT);
    }

    /** Grouped info block with a 2px accent bar on its left. */
    public static void section(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, Theme.SURFACE_RAISED, Theme.BORDER);
        g.fill(x, y, x + 2, y + h, Theme.ACCENT);
    }

    /** Segmented-bar tab: solid accent when selected, flat with a hover tint otherwise. */
    public static void tab(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean selected, boolean hovered) {
        if (selected) {
            box(g, x, y, w, h, Theme.ACCENT);
        } else if (hovered) {
            box(g, x, y, w, h, Theme.SURFACE_HOVER);
        }
    }

    /** Recessed track that holds a row of tabs. */
    public static void tabTrack(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        frame(g, x, y, w, h, Theme.INPUT, Theme.BORDER);
    }

    /** Thin scrollbar: recessed track with a square thumb. */
    public static void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int thumbY, int thumbH, boolean hot) {
        box(g, x, y, 3, h, Theme.INPUT);
        box(g, x, thumbY, 3, thumbH, hot ? Theme.ACCENT : Theme.BORDER_STRONG);
    }

    /** Small count badge, e.g. in the corner of a button. */
    public static void badge(GuiGraphicsExtractor g, Font font, String text, int x, int y) {
        box(g, x, y, font.width(text) + 4, 9, Theme.ACCENT);
        g.text(font, text, x + 2, y + 1, Theme.ON_ACCENT, false);
    }

    /** Screen header: accent title with a muted subtitle beside it and an optional status line below. Returns the y below it. */
    public static int header(GuiGraphicsExtractor g, Font font, String title, String subtitle, String status, int x, int y) {
        g.text(font, title, x, y, Theme.ACCENT, false);
        if (subtitle != null && !subtitle.isEmpty()) {
            g.text(font, subtitle, x + font.width(title) + 6, y, Theme.TEXT_MUTED, false);
        }
        if (status != null && !status.isEmpty()) {
            g.text(font, status, x, y + 12, Theme.TEXT_DIM, false);
            return y + 24;
        }
        return y + 12;
    }

    /** Hairline above a bottom action bar, separating it from the content. */
    public static void actionBarRule(GuiGraphicsExtractor g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, Theme.BORDER);
    }

    public static void hDivider(GuiGraphicsExtractor g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, Theme.DIVIDER);
    }

    public static void vDivider(GuiGraphicsExtractor g, int x, int y, int h) {
        g.fill(x, y, x + 1, y + h, Theme.DIVIDER);
    }

    /** Small label used above groups of controls. */
    public static void sectionLabel(GuiGraphicsExtractor g, Font font, String text, int x, int y, int maxWidth) {
        g.text(font, fit(font, text, maxWidth), x, y, Theme.TEXT_DIM, false);
    }

    /** Square switch: edged track with a square knob that sits on the right when on. */
    public static void toggle(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, boolean enabled) {
        toggle(g, x, y, w, h, on ? 1f : 0f, enabled);
    }

    /** A switch whose knob slides over when it changes; {@code owner} and {@code part} say which switch this is. */
    public static void toggle(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, boolean enabled,
                              Object owner, Object part) {
        toggle(g, x, y, w, h, Motion.to(owner, part, on ? 1f : 0f, Motion.FAST), enabled);
    }

    private static void toggle(GuiGraphicsExtractor g, int x, int y, int w, int h, float on, boolean enabled) {
        int edge = mix(Theme.BORDER_STRONG, enabled ? Theme.ACCENT : Theme.ACCENT_PRESSED, on);
        frame(g, x, y, w, h, mix(Theme.INPUT, Theme.ACCENT_SOFT_SOLID, on), edge);
        int knob = h - 4;
        int knobX = x + 2 + Math.round((w - knob - 4) * on);
        box(g, knobX, y + 2, knob, knob, enabled ? mix(Theme.TEXT_MUTED, Theme.ACCENT_TEXT, on) : Theme.TEXT_DIM);
    }

    /** Truncates {@code text} with an ellipsis so it fits {@code maxWidth}. */
    public static String fit(Font font, String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsisW = font.width(ELLIPSIS);
        if (ellipsisW > maxWidth) {
            return "";
        }
        return font.plainSubstrByWidth(text, maxWidth - ellipsisW) + ELLIPSIS;
    }

    public static void textCentered(GuiGraphicsExtractor g, Font font, String text, int x, int y, int w, int h, int color) {
        String shown = fit(font, text, w - 4);
        int tx = x + (w - font.width(shown)) / 2;
        int ty = y + (h - 8) / 2;
        g.text(font, shown, tx, ty, color, false);
    }

    /**
     * Centered label that shrinks (down to half size) instead of truncating when the box is too narrow,
     * for compact labels such as keycaps.
     */
    public static void textCenteredScaled(GuiGraphicsExtractor g, Font font, String text, int x, int y, int w, int h, int color) {
        int textW = font.width(text);
        int room = w - 2;
        if (textW <= room || textW == 0) {
            g.text(font, text, x + (w - textW) / 2, y + (h - 8) / 2, color, false);
            return;
        }
        float scale = Math.max(0.5f, room / (float) textW);
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2.0f, y + h / 2.0f);
        g.pose().scale(scale, scale);
        String shown = scale > 0.5f ? text : fit(font, text, (int) (room / scale));
        g.text(font, shown, -font.width(shown) / 2, -4, color, false);
        g.pose().popMatrix();
    }

    public static void textLeft(GuiGraphicsExtractor g, Font font, String text, int x, int y, int w, int h, int color) {
        g.text(font, fit(font, text, w), x, y + (h - 8) / 2, color, false);
    }
}
