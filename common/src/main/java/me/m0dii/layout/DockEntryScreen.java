package me.m0dii.layout;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.macros.PlaceholderAssist;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Adds or changes one entry of a dock page: its kind, label and value, and where it sits in the list. */
public final class DockEntryScreen extends Screen implements ThemedScreen {
    private static final int FORM_W = 280;

    private final DockData.Page page;
    private final int index;
    private String kind;
    private String label;
    private String value;
    private EditBox labelBox;
    private EditBox valueBox;
    private MultiLineEditBox notesBox;
    private PlaceholderAssist assist;
    private long deleteArmedUntil;
    private Button deleteButton;
    private String status = "";

    /** @param index the entry to change, or -1 to add a new one at the end */
    public DockEntryScreen(DockData.Page page, int index) {
        super(Component.literal("Dock entry"));
        this.page = page;
        this.index = index;
        DockData.Entry entry = index >= 0 ? page.entries.get(index) : new DockData.Entry(DockData.TEXT, "", "");
        this.kind = entry.kind;
        this.label = entry.label;
        this.value = entry.value;
    }

    private int top() {
        return Math.max(24, ClientViewport.centerY(this.height) - 105);
    }

    private int formX() {
        return ClientViewport.centerX(this.width) - FORM_W / 2;
    }

    @Override
    protected void init() {
        int x = formX();
        int y = top();
        addRenderableWidget(ThemedWidgets.selected(Button.builder(Component.literal("Type: " + kindName(this.kind)), b -> cycleKind())
                .bounds(x, y, FORM_W, Theme.CONTROL_H).build(), false));
        y += Theme.CONTROL_H + 16;
        this.labelBox = new EditBox(this.font, x, y, FORM_W, Theme.CONTROL_H, Component.literal("Label"));
        this.labelBox.setMaxLength(80);
        this.labelBox.setValue(this.label);
        this.labelBox.setHint(Component.literal(this.kind.equals(DockData.SECTION) ? "section title" : "label"));
        addRenderableWidget(this.labelBox);
        y += Theme.CONTROL_H + 16;
        this.valueBox = null;
        this.notesBox = null;
        this.assist = null;
        if (this.kind.equals(DockData.NOTES)) {
            this.notesBox = new MultiLineEditBox.Builder().setX(x).setY(y)
                    .setPlaceholder(Component.literal("one line per row, placeholders like {pos.x} work"))
                    .build(this.font, FORM_W, 64, Component.literal("Notes"));
            this.notesBox.setCharacterLimit(2000);
            this.notesBox.setValue(this.value);
            addRenderableWidget(this.notesBox);
            y += 64 + 16;
        } else if (!this.kind.equals(DockData.SECTION)) {
            this.valueBox = new EditBox(this.font, x, y, FORM_W, Theme.CONTROL_H, Component.literal("Value"));
            this.valueBox.setMaxLength(2000);
            this.valueBox.setValue(this.value);
            this.valueBox.setHint(Component.literal(switch (this.kind) {
                case DockData.BUTTON -> "/command or chat message";
                case DockData.INPUT -> "variable name";
                default -> "text, e.g. {pos.xf}  (type { for suggestions)";
            }));
            if (!this.kind.equals(DockData.INPUT)) {
                this.assist = new PlaceholderAssist(this.valueBox);
            }
            addRenderableWidget(this.valueBox);
            y += Theme.CONTROL_H + 16;
        }
        y += 14;
        int bw = (FORM_W - 8) / 3;
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal("Save"), b -> save())
                .bounds(x, y, bw, Theme.CONTROL_H).build()));
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(x + bw + 4, y, bw, Theme.CONTROL_H).build());
        this.deleteButton = ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> delete())
                .bounds(x + (bw + 4) * 2, y, bw, Theme.CONTROL_H).build());
        this.deleteButton.active = this.index >= 0;
        addRenderableWidget(this.deleteButton);
    }

    private static String kindName(String kind) {
        return switch (kind) {
            case DockData.SECTION -> "Section";
            case DockData.BUTTON -> "Button";
            case DockData.INPUT -> "Input";
            case DockData.NOTES -> "Text area";
            default -> "Text";
        };
    }

    private void capture() {
        this.label = this.labelBox.getValue();
        if (this.notesBox != null) {
            this.value = this.notesBox.getValue();
        } else if (this.valueBox != null) {
            this.value = this.valueBox.getValue();
        }
    }

    private void cycleKind() {
        capture();
        this.kind = DockData.KINDS.get((DockData.KINDS.indexOf(this.kind) + 1) % DockData.KINDS.size());
        rebuildWidgets();
    }

    private boolean valid() {
        if (this.kind.equals(DockData.INPUT) && !UserVariables.validName(this.value.trim())) {
            this.status = "An input needs a variable name (letters, digits, _ . -), used as {var.name}.";
            return false;
        }
        return true;
    }

    private void save() {
        capture();
        if (!valid()) {
            return;
        }
        DockData.Entry entry = new DockData.Entry(this.kind, this.label.trim(), this.kind.equals(DockData.SECTION) ? "" : this.value.trim());
        if (this.index >= 0) {
            this.page.entries.set(this.index, entry);
        } else if (DockData.canAddEntry(this.page)) {
            this.page.entries.add(entry);
        }
        DockData.save();
        onClose();
    }

    private void delete() {
        if (System.currentTimeMillis() >= this.deleteArmedUntil) {
            this.deleteArmedUntil = System.currentTimeMillis() + 2500;
            return;
        }
        this.page.entries.remove(this.index);
        DockData.save();
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        ThemeDraw.window(context, formX() - 12, top() - 24, FORM_W + 24, this.deleteButton.getY() + Theme.CONTROL_H + 34 - (top() - 24));
        int x = formX();
        int top = top();
        context.text(this.font, (this.index >= 0 ? "Change entry in " : "New entry in ") + this.page.name, x, top - 12, Theme.TEXT, false);
        int y = top + Theme.CONTROL_H + 4;
        context.text(this.font, "Label", x, y, Theme.TEXT_MUTED, false);
        y += Theme.CONTROL_H + 16;
        if (!this.kind.equals(DockData.SECTION)) {
            context.text(this.font, switch (this.kind) {
                case DockData.BUTTON -> "Sends when clicked";
                case DockData.INPUT -> "Variable it sets";
                case DockData.NOTES -> "Text";
                default -> "Shows (placeholders update live)";
            }, x, y - 12, Theme.TEXT_MUTED, false);
        }
        if (this.valueBox != null && this.valueBox.isFocused() && this.assist != null) {
            String preview = this.assist.preview();
            if (preview != null) {
                context.text(this.font, this.font.plainSubstrByWidth("Now: " + preview, FORM_W), x, this.valueBox.getY() + Theme.CONTROL_H + 4, Theme.SUCCESS, false);
            }
        }
        if (!this.status.isEmpty()) {
            context.text(this.font, this.font.plainSubstrByWidth(this.status, FORM_W), x, this.deleteButton.getY() + Theme.CONTROL_H + 8, Theme.WARNING, false);
        }
        this.deleteButton.setMessage(Component.literal(System.currentTimeMillis() < this.deleteArmedUntil ? "Sure?" : "Delete"));
        super.extractRenderState(context, mouseX, mouseY, delta);
        if (this.valueBox != null && this.valueBox.isFocused() && this.assist != null) {
            this.assist.renderSuggestions(context, this.font, false);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (this.valueBox != null && this.valueBox.isFocused() && this.assist != null && this.assist.keyPressed(input.input())) {
            return true;
        }
        if (input.input() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        CustomDockPanel.backToChat();
    }
}
