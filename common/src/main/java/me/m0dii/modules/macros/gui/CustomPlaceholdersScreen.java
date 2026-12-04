package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.PlaceholderAssist;
import me.m0dii.modules.variables.CustomPlaceholders;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lists, edits and deletes the placeholders you defined ({name} expands to a template) and the saved variables
 * ({var.name}). Changes apply at once; both are kept on disk.
 */
public final class CustomPlaceholdersScreen extends Screen implements ThemedScreen {
    private static final int ROW_H = 24;
    private static final int PAD = 12;

    private final Screen parent;
    private boolean variables;
    private String selected;      // name of the entry being edited, null for a new one
    private EditBox nameBox;
    private EditBox valueBox;
    private PlaceholderAssist assist;
    private Button placeholdersTab;
    private Button variablesTab;
    private Button deleteButton;
    private int listScroll;
    private long deleteArmedUntil;
    private String status = "";
    private int statusColor = Theme.TEXT_MUTED;

    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int formX;
    private int formW;

    public CustomPlaceholdersScreen(Screen parent) {
        super(Component.literal("Custom placeholders"));
        this.parent = parent;
    }

    // ---- Layout -----------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.listX = PAD;
        this.listY = 62;
        this.listW = Math.clamp(this.width / 3, 140, 240);
        this.listH = this.height - this.listY - PAD;
        this.formX = this.listX + this.listW + PAD;
        this.formW = this.width - this.formX - PAD;

        int hw = 56;
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width - PAD - hw, 8, hw, Theme.CONTROL_H).build()));
        this.placeholdersTab = Button.builder(Component.literal("Placeholders"), b -> switchMode(false))
                .bounds(PAD, 34, 110, Theme.CONTROL_H).build();
        this.variablesTab = Button.builder(Component.literal("Variables"), b -> switchMode(true))
                .bounds(PAD + 114, 34, 90, Theme.CONTROL_H).build();
        addRenderableWidget(this.placeholdersTab);
        addRenderableWidget(this.variablesTab);

        int y = this.listY + 14;
        this.nameBox = new EditBox(this.font, this.formX, y, this.formW, Theme.CONTROL_H, Component.literal("Name"));
        this.nameBox.setMaxLength(64);
        addRenderableWidget(this.nameBox);
        y += Theme.CONTROL_H + 20;
        this.valueBox = new EditBox(this.font, this.formX, y, this.formW, Theme.CONTROL_H, Component.literal("Value"));
        this.valueBox.setMaxLength(this.variables ? UserVariables.MAX_VALUE_LENGTH : 2000);
        this.assist = new PlaceholderAssist(this.valueBox);
        addRenderableWidget(this.valueBox);
        y += Theme.CONTROL_H + 44;

        int bw = Math.clamp((this.formW - 8) / 3, 60, 100);
        addRenderableWidget(Button.builder(Component.literal("+ New"), b -> startNew())
                .bounds(this.formX, y, bw, Theme.CONTROL_H).build());
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal("Save"), b -> save())
                .bounds(this.formX + bw + 4, y, bw, Theme.CONTROL_H).build()));
        this.deleteButton = ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> delete())
                .bounds(this.formX + (bw + 4) * 2, y, bw, Theme.CONTROL_H).build());
        addRenderableWidget(this.deleteButton);

        applyModeLabels();
        loadSelection();
    }

    private void applyModeLabels() {
        ThemedWidgets.selected(this.placeholdersTab, !this.variables);
        ThemedWidgets.selected(this.variablesTab, this.variables);
        this.nameBox.setHint(Component.literal(this.variables ? "variable name, e.g. kills" : "placeholder name, e.g. hpbar"));
        this.valueBox.setHint(Component.literal(this.variables ? "value" : "template, e.g. {hp}/{max_hp}  (type { for suggestions)"));
        this.valueBox.setMaxLength(this.variables ? UserVariables.MAX_VALUE_LENGTH : 2000);
    }

    private void switchMode(boolean toVariables) {
        if (this.variables == toVariables) {
            return;
        }
        this.variables = toVariables;
        this.selected = null;
        this.listScroll = 0;
        this.status = "";
        applyModeLabels();
        loadSelection();
    }

    private Map<String, String> entries() {
        return this.variables ? UserVariables.all() : CustomPlaceholders.all();
    }

    private void loadSelection() {
        if (this.selected != null) {
            String value = entries().get(this.selected);
            if (value != null) {
                this.nameBox.setValue(this.selected);
                this.valueBox.setValue(value);
                return;
            }
            this.selected = null;
        }
        this.nameBox.setValue("");
        this.valueBox.setValue("");
    }

    private void startNew() {
        this.selected = null;
        this.nameBox.setValue("");
        this.valueBox.setValue("");
        this.status = "";
        setFocused(this.nameBox);
        this.nameBox.setFocused(true);
    }

    // ---- Actions ----------------------------------------------------------------------------------------------

    private void flash(String text, int color) {
        this.status = text;
        this.statusColor = color;
    }

    private void save() {
        String name = this.nameBox.getValue().trim();
        String value = this.valueBox.getValue();
        boolean ok;
        if (this.variables) {
            ok = UserVariables.validName(name) && UserVariables.set(name, value);
        } else {
            ok = CustomPlaceholders.validName(name) && !value.isBlank() && CustomPlaceholders.define(name, value);
        }
        if (!ok) {
            flash(this.variables ? "Invalid name: use letters, digits, _ . - (max 64)."
                    : "Invalid: the name must start with a letter (not var.*) and the template cannot be empty.", Theme.DANGER);
            return;
        }
        if (this.selected != null && !this.selected.equals(name)) {
            if (this.variables) {
                UserVariables.remove(this.selected);
            } else {
                CustomPlaceholders.remove(this.selected);
            }
        }
        this.selected = name;
        flash("Saved " + (this.variables ? "{var." + name + "}" : "{" + name + "}") + ".", Theme.SUCCESS);
    }

    private void delete() {
        if (this.selected == null) {
            flash("Select an entry in the list first.", Theme.TEXT_MUTED);
            return;
        }
        long now = System.currentTimeMillis();
        if (now > this.deleteArmedUntil) {
            this.deleteArmedUntil = now + 3000L;
            flash("Click Delete again within 3 seconds to remove '" + this.selected + "'.", Theme.WARNING);
            return;
        }
        this.deleteArmedUntil = 0L;
        String name = this.selected;
        if (this.variables) {
            UserVariables.remove(name);
        } else {
            CustomPlaceholders.remove(name);
        }
        flash("Deleted '" + name + "'.", Theme.WARNING);
        startNew();
        this.status = "Deleted '" + name + "'.";
        this.statusColor = Theme.WARNING;
    }

    // ---- Rendering --------------------------------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SURFACE);
        context.text(this.font, "Your placeholders and variables", PAD, 12, Theme.TEXT, false);

        Map<String, String> all = entries();
        List<String> names = new ArrayList<>(all.keySet());
        int visible = Math.max(1, (this.listH - 4) / ROW_H);
        this.listScroll = Math.clamp(this.listScroll, 0, Math.max(0, names.size() - visible));
        ThemeDraw.card(context, this.listX, this.listY, this.listW, this.listH);
        if (names.isEmpty()) {
            context.text(this.font, this.font.plainSubstrByWidth(this.variables ? "No variables yet." : "No custom placeholders yet.", this.listW - 16),
                    this.listX + 8, this.listY + 8, Theme.TEXT_MUTED, false);
            context.text(this.font, this.font.plainSubstrByWidth("Fill the form and press Save.", this.listW - 16),
                    this.listX + 8, this.listY + 20, Theme.TEXT_DIM, false);
        }
        for (int i = 0; i < visible && this.listScroll + i < names.size(); i++) {
            String name = names.get(this.listScroll + i);
            int y = this.listY + 2 + i * ROW_H;
            boolean isSelected = name.equals(this.selected);
            boolean hover = mouseX >= this.listX && mouseX < this.listX + this.listW && mouseY >= y && mouseY < y + ROW_H;
            if (isSelected) {
                context.fill(this.listX + 1, y, this.listX + this.listW - 1, y + ROW_H, Theme.ACCENT_SOFT);
            } else if (hover) {
                context.fill(this.listX + 1, y, this.listX + this.listW - 1, y + ROW_H, Theme.SURFACE_HOVER);
            }
            String shown = this.variables ? "{var." + name + "}" : "{" + name + "}";
            context.text(this.font, this.font.plainSubstrByWidth(shown, this.listW - 16), this.listX + 8, y + 3, Theme.TEXT, false);
            context.text(this.font, this.font.plainSubstrByWidth(all.get(name).replace('\n', ' '), this.listW - 16), this.listX + 8, y + 13, Theme.TEXT_MUTED, false);
        }
        if (names.size() > visible) {
            int trackH = this.listH - 4;
            int barH = Math.max(12, trackH * visible / names.size());
            int barY = this.listY + 2 + (trackH - barH) * this.listScroll / Math.max(1, names.size() - visible);
            context.fill(this.listX + this.listW - 4, this.listY + 2, this.listX + this.listW - 1, this.listY + 2 + trackH, Theme.DIVIDER);
            context.fill(this.listX + this.listW - 4, barY, this.listX + this.listW - 1, barY + barH, Theme.BORDER_STRONG);
        }

        // form labels and help
        context.text(this.font, "Name", this.formX, this.listY + 2, Theme.TEXT_MUTED, false);
        context.text(this.font, this.variables ? "Value" : "Template", this.formX, this.nameBox.getY() + Theme.CONTROL_H + 6, Theme.TEXT_MUTED, false);
        int helpY = this.valueBox.getY() + Theme.CONTROL_H + 6;
        String preview;
        int previewColor = Theme.TEXT_DIM;
        if (this.variables) {
            String name = this.nameBox.getValue().trim();
            preview = UserVariables.validName(name) ? "Use it as {var." + name + "}  or  {var." + name + ":fallback}" : "Use it as {var.<name>}";
        } else {
            String template = this.valueBox.getValue();
            String resolved = template.isBlank() || this.minecraft == null || this.minecraft.player == null ? null : MacroPlaceholders.expand(this.minecraft, template);
            preview = resolved == null ? "Preview appears here when you are in a world." : "Now: " + resolved.replace('\n', ' ');
            previewColor = resolved == null ? Theme.TEXT_DIM : Theme.SUCCESS;
        }
        context.text(this.font, this.font.plainSubstrByWidth(preview, this.formW), this.formX, helpY, previewColor, false);
        context.text(this.font, this.font.plainSubstrByWidth(this.variables
                        ? "Variables are saved and shared with rules, macros, scripts and the HUD."
                        : "The template may use {placeholders} and functions like {round(player.x,1)}.", this.formW),
                this.formX, helpY + 12, Theme.TEXT_DIM, false);
        if (!this.status.isEmpty()) {
            context.text(this.font, this.font.plainSubstrByWidth(this.status, this.formW), this.formX,
                    this.deleteButton.getY() + Theme.CONTROL_H + 10, this.statusColor, false);
        }
        this.deleteButton.setMessage(Component.literal(System.currentTimeMillis() < this.deleteArmedUntil ? "Sure?" : "Delete"));

        super.extractRenderState(context, mouseX, mouseY, delta);
        if (this.valueBox.isFocused() && !this.variables) {
            this.assist.renderSuggestions(context, this.font, false);
        }
    }

    // ---- Input ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && click.x() >= this.listX && click.x() < this.listX + this.listW
                && click.y() >= this.listY && click.y() < this.listY + this.listH) {
            List<String> names = new ArrayList<>(entries().keySet());
            int index = this.listScroll + (int) ((click.y() - this.listY - 2) / ROW_H);
            if (index >= 0 && index < names.size()) {
                this.selected = names.get(index);
                this.status = "";
                loadSelection();
            }
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX < this.listX + this.listW) {
            this.listScroll = Math.max(0, this.listScroll - (int) Math.signum(verticalAmount) * 2);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (this.valueBox.isFocused() && !this.variables && this.assist.keyPressed(input.input())) {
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
        Minecraft.getInstance().gui.setScreen(this.parent);
    }
}
