package me.m0dii.gui.local;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * The frame of a scrolling table card: bounds, the header line, the scrollbar and the mouse. Subclasses draw the
 * columns and rows.
 */
public abstract class ScrollTable<R> {
    public static final int ROW_H = 18;
    private static final int HEADER_H = 12;

    protected int x;
    protected int y;
    protected int width = 1;
    protected int height = 1;
    protected int scroll;
    protected List<R> rows = List.of();
    private String emptyText = "";
    private boolean dragging;
    private int dragGrab;

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setRows(List<R> rows) {
        this.rows = rows == null ? List.of() : rows;
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    protected int bodyTop() {
        return this.y + HEADER_H + 4;
    }

    protected int visibleRows() {
        return Math.max(1, trackHeight() / ROW_H);
    }

    private int trackHeight() {
        return this.y + this.height - 4 - bodyTop();
    }

    private int maxScroll() {
        return Math.max(0, this.rows.size() - visibleRows());
    }

    private boolean overBar(double mouseX, double mouseY) {
        return this.rows.size() > visibleRows() && mouseX >= this.x + this.width - 9 && mouseX <= this.x + this.width
                && mouseY >= this.y && mouseY <= this.y + this.height;
    }

    private int thumbHeight() {
        return Math.max(10, trackHeight() * visibleRows() / Math.max(1, this.rows.size()));
    }

    private int thumbTop() {
        return bodyTop() + (trackHeight() - thumbHeight()) * this.scroll / Math.max(1, maxScroll());
    }

    private void dragTo(double mouseY) {
        int room = Math.max(1, trackHeight() - thumbHeight());
        this.scroll = Math.clamp((int) Math.round((mouseY - this.dragGrab - bodyTop()) / room * maxScroll()), 0, maxScroll());
    }

    /** Follows a drag and draws the card. False when there are no rows, with the empty text drawn instead. */
    protected boolean drawCard(GuiGraphicsExtractor g, Font font, int mouseY) {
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
            return false;
        }
        return true;
    }

    /** The header line: "Item" on the left, then each title right-aligned at its end; a negative end hides it. */
    protected void drawHeader(GuiGraphicsExtractor g, Font font, String[] titles, int[] ends) {
        int headerY = this.y + 4;
        for (int i = 0; i < titles.length; i++) {
            if (ends[i] >= 0) {
                g.text(font, titles[i], ends[i] - font.width(titles[i]), headerY, Theme.TEXT_DIM, false);
            }
        }
        g.text(font, "Item", this.x + 28, headerY, Theme.TEXT_DIM, false);
        g.fill(this.x + 1, this.y + HEADER_H + 2, this.x + this.width - 1, this.y + HEADER_H + 3, Theme.DIVIDER);
    }

    protected void drawScrollbar(GuiGraphicsExtractor g) {
        if (this.rows.size() <= visibleRows()) {
            return;
        }
        int trackX = this.x + this.width - 5;
        int top = bodyTop();
        g.fill(trackX, top, trackX + 3, top + trackHeight(), Theme.DIVIDER);
        g.fill(trackX, thumbTop(), trackX + 3, thumbTop() + thumbHeight(),
                ScrollbarDrag.thumbColor(this.dragging, trackX, thumbTop(), 3, thumbHeight()));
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
        } else if (mouseY >= bodyTop()) {
            int index = this.scroll + (int) ((mouseY - bodyTop()) / ROW_H);
            if (index >= 0 && index < this.rows.size()) {
                onRowClick(index);
            }
        }
        return true;
    }

    /** A click on the row at this index. */
    protected void onRowClick(int index) {
    }

    public boolean handleMouseScroll(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY) || maxScroll() <= 0) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll + (amount > 0 ? -2 : 2), 0, maxScroll());
        return true;
    }
}
