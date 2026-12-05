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
public final class StatTable {
    public static final int ROW_H = 18;
    private static final int HEADER_H = 12;

    /** One row: an icon, a name and one cell (text and colour) per column. */
    public record Row(ItemStack icon, String name, String[] cells, int[] colors) {
    }

    private final String[] titles;
    private int x;
    private int y;
    private int width = 1;
    private int height = 1;
    private int scroll;
    private String emptyText = "";
    private List<Row> rows = List.of();
    private boolean dragging;
    private int dragGrab;

    public StatTable(String... titles) {
        this.titles = titles;
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setRows(List<Row> rows) {
        this.rows = rows == null ? List.of() : rows;
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    private int bodyTop() {
        return this.y + HEADER_H + 4;
    }

    private int visibleRows() {
        return Math.max(1, (this.y + this.height - 4 - bodyTop()) / ROW_H);
    }

    private int maxScroll() {
        return Math.max(0, this.rows.size() - visibleRows());
    }

    private boolean overBar(double mouseX, double mouseY) {
        return this.rows.size() > visibleRows() && mouseX >= this.x + this.width - 9 && mouseX <= this.x + this.width
                && mouseY >= this.y && mouseY <= this.y + this.height;
    }

    private int thumbHeight() {
        int track = this.y + this.height - 4 - bodyTop();
        return Math.max(10, track * visibleRows() / Math.max(1, this.rows.size()));
    }

    private int thumbTop() {
        int track = this.y + this.height - 4 - bodyTop();
        return bodyTop() + (track - thumbHeight()) * this.scroll / Math.max(1, maxScroll());
    }

    private void dragTo(double mouseY) {
        int room = Math.max(1, this.y + this.height - 4 - bodyTop() - thumbHeight());
        this.scroll = Math.clamp((int) Math.round((mouseY - this.dragGrab - bodyTop()) / room * maxScroll()), 0, maxScroll());
    }

    public void extractRenderState(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.dragging) {
            if (ScrollbarDrag.leftDown()) {
                dragTo(mouseY);
            } else {
                this.dragging = false;
            }
        }
        ThemeDraw.card(g, this.x, this.y, this.width, this.height);
        if (this.rows.isEmpty()) {
            g.text(font, ThemeDraw.fit(font, this.emptyText, this.width - 16), this.x + 8, this.y + 8, Theme.TEXT_DIM, false);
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

        int headerY = this.y + 4;
        for (int i = 0; i < columns; i++) {
            g.text(font, this.titles[i], ends[i] - font.width(this.titles[i]), headerY, Theme.TEXT_DIM, false);
        }
        g.text(font, "Item", this.x + 28, headerY, Theme.TEXT_DIM, false);
        g.fill(this.x + 1, this.y + HEADER_H + 2, this.x + this.width - 1, this.y + HEADER_H + 3, Theme.DIVIDER);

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

        if (this.rows.size() > visible) {
            int trackX = this.x + this.width - 5;
            int top = bodyTop();
            int track = this.y + this.height - 4 - top;
            boolean grab = this.dragging || overBar(mouseX, mouseY);
            g.fill(trackX, top, trackX + 3, top + track, Theme.DIVIDER);
            g.fill(trackX, thumbTop(), trackX + 3, thumbTop() + thumbHeight(), ScrollbarDrag.thumbColor(this.dragging, trackX, thumbTop(), 3, thumbHeight()));
        }
    }

    private boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + this.height;
    }

    public boolean handleMouseClick(double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        if (overBar(mouseX, mouseY)) {
            int top = thumbTop();
            this.dragGrab = mouseY >= top && mouseY <= top + thumbHeight() ? (int) mouseY - top : thumbHeight() / 2;
            this.dragging = true;
            dragTo(mouseY);
        }
        return true;
    }

    public boolean handleMouseScroll(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY) || maxScroll() <= 0) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll + (amount > 0 ? -2 : 2), 0, maxScroll());
        return true;
    }
}
