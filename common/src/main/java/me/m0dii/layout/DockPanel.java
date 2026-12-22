package me.m0dii.layout;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One page of the dock, like a RuneLite plugin panel: a scrolling list of rows that show live data and act when
 * clicked. A panel only describes its rows; drawing, scrolling, hover and hit testing are done here.
 */
public abstract class DockPanel {
    public static final int ROW_H = 14;
    private static final int STEP_BTN = 12;
    private static final int STEP_VALUE_W = 26;

    /** Where a row's click can send text: the open chat box, or nothing when chat is closed. */
    public interface ChatSink extends Consumer<String> {
        ChatSink NONE = text -> {
        };

        default boolean isOpen() {
            return this != NONE;
        }
    }

    /** A row. Build them with the factory methods below. */
    public record Row(Kind kind, String text, String detail, int detailColor, boolean on,
                      Consumer<ChatSink> action, Runnable minus, Runnable plus) {
        public enum Kind { HEADER, TEXT, TOGGLE, STEP, BUTTON }

        public static Row header(String text) {
            return new Row(Kind.HEADER, text, "", 0, false, null, null, null);
        }

        public static Row text(String text, String detail, int detailColor, Consumer<ChatSink> action) {
            return new Row(Kind.TEXT, text, detail, detailColor, false, action, null, null);
        }

        public static Row button(String text, Consumer<ChatSink> action) {
            return new Row(Kind.BUTTON, text, "", 0, false, action, null, null);
        }

        public Row withAction(Consumer<ChatSink> action) {
            return new Row(kind, text, detail, detailColor, on, action, minus, plus);
        }

        public static Row toggle(String text, boolean on, Runnable action) {
            return new Row(Kind.TOGGLE, text, "", 0, on, sink -> action.run(), null, null);
        }

        public static Row step(String text, String value, Runnable minus, Runnable plus) {
            return new Row(Kind.STEP, text, value, Theme.TEXT, false, null, minus, plus);
        }
    }

    private record Hit(int x, int y, int w, int h, Row row, int index) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private double scroll;
    private int maxScroll;
    private int areaX;
    private int areaY;
    private int areaW;
    private int areaH;

    private boolean dragging;
    private double dragGrab;

    private int thumbH() {
        return Math.max(12, this.areaH * this.areaH / Math.max(1, this.areaH + this.maxScroll));
    }

    private int thumbY() {
        return this.areaY + (int) ((this.areaH - thumbH()) * (this.scroll / Math.max(1, this.maxScroll)));
    }

    /** Starts dragging the scrollbar when the pointer is on its track. Clicking off the thumb jumps there. */
    private boolean beginScrollbarDrag(double mouseX, double mouseY) {
        if (this.maxScroll <= 0 || mouseX < this.areaX + this.areaW - 7 || mouseY < this.areaY || mouseY >= this.areaY + this.areaH) {
            return false;
        }
        int thumbY = thumbY();
        int thumbH = thumbH();
        this.dragging = true;
        this.dragGrab = mouseY >= thumbY && mouseY < thumbY + thumbH ? mouseY - thumbY : thumbH / 2.0;
        dragScrollbar(mouseY);
        return true;
    }

    /** Moves the scroll position with the pointer while the scrollbar is held. */
    public final boolean dragScrollbar(double mouseY) {
        if (!this.dragging) {
            return false;
        }
        double travel = Math.max(1, this.areaH - thumbH());
        this.scroll = Math.clamp((mouseY - this.dragGrab - this.areaY) / travel * this.maxScroll, 0, this.maxScroll);
        return true;
    }

    public final boolean endScrollbarDrag() {
        boolean was = this.dragging;
        this.dragging = false;
        return was;
    }

    private int rowCount;
    private int pressIndex = -1;
    private double pressY;
    private boolean dragMoved;
    private int dropIndex = -1;
    private ChatSink pressSink = ChatSink.NONE;

    /** Whether rows can be picked up and dropped somewhere else. */
    protected boolean draggable() {
        return false;
    }

    /** Whether this row may be picked up; only asked when {@link #draggable()}. */
    protected boolean canDrag(int rowIndex) {
        return true;
    }

    /** Called when a row was dropped on another. */
    protected void onReorder(int from, int to) {
    }

    /** Follows the pointer while a row is held. */
    public final void dragRow(double mouseY) {
        if (this.pressIndex < 0) {
            return;
        }
        if (Math.abs(mouseY - this.pressY) > 3) {
            this.dragMoved = true;
        }
        int under = (int) Math.floor((mouseY - this.areaY + this.scroll) / ROW_H);
        this.dropIndex = Math.clamp(under, 0, Math.max(0, this.rowCount - 1));
    }

    /** Lets go of a held row: a click when it did not move, otherwise a drop. */
    public final void releaseRow() {
        if (this.pressIndex < 0) {
            return;
        }
        int from = this.pressIndex;
        int to = this.dropIndex;
        boolean moved = this.dragMoved;
        ChatSink sink = this.pressSink;
        this.pressIndex = -1;
        this.dropIndex = -1;
        this.dragMoved = false;
        if (moved) {
            if (to >= 0 && to != from && canDrag(to)) {
                onReorder(from, to);
            }
            return;
        }
        for (Hit hit : this.hits) {
            if (hit.index() == from && hit.row().action() != null) {
                hit.row().action().accept(sink);
            }
        }
    }

    public abstract String id();

    public abstract String icon();

    public abstract String title();

    /** Text of the button under the list, or null for none. */
    public String footerLabel() {
        return fullPage() != null ? "Open full page" : null;
    }

    /** Runs when the footer button is pressed. */
    public void footerClick() {
        if (fullPage() != null) {
            net.minecraft.client.Minecraft.getInstance().gui.setScreen(me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, fullPage()));
        }
    }

    /** The workbench page with more on this subject, or null. */
    public Tab fullPage() {
        return null;
    }

    /** Rows to show, rebuilt every frame so they are always current. */
    protected abstract List<Row> rows();

    public final void render(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        this.hits.clear();
        this.areaX = x;
        this.areaY = y;
        this.areaW = w;
        this.areaH = h;
        List<Row> rows = rows();
        int total = rows.size() * ROW_H;
        this.maxScroll = Math.max(0, total - h);
        this.scroll = Math.clamp(this.scroll, 0, this.maxScroll);
        boolean overflow = this.maxScroll > 0;
        int rowW = w - (overflow ? 5 : 0);

        g.enableScissor(x, y, x + w, y + h);
        this.rowCount = rows.size();
        int ry = y - (int) this.scroll;
        int index = -1;
        for (Row row : rows) {
            index++;
            if (ry + ROW_H > y && ry < y + h) {
                drawRow(g, font, row, x, ry, rowW, mouseX, mouseY);
                this.hits.add(new Hit(x, ry, rowW, ROW_H, row, index));
            }
            ry += ROW_H;
        }
        if (this.pressIndex >= 0 && this.dragMoved) {
            int pressedY = y + this.pressIndex * ROW_H - (int) this.scroll;
            g.fill(x, pressedY, x + rowW, pressedY + ROW_H, 0x66000000);
            if (this.dropIndex >= 0) {
                int lineY = y + (this.dropIndex + (this.dropIndex > this.pressIndex ? 1 : 0)) * ROW_H - (int) this.scroll;
                g.fill(x, lineY - 1, x + rowW, lineY + 1, Theme.ACCENT);
            }
        }
        g.disableScissor();

        if (overflow) {
            int thumbH = thumbH();
            int thumbY = thumbY();
            ThemeDraw.scrollbar(g, x + w - 3, y, h, thumbY, thumbH, this.dragging);
        }
    }

    private static void drawRow(GuiGraphicsExtractor g, Font font, Row row, int x, int y, int w, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW_H;
        int textY = y + (ROW_H - 8) / 2;
        switch (row.kind()) {
            case HEADER -> {
                ThemeDraw.box(g, x, y + 1, w, ROW_H - 2, Theme.SURFACE_RAISED);
                ThemeDraw.box(g, x, y + 1, 2, ROW_H - 2, Theme.ACCENT);
                g.text(font, ThemeDraw.fit(font, row.text(), w - 8), x + 6, textY, Theme.ACCENT_TEXT, false);
            }
            case TEXT -> {
                if (hover && row.action() != null) {
                    ThemeDraw.box(g, x, y, w, ROW_H, Theme.SURFACE_HOVER);
                }
                int detailW = row.detail().isEmpty() ? 0 : font.width(row.detail()) + 6;
                g.text(font, ThemeDraw.fit(font, row.text(), w - detailW - 6), x + 3, textY,
                        hover ? Theme.TEXT : Theme.TEXT_MUTED, false);
                if (detailW > 0) {
                    g.text(font, row.detail(), x + w - detailW + 3, textY,
                            row.detailColor() != 0 ? row.detailColor() : Theme.TEXT_DIM, false);
                }
            }
            case BUTTON -> {
                ThemeDraw.buttonFace(g, x + 1, y + 1, w - 2, ROW_H - 2, hover ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED,
                        hover ? Theme.BORDER_STRONG : Theme.BORDER);
                ThemeDraw.textCentered(g, font, ThemeDraw.fit(font, row.text(), w - 8), x, y, w, ROW_H, hover ? Theme.TEXT : Theme.TEXT_MUTED);
            }
            case TOGGLE -> {
                if (hover) {
                    ThemeDraw.box(g, x, y, w, ROW_H, Theme.SURFACE_HOVER);
                }
                g.text(font, ThemeDraw.fit(font, row.text(), w - 28), x + 3, textY,
                        row.on() || hover ? Theme.TEXT : Theme.TEXT_MUTED, false);
                ThemeDraw.toggle(g, x + w - 20, y + 2, 18, ROW_H - 4, row.on(), true, DockPanel.class, row.text());
            }
            case STEP -> {
                g.text(font, ThemeDraw.fit(font, row.text(), w - STEP_VALUE_W - STEP_BTN * 2 - 8), x + 3, textY, Theme.TEXT_MUTED, false);
                int plusX = x + w - STEP_BTN - 1;
                int minusX = plusX - STEP_VALUE_W - STEP_BTN;
                stepButton(g, font, minusX, y + 1, "-", mouseX, mouseY);
                stepButton(g, font, plusX, y + 1, "+", mouseX, mouseY);
                ThemeDraw.textCentered(g, font, row.detail(), minusX + STEP_BTN, y, STEP_VALUE_W, ROW_H, Theme.TEXT);
            }
        }
    }

    private static void stepButton(GuiGraphicsExtractor g, Font font, int x, int y, String label, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + STEP_BTN && mouseY >= y && mouseY < y + ROW_H - 2;
        ThemeDraw.buttonFace(g, x, y, STEP_BTN, ROW_H - 2, hover ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED,
                hover ? Theme.BORDER_STRONG : Theme.BORDER);
        ThemeDraw.textCentered(g, font, label, x, y, STEP_BTN, ROW_H - 2, hover ? Theme.TEXT : Theme.TEXT_MUTED);
    }

    /** Handles a left click; true when it landed on one of this panel's rows. */
    public final boolean click(double mouseX, double mouseY, ChatSink chat) {
        if (mouseX < this.areaX || mouseX >= this.areaX + this.areaW || mouseY < this.areaY || mouseY >= this.areaY + this.areaH) {
            return false;
        }
        if (beginScrollbarDrag(mouseX, mouseY)) {
            return true;
        }
        for (Hit hit : this.hits) {
            if (!hit.contains(mouseX, mouseY)) {
                continue;
            }
            Row row = hit.row();
            if (draggable() && row.kind() != Row.Kind.STEP && canDrag(hit.index())) {
                this.pressIndex = hit.index();
                this.pressY = mouseY;
                this.dragMoved = false;
                this.dropIndex = hit.index();
                this.pressSink = chat;
                return true;
            }
            if (row.kind() == Row.Kind.STEP) {
                int plusX = hit.x() + hit.w() - STEP_BTN - 1;
                int minusX = plusX - STEP_VALUE_W - STEP_BTN;
                if (mouseX >= plusX && row.plus() != null) {
                    row.plus().run();
                } else if (mouseX >= minusX && mouseX < minusX + STEP_BTN && row.minus() != null) {
                    row.minus().run();
                }
            } else if (row.action() != null) {
                row.action().accept(chat);
            }
            return true;
        }
        return false;
    }

    public final boolean scroll(double mouseX, double mouseY, double amount) {
        if (mouseX < this.areaX || mouseX >= this.areaX + this.areaW || mouseY < this.areaY || mouseY >= this.areaY + this.areaH) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll - amount * ROW_H * 2, 0, this.maxScroll);
        return true;
    }
}
