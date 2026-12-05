package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.utils.KeybindExtras;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Small modal of the Keyboard tab: pick a game action to also trigger from the selected key (an extra key, so the
 * action keeps its own key). Searchable, grouped by the action's category.
 */
final class KeybindActionPicker {
    private static final int ROW_H = 14;
    private static final int MAX_W = 340;
    private static final int MAX_H = 260;

    private final MacroWorkbenchScreen owner;
    private final Runnable onChanged;
    private EditBox search;
    private boolean open;
    private int scroll;
    private final me.m0dii.gui.local.ScrollbarDrag barDrag = new me.m0dii.gui.local.ScrollbarDrag();
    private int cellCode;
    private String message = "";
    private List<KeyMapping> rows = List.of();

    KeybindActionPicker(MacroWorkbenchScreen owner, Runnable onChanged) {
        this.owner = owner;
        this.onChanged = onChanged;
    }

    /** The search box; the screen registers it so that it receives typing. */
    EditBox createSearch(Font font) {
        this.search = new EditBox(font, 0, 0, 100, Theme.CONTROL_H, Component.literal("Search actions"));
        this.search.setHint(Component.literal("Search actions…"));
        this.search.setMaxLength(48);
        this.search.setResponder(v -> {
            this.scroll = 0;
            refreshRows();
        });
        this.search.visible = false;
        this.search.active = false;
        return this.search;
    }

    boolean isOpen() {
        return this.open;
    }

    void open(int cellCode) {
        this.cellCode = cellCode;
        this.open = true;
        this.scroll = 0;
        this.message = "";
        this.search.setValue("");
        this.search.visible = true;
        this.search.active = true;
        this.search.setFocused(true);
        this.owner.setFocused(this.search);
        refreshRows();
    }

    void close() {
        this.open = false;
        this.search.visible = false;
        this.search.active = false;
        this.search.setFocused(false);
    }

    private InputConstants.Key key() {
        return MacroWorkbenchCanvasUtils.isMouseCell(this.cellCode)
                ? InputConstants.Type.MOUSE.getOrCreate(this.cellCode - MacroWorkbenchCanvasUtils.MOUSE_CELL)
                : InputConstants.Type.KEYBOARD.getOrCreate(this.cellCode);
    }

    private static String categoryOf(KeyMapping mapping) {
        return mapping.getCategory().label().getString();
    }

    private static String nameOf(KeyMapping mapping) {
        return Component.translatable(mapping.getName()).getString();
    }

    private void refreshRows() {
        String needle = this.search.getValue().strip().toLowerCase(Locale.ROOT);
        List<KeyMapping> list = new ArrayList<>();
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (needle.isEmpty() || nameOf(mapping).toLowerCase(Locale.ROOT).contains(needle)
                    || categoryOf(mapping).toLowerCase(Locale.ROOT).contains(needle)) {
                list.add(mapping);
            }
        }
        list.sort((a, b) -> {
            int byCategory = categoryOf(a).compareToIgnoreCase(categoryOf(b));
            return byCategory != 0 ? byCategory : nameOf(a).compareToIgnoreCase(nameOf(b));
        });
        this.rows = list;
    }

    private int boxX() {
        return (this.owner.width - boxW()) / 2;
    }

    private int boxY() {
        return (this.owner.height - boxH()) / 2;
    }

    private int boxW() {
        return Math.min(MAX_W, this.owner.width - 24);
    }

    private int boxH() {
        return Math.min(MAX_H, this.owner.height - 24);
    }

    private int listTop() {
        return boxY() + 12 + 10 + Theme.CONTROL_H + 8;
    }

    private int listBottom() {
        return boxY() + boxH() - 20;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop()) / ROW_H);
    }

    void render(GuiGraphicsExtractor context, Font font, int mouseX, int mouseY) {
        if (!this.open) {
            return;
        }
        int x = boxX();
        int y = boxY();
        int w = boxW();
        int h = boxH();
        context.fill(0, 0, this.owner.width, this.owner.height, 0x99000000);
        ThemeDraw.card(context, x, y, w, h);
        String keyName = MacroWorkbenchCanvasUtils.keyLabel(this.cellCode);
        context.text(font, ThemeDraw.fit(font, "Also trigger on " + keyName, w - 16), x + 8, y + 8, Theme.TEXT, false);
        this.search.setX(x + 8);
        this.search.setY(y + 22);
        this.search.setWidth(w - 16);

        int top = listTop();
        int visible = visibleRows();
        this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.rows.size() - visible));
        if (this.rows.isEmpty()) {
            context.text(font, "No action matches.", x + 8, top + 2, Theme.TEXT_DIM, false);
        }
        String lastCategory = null;
        for (int i = 0; i < visible && this.scroll + i < this.rows.size(); i++) {
            KeyMapping mapping = this.rows.get(this.scroll + i);
            int rowY = top + i * ROW_H;
            boolean hovered = mouseX >= x + 6 && mouseX <= x + w - 6 && mouseY >= rowY && mouseY < rowY + ROW_H;
            if (hovered) {
                ThemeDraw.box(context, x + 6, rowY, w - 12, ROW_H - 1, Theme.SURFACE_HOVER);
            }
            String category = categoryOf(mapping);
            String current = mapping.getTranslatedKeyMessage().getString();
            int currentW = font.width(current);
            context.text(font, ThemeDraw.fit(font, nameOf(mapping), w - 28 - currentW - font.width(category) - 14), x + 10, rowY + 3,
                    hovered ? Theme.TEXT : Theme.TEXT_MUTED, false);
            context.text(font, category, x + w - 12 - currentW - 8 - font.width(category), rowY + 3, Theme.TEXT_DIM, false);
            context.text(font, current, x + w - 10 - currentW, rowY + 3, Theme.ACCENT_TEXT, false);
            lastCategory = category;
        }
        if (this.rows.size() > visible) {
            int trackX = x + w - 5;
            int trackH = listBottom() - top;
            int thumbH = Math.max(10, trackH * visible / this.rows.size());
            this.scroll = this.barDrag.drag(top, trackH, thumbH, this.rows.size() - visible, this.scroll);
            int thumbY = top + (trackH - thumbH) * this.scroll / Math.max(1, this.rows.size() - visible);
            context.fill(trackX, top, trackX + 2, top + trackH, Theme.DIVIDER);
            context.fill(trackX, thumbY, trackX + 2, thumbY + thumbH,
                    me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.barDrag.active(), trackX, thumbY, 2, thumbH));
        }
        String footer = this.message.isEmpty() ? "Click an action. It keeps its own key and also works on " + keyName + "." : this.message;
        context.text(font, ThemeDraw.fit(font, footer, w - 16), x + 8, y + h - 14, Theme.TEXT_MUTED, false);
    }

    boolean click(double mouseX, double mouseY, int button) {
        if (!this.open) {
            return false;
        }
        int x = boxX();
        int y = boxY();
        int w = boxW();
        int h = boxH();
        boolean inside = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        if (!inside) {
            close();
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        int top = listTop();
        int visibleCount = visibleRows();
        if (this.rows.size() > visibleCount && mouseX >= x + w - 10 && mouseX <= x + w - 2
                && mouseY >= top && mouseY < listBottom()) {
            int trackH = listBottom() - top;
            int thumbH = Math.max(10, trackH * visibleCount / this.rows.size());
            int thumbY = top + (trackH - thumbH) * this.scroll / Math.max(1, this.rows.size() - visibleCount);
            this.scroll = this.barDrag.pressAndScroll(mouseY, top, trackH, thumbH, thumbY, this.rows.size() - visibleCount);
            return true;
        }
        if (mouseY >= top && mouseY < top + visibleRows() * ROW_H && mouseX >= x + 6 && mouseX <= x + w - 6) {
            int index = this.scroll + (int) ((mouseY - top) / ROW_H);
            if (index >= 0 && index < this.rows.size()) {
                KeyMapping mapping = this.rows.get(index);
                String error = KeybindExtras.add(mapping, key());
                if (error == null) {
                    this.onChanged.run();
                    close();
                } else {
                    this.message = error;
                }
            }
        }
        return true;
    }

    boolean scroll(double verticalAmount) {
        if (!this.open) {
            return false;
        }
        this.scroll = Math.clamp(this.scroll + (verticalAmount > 0 ? -2 : 2), 0, Math.max(0, this.rows.size() - visibleRows()));
        return true;
    }

    /** Escape closes the picker; everything else is typed into the search box. */
    boolean key(int keyCode) {
        if (!this.open) {
            return false;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            close();
            return true;
        }
        return false;
    }
}
