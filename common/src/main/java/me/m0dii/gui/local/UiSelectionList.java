package me.m0dii.gui.local;

import net.minecraft.network.chat.Component;
import me.m0dii.gui.theme.Motion;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

public final class UiSelectionList {
    private int x;
    private int y;
    private int width;
    private int height;
    private int rowHeight = 16;
    private int scroll = 0;
    private int selectedIndex = -1;
    private String emptyText = "(empty)";
    private List<String> rows = List.of();
    private List<net.minecraft.world.item.ItemStack> icons = List.of();
    private List<Integer> rowColors = List.of();
    private boolean selectable = true;
    private RowPainter painter;

    /** Draws the contents of a row itself (columns, swatches); the selection and hover backgrounds stay the list's. */
    @FunctionalInterface
    public interface RowPainter {
        void paint(GuiGraphicsExtractor context, Font font, int row, int x, int y, int width, int height, boolean selected, boolean hovered);
    }

    public void setRowPainter(RowPainter painter) {
        this.painter = painter;
    }
    private java.util.Set<Integer> headerRows = java.util.Set.of();

    /** Rows drawn as section labels: no hover or selection highlight, and clicks on them select nothing. */
    public void setHeaderRows(java.util.Set<Integer> headerRows) {
        this.headerRows = headerRows;
    }
    private boolean allowNoSelection;
    /** The list whose scrollbar is being dragged; the mouse is polled each frame, so no screen has to forward drags. */
    private static UiSelectionList draggedBar;
    private int dragGrab;

    private boolean overBar(double mouseX, double mouseY) {
        return this.rows.size() > visibleRows() && mouseX >= this.x + this.width - 9 && mouseX <= this.x + this.width
                && mouseY >= this.y && mouseY <= this.y + this.height;
    }

    private int thumbHeight() {
        int trackH = this.height - 6;
        return Math.max(10, (trackH * visibleRows()) / Math.max(1, this.rows.size()));
    }

    private int thumbTop() {
        int trackH = this.height - 6;
        return this.y + 3 + ((trackH - thumbHeight()) * this.scroll) / Math.max(1, maxScroll());
    }

    private void dragTo(double mouseY) {
        int room = Math.max(1, this.height - 6 - thumbHeight());
        double fraction = (mouseY - this.dragGrab - (this.y + 3)) / room;
        this.scroll = Math.clamp((int) Math.round(fraction * maxScroll()), 0, maxScroll());
    }

    /** When set, an empty selection stays empty instead of snapping to the first row. */
    public void setAllowNoSelection(boolean allow) {
        this.allowNoSelection = allow;
    }

    /** An item drawn at the start of each row (same order as the rows); empty for none. */
    public void setIcons(List<net.minecraft.world.item.ItemStack> icons) {
        this.icons = icons == null ? List.of() : icons;
    }

    /** Text colour per row (same order as the rows); empty for the default colours. */
    public void setRowColors(List<Integer> colors) {
        this.rowColors = colors == null ? List.of() : colors;
    }

    /** False for a read-only list: rows only highlight on hover and nothing is ever selected. */
    public void setSelectable(boolean selectable) {
        this.selectable = selectable;
        if (!selectable) {
            this.selectedIndex = -1;
        }
    }

    public UiSelectionList(int x, int y, int width, int height) {
        setBounds(x, y, width, height);
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        clampScroll();
    }

    public void setRows(List<String> rows) {
        this.rows = rows == null ? List.of() : new ArrayList<>(rows);
        if (this.rows.isEmpty()) {
            this.selectedIndex = -1;
        } else {
            this.selectedIndex = !this.selectable || (this.allowNoSelection && this.selectedIndex < 0) ? -1
                    : Math.clamp(this.selectedIndex, 0, this.rows.size() - 1);
        }
        clampScroll();
    }

    public void setRowHeight(int rowHeight) {
        this.rowHeight = Math.max(10, rowHeight);
        clampScroll();
    }

    public void setEmptyText(String emptyText) {
        this.emptyText = emptyText == null ? "(empty)" : emptyText;
    }

    public void setSelectedIndex(int index) {
        if (this.rows.isEmpty() || !this.selectable || (this.allowNoSelection && index < 0)) {
            this.selectedIndex = -1;
        } else {
            this.selectedIndex = Math.clamp(index, 0, this.rows.size() - 1);
        }
        ensureSelectionVisible();
    }

    public int selectedIndex() {
        return this.selectedIndex;
    }

    public void extractRenderState(GuiGraphicsExtractor context, Font textRenderer, int mouseX, int mouseY) {
        if (draggedBar == this) {
            if (ScrollbarDrag.leftDown()) {
                dragTo(mouseY);
            } else {
                draggedBar = null;
            }
        }
        UiForms.drawPanel(context, this.x, this.y, this.width, this.height);
        if (this.rows.isEmpty()) {
            var lines = textRenderer.split(Component.literal(this.emptyText), Math.max(20, this.width - 16));
            int lineY = this.y + Math.max(6, (this.height - lines.size() * 10) / 2);
            for (var line : lines) {
                if (lineY + 9 > this.y + this.height) {
                    break;
                }
                context.text(textRenderer, line, this.x + (this.width - textRenderer.width(line)) / 2, lineY, Theme.TEXT_DIM, false);
                lineY += 10;
            }
            return;
        }

        int visibleRows = visibleRows();
        // The rows glide to the scroll position; clicks already go by where they are heading.
        float at = Motion.to(this, "scroll", this.scroll, Motion.SMOOTH);
        int first = (int) at;
        int shift = Math.round((at - first) * this.rowHeight);
        int end = Math.min(this.rows.size(), first + visibleRows + 1);
        context.enableScissor(this.x + 1, this.y + 2, this.x + this.width - 1, this.y + 3 + visibleRows * this.rowHeight);
        for (int row = first; row < end; row++) {
            int drawY = this.y + 4 + ((row - first) * this.rowHeight) - shift;
            boolean selected = row == this.selectedIndex;
            boolean hovered = mouseY < this.y + 3 + visibleRows * this.rowHeight
                    && mouseX >= this.x + 2
                    && mouseX <= this.x + this.width - 2
                    && mouseY >= drawY - 1
                    && mouseY <= drawY + this.rowHeight - 2;
            int rowTop = drawY - 1;
            int rowH = this.rowHeight - 1;
            if (this.headerRows.contains(row)) {
                String label = ThemeDraw.fit(textRenderer, this.rows.get(row).toUpperCase(java.util.Locale.ROOT), this.width - 16);
                int labelY = rowTop + (rowH - 8) / 2 + 1;
                context.text(textRenderer, label, this.x + 8, labelY, Theme.ACCENT, false);
                int lineX = this.x + 8 + textRenderer.width(label) + 6;
                if (lineX < this.x + this.width - 8) {
                    context.fill(lineX, rowTop + rowH / 2, this.x + this.width - 8, rowTop + rowH / 2 + 1, Theme.DIVIDER);
                }
                continue;
            }
            if (selected) {
                ThemeDraw.box(context, this.x + 2, rowTop, this.width - 4, rowH, Theme.ACCENT_SOFT);
                context.fill(this.x + 2, rowTop + 2, this.x + 4, rowTop + rowH - 2, Theme.ACCENT);
            }
            float tint = Motion.to(this, row, hovered && !selected ? 1 : 0, Motion.FAST);
            if (tint > 0 && !selected) {
                ThemeDraw.box(context, this.x + 2, rowTop, this.width - 4, rowH,
                        ThemeDraw.mix(Theme.SURFACE_HOVER & 0xFFFFFF, Theme.SURFACE_HOVER, tint));
            }

            if (this.painter != null) {
                this.painter.paint(context, textRenderer, row, this.x + 8, rowTop, this.width - 20, rowH, selected, hovered);
                continue;
            }
            int textY = rowTop + (rowH - 8) / 2;
            int textX = this.x + 8;
            if (row < this.icons.size() && !this.icons.get(row).isEmpty()) {
                // Items are 16px; a 1:1 draw keeps them crisp, so the row is tall enough for one.
                context.item(this.icons.get(row), this.x + 6, rowTop + Math.max(0, (rowH - 16) / 2));
                textX = this.x + 26;
            }
            String text = ThemeDraw.fit(textRenderer, this.rows.get(row), Math.max(8, this.width - 16 - (textX - this.x - 8)));
            int color = row < this.rowColors.size() ? this.rowColors.get(row) : selected ? Theme.TEXT : Theme.TEXT_MUTED;
            context.text(textRenderer, text, textX, textY, hovered && row >= this.rowColors.size() ? Theme.TEXT : color, false);
        }

        context.disableScissor();

        if (this.rows.size() > visibleRows) {
            int trackX = this.x + this.width - 5;
            int trackY = this.y + 3;
            int trackH = this.height - 6;
            boolean grab = draggedBar == this || overBar(mouseX, mouseY);
            context.fill(trackX, trackY, trackX + 3, trackY + trackH, Theme.DIVIDER);
            int thumbY = thumbTop();
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight(), ScrollbarDrag.thumbColor(draggedBar == this, trackX, thumbY, 3, thumbHeight()));
        }
    }

    /** True when the last handled click landed on the scrollbar, so it selected nothing. */
    public boolean lastClickWasScrollbar() {
        return this.clickedBar;
    }

    private boolean clickedBar;

    public boolean handleMouseClick(double mouseX, double mouseY) {
        this.clickedBar = false;
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        if (overBar(mouseX, mouseY)) {
            this.clickedBar = true;
            int top = thumbTop();
            // Grabbing the thumb keeps the offset; clicking the track centres the thumb on the pointer.
            this.dragGrab = mouseY >= top && mouseY <= top + thumbHeight() ? (int) mouseY - top : thumbHeight() / 2;
            draggedBar = this;
            dragTo(mouseY);
            return true;
        }
        int row = rowAt(mouseX, mouseY);
        if (this.selectable && row >= 0 && row < this.rows.size() && !this.headerRows.contains(row)) {
            this.selectedIndex = row;
            ensureSelectionVisible();
        }
        return true;
    }

    public boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        int maxScroll = maxScroll();
        if (maxScroll <= 0) {
            return false;
        }
        int delta = verticalAmount > 0 ? -1 : 1;
        this.scroll = Math.clamp(this.scroll + delta, 0, maxScroll);
        return true;
    }

    private boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX <= this.x + this.width
                && mouseY >= this.y && mouseY <= this.y + this.height;
    }

    private int rowAt(double mouseX, double mouseY) {
        if (!contains(mouseX, mouseY)) {
            return -1;
        }
        int localY = (int) mouseY - this.y - 4;
        if (localY < 0) {
            return -1;
        }
        int rowOffset = localY / this.rowHeight;
        return this.scroll + rowOffset;
    }

    /** The row under the point, or -1 when it is outside the list or below the last row. */
    public int rowIndexAt(double mouseX, double mouseY) {
        int row = rowAt(mouseX, mouseY);
        return row >= 0 && row < this.rows.size() ? row : -1;
    }

    /** Top Y of a row that is currently on screen, or -1. */
    public int rowTopY(int row) {
        if (row < this.scroll || row >= this.scroll + visibleRows() || row >= this.rows.size()) {
            return -1;
        }
        return this.y + 4 + (row - this.scroll) * this.rowHeight - 1;
    }

    public int rowHeight() {
        return this.rowHeight;
    }

    public int rightEdge() {
        return this.x + this.width;
    }

    public boolean containsPoint(double mouseX, double mouseY) {
        return contains(mouseX, mouseY);
    }

    private int visibleRows() {
        return Math.max(1, (this.height - 8) / this.rowHeight);
    }

    private int maxScroll() {
        return Math.max(0, this.rows.size() - visibleRows());
    }

    private void ensureSelectionVisible() {
        if (this.selectedIndex < 0) {
            clampScroll();
            return;
        }
        int visibleRows = visibleRows();
        if (this.selectedIndex < this.scroll) {
            this.scroll = this.selectedIndex;
        } else if (this.selectedIndex >= this.scroll + visibleRows) {
            this.scroll = this.selectedIndex - visibleRows + 1;
        }
        clampScroll();
    }

    private void clampScroll() {
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    private static String trimToWidth(Font textRenderer, String raw, int maxWidth) {
        String text = raw == null ? "" : raw;
        if (textRenderer.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        while (text.length() > 4 && textRenderer.width(text + ellipsis) > maxWidth) {
            text = text.substring(0, text.length() - 1);
        }
        return text + ellipsis;
    }
}
