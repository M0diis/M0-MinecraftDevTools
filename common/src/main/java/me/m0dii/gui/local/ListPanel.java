package me.m0dii.gui.local;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

public final class ListPanel {
    private final int x;
    private final int y;
    private final int width;
    private final int height;

    public ListPanel(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public ListPanel(UiRect bounds) {
        this(bounds.x(), bounds.y(), bounds.width(), bounds.height());
    }

    public void extractRenderState(GuiGraphicsExtractor context, Font textRenderer, List<String> rows, int selectedIndex, int startIndex, int rowHeight) {
        UiForms.drawPanel(context, x, y, width, height);
        if (rows == null || rows.isEmpty()) {
            return;
        }

        int drawY = y + 4;
        int endY = y + height - 6;
        int visible = Math.max(1, (height - 8) / rowHeight);
        boolean bar = rows.size() > visible;
        int textW = width - 14 - (bar ? 6 : 0);
        for (int i = startIndex; i < rows.size() && drawY <= endY; i++) {
            boolean selected = i == selectedIndex;
            if (selected) {
                ThemeDraw.box(context, x + 2, drawY - 1, width - 4 - (bar ? 6 : 0), rowHeight - 1, Theme.ACCENT_SOFT);
                context.fill(x + 2, drawY, x + 4, drawY + rowHeight - 3, Theme.ACCENT);
            }
            context.text(textRenderer, ThemeDraw.fit(textRenderer, rows.get(i), textW), x + 8, drawY, selected ? Theme.TEXT : Theme.TEXT_MUTED, false);
            drawY += rowHeight;
        }
        if (bar) {
            int trackX = x + width - 5;
            int trackY = y + 3;
            int trackH = height - 6;
            int thumbH = Math.max(10, trackH * visible / rows.size());
            int max = rows.size() - visible;
            int thumbY = trackY + (trackH - thumbH) * Math.clamp(startIndex, 0, max) / Math.max(1, max);
            context.fill(trackX, trackY, trackX + 3, trackY + trackH, Theme.DIVIDER);
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, ScrollbarDrag.thumbColor(false, trackX, thumbY, 3, thumbH));
        }
    }
}

