package me.m0dii.layout;

import me.m0dii.gui.theme.Theme;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * A dock page you define: sections, text that shows placeholders live, buttons that send a command or message, inputs
 * that set a variable and notes. "Edit panel" turns every row into something to change.
 */
public final class CustomDockPanel extends DockPanel {
    private final DockData.Page page;
    private boolean editing;
    private final List<Integer> rowEntry = new ArrayList<>();

    public CustomDockPanel(DockData.Page page) {
        this.page = page;
    }

    public void setEditing(boolean editing) {
        this.editing = editing;
    }

    @Override
    public String id() {
        return this.page.id;
    }

    @Override
    public String icon() {
        return this.page.icon;
    }

    @Override
    public String title() {
        return this.page.name;
    }

    @Override
    public String footerLabel() {
        return this.editing ? "Done editing" : "Edit panel";
    }

    @Override
    public void footerClick() {
        this.editing = !this.editing;
    }

    /** Resolves placeholders; outside a world they stay as typed. */
    static String expand(String text) {
        Minecraft mc = Minecraft.getInstance();
        return text.isEmpty() || mc.player == null ? text : MacroPlaceholders.expand(mc, text);
    }

    static void send(String text) {
        Minecraft mc = Minecraft.getInstance();
        String raw = expand(text).trim();
        if (raw.isEmpty() || mc.player == null) {
            return;
        }
        if (raw.startsWith("/")) {
            mc.player.connection.sendCommand(raw.substring(1));
        } else {
            mc.player.connection.sendChat(raw);
        }
    }

    /** Back to the chat screen, which is where the dock is used. */
    static void backToChat() {
        Minecraft.getInstance().gui.setScreen(new ChatScreen("", false));
    }


    @Override
    protected boolean draggable() {
        return this.editing;
    }

    @Override
    protected boolean canDrag(int rowIndex) {
        return rowIndex >= 0 && rowIndex < this.rowEntry.size() && this.rowEntry.get(rowIndex) >= 0;
    }

    @Override
    protected void onReorder(int from, int to) {
        if (!canDrag(from) || !canDrag(to)) {
            return;
        }
        int entryFrom = this.rowEntry.get(from);
        int entryTo = this.rowEntry.get(to);
        if (entryFrom != entryTo) {
            this.page.entries.add(entryTo, this.page.entries.remove(entryFrom));
            DockData.save();
        }
    }
    @Override
    protected List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        this.rowEntry.clear();
        for (int i = 0; i < this.page.entries.size(); i++) {
            int index = i;
            DockData.Entry entry = this.page.entries.get(i);
            int before = rows.size();
            switch (entry.kind) {
                case DockData.SECTION -> rows.add(Row.header(entry.label));
                case DockData.BUTTON -> rows.add(Row.button(entry.label, sink -> send(entry.value)));
                case DockData.INPUT -> {
                    String shown = UserVariables.get(entry.value, "");
                    rows.add(Row.text(entry.label, shown.isEmpty() ? "set" : shown, shown.isEmpty() ? Theme.TEXT_DIM : Theme.ACCENT_TEXT,
                            sink -> Minecraft.getInstance().gui.setScreen(new DockValueScreen(entry))));
                }
                case DockData.NOTES -> {
                    if (!entry.label.isEmpty()) {
                        rows.add(Row.text(entry.label, "", 0, null));
                    }
                    for (String line : expand(entry.value).split("\n", -1)) {
                        rows.add(Row.text(line, "", 0, sink -> Minecraft.getInstance().keyboardHandler.setClipboard(line)));
                    }
                }
                default -> {
                    String shown = expand(entry.value);
                    rows.add(Row.text(entry.label, shown, Theme.TEXT,
                            sink -> Minecraft.getInstance().keyboardHandler.setClipboard(shown)));
                }
            }
            if (this.editing) {
                for (int r = before; r < rows.size(); r++) {
                    rows.set(r, rows.get(r).withAction(sink -> Minecraft.getInstance().gui.setScreen(new DockEntryScreen(this.page, index))));
                }
            }
            for (int r = before; r < rows.size(); r++) {
                this.rowEntry.add(index);
            }
        }
        if (this.editing) {
            rows.add(Row.button("+ Add entry", sink -> Minecraft.getInstance().gui.setScreen(new DockEntryScreen(this.page, -1))));
            rows.add(Row.button("Page settings", sink -> Minecraft.getInstance().gui.setScreen(new DockPageScreen(this.page))));
            this.rowEntry.add(-1);
            this.rowEntry.add(-1);
        }
        return rows;
    }
}
