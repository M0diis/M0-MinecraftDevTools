package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.modules.macros.PlaceholderAssist;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A list of steps instead of commands typed with ";" between them. A step is a command, a wait (in ticks) or a
 * condition (if ... then ... else ...); they are stored as plain macro lines (`wait:20`, `if:cond::then:else:other`).
 * Every text box suggests placeholders after "{" and the focused one previews what it resolves to.
 */
final class CommandBuilder {
    private static final int ROW_H = 22;
    private static final int BTN = 16;
    private static final int TAG_W = 30;

    private enum Kind {
        COMMAND("Run", 0xFF8CB8FF), WAIT("Wait", 0xFFFFC857), IF("If", 0xFFB48CFF);

        final String tag;
        final int color;

        Kind(String tag, int color) {
            this.tag = tag;
            this.color = color;
        }
    }

    private static final class Row {
        final Kind kind;
        final EditBox[] boxes;
        final PlaceholderAssist[] assists;

        Row(Kind kind, EditBox[] boxes) {
            this.kind = kind;
            this.boxes = boxes;
            this.assists = new PlaceholderAssist[boxes.length];
            for (int i = 0; i < boxes.length; i++) {
                this.assists[i] = new PlaceholderAssist(boxes[i]);
            }
        }
    }

    private final Font font;
    private final Consumer<List<String>> onApply;
    private final Runnable onClose;
    private final List<Row> rows = new ArrayList<>();
    private int scroll;
    private final me.m0dii.gui.local.ScrollbarDrag barDrag = new me.m0dii.gui.local.ScrollbarDrag();
    private int x;
    private int y;
    private int w;
    private int h;
    private int listTop;
    private int listBottom;
    private Row focusedRow;
    private int focusedBox;

    CommandBuilder(Font font, List<String> initial, Consumer<List<String>> onApply, Runnable onClose) {
        this.font = font;
        this.onApply = onApply;
        this.onClose = onClose;
        if (initial != null) {
            for (String command : initial) {
                if (command != null && !command.isBlank()) {
                    rows.add(parse(command.trim()));
                }
            }
        }
        if (rows.isEmpty()) {
            rows.add(newRow(Kind.COMMAND, ""));
        }
        focus(rows.get(rows.size() - 1), 0);
    }

    // ---- model ----------------------------------------------------------------------------------------------------

    private EditBox box(String hint, String value) {
        EditBox box = new EditBox(this.font, 0, 0, 100, ROW_H - 4, Component.literal(hint));
        box.setMaxLength(2000);
        box.setHint(Component.literal(hint));
        box.setValue(value);
        return box;
    }

    private Row newRow(Kind kind, String text) {
        return switch (kind) {
            case COMMAND -> new Row(kind, new EditBox[]{box("/command or message, { for placeholders", text)});
            case WAIT -> {
                EditBox ticks = box("ticks", text.isEmpty() ? "20" : text);
                ticks.setMaxLength(6);
                yield new Row(kind, new EditBox[]{ticks});
            }
            case IF -> {
                String[] parts = text.split("\u0000", -1);
                yield new Row(kind, new EditBox[]{box("{player.hp} < 10", parts.length > 0 ? parts[0] : ""),
                        box("/command", parts.length > 1 ? parts[1] : ""), box("else (optional)", parts.length > 2 ? parts[2] : "")});
            }
        };
    }

    private Row parse(String command) {
        String lower = command.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("wait:")) {
            return newRow(Kind.WAIT, command.substring(5).trim());
        }
        if (lower.startsWith("if:")) {
            String rest = command.substring(3);
            int split = rest.indexOf("::");
            if (split > 0) {
                String cond = rest.substring(0, split).trim();
                String branches = rest.substring(split + 2);
                int elseAt = branches.indexOf(":else:");
                String then = elseAt >= 0 ? branches.substring(0, elseAt) : branches;
                String otherwise = elseAt >= 0 ? branches.substring(elseAt + 6) : "";
                return newRow(Kind.IF, cond + "\u0000" + then.trim() + "\u0000" + otherwise.trim());
            }
        }
        return newRow(Kind.COMMAND, command);
    }

    private static String digits(String text) {
        return text.chars().filter(Character::isDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static String serialize(Row row) {
        String first = row.boxes[0].getValue().trim();
        return switch (row.kind) {
            case COMMAND -> first;
            case WAIT -> digits(first).isEmpty() ? "" : "wait:" + digits(first);
            case IF -> {
                String then = row.boxes[1].getValue().trim();
                String otherwise = row.boxes[2].getValue().trim();
                yield first.isEmpty() || then.isEmpty() ? "" : "if:" + first + "::" + then
                        + (otherwise.isEmpty() ? "" : ":else:" + otherwise);
            }
        };
    }

    List<String> commands() {
        List<String> out = new ArrayList<>();
        for (Row row : rows) {
            String line = serialize(row);
            if (!line.isEmpty()) {
                out.add(line);
            }
        }
        return out;
    }

    private void addRow(Kind kind) {
        Row row = newRow(kind, "");
        int at = focusedRow == null ? rows.size() : rows.indexOf(focusedRow) + 1;
        rows.add(at, row);
        focus(row, 0);
    }

    // ---- focus and layout -----------------------------------------------------------------------------------------

    private void focus(Row row, int boxIndex) {
        for (Row each : rows) {
            for (int i = 0; i < each.boxes.length; i++) {
                each.boxes[i].setFocused(each == row && i == boxIndex);
            }
        }
        this.focusedRow = row;
        this.focusedBox = boxIndex;
        int index = rows.indexOf(row);
        int visible = visibleRows();
        if (index < scroll) {
            scroll = index;
        } else if (index >= scroll + visible) {
            scroll = index - visible + 1;
        }
    }

    private int visibleRows() {
        return Math.max(1, (listBottom - listTop) / ROW_H);
    }

    private void layout(int screenW, int screenH) {
        w = Math.min(screenW - 24, 500);
        h = Math.min(screenH - 24, 330);
        x = (screenW - w) / 2;
        y = (screenH - h) / 2;
        listTop = y + 36;
        listBottom = y + h - 62;
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visibleRows()));
    }

    private int buttonsX() {
        return x + w - 12 - BTN * 3 - 4;
    }

    /** Positions the boxes of a row; returns the x of the "then" and "else" labels (only meaningful for If rows). */
    private int[] place(Row row, int ry) {
        int left = x + 10 + 16 + TAG_W;
        int right = buttonsX() - 6;
        int avail = right - left;
        int by = ry + 1;
        int[] labels = {0, 0};
        switch (row.kind) {
            case COMMAND -> set(row.boxes[0], left, by, avail);
            case WAIT -> {
                set(row.boxes[0], left, by, 60);
                labels[0] = left + 66;
            }
            case IF -> {
                int thenLabel = font.width("then") + 8;
                int elseLabel = font.width("else") + 8;
                int usable = avail - thenLabel - elseLabel;
                int cond = usable * 36 / 100;
                int then = usable * 36 / 100;
                int other = usable - cond - then;
                set(row.boxes[0], left, by, cond);
                labels[0] = left + cond + 4;
                set(row.boxes[1], left + cond + thenLabel, by, then);
                labels[1] = left + cond + thenLabel + then + 4;
                set(row.boxes[2], left + cond + thenLabel + then + elseLabel, by, other);
            }
        }
        return labels;
    }

    private static void set(EditBox box, int bx, int by, int bw) {
        box.setX(bx);
        box.setY(by);
        box.setWidth(Math.max(20, bw));
        box.setHeight(ROW_H - 4);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    void render(GuiGraphicsExtractor context, int screenW, int screenH, int mouseX, int mouseY) {
        layout(screenW, screenH);
        context.fill(0, 0, screenW, screenH, 0xA0000000);
        ThemeDraw.card(context, x, y, w, h);
        context.text(font, "Command builder", x + 10, y + 8, Theme.TEXT, false);
        context.text(font, ThemeDraw.fit(font, "Steps run top to bottom. Type { for placeholders, Tab completes.", w - 20),
                x + 10, y + 20, Theme.TEXT_MUTED, false);

        int visible = visibleRows();
        int bx = buttonsX();
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            int index = scroll + i;
            Row row = rows.get(index);
            int ry = listTop + i * ROW_H;
            context.text(font, Integer.toString(index + 1), x + 10, ry + 7, Theme.TEXT_DIM, false);
            context.text(font, row.kind.tag, x + 26, ry + 7, row.kind.color, false);
            int[] labels = place(row, ry);
            for (EditBox box : row.boxes) {
                box.extractRenderState(context, mouseX, mouseY, 0f);
            }
            if (row.kind == Kind.WAIT) {
                int ticks = parseInt(row.boxes[0].getValue());
                context.text(font, ticks <= 0 ? "ticks" : "ticks (" + (ticks / 20.0) + "s)", labels[0], ry + 7, Theme.TEXT_DIM, false);
            } else if (row.kind == Kind.IF) {
                context.text(font, "then", labels[0], ry + 7, Theme.TEXT_DIM, false);
                context.text(font, "else", labels[1], ry + 7, Theme.TEXT_DIM, false);
            }
            button(context, bx, ry + 2, BTN, BTN, "▲", index > 0, mouseX, mouseY, false, false);
            button(context, bx + BTN + 2, ry + 2, BTN, BTN, "▼", index < rows.size() - 1, mouseX, mouseY, false, false);
            button(context, bx + (BTN + 2) * 2, ry + 2, BTN, BTN, "×", true, mouseX, mouseY, true, false);
        }
        if (rows.size() > visible) {
            int trackH = listBottom - listTop;
            int thumbH = Math.max(12, trackH * visible / rows.size());
            scroll = barDrag.drag(listTop, trackH, thumbH, rows.size() - visible, scroll);
            int thumbY = listTop + (trackH - thumbH) * scroll / Math.max(1, rows.size() - visible);
            context.fill(x + w - 6, thumbY, x + w - 4, thumbY + thumbH,
                    me.m0dii.gui.local.ScrollbarDrag.thumbColor(barDrag.active(), x + w - 6, thumbY, 2, thumbH));
        }

        PlaceholderAssist assist = focusedAssist();
        if (assist != null) {
            EditBox active = focusedRow.boxes[focusedBox];
            boolean above = active.getY() - 12 * assist.suggestions().size() > y + 30;
            assist.renderSuggestions(context, font, above);
        }

        String preview = assist == null ? null : assist.preview();
        int footY = y + h - 52;
        ThemeDraw.hDivider(context, x + 1, footY, w - 2);
        context.text(font, ThemeDraw.fit(font, preview == null ? "Preview: nothing to resolve" : "Preview: " + preview, w - 20),
                x + 10, footY + 6, preview == null ? Theme.TEXT_DIM : 0xFF8CFF8C, false);
        int by = y + h - 26;
        int addW = Math.min(70, (w - 20 - 130 - 12) / 3);
        button(context, x + 10, by, addW, 18, "+ Run", true, mouseX, mouseY, false, false);
        button(context, x + 10 + addW + 4, by, addW, 18, "+ Wait", true, mouseX, mouseY, false, false);
        button(context, x + 10 + (addW + 4) * 2, by, addW, 18, "+ If", true, mouseX, mouseY, false, false);
        button(context, x + w - 10 - 60 * 2 - 6, by, 60, 18, "Cancel", true, mouseX, mouseY, false, false);
        button(context, x + w - 10 - 60, by, 60, 18, "Apply", true, mouseX, mouseY, false, true);
    }

    private PlaceholderAssist focusedAssist() {
        return focusedRow != null && rows.contains(focusedRow) ? focusedRow.assists[focusedBox] : null;
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void button(GuiGraphicsExtractor c, int bx, int by, int bw, int bh, String label, boolean enabled, int mx, int my,
                        boolean danger, boolean primary) {
        boolean hover = enabled && in(mx, my, bx, by, bw, bh);
        int bg = primary ? Theme.ACCENT : Theme.SURFACE_RAISED;
        if (hover) {
            bg = primary ? Theme.ACCENT_TEXT : Theme.SURFACE_HOVER;
        }
        ThemeDraw.box(c, bx, by, bw, bh, bg);
        ThemeDraw.outline(c, bx, by, bw, bh, Theme.BORDER);
        int color = !enabled ? Theme.TEXT_DIM : danger && hover ? 0xFFFF6666 : Theme.TEXT;
        ThemeDraw.textCentered(c, font, label, bx, by, bw, bh, color);
    }

    private static boolean in(double px, double py, int bx, int by, int bw, int bh) {
        return px >= bx && px < bx + bw && py >= by && py < by + bh;
    }

    // ---- input ----------------------------------------------------------------------------------------------------

    boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        if (!in(mx, my, x, y, w, h)) {
            return true;
        }
        int by = y + h - 26;
        int addW = Math.min(70, (w - 20 - 130 - 12) / 3);
        if (in(mx, my, x + 10, by, addW, 18)) {
            addRow(Kind.COMMAND);
            return true;
        }
        if (in(mx, my, x + 10 + addW + 4, by, addW, 18)) {
            addRow(Kind.WAIT);
            return true;
        }
        if (in(mx, my, x + 10 + (addW + 4) * 2, by, addW, 18)) {
            addRow(Kind.IF);
            return true;
        }
        if (in(mx, my, x + w - 10 - 60, by, 60, 18)) {
            onApply.accept(commands());
            onClose.run();
            return true;
        }
        if (in(mx, my, x + w - 10 - 60 * 2 - 6, by, 60, 18)) {
            onClose.run();
            return true;
        }
        int visible = visibleRows();
        if (rows.size() > visible && mx >= x + w - 10 && mx < x + w - 1 && my >= listTop && my < listBottom) {
            int trackH = listBottom - listTop;
            int thumbH = Math.max(12, trackH * visible / rows.size());
            int thumbY = listTop + (trackH - thumbH) * scroll / Math.max(1, rows.size() - visible);
            scroll = barDrag.pressAndScroll(my, listTop, trackH, thumbH, thumbY, rows.size() - visible);
            return true;
        }
        int bx = buttonsX();
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            int index = scroll + i;
            int ry = listTop + i * ROW_H;
            if (in(mx, my, bx, ry + 2, BTN, BTN) && index > 0) {
                rows.add(index - 1, rows.remove(index));
                return true;
            }
            if (in(mx, my, bx + BTN + 2, ry + 2, BTN, BTN) && index < rows.size() - 1) {
                rows.add(index + 1, rows.remove(index));
                return true;
            }
            if (in(mx, my, bx + (BTN + 2) * 2, ry + 2, BTN, BTN)) {
                rows.remove(index);
                if (rows.isEmpty()) {
                    rows.add(newRow(Kind.COMMAND, ""));
                }
                focus(rows.get(Math.min(index, rows.size() - 1)), 0);
                return true;
            }
            Row row = rows.get(index);
            for (int b = 0; b < row.boxes.length; b++) {
                EditBox box = row.boxes[b];
                if (in(mx, my, box.getX(), box.getY(), box.getWidth(), box.getHeight())) {
                    focus(row, b);
                    box.mouseClicked(click, doubled);
                    return true;
                }
            }
        }
        return true;
    }

    boolean mouseScrolled(double amount) {
        scroll = Math.max(0, scroll - (int) Math.signum(amount));
        return true;
    }

    boolean charTyped(CharacterEvent event) {
        if (focusedRow != null) {
            focusedRow.boxes[focusedBox].charTyped(event);
        }
        return true;
    }

    boolean keyPressed(KeyEvent event) {
        int key = event.input();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose.run();
            return true;
        }
        if (focusedRow == null) {
            return true;
        }
        if (focusedAssist() != null && focusedAssist().keyPressed(key)) {
            return true;
        }
        int index = rows.indexOf(focusedRow);
        EditBox active = focusedRow.boxes[focusedBox];
        if (key == InputConstants.KEY_TAB && focusedRow.boxes.length > 1) {
            focus(focusedRow, (focusedBox + 1) % focusedRow.boxes.length);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            addRow(Kind.COMMAND);
        } else if (key == InputConstants.KEY_BACKSPACE && active.getValue().isEmpty() && focusedRow.boxes.length == 1
                && rows.size() > 1) {
            rows.remove(index);
            focus(rows.get(Math.max(0, index - 1)), 0);
        } else if (key == InputConstants.KEY_DOWN && index < rows.size() - 1) {
            focus(rows.get(index + 1), 0);
        } else if (key == InputConstants.KEY_UP && index > 0) {
            focus(rows.get(index - 1), 0);
        } else {
            active.keyPressed(event);
        }
        return true;
    }
}
