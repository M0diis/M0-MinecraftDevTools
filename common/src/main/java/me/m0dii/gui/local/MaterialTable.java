package me.m0dii.gui.local;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * A list of materials as a table: item icon, name, and right-aligned columns for what is needed, placed, held and
 * missing, each in its own colour. Rows can be children (the raw materials of the item above them) or headings.
 */
public final class MaterialTable {
    public static final int ROW_H = 18;
    private static final int HEADER_H = 12;

    private static final int COLOR_HAVE = 0xFF58A6FF;
    private static final int COLOR_MISSING = 0xFFE5534B;
    private static final int COLOR_DONE = 0xFF3FB950;
    private static final int COLOR_PARTIAL = 0xFFE3B341;

    /**
     * @param source index in the caller's own list for selectable rows, -1 for children and headings
     */
    public record Row(ItemStack icon, String name, long need, long placed, long have, long missing, boolean child,
                      boolean heading, int source, boolean edited) {
        public static Row item(ItemStack icon, String name, long need, long placed, long have, long missing, int source,
                               boolean edited) {
            return new Row(icon, name, need, placed, have, missing, false, false, source, edited);
        }

        public static Row child(ItemStack icon, String name, long need, long have, long missing) {
            return new Row(icon, name, need, 0, have, missing, true, false, -1, false);
        }

        public static Row heading(String text) {
            return new Row(ItemStack.EMPTY, text, 0, 0, 0, 0, false, true, -1, false);
        }
    }

    private int x;
    private int y;
    private int width = 1;
    private int height = 1;
    private int scroll;
    private int selected = -1;
    private boolean selectable;
    private boolean showPlaced = true;
    private String emptyText = "";
    private List<Row> rows = List.of();
    private boolean dragging;
    private int dragGrab;

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setRows(List<Row> rows) {
        this.rows = rows == null ? List.of() : rows;
        if (this.selected >= this.rows.size()) {
            this.selected = -1;
        }
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setSelectable(boolean selectable) {
        this.selectable = selectable;
        if (!selectable) {
            this.selected = -1;
        }
    }

    /** Whether the Placed column is shown (the raw views have nothing placed). */
    public void setShowPlaced(boolean showPlaced) {
        this.showPlaced = showPlaced;
    }

    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    /** The caller's index of the selected row, or -1. */
    public int selectedSource() {
        return this.selected >= 0 && this.selected < this.rows.size() ? this.rows.get(this.selected).source() : -1;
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

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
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
        String[] titles = {"Need", "Placed", "Have", "Missing"};
        int[] widths = new int[4];
        for (int i = 0; i < 4; i++) {
            widths[i] = font.width(titles[i]);
        }
        for (Row row : this.rows) {
            if (row.heading()) {
                continue;
            }
            widths[0] = Math.max(widths[0], font.width(number(row.need())));
            widths[1] = Math.max(widths[1], font.width(number(row.placed())));
            widths[2] = Math.max(widths[2], font.width(number(row.have())));
            widths[3] = Math.max(widths[3], font.width(number(row.missing())));
        }
        int gap = 14;
        boolean placed = this.showPlaced && this.width > 330;
        int right = this.x + this.width - 14;
        int[] ends = new int[4];
        int cursor = right;
        for (int i = 3; i >= 0; i--) {
            if (i == 1 && !placed) {
                ends[i] = -1;
                continue;
            }
            ends[i] = cursor;
            cursor -= widths[i] + gap;
        }
        int nameRight = cursor + gap - 8;

        int headerY = this.y + 4;
        for (int i = 0; i < 4; i++) {
            if (ends[i] >= 0) {
                g.text(font, titles[i], ends[i] - font.width(titles[i]), headerY, Theme.TEXT_DIM, false);
            }
        }
        g.text(font, "Item", this.x + 28, headerY, Theme.TEXT_DIM, false);
        g.fill(this.x + 1, this.y + HEADER_H + 2, this.x + this.width - 1, this.y + HEADER_H + 3, Theme.DIVIDER);

        int visible = visibleRows();
        for (int i = 0; i < visible && this.scroll + i < this.rows.size(); i++) {
            int index = this.scroll + i;
            Row row = this.rows.get(index);
            int rowY = bodyTop() + i * ROW_H;
            boolean hovered = this.selectable && row.source() >= 0 && mouseX >= this.x + 2 && mouseX <= this.x + this.width - 10
                    && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (index == this.selected) {
                ThemeDraw.box(g, this.x + 2, rowY, this.width - 12, ROW_H - 1, Theme.ACCENT_SOFT);
                g.fill(this.x + 2, rowY + 2, this.x + 4, rowY + ROW_H - 3, Theme.ACCENT);
            } else if (hovered) {
                ThemeDraw.box(g, this.x + 2, rowY, this.width - 12, ROW_H - 1, Theme.SURFACE_HOVER);
            }
            int textY = rowY + (ROW_H - 8) / 2;
            if (row.heading()) {
                g.text(font, row.name(), this.x + 8, textY, Theme.ACCENT_TEXT, false);
                continue;
            }
            int nameX = this.x + (row.child() ? 32 : 8);
            if (row.child()) {
                g.text(font, "-", this.x + 22, textY, Theme.TEXT_DIM, false);
            }
            if (!row.icon().isEmpty()) {
                g.item(row.icon(), nameX, rowY + 1);
                nameX += 20;
            }
            String name = row.name() + (row.edited() ? " *" : "");
            g.text(font, ThemeDraw.fit(font, name, Math.max(20, nameRight - nameX)), nameX, textY,
                    row.child() ? Theme.TEXT_MUTED : Theme.TEXT, false);

            drawNumber(g, font, ends[0], textY, row.need(), Theme.TEXT);
            if (ends[1] >= 0) {
                drawNumber(g, font, ends[1], textY, row.placed(),
                        row.placed() >= row.need() && row.need() > 0 ? COLOR_DONE : row.placed() > 0 ? COLOR_PARTIAL : Theme.TEXT_DIM);
            }
            drawNumber(g, font, ends[2], textY, row.have(), row.have() > 0 ? COLOR_HAVE : Theme.TEXT_DIM);
            drawNumber(g, font, ends[3], textY, row.missing(), row.missing() > 0 ? COLOR_MISSING : COLOR_DONE);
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

    private static void drawNumber(GuiGraphicsExtractor g, Font font, int rightEdge, int y, long value, int color) {
        String text = number(value);
        g.text(font, text, rightEdge - font.width(text), y, color, false);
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
            return true;
        }
        if (this.selectable && mouseY >= bodyTop()) {
            int index = this.scroll + (int) ((mouseY - bodyTop()) / ROW_H);
            if (index >= 0 && index < this.rows.size() && this.rows.get(index).source() >= 0) {
                this.selected = index;
            }
        }
        return true;
    }

    public boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        if (!contains(mouseX, mouseY) || maxScroll() <= 0) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll + (verticalAmount > 0 ? -2 : 2), 0, maxScroll());
        return true;
    }
}
