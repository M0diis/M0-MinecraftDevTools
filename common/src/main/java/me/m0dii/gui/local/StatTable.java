package me.m0dii.gui.local;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A table in the style of {@link MaterialTable}: item icon, name, and right-aligned columns that are as wide as their
 * widest value, each cell in its own colour. The columns are the caller's; only the look is shared.
 */
public final class StatTable extends ScrollTable<StatTable.Row> {
    /** One row: an icon, a name and one cell (text and colour) per column. */
    public record Row(ItemStack icon, String name, String[] cells, int[] colors) {
    }

    private final String[] titles;

    public StatTable(String... titles) {
        this.titles = titles;
    }

    public void extractRenderState(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (!drawCard(g, font, mouseY)) {
            return;
        }

        // Column layout, from the right: every column is as wide as its widest value or its title.
        int columns = this.titles.length;
        int[] widths = new int[columns];
        for (int i = 0; i < columns; i++) {
            widths[i] = font.width(this.titles[i]);
        }
        for (Row row : this.rows) {
            for (int i = 0; i < columns && i < row.cells().length; i++) {
                widths[i] = Math.max(widths[i], font.width(row.cells()[i]));
            }
        }
        int gap = 14;
        int[] ends = new int[columns];
        int cursor = this.x + this.width - 14;
        for (int i = columns - 1; i >= 0; i--) {
            ends[i] = cursor;
            cursor -= widths[i] + gap;
        }
        int nameRight = cursor + gap - 8;

        drawHeader(g, font, this.titles, ends);

        int visible = visibleRows();
        for (int i = 0; i < visible && this.scroll + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scroll + i);
            int rowY = bodyTop() + i * ROW_H;
            int textY = rowY + (ROW_H - 8) / 2;
            int nameX = this.x + 8;
            if (!row.icon().isEmpty()) {
                g.item(row.icon(), nameX, rowY + 1);
                nameX += 20;
            }
            g.text(font, ThemeDraw.fit(font, row.name(), Math.max(20, nameRight - nameX)), nameX, textY, Theme.TEXT, false);
            for (int c = 0; c < columns && c < row.cells().length; c++) {
                String text = row.cells()[c];
                g.text(font, text, ends[c] - font.width(text), textY, row.colors()[c], false);
            }
        }

        drawScrollbar(g);
    }
}
