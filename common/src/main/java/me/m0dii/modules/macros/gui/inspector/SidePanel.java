package me.m0dii.modules.macros.gui.inspector;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.modules.macros.gui.MacroWorkbenchActionSuggestions;
import me.m0dii.modules.macros.gui.MacroWorkbenchScriptHighlighter;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * A panel of settings at the side of the screen: tabs of {@link InspectorRow rows} with switches, sliders, colour
 * pickers and text fields. The screen forwards input to it for as long as it is open.
 */
public abstract class SidePanel {
    private static final int WIDTH = 232;
    private static final int MARGIN = 4;
    private static final int PAD = 8;
    private static final int HEADER = 28;
    private static final int TABS = 20;
    private static final int FOOTER = 28;
    private static final int LINE = 10;
    private static final int SWATCH_COLUMNS = 8;
    private static final int SUGGESTION_ROWS = 7;
    private static final String HEX_SUFFIX = "#hex";
    private static final int[] SWATCHES = {
            0xFFFFFFFF, 0xFFB0B0B0, 0xFF808080, 0xFF000000, 0xFFFF5555, 0xFFFF8800, 0xFFFFFF55, 0xFF55FF55,
            0xFF16A085, 0xFF55FFFF, 0xFF4C8BF5, 0xFF5555FF, 0xFF8E44AD, 0xFFFF55FF, 0xFF996633, 0xFF2C3E50
    };

    private record Box(int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    /** A row and where it is this frame. */
    private record Placed(InspectorRow row, Box box) {
    }

    private record Dropdown(InspectorRow.Text row, Box box, List<String> entries) {
    }

    private final Runnable close;
    private int tab;
    private double scroll;
    private boolean draggingBar;
    private int barGrab;

    private int barHeight(Box content) {
        return Math.max(12, content.h() * content.h() / Math.max(1, contentHeight));
    }

    private int barTop(Box content) {
        return content.y() + (int) ((content.h() - barHeight(content)) * scroll / Math.max(1, contentHeight - content.h()));
    }

    private void dragBarTo(double mouseY) {
        Box content = content();
        int room = Math.max(1, content.h() - barHeight(content));
        double fraction = Math.clamp((mouseY - barGrab - content.y()) / room, 0, 1);
        scroll = fraction * Math.max(0, contentHeight - content.h());
    }
    private int contentHeight;
    private boolean left;

    private String focused;
    private TextEditor editor;
    private int textScrollX;
    private int textScrollLine;
    private String expandedColor;
    private String draggedSlider;
    private int draggedChannel = -1;
    private boolean selectingText;
    /** Whether the suggestion list filters by what was typed (not by the value that was there on focus). */
    private boolean typed;
    private boolean suggestionsDismissed;
    private int suggestionIndex = -1;
    private int suggestionScroll;

    private int screenWidth;
    private int screenHeight;
    /** Room left free above the panel (a toolbar). */
    private int topInset = MARGIN;

    protected SidePanel(Runnable close) {
        this.close = close;
    }

    // ---- what the panel shows -----------------------------------------------------------------------------------

    protected abstract String title();

    protected abstract String subtitle();

    protected abstract List<ElementInspectorModel.Tab> tabs();

    /** Whether the footer offers "Revert". */
    protected boolean canRevert() {
        return false;
    }

    protected void revert() {
    }

    /** Whether the footer offers "Delete". */
    protected boolean canDelete() {
        return false;
    }

    protected void delete() {
    }

    /** Called before a value is changed for the first time or again; {@code undo} restores the old value. */
    protected void changing(String id, Runnable undo) {
    }

    // ---- position -----------------------------------------------------------------------------------------------

    /** Shows the panel at the left or right edge of a screen of this width, from its first tab. */
    protected void dock(boolean atLeft, int width) {
        left = atLeft;
        screenWidth = width;
        tab = 0;
    }

    public void setTopInset(int pixels) {
        topInset = pixels + MARGIN;
    }

    /** Leaves any focused field and starts at the top again, for new contents. */
    protected void reset() {
        unfocus();
        expandedColor = null;
        draggedSlider = null;
        draggedChannel = -1;
        scroll = 0;
    }

    /** Whether a text field has the keyboard. */
    public boolean isTyping() {
        return editor != null;
    }

    // ---- geometry -----------------------------------------------------------------------------------------------

    private Box panel() {
        int width = Math.min(WIDTH, Math.max(120, screenWidth - 40));
        return new Box(left ? MARGIN : screenWidth - width - MARGIN, topInset, width,
                screenHeight - topInset - MARGIN);
    }

    private Box content() {
        Box p = panel();
        return new Box(p.x(), p.y() + HEADER + TABS, p.w(), p.h() - HEADER - TABS - FOOTER);
    }

    private Box closeButton() {
        Box p = panel();
        return new Box(p.x() + p.w() - 20, p.y() + 6, 16, 16);
    }

    private Box sideButton() {
        Box close = closeButton();
        return new Box(close.x() - 19, close.y(), 16, 16);
    }

    /** Tabs share the width in proportion to their names. */
    private Box tabBox(List<ElementInspectorModel.Tab> tabs, int index, Font font) {
        Box p = panel();
        int room = p.w() - PAD * 2;
        int total = 0;
        int before = 0;
        for (int i = 0; i < tabs.size(); i++) {
            int weight = font.width(tabs.get(i).name()) + 16;
            before += i < index ? weight : 0;
            total += weight;
        }
        int weight = font.width(tabs.get(index).name()) + 16;
        int from = room * before / total;
        return new Box(p.x() + PAD + from, p.y() + HEADER, room * (before + weight) / total - from, TABS - 3);
    }

    private Box footerButton(int index) {
        Box p = panel();
        int y = p.y() + p.h() - FOOTER + 5;
        return switch (index) {
            case 0 -> new Box(p.x() + PAD, y, 52, 18);
            case 1 -> new Box(p.x() + PAD + 56, y, 52, 18);
            default -> new Box(p.x() + p.w() - PAD - 64, y, 64, 18);
        };
    }

    private List<Placed> layout(List<InspectorRow> rows, Font font) {
        Box content = content();
        int x = content.x() + PAD;
        int w = content.w() - PAD * 2 - 4;
        int y = content.y() + 2 - (int) scroll;
        List<Placed> placed = new ArrayList<>(rows.size());
        for (InspectorRow row : rows) {
            int h = height(row, w, font);
            placed.add(new Placed(row, new Box(x, y, w, h)));
            y += h;
        }
        contentHeight = y + (int) scroll - content.y() + 4;
        return placed;
    }

    private int height(InspectorRow row, int w, Font font) {
        return switch (row) {
            case InspectorRow.Heading ignored -> 20;
            case InspectorRow.Hint hint -> font.split(Component.literal(hint.text()), w).size() * LINE + 5;
            case InspectorRow.Toggle ignored -> 18;
            case InspectorRow.Number number -> number.slider() ? 28 : 20;
            case InspectorRow.Choice choice -> segmented(choice, w, font) ? 34 : 20;
            case InspectorRow.Anchor ignored -> 50;
            case InspectorRow.Color color -> color.id().equals(expandedColor) ? 20 + 104 : 20;
            case InspectorRow.Text text -> 12 + textBoxHeight(text) + 4;
            case InspectorRow.Action ignored -> 24;
        };
    }

    private static boolean segmented(InspectorRow.Choice choice, int w, Font font) {
        if (choice.options().size() > 5) {
            return false;
        }
        int widest = choice.options().stream().mapToInt(font::width).max().orElse(0);
        return (widest + 6) * choice.options().size() <= w;
    }

    private static int textBoxHeight(InspectorRow.Text row) {
        return row.lines() * LINE + 6;
    }

    private static Box textBox(Placed placed, InspectorRow.Text row) {
        return new Box(placed.box().x(), placed.box().y() + 12, placed.box().w(), textBoxHeight(row));
    }

    private static Box toggleBox(Box row) {
        return new Box(row.x() + row.w() - 22, row.y() + 3, 22, 11);
    }

    private static Box minusBox(Box row) {
        return new Box(row.x() + row.w() - 96, row.y() + 2, 16, 15);
    }

    private static Box valueBox(Box row) {
        return new Box(row.x() + row.w() - 78, row.y() + 2, 60, 15);
    }

    private static Box plusBox(Box row) {
        return new Box(row.x() + row.w() - 16, row.y() + 2, 16, 15);
    }

    private static Box sliderBox(Box row) {
        return new Box(row.x(), row.y() + 13, row.w(), 11);
    }

    private static Box segmentBox(Box row, int index, int count) {
        int from = row.x() + row.w() * index / count;
        int to = row.x() + row.w() * (index + 1) / count;
        return new Box(from, row.y() + 13, to - from - 1, 17);
    }

    private static Box cyclerBox(Box row) {
        int w = Math.min(150, row.w() * 2 / 3);
        return new Box(row.x() + row.w() - w, row.y() + 2, w, 15);
    }

    private static Box anchorCell(Box row, int column, int line) {
        return new Box(row.x() + row.w() - 48 + column * 16, row.y() + 1 + line * 16, 15, 15);
    }

    private static Box swatchBox(Box row) {
        return new Box(row.x() + row.w() - 90, row.y() + 2, 90, 15);
    }

    private static Box presetBox(Box row, int index) {
        int cell = row.w() / SWATCH_COLUMNS;
        return new Box(row.x() + (index % SWATCH_COLUMNS) * cell, row.y() + 21 + (index / SWATCH_COLUMNS) * 14,
                cell - 2, 12);
    }

    private static Box channelBox(Box row, int channel) {
        return new Box(row.x() + 12, row.y() + 52 + channel * 13, row.w() - 40, 10);
    }

    private static Box hexBox(Box row) {
        return new Box(row.x() + 12, row.y() + 105, 86, 15);
    }

    private static Box actionBox(Box row) {
        return new Box(row.x(), row.y() + 3, row.w(), 18);
    }

    private static final MacroHudDataHandler.Anchor[][] ANCHORS = {
            {MacroHudDataHandler.Anchor.TOP_LEFT, MacroHudDataHandler.Anchor.TOP_CENTER,
                    MacroHudDataHandler.Anchor.TOP_RIGHT},
            {MacroHudDataHandler.Anchor.MIDDLE_LEFT, MacroHudDataHandler.Anchor.MIDDLE_CENTER,
                    MacroHudDataHandler.Anchor.MIDDLE_RIGHT},
            {MacroHudDataHandler.Anchor.BOTTOM_LEFT, MacroHudDataHandler.Anchor.BOTTOM_CENTER,
                    MacroHudDataHandler.Anchor.BOTTOM_RIGHT}
    };

    // ---- drawing ------------------------------------------------------------------------------------------------

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, int width, int height,
                       boolean leftDown) {
        screenWidth = width;
        screenHeight = height;
        handleDrag(font, mouseX, mouseY, leftDown);

        List<ElementInspectorModel.Tab> tabs = tabs();
        tab = Math.clamp(tab, 0, tabs.size() - 1);
        Box p = panel();
        ThemeDraw.box(g, p.x() - 2, p.y() - 2, p.w() + 4, p.h() + 4, 0x60000000);
        ThemeDraw.box(g, p.x(), p.y(), p.w(), p.h(), Theme.SURFACE);
        ThemeDraw.outline(g, p.x(), p.y(), p.w(), p.h(), Theme.BORDER_STRONG);

        g.text(font, ThemeDraw.fit(font, title(), p.w() - 52), p.x() + PAD, p.y() + 6, Theme.TEXT, false);
        g.text(font, ThemeDraw.fit(font, subtitle(), p.w() - PAD * 2), p.x() + PAD, p.y() + 17, Theme.TEXT_DIM,
                false);
        button(g, font, sideButton(), "↔", mouseX, mouseY, false);
        button(g, font, closeButton(), "✕", mouseX, mouseY, false);

        for (int i = 0; i < tabs.size(); i++) {
            Box box = tabBox(tabs, i, font);
            boolean active = i == tab;
            if (!active && box.contains(mouseX, mouseY)) {
                ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), Theme.SURFACE_HOVER);
            }
            ThemeDraw.textCentered(g, font, tabs.get(i).name(), box.x(), box.y(), box.w(), box.h() - 2,
                    active ? Theme.TEXT : Theme.TEXT_MUTED);
            g.fill(box.x(), box.y() + box.h() - 2, box.x() + box.w(), box.y() + box.h(),
                    active ? Theme.ACCENT : Theme.DIVIDER);
        }

        Box content = content();
        List<Placed> rows = layout(tabs.get(tab).rows(), font);
        scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight - content.h()));
        boolean overDropdown = false;
        Dropdown dropdown = dropdown(rows);
        if (dropdown != null) {
            overDropdown = dropdown.box().contains(mouseX, mouseY);
        }
        int hoverX = overDropdown || !content.contains(mouseX, mouseY) ? -1 : mouseX;
        int hoverY = overDropdown || !content.contains(mouseX, mouseY) ? -1 : mouseY;
        g.enableScissor(content.x() + 1, content.y(), content.x() + content.w() - 1, content.y() + content.h());
        for (Placed placed : rows) {
            if (placed.box().y() + placed.box().h() >= content.y() && placed.box().y() <= content.y() + content.h()) {
                renderRow(g, font, placed, hoverX, hoverY);
            }
        }
        g.disableScissor();
        if (contentHeight > content.h()) {
            int barH = barHeight(content);
            int barY = barTop(content);
            boolean grab = draggingBar || mouseX >= content.x() + content.w() - 9 && content.contains(mouseX, mouseY);
            g.fill(content.x() + content.w() - 5, content.y() + 1, content.x() + content.w() - 2, content.y() + content.h() - 1,
                    Theme.DIVIDER);
            g.fill(content.x() + content.w() - 5, barY, content.x() + content.w() - 2, barY + barH,
                    grab ? Theme.TEXT_DIM : Theme.BORDER_STRONG);
        }

        ThemeDraw.hDivider(g, p.x() + 1, p.y() + p.h() - FOOTER, p.w() - 2);
        if (canRevert()) {
            button(g, font, footerButton(0), "Revert", mouseX, mouseY, false);
        }
        if (canDelete()) {
            Box box = footerButton(1);
            ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(),
                    box.contains(mouseX, mouseY) ? Theme.DANGER_SOFT : Theme.SURFACE_RAISED);
            ThemeDraw.textCentered(g, font, "Delete", box.x(), box.y(), box.w(), box.h(), Theme.DANGER);
        }
        button(g, font, footerButton(2), "Done", mouseX, mouseY, true);

        if (dropdown != null) {
            g.nextStratum();
            renderDropdown(g, font, dropdown, mouseX, mouseY);
        }
    }

    private static void button(GuiGraphicsExtractor g, Font font, Box box, String label, int mouseX, int mouseY,
                               boolean primary) {
        boolean hovered = box.contains(mouseX, mouseY);
        int fill = primary ? (hovered ? Theme.ACCENT_HOVER : Theme.ACCENT)
                : (hovered ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED);
        ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), fill);
        ThemeDraw.textCentered(g, font, ThemeDraw.fit(font, label, box.w() - 4), box.x(), box.y(), box.w(), box.h(),
                Theme.TEXT);
    }

    private void renderRow(GuiGraphicsExtractor g, Font font, Placed placed, int mouseX, int mouseY) {
        Box row = placed.box();
        switch (placed.row()) {
            case InspectorRow.Heading heading -> {
                g.text(font, heading.title().toUpperCase(Locale.ROOT), row.x(), row.y() + 8, Theme.ACCENT_TEXT, false);
                int from = row.x() + font.width(heading.title().toUpperCase(Locale.ROOT)) + 6;
                if (from < row.x() + row.w()) {
                    ThemeDraw.hDivider(g, from, row.y() + 12, row.x() + row.w() - from);
                }
            }
            case InspectorRow.Hint hint -> {
                int y = row.y() + 1;
                for (FormattedCharSequence line : font.split(Component.literal(hint.text()), row.w())) {
                    g.text(font, line, row.x(), y, Theme.TEXT_DIM, false);
                    y += LINE;
                }
            }
            case InspectorRow.Toggle toggle -> {
                if (row.contains(mouseX, mouseY)) {
                    ThemeDraw.box(g, row.x() - 3, row.y(), row.w() + 6, row.h(), Theme.SURFACE_HOVER);
                }
                label(g, font, toggle.label(), row.x(), row.y() + 5, row.w() - 28);
                Box box = toggleBox(row);
                ThemeDraw.toggle(g, box.x(), box.y(), box.w(), box.h(), toggle.get().getAsBoolean(), true);
            }
            case InspectorRow.Number number -> renderNumber(g, font, number, row, mouseX, mouseY);
            case InspectorRow.Choice choice -> renderChoice(g, font, choice, row, mouseX, mouseY);
            case InspectorRow.Anchor anchor -> {
                label(g, font, anchor.label(), row.x(), row.y() + 5, row.w() - 54);
                MacroHudDataHandler.Anchor current = anchor.get().get() == MacroHudDataHandler.Anchor.CENTER
                        ? MacroHudDataHandler.Anchor.MIDDLE_CENTER : anchor.get().get();
                g.text(font, words(current.name()), row.x(), row.y() + 20, Theme.TEXT_DIM, false);
                for (int line = 0; line < 3; line++) {
                    for (int column = 0; column < 3; column++) {
                        Box cell = anchorCell(row, column, line);
                        boolean active = ANCHORS[line][column] == current;
                        ThemeDraw.box(g, cell.x(), cell.y(), cell.w(), cell.h(), active ? Theme.ACCENT
                                : cell.contains(mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.INPUT);
                        // A dot at the place within the cell that the anchor stands for.
                        int dotX = cell.x() + 3 + column * 4;
                        int dotY = cell.y() + 3 + line * 4;
                        g.fill(dotX, dotY, dotX + 2, dotY + 2, active ? Theme.KNOB : Theme.TEXT_DIM);
                    }
                }
            }
            case InspectorRow.Color color -> renderColor(g, font, color, row, mouseX, mouseY);
            case InspectorRow.Text text -> {
                label(g, font, text.label(), row.x(), row.y() + 2, row.w());
                renderTextBox(g, font, textBox(placed, text), text.id(), text.get().get(), text.code());
            }
            case InspectorRow.Action action -> button(g, font, actionBox(row), action.label(), mouseX, mouseY, false);
        }
    }

    private static void label(GuiGraphicsExtractor g, Font font, String text, int x, int y, int width) {
        g.text(font, ThemeDraw.fit(font, text, width), x, y, Theme.TEXT_MUTED, false);
    }

    private static String words(String constant) {
        String text = constant.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String format(InspectorRow.Number number, double value) {
        return number.decimals() == 0 ? Long.toString(Math.round(value))
                : String.format(Locale.ROOT, "%." + number.decimals() + "f", value);
    }

    private void renderNumber(GuiGraphicsExtractor g, Font font, InspectorRow.Number number, Box row,
                              int mouseX, int mouseY) {
        double value = number.get().getAsDouble();
        if (number.slider()) {
            String shown = format(number, value) + number.suffix();
            label(g, font, number.label(), row.x(), row.y() + 2, row.w() - font.width(shown) - 8);
            g.text(font, shown, row.x() + row.w() - font.width(shown), row.y() + 2, Theme.TEXT, false);
            Box track = sliderBox(row);
            double fraction = Math.clamp((value - number.min()) / (number.max() - number.min()), 0, 1);
            int knob = track.x() + (int) Math.round(fraction * (track.w() - 5));
            ThemeDraw.box(g, track.x(), track.y() + 3, track.w(), 4, Theme.INPUT);
            ThemeDraw.box(g, track.x(), track.y() + 3, knob - track.x() + 2, 4, Theme.ACCENT);
            ThemeDraw.box(g, knob, track.y(), 5, track.h(),
                    track.contains(mouseX, mouseY) || number.id().equals(draggedSlider) ? Theme.KNOB : 0xFFC8CDD8);
            return;
        }
        label(g, font, number.label(), row.x(), row.y() + 5, row.w() - 102);
        button(g, font, minusBox(row), "-", mouseX, mouseY, false);
        button(g, font, plusBox(row), "+", mouseX, mouseY, false);
        Box box = valueBox(row);
        if (number.id().equals(focused)) {
            renderTextBox(g, font, box, number.id(), format(number, value), false);
        } else {
            ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), Theme.INPUT);
            ThemeDraw.textCentered(g, font, format(number, value) + number.suffix(), box.x(), box.y(), box.w(),
                    box.h(), Theme.TEXT);
        }
    }

    private static void renderChoice(GuiGraphicsExtractor g, Font font, InspectorRow.Choice choice, Box row,
                                     int mouseX, int mouseY) {
        int selected = choice.get().getAsInt();
        if (segmented(choice, row.w(), font)) {
            label(g, font, choice.label(), row.x(), row.y() + 2, row.w());
            for (int i = 0; i < choice.options().size(); i++) {
                Box box = segmentBox(row, i, choice.options().size());
                ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), i == selected ? Theme.ACCENT
                        : box.contains(mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.INPUT);
                ThemeDraw.textCentered(g, font, ThemeDraw.fit(font, choice.options().get(i), box.w() - 2),
                        box.x(), box.y(), box.w(), box.h(), i == selected ? Theme.TEXT : Theme.TEXT_MUTED);
            }
            return;
        }
        Box box = cyclerBox(row);
        label(g, font, choice.label(), row.x(), row.y() + 5, box.x() - row.x() - 4);
        ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(),
                box.contains(mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.INPUT);
        g.text(font, "<", box.x() + 4, box.y() + 4, Theme.TEXT_MUTED, false);
        g.text(font, ">", box.x() + box.w() - 9, box.y() + 4, Theme.TEXT_MUTED, false);
        ThemeDraw.textCentered(g, font, ThemeDraw.fit(font, choice.options().get(selected), box.w() - 26),
                box.x() + 12, box.y(), box.w() - 24, box.h(), Theme.TEXT);
    }

    private static void checkerboard(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        for (int dx = 0; dx < w; dx += 4) {
            for (int dy = 0; dy < h; dy += 4) {
                g.fill(x + dx, y + dy, x + Math.min(w, dx + 4), y + Math.min(h, dy + 4),
                        ((dx + dy) / 4) % 2 == 0 ? 0xFFBBBBBB : 0xFF777777);
            }
        }
    }

    private void renderColor(GuiGraphicsExtractor g, Font font, InspectorRow.Color color, Box row,
                             int mouseX, int mouseY) {
        int argb = color.get().getAsInt();
        Box box = swatchBox(row);
        label(g, font, color.label(), row.x(), row.y() + 5, box.x() - row.x() - 4);
        boolean open = color.id().equals(expandedColor);
        ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(),
                open ? Theme.SURFACE_PRESSED : box.contains(mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.INPUT);
        checkerboard(g, box.x() + 3, box.y() + 3, 16, 9);
        g.fill(box.x() + 3, box.y() + 3, box.x() + 19, box.y() + 12, argb);
        g.text(font, String.format(Locale.ROOT, "%08X", argb), box.x() + 24, box.y() + 4, Theme.TEXT, false);
        if (!open) {
            return;
        }
        for (int i = 0; i < SWATCHES.length; i++) {
            Box preset = presetBox(row, i);
            g.fill(preset.x(), preset.y(), preset.x() + preset.w(), preset.y() + preset.h(), SWATCHES[i]);
            boolean same = (SWATCHES[i] & 0xFFFFFF) == (argb & 0xFFFFFF);
            if (same || preset.contains(mouseX, mouseY)) {
                ThemeDraw.outline(g, preset.x() - 1, preset.y() - 1, preset.w() + 2, preset.h() + 2,
                        same ? Theme.ACCENT : Theme.TEXT_MUTED);
            }
        }
        String[] names = {"R", "G", "B", "A"};
        for (int channel = 0; channel < 4; channel++) {
            Box track = channelBox(row, channel);
            int shift = channel == 3 ? 24 : 16 - channel * 8;
            int value = (argb >>> shift) & 0xFF;
            g.text(font, names[channel], row.x() + 1, track.y() + 1, Theme.TEXT_MUTED, false);
            int steps = 32;
            if (channel == 3) {
                checkerboard(g, track.x(), track.y() + 2, track.w(), 6);
            }
            for (int s = 0; s < steps; s++) {
                int level = s * 255 / (steps - 1);
                int sample = channel == 3 ? (level << 24) | (argb & 0xFFFFFF)
                        : (0xFF000000 | (argb & 0xFFFFFF) & ~(0xFF << shift)) | (level << shift);
                g.fill(track.x() + track.w() * s / steps, track.y() + 2,
                        track.x() + track.w() * (s + 1) / steps, track.y() + 8, sample);
            }
            int knob = track.x() + value * (track.w() - 3) / 255;
            g.fill(knob - 1, track.y() - 1, knob + 4, track.y() + 11, 0xFF000000);
            g.fill(knob, track.y(), knob + 3, track.y() + 10, Theme.KNOB);
            g.text(font, Integer.toString(value), track.x() + track.w() + 5, track.y() + 1, Theme.TEXT_DIM, false);
        }
        renderTextBox(g, font, hexBox(row), color.id() + HEX_SUFFIX,
                String.format(Locale.ROOT, "#%08X", argb), false);
        g.text(font, "AARRGGBB", hexBox(row).x() + hexBox(row).w() + 6, hexBox(row).y() + 4, Theme.TEXT_DIM, false);
    }

    private void renderTextBox(GuiGraphicsExtractor g, Font font, Box box, String id, String value, boolean code) {
        boolean active = id.equals(focused) && editor != null;
        ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), Theme.INPUT);
        ThemeDraw.outline(g, box.x(), box.y(), box.w(), box.h(), active ? Theme.ACCENT : Theme.BORDER);
        String text = active ? editor.text() : value == null ? "" : value;
        String[] lines = text.split("\n", -1);
        int visible = Math.max(1, (box.h() - 4) / LINE);
        int firstLine = active ? textScrollLine : 0;
        int scrollX = active ? textScrollX : 0;
        g.enableScissor(box.x() + 2, box.y() + 1, box.x() + box.w() - 2, box.y() + box.h() - 1);
        int lineStart = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (i >= firstLine && i < firstLine + visible) {
                int x = box.x() + 4 - scrollX;
                int y = box.y() + 4 + (i - firstLine) * LINE;
                if (box.h() <= 15) {
                    y = box.y() + (box.h() - 8) / 2;
                }
                if (active && editor.hasSelection()) {
                    int from = Math.max(editor.selectionStart(), lineStart) - lineStart;
                    int to = Math.min(editor.selectionEnd(), lineStart + line.length()) - lineStart;
                    if (to > from) {
                        g.fill(x + font.width(line.substring(0, from)), y - 1,
                                x + font.width(line.substring(0, to)), y + 9, 0x804C8BF5);
                    }
                }
                if (code) {
                    int drawX = x;
                    for (var span : MacroWorkbenchScriptHighlighter.tokenizeButtonScriptLine(line)) {
                        if (span.end() > span.start() && span.start() >= 0 && span.end() <= line.length()) {
                            String part = line.substring(span.start(), span.end());
                            g.text(font, part, drawX, y, span.color(), false);
                            drawX += font.width(part);
                        }
                    }
                } else {
                    g.text(font, line, x, y, Theme.TEXT, false);
                }
                if (active && editor.cursor() >= lineStart && editor.cursor() <= lineStart + line.length()
                        && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                    int cursorX = x + font.width(line.substring(0, editor.cursor() - lineStart));
                    g.fill(cursorX, y - 1, cursorX + 1, y + 9, 0xFFFFFFFF);
                }
            }
            lineStart += line.length() + 1;
        }
        g.disableScissor();
    }

    // ---- suggestions --------------------------------------------------------------------------------------------

    private @Nullable Dropdown dropdown(List<Placed> rows) {
        if (focused == null || editor == null || suggestionsDismissed) {
            return null;
        }
        Box content = content();
        for (Placed placed : rows) {
            if (placed.row() instanceof InspectorRow.Text text && text.id().equals(focused)
                    && text.suggestions() != null) {
                List<String> entries = text.suggestions().apply(typed ? editor.text() : "");
                if (entries.isEmpty()) {
                    return null;
                }
                Box field = textBox(placed, text);
                if (field.y() + field.h() < content.y() || field.y() > content.y() + content.h()) {
                    return null;
                }
                int h = Math.min(SUGGESTION_ROWS, entries.size()) * LINE + 4;
                // Below the field, or above it when there is no room.
                int y = field.y() + field.h() + h > screenHeight - MARGIN ? field.y() - h : field.y() + field.h();
                return new Dropdown(text, new Box(field.x(), y, field.w(), h), entries);
            }
        }
        return null;
    }

    private void renderDropdown(GuiGraphicsExtractor g, Font font, Dropdown dropdown, int mouseX, int mouseY) {
        Box box = dropdown.box();
        ThemeDraw.box(g, box.x(), box.y(), box.w(), box.h(), 0xFF0B0D11);
        ThemeDraw.outline(g, box.x(), box.y(), box.w(), box.h(), Theme.ACCENT);
        int shown = Math.min(SUGGESTION_ROWS, dropdown.entries().size());
        suggestionScroll = Math.clamp(suggestionScroll, 0, dropdown.entries().size() - shown);
        for (int i = 0; i < shown; i++) {
            int index = suggestionScroll + i;
            String entry = dropdown.entries().get(index);
            int y = box.y() + 2 + i * LINE;
            boolean header = MacroWorkbenchActionSuggestions.isHeader(entry);
            if (!header && (index == suggestionIndex || box.contains(mouseX, mouseY) && mouseY >= y && mouseY < y + LINE)) {
                g.fill(box.x() + 1, y, box.x() + box.w() - 1, y + LINE, Theme.ACCENT_SOFT);
            }
            String label = header ? entry.substring(1, entry.length() - 1) : MacroWorkbenchActionSuggestions.value(entry);
            g.text(font, ThemeDraw.fit(font, label, box.w() - 10), box.x() + (header ? 4 : 8), y + 1,
                    header ? Theme.ACCENT_TEXT : Theme.TEXT, false);
        }
    }

    private void accept(Dropdown dropdown, int index) {
        if (index < 0 || index >= dropdown.entries().size()
                || MacroWorkbenchActionSuggestions.isHeader(dropdown.entries().get(index))) {
            return;
        }
        editor.replaceAll(MacroWorkbenchActionSuggestions.value(dropdown.entries().get(index)));
        commitEditor(dropdown.row());
        suggestionsDismissed = true;
    }

    // ---- changing values ----------------------------------------------------------------------------------------

    private void set(InspectorRow.Number number, double value) {
        double old = number.get().getAsDouble();
        double next = number.clampAndRound(value);
        if (next != old) {
            changing(number.id(), () -> number.set().accept(old));
            number.set().accept(next);
        }
    }

    private void set(InspectorRow.Choice choice, int index) {
        int old = choice.get().getAsInt();
        if (index != old) {
            changing(choice.id(), () -> choice.set().accept(old));
            choice.set().accept(index);
        }
    }

    private void set(InspectorRow.Color color, int argb) {
        int old = color.get().getAsInt();
        if (argb != old) {
            changing(color.id(), () -> color.set().accept(old));
            color.set().accept(argb);
        }
    }

    /** Applies what is in the focused field to its row, as far as it is valid. */
    private void commitEditor(InspectorRow row) {
        if (editor == null) {
            return;
        }
        if (row instanceof InspectorRow.Text text) {
            String old = text.get().get();
            if (!editor.text().equals(old)) {
                changing(text.id(), () -> text.set().accept(old));
                text.set().accept(editor.text());
            }
        } else if (row instanceof InspectorRow.Color color) {
            Integer argb = parseColor(editor.text());
            if (argb != null) {
                set(color, argb);
            }
        }
    }

    static @Nullable Integer parseColor(String text) {
        String hex = text.strip();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (!hex.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}")) {
            return null;
        }
        long value = Long.parseLong(hex, 16);
        return (int) (hex.length() == 6 ? 0xFF000000L | value : value);
    }

    private @Nullable InspectorRow focusedRow() {
        if (focused == null) {
            return null;
        }
        String id = focused.endsWith(HEX_SUFFIX) ? focused.substring(0, focused.length() - HEX_SUFFIX.length()) : focused;
        for (InspectorRow row : tabs().get(tab).rows()) {
            if (row.id().equals(id)) {
                return row;
            }
        }
        return null;
    }

    private void focus(String id, String value, boolean multiline) {
        unfocus();
        focused = id;
        editor = new TextEditor(value, multiline);
        textInput(true);
        textScrollX = 0;
        textScrollLine = 0;
        typed = false;
        suggestionsDismissed = false;
        suggestionIndex = -1;
        suggestionScroll = 0;
    }

    /** Leaves the focused field; a typed number takes effect now. */
    public void unfocus() {
        if (focused != null && focusedRow() instanceof InspectorRow.Number number) {
            try {
                set(number, Double.parseDouble(editor.text().strip().replace(',', '.')));
            } catch (NumberFormatException ignored) {
                // keep the old value
            }
        }
        boolean wasTyping = editor != null;
        focused = null;
        editor = null;
        selectingText = false;
        if (wasTyping) {
            textInput(false);
        }
    }

    /** Minecraft only delivers character events while text input is on; vanilla EditBoxes do this on focus. */
    private static void textInput(boolean on) {
        Minecraft client = Minecraft.getInstance();
        var screen = client.gui.screen();
        if (screen != null) {
            client.onTextInputFocusChange(screen, on);
        }
    }

    /** Keeps the cursor of the focused field in view. */
    private void follow(Font font, Box box) {
        if (editor == null) {
            return;
        }
        int visible = Math.max(1, (box.h() - 4) / LINE);
        int line = editor.cursorLine();
        textScrollLine = Math.clamp(textScrollLine, Math.max(0, line - visible + 1), line);
        int cursorX = font.width(editor.text().substring(editor.lineStart(editor.cursor()), editor.cursor()));
        int room = box.w() - 10;
        textScrollX = Math.clamp(textScrollX, Math.max(0, cursorX - room), cursorX);
    }

    private int indexAt(Font font, Box box, double x, double y) {
        String[] lines = editor.text().split("\n", -1);
        int line = Math.clamp(textScrollLine + (int) Math.floor((y - box.y() - 3) / LINE), 0, lines.length - 1);
        int index = 0;
        for (int i = 0; i < line; i++) {
            index += lines[i].length() + 1;
        }
        int target = (int) (x - box.x() - 4 + textScrollX);
        int column = font.plainSubstrByWidth(lines[line], Math.max(0, target + 2)).length();
        return index + column;
    }

    private @Nullable Box focusedBox(List<Placed> rows) {
        for (Placed placed : rows) {
            if (placed.row() instanceof InspectorRow.Text text && text.id().equals(focused)) {
                return textBox(placed, text);
            }
            if (placed.row() instanceof InspectorRow.Number number && number.id().equals(focused)) {
                return valueBox(placed.box());
            }
            if (placed.row() instanceof InspectorRow.Color color && (color.id() + HEX_SUFFIX).equals(focused)) {
                return hexBox(placed.box());
            }
        }
        return null;
    }

    private void handleDrag(Font font, int mouseX, int mouseY, boolean leftDown) {
        if (draggingBar) {
            if (leftDown) {
                dragBarTo(mouseY);
            } else {
                draggingBar = false;
            }
            return;
        }
        if (!leftDown) {
            draggedSlider = null;
            draggedChannel = -1;
            selectingText = false;
            return;
        }
        if (draggedSlider == null && !selectingText) {
            return;
        }
        List<Placed> rows = layout(tabs().get(tab).rows(), font);
        for (Placed placed : rows) {
            if (draggedSlider != null && placed.row().id().equals(draggedSlider)) {
                if (placed.row() instanceof InspectorRow.Number number) {
                    slide(number, sliderBox(placed.box()), mouseX);
                } else if (placed.row() instanceof InspectorRow.Color color && draggedChannel >= 0) {
                    slideChannel(color, channelBox(placed.box(), draggedChannel), draggedChannel, mouseX);
                }
            }
        }
        if (selectingText) {
            Box box = focusedBox(rows);
            if (box != null) {
                editor.moveTo(indexAt(font, box, mouseX, mouseY), true);
                follow(font, box);
            }
        }
    }

    private void slide(InspectorRow.Number number, Box track, double mouseX) {
        double fraction = Math.clamp((mouseX - track.x() - 2) / (track.w() - 5), 0, 1);
        double value = number.min() + fraction * (number.max() - number.min());
        if (number.step() > 0) {
            value = number.min() + Math.round((value - number.min()) / number.step()) * number.step();
        }
        set(number, value);
    }

    private void slideChannel(InspectorRow.Color color, Box track, int channel, double mouseX) {
        int value = (int) Math.round(Math.clamp((mouseX - track.x() - 1) / (track.w() - 3), 0, 1) * 255);
        int shift = channel == 3 ? 24 : 16 - channel * 8;
        set(color, (color.get().getAsInt() & ~(0xFF << shift)) | (value << shift));
    }

    // ---- input --------------------------------------------------------------------------------------------------

    /** Whether the point belongs to the panel (or its open suggestion list) and not to the canvas behind. */
    public boolean covers(Font font, double x, double y) {
        if (panel().contains(x, y)) {
            return true;
        }
        Dropdown dropdown = dropdown(layout(tabs().get(tab).rows(), font));
        return dropdown != null && dropdown.box().contains(x, y);
    }

    public void click(Font font, double x, double y, int button, boolean shift) {
        boolean primary = button == InputConstants.MOUSE_BUTTON_LEFT;
        List<ElementInspectorModel.Tab> tabs = tabs();
        List<Placed> rows = layout(tabs.get(tab).rows(), font);

        Dropdown dropdown = dropdown(rows);
        if (dropdown != null && dropdown.box().contains(x, y)) {
            accept(dropdown, suggestionScroll + (int) ((y - dropdown.box().y() - 2) / LINE));
            return;
        }
        if (closeButton().contains(x, y) || footerButton(2).contains(x, y)) {
            unfocus();
            close.run();
            return;
        }
        if (sideButton().contains(x, y)) {
            left = !left;
            return;
        }
        if (canRevert() && footerButton(0).contains(x, y)) {
            unfocus();
            revert();
            return;
        }
        if (canDelete() && footerButton(1).contains(x, y)) {
            unfocus();
            delete();
            return;
        }
        for (int i = 0; i < tabs.size(); i++) {
            if (tabBox(tabs, i, font).contains(x, y)) {
                unfocus();
                tab = i;
                scroll = 0;
                expandedColor = null;
                return;
            }
        }
        if (!content().contains(x, y)) {
            unfocus();
            return;
        }
        Box area = content();
        if (primary && contentHeight > area.h() && x >= area.x() + area.w() - 9) {
            // The scrollbar: grab the thumb, or click the track to put the thumb under the pointer.
            int top = barTop(area);
            barGrab = y >= top && y <= top + barHeight(area) ? (int) y - top : barHeight(area) / 2;
            draggingBar = true;
            dragBarTo(y);
            return;
        }
        for (Placed placed : rows) {
            if (placed.box().contains(x, y)) {
                clickRow(font, placed, x, y, primary, shift);
                return;
            }
        }
        unfocus();
    }

    private void clickRow(Font font, Placed placed, double x, double y, boolean primary, boolean shift) {
        Box row = placed.box();
        switch (placed.row()) {
            case InspectorRow.Toggle toggle -> {
                unfocus();
                boolean old = toggle.get().getAsBoolean();
                changing(toggle.id(), () -> toggle.set().accept(old));
                toggle.set().accept(!old);
            }
            case InspectorRow.Number number -> {
                if (number.slider()) {
                    unfocus();
                    if (sliderBox(row).contains(x, y)) {
                        draggedSlider = number.id();
                        slide(number, sliderBox(row), x);
                    }
                    return;
                }
                double step = number.step() * (shift ? 10 : 1);
                if (minusBox(row).contains(x, y)) {
                    unfocus();
                    set(number, number.get().getAsDouble() - step);
                } else if (plusBox(row).contains(x, y)) {
                    unfocus();
                    set(number, number.get().getAsDouble() + step);
                } else if (valueBox(row).contains(x, y)) {
                    if (!number.id().equals(focused)) {
                        focus(number.id(), format(number, number.get().getAsDouble()), false);
                        editor.selectAll();
                    }
                } else {
                    unfocus();
                }
            }
            case InspectorRow.Choice choice -> {
                unfocus();
                int count = choice.options().size();
                if (segmented(choice, row.w(), font)) {
                    for (int i = 0; i < count; i++) {
                        if (segmentBox(row, i, count).contains(x, y)) {
                            set(choice, i);
                        }
                    }
                } else if (cyclerBox(row).contains(x, y)) {
                    boolean back = !primary || x < cyclerBox(row).x() + 16;
                    set(choice, Math.floorMod(choice.get().getAsInt() + (back ? -1 : 1), count));
                }
            }
            case InspectorRow.Anchor anchor -> {
                unfocus();
                for (int line = 0; line < 3; line++) {
                    for (int column = 0; column < 3; column++) {
                        if (anchorCell(row, column, line).contains(x, y)) {
                            anchor.set().accept(ANCHORS[line][column]);
                        }
                    }
                }
            }
            case InspectorRow.Color color -> clickColor(font, color, row, x, y);
            case InspectorRow.Text text -> {
                Box box = textBox(placed, text);
                if (!box.contains(x, y)) {
                    unfocus();
                    return;
                }
                if (!text.id().equals(focused)) {
                    focus(text.id(), text.get().get(), text.lines() > 1);
                }
                suggestionsDismissed = false;
                editor.moveTo(indexAt(font, box, x, y), shift);
                selectingText = true;
                follow(font, box);
            }
            case InspectorRow.Action action -> {
                unfocus();
                if (actionBox(row).contains(x, y)) {
                    action.run().run();
                }
            }
            default -> unfocus();
        }
    }

    private void clickColor(Font font, InspectorRow.Color color, Box row, double x, double y) {
        boolean open = color.id().equals(expandedColor);
        if (y < row.y() + 20) {
            unfocus();
            if (swatchBox(row).contains(x, y)) {
                expandedColor = open ? null : color.id();
            }
            return;
        }
        if (!open) {
            return;
        }
        for (int i = 0; i < SWATCHES.length; i++) {
            if (presetBox(row, i).contains(x, y)) {
                unfocus();
                // A preset changes the hue; how transparent the colour is stays as chosen.
                int alpha = color.get().getAsInt() & 0xFF000000;
                set(color, (alpha == 0 ? 0xFF000000 : alpha) | (SWATCHES[i] & 0xFFFFFF));
                return;
            }
        }
        for (int channel = 0; channel < 4; channel++) {
            if (channelBox(row, channel).contains(x, y)) {
                unfocus();
                draggedSlider = color.id();
                draggedChannel = channel;
                slideChannel(color, channelBox(row, channel), channel, x);
                return;
            }
        }
        Box hex = hexBox(row);
        if (hex.contains(x, y)) {
            String id = color.id() + HEX_SUFFIX;
            if (!id.equals(focused)) {
                focus(id, String.format(Locale.ROOT, "#%08X", color.get().getAsInt()), false);
                editor.selectAll();
            } else {
                editor.moveTo(indexAt(font, hex, x, y), false);
                selectingText = true;
            }
        } else {
            unfocus();
        }
    }

    public boolean scroll(Font font, double x, double y, double amount) {
        Dropdown dropdown = dropdown(layout(tabs().get(tab).rows(), font));
        if (dropdown != null && dropdown.box().contains(x, y)) {
            suggestionScroll -= (int) Math.signum(amount);
            return true;
        }
        if (!panel().contains(x, y)) {
            return false;
        }
        // A small wheel step (smooth or high-resolution wheels) still moves a visible amount.
        double step = Math.signum(amount) * Math.max(1.0, Math.abs(amount)) * 22;
        scroll = Math.clamp(scroll - step, 0, Math.max(0, contentHeight - content().h()));
        return true;
    }

    public void type(Font font, CharacterEvent event) {
        int codepoint = event.codepoint();
        if (editor == null || codepoint < 32 || codepoint == 127) {
            return;
        }
        editor.insert(new String(Character.toChars(codepoint)));
        edited(font);
    }

    private void edited(Font font) {
        typed = true;
        suggestionsDismissed = false;
        suggestionIndex = -1;
        suggestionScroll = 0;
        InspectorRow row = focusedRow();
        // Numbers take effect when the field is left: halfway typed they would be clamped.
        if (row instanceof InspectorRow.Text || row instanceof InspectorRow.Color) {
            commitEditor(row);
        }
        followFocused(font);
    }

    private void followFocused(Font font) {
        Box box = focusedBox(layout(tabs().get(tab).rows(), font));
        if (box != null) {
            follow(font, box);
        }
    }

    public void key(Font font, KeyEvent event) {
        if (editor == null) {
            if (event.isEscape()) {
                close.run();
            }
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Dropdown dropdown = dropdown(layout(tabs().get(tab).rows(), font));
        int key = event.key();
        boolean shift = event.hasShiftDown();
        boolean word = event.hasControlDown();
        if (event.isEscape()) {
            if (dropdown != null) {
                suggestionsDismissed = true;
            } else {
                unfocus();
            }
            return;
        }
        if (key == InputConstants.KEY_TAB) {
            if (dropdown != null) {
                accept(dropdown, suggestionIndex >= 0 ? suggestionIndex
                        : MacroWorkbenchActionSuggestions.nextSelectableIndex(dropdown.entries(), -1, 1));
            } else {
                unfocus();
            }
            return;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (dropdown != null && suggestionIndex >= 0) {
                accept(dropdown, suggestionIndex);
            } else if (editor.isMultiline()) {
                editor.insert("\n");
                edited(font);
            } else {
                unfocus();
            }
            return;
        }
        if (dropdown != null && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            suggestionIndex = MacroWorkbenchActionSuggestions.nextSelectableIndex(dropdown.entries(), suggestionIndex,
                    key == InputConstants.KEY_UP ? -1 : 1);
            suggestionScroll = Math.clamp(suggestionScroll,
                    Math.max(0, suggestionIndex - SUGGESTION_ROWS + 1), Math.max(0, suggestionIndex - 1));
            return;
        }
        if (event.isSelectAll()) {
            editor.selectAll();
        } else if (event.isCopy() || event.isCut()) {
            if (editor.hasSelection()) {
                client.keyboardHandler.setClipboard(editor.selectedText());
                if (event.isCut()) {
                    editor.insert("");
                    edited(font);
                }
            }
        } else if (event.isPaste()) {
            editor.insert(client.keyboardHandler.getClipboard());
            edited(font);
        } else if (key == InputConstants.KEY_BACKSPACE) {
            editor.backspace();
            edited(font);
        } else if (key == InputConstants.KEY_DELETE) {
            editor.delete();
            edited(font);
        } else if (key == InputConstants.KEY_LEFT) {
            editor.left(shift, word);
            followFocused(font);
        } else if (key == InputConstants.KEY_RIGHT) {
            editor.right(shift, word);
            followFocused(font);
        } else if (key == InputConstants.KEY_UP) {
            editor.vertical(-1, shift);
            followFocused(font);
        } else if (key == InputConstants.KEY_DOWN) {
            editor.vertical(1, shift);
            followFocused(font);
        } else if (key == InputConstants.KEY_HOME) {
            editor.home(shift);
            followFocused(font);
        } else if (key == InputConstants.KEY_END) {
            editor.end(shift);
            followFocused(font);
        }
    }
}
