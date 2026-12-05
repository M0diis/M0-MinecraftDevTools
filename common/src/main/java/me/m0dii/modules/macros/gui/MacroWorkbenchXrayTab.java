package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.cavefinder.CaveFinderModule;
import me.m0dii.modules.xray.XrayManager;
import me.m0dii.modules.xray.XrayModule;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Workbench "X-Ray" tab: the blocks that show through walls with their colours, the search range and the on/off
 * switch; opened by the X-Ray menu key.
 */
final class MacroWorkbenchXrayTab {
    private static final int GAP = Theme.GAP_S;
    private static final int[] PALETTE = {
            0x55FF55, 0x00FF66, 0x00FFFF, 0x55FFFF, 0x33CCFF, 0x4FA8FF,
            0xFF4444, 0xCC0000, 0xFFAA00, 0xFFD54A, 0xFFEE58, 0xA1887F,
            0xCE93D8, 0xAB47BC, 0xF06292, 0xFFFFFF, 0xB0BEC5, 0x78909C
    };
    private static final int SWATCH = 16;
    private static final int SWATCH_SMALL = 12;
    private static final int SWATCH_GAP = 4;

    private static String selectedId;

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);
    private final List<String> ids = new ArrayList<>();

    private Button moduleToggle;
    private Button caveToggle;
    private Button caveRange;
    private Button caveWalls;
    private Button caveLine;
    private EditBox rangeField;
    private EditBox addField;
    private EditBox hexField;
    private Button enabledButton;
    private Button removeButton;
    private Button setHexButton;
    private int paneX;
    private int paneY;
    private int paneW;
    private int paneH;
    private int swatchTop;
    private boolean compact;
    private String status = "";
    private String armedRemove;
    private String hexFor;

    MacroWorkbenchXrayTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.list.setRowHeight(20);
        this.list.setAllowNoSelection(true);
        this.list.setEmptyText("No blocks yet. Type an id such as minecraft:diamond_ore and press Add.");
        this.list.setRowPainter(this::paintRow);
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private Button button(String label, Runnable action, int width) {
        return register(Button.builder(Component.literal(label), b -> action.run())
                .bounds(0, 0, width, Theme.CONTROL_H).build());
    }

    void initWidgets() {
        Font font = this.owner.workbenchTextRenderer();
        int left = this.owner.contentLeft();
        int right = this.owner.contentRight();
        int top = this.owner.contentTop();

        ToolbarFlow flow = new ToolbarFlow(left, right, top, Theme.CONTROL_H, GAP);
        this.moduleToggle = flow.place(button("X-Ray", this::toggleModule, 96), 96);
        Button minus = flow.place(button("-", () -> changeRange(-4), 20), 20);
        this.rangeField = flow.place(register(new EditBox(font, 0, 0, 44, Theme.CONTROL_H, Component.literal("Range"))), 44);
        this.rangeField.setMaxLength(3);
        this.rangeField.setValue(Integer.toString(XrayManager.getDisplayRange()));
        this.rangeField.setResponder(value -> {
            // Applied once it is a number in range; half-typed values are left alone.
            try {
                int parsed = Integer.parseInt(value.trim());
                if (parsed >= XrayManager.MIN_DISPLAY_RANGE && parsed <= XrayManager.MAX_DISPLAY_RANGE
                        && parsed != XrayManager.getDisplayRange()) {
                    XrayManager.setDisplayRange(parsed);
                }
            } catch (NumberFormatException ignored) {
                // still typing
            }
        });
        Button plus = flow.place(button("+", () -> changeRange(4), 20), 20);
        minus.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Range 4 blocks shorter")));
        plus.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Range 4 blocks longer")));
        this.addField = flow.place(register(new EditBox(font, 0, 0, 150, Theme.CONTROL_H, Component.literal("Block id"))), 150);
        this.addField.setHint(Component.literal("minecraft:block_id"));
        this.addField.setMaxLength(100);
        ThemedWidgets.primary(flow.place(button("Add", this::addBlock, 40), 40));
        // Second row: the Cave Finder, which shows caves through the walls without hiding any block.
        ToolbarFlow caves = new ToolbarFlow(left, right, flow.bottom() + GAP, Theme.CONTROL_H, GAP);
        this.caveToggle = caves.place(button("Cave Finder", this::toggleCaves, 120), 120);
        this.caveRange = caves.place(button("Range", this::cycleCaveRange, 96), 96);
        this.caveWalls = caves.place(button("Through walls", () -> {
            ModConfig.updateAndSave(() -> ModConfig.caveFinderThroughWalls = !ModConfig.caveFinderThroughWalls);
        }, 110), 110);
        this.caveLine = caves.place(button("Line to nearest", () -> {
            ModConfig.updateAndSave(() -> ModConfig.caveFinderTracer = !ModConfig.caveFinderTracer);
        }, 110), 110);
        this.caveToggle.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Outlines the caves around you through the walls. Nothing is hidden, so stone and deepslate stay.")));
        int listTop = caves.bottom() + Theme.GAP_M;

        int bottom = this.owner.contentBottom();
        int total = right - left;
        int listW = Math.clamp(Math.round(total * 0.5f), 150, Math.max(150, total - 230));
        this.list.setBounds(left, listTop, listW, Math.max(40, bottom - listTop));
        this.paneX = left + listW + Theme.GAP_L;
        this.paneW = right - this.paneX;
        this.paneY = listTop;
        this.paneH = bottom - listTop;

        int inner = this.paneW - Theme.GAP_M * 2;
        int ix = this.paneX + Theme.GAP_M;
        this.enabledButton = button("Enabled", this::toggleBlock, Math.min(110, inner / 2));
        this.enabledButton.setPosition(ix, this.paneY + Theme.GAP_M + 22);
        this.removeButton = ThemedWidgets.danger(button("Remove", this::removeBlock, Math.min(80, inner / 2 - GAP)));
        this.removeButton.setPosition(ix + inner - this.removeButton.getWidth(), this.paneY + Theme.GAP_M + 22);
        // A short pane drops the "Colour" caption so the hex row and the swatches still fit.
        this.compact = this.paneH < 150;
        int hexY = this.compact ? this.paneY + Theme.GAP_M + 22 + Theme.CONTROL_H + GAP
                : this.paneY + Theme.GAP_M + 64;
        int setW = font.width("Set") + 16;
        this.hexField = register(new EditBox(font, ix, hexY, Math.max(50, inner - setW - GAP),
                Theme.CONTROL_H, Component.literal("#RRGGBB")));
        this.hexField.setMaxLength(7);
        this.setHexButton = button("Set", this::applyHex, setW);
        this.setHexButton.setPosition(ix + inner - setW, hexY);
        this.swatchTop = hexY + Theme.CONTROL_H + (this.compact ? GAP : Theme.GAP_M + 10);

        this.armedRemove = null;
        this.hexFor = null;
        refresh();
    }

    // ---- data -----------------------------------------------------------------------------------------------------

    private XrayManager.XrayBlockConfig selected() {
        return selectedId == null || !this.ids.contains(selectedId) ? null : XrayManager.getOrCreate(selectedId);
    }

    void refresh() {
        this.ids.clear();
        this.ids.addAll(XrayManager.getBlockIds());
        if (selectedId == null || !this.ids.contains(selectedId)) {
            selectedId = this.ids.isEmpty() ? null : this.ids.getFirst();
        }
        List<String> rows = new ArrayList<>(this.ids);
        this.list.setRows(rows);
        this.list.setSelectedIndex(selectedId == null ? -1 : this.ids.indexOf(selectedId));
    }

    private static ItemStack iconOf(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return ItemStack.EMPTY;
        }
        return BuiltInRegistries.ITEM.getOptional(identifier).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private void paintRow(GuiGraphicsExtractor context, Font font, int row, int x, int y, int width, int height,
                          boolean selected, boolean hovered) {
        if (row >= this.ids.size()) {
            return;
        }
        String id = this.ids.get(row);
        XrayManager.XrayBlockConfig cfg = XrayManager.getOrCreate(id);
        ItemStack icon = iconOf(id);
        if (!icon.isEmpty()) {
            context.item(icon, x, y + Math.max(0, (height - 16) / 2));
        }
        int textX = x + 22;
        int textY = y + (height - 8) / 2;
        int statusW = font.width("OFF");
        int swatchX = x + width - statusW - 10 - 14;
        context.fill(swatchX, y + (height - 10) / 2, swatchX + 14, y + (height - 10) / 2 + 10, 0xFF000000 | cfg.color);
        String state = cfg.enabled ? "ON" : "OFF";
        context.text(font, state, x + width - font.width(state), textY, cfg.enabled ? 0xFF55FF55 : Theme.TEXT_DIM, false);
        String name = id.startsWith("minecraft:") ? id.substring(10) : id;
        context.text(font, ThemeDraw.fit(font, name, swatchX - textX - 6), textX, textY,
                cfg.enabled ? Theme.TEXT : Theme.TEXT_DIM, false);
    }

    // ---- actions --------------------------------------------------------------------------------------------------

    private void toggleModule() {
        XrayModule.INSTANCE.setEnabled(!XrayModule.INSTANCE.isEnabled());
    }

    private void toggleCaves() {
        CaveFinderModule.INSTANCE.toggleEnabled();
    }

    private void cycleCaveRange() {
        int next = ModConfig.caveFinderChunkRadius + 2;
        int value = next > 12 ? 2 : next;
        ModConfig.updateAndSave(() -> ModConfig.caveFinderChunkRadius = value);
    }

    private void changeRange(int delta) {
        XrayManager.adjustDisplayRange(delta);
        this.rangeField.setValue(Integer.toString(XrayManager.getDisplayRange()));
    }

    private void addBlock() {
        String id = this.addField.getValue() == null ? "" : this.addField.getValue().trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) {
            this.status = "Type a block id first, such as minecraft:diamond_ore.";
            return;
        }
        if (!id.contains(":")) {
            id = "minecraft:" + id;
        }
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null || BuiltInRegistries.BLOCK.getOptional(parsed).isEmpty()) {
            this.status = "No block called " + id + ".";
            return;
        }
        XrayManager.addBlock(id);
        selectedId = id;
        this.addField.setValue("");
        this.status = "Added " + id + ".";
        this.hexFor = null;
        refresh();
    }

    private void toggleBlock() {
        XrayManager.XrayBlockConfig cfg = selected();
        if (cfg != null) {
            cfg.enabled = !cfg.enabled;
            XrayManager.save();
        }
    }

    private void removeBlock() {
        if (selectedId == null) {
            return;
        }
        if (!selectedId.equals(this.armedRemove)) {
            this.armedRemove = selectedId;
            this.status = "Click Remove again to stop tracking " + selectedId + ".";
            return;
        }
        XrayManager.removeBlock(selectedId);
        this.status = "Removed " + selectedId + ".";
        this.armedRemove = null;
        selectedId = null;
        this.hexFor = null;
        refresh();
    }

    private void applyHex() {
        XrayManager.XrayBlockConfig cfg = selected();
        if (cfg == null) {
            return;
        }
        String value = this.hexField.getValue().trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        try {
            if (value.length() != 6) {
                throw new NumberFormatException();
            }
            cfg.color = Integer.parseInt(value, 16) & 0xFFFFFF;
            XrayManager.save();
            this.status = "Colour set.";
        } catch (NumberFormatException e) {
            this.status = "Use a colour like #55FF55.";
            this.hexFor = null;
        }
    }

    // ---- rendering and input --------------------------------------------------------------------------------------

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        this.list.extractRenderState(context, font, mouseX, mouseY);

        this.moduleToggle.setMessage(Component.literal("X-Ray: " + (XrayModule.INSTANCE.isEnabled() ? "ON" : "OFF")));
        ThemedWidgets.selected(this.moduleToggle, XrayModule.INSTANCE.isEnabled());
        this.caveToggle.setMessage(Component.literal("Cave Finder: " + (CaveFinderModule.INSTANCE.isEnabled() ? "ON" : "OFF")));
        ThemedWidgets.selected(this.caveToggle, CaveFinderModule.INSTANCE.isEnabled());
        this.caveRange.setMessage(Component.literal("Range: " + ModConfig.caveFinderChunkRadius + " chunks"));
        this.caveWalls.setMessage(Component.literal("Walls: " + (ModConfig.caveFinderThroughWalls ? "ON" : "OFF")));
        this.caveLine.setMessage(Component.literal("Line: " + (ModConfig.caveFinderTracer ? "ON" : "OFF")));

        ThemeDraw.card(context, this.paneX, this.paneY, this.paneW, this.paneH);
        int tx = this.paneX + Theme.GAP_M;
        int inner = this.paneW - Theme.GAP_M * 2;
        XrayManager.XrayBlockConfig cfg = selected();
        boolean has = cfg != null;
        this.enabledButton.active = has;
        this.removeButton.active = has;
        this.hexField.active = has;
        this.setHexButton.active = has;
        if (!has) {
            context.text(font, "Select a block on the left", tx, this.paneY + Theme.GAP_M, Theme.TEXT_MUTED, false);
            drawStatus(context, font, tx, inner);
            return;
        }
        ItemStack icon = iconOf(selectedId);
        int titleX = tx;
        if (!icon.isEmpty()) {
            context.item(icon, tx, this.paneY + Theme.GAP_M - 4);
            titleX += 22;
        }
        context.text(font, ThemeDraw.fit(font, selectedId, inner - 22), titleX, this.paneY + Theme.GAP_M + 1, Theme.TEXT, false);
        this.enabledButton.setMessage(Component.literal(cfg.enabled ? "Shown" : "Hidden"));
        ThemedWidgets.selected(this.enabledButton, cfg.enabled);
        this.removeButton.setMessage(Component.literal(selectedId.equals(this.armedRemove) ? "Confirm?" : "Remove"));
        if (!selectedId.equals(this.hexFor)) {
            this.hexFor = selectedId;
            this.hexField.setValue(String.format("#%06X", cfg.color & 0xFFFFFF));
        }
        if (!this.compact) {
            ThemeDraw.sectionLabel(context, font, "Colour", tx, this.paneY + Theme.GAP_M + 52, inner - 20);
            int previewX = this.paneX + this.paneW - Theme.GAP_M - 14;
            context.fill(previewX - 1, this.paneY + Theme.GAP_M + 49, previewX + 15, this.paneY + Theme.GAP_M + 63, Theme.BORDER_STRONG);
            context.fill(previewX, this.paneY + Theme.GAP_M + 50, previewX + 14, this.paneY + Theme.GAP_M + 62, 0xFF000000 | cfg.color);
        }

        int size = swatchSize(inner);
        int columns = Math.max(1, (inner + SWATCH_GAP) / (size + SWATCH_GAP));
        for (int i = 0; i < PALETTE.length && size > 0; i++) {
            int sx = tx + (i % columns) * (size + SWATCH_GAP);
            int sy = this.swatchTop + (i / columns) * (size + SWATCH_GAP);
            boolean current = PALETTE[i] == (cfg.color & 0xFFFFFF);
            boolean over = mouseX >= sx && mouseX < sx + size && mouseY >= sy && mouseY < sy + size;
            context.fill(sx - 1, sy - 1, sx + size + 1, sy + size + 1,
                    current ? 0xFFFFFFFF : over ? Theme.TEXT_MUTED : Theme.BORDER);
            context.fill(sx, sy, sx + size, sy + size, 0xFF000000 | PALETTE[i]);
        }
        drawStatus(context, font, tx, inner);
    }

    /** Full size when it fits, else smaller, else 0: the hex field still sets any colour. */
    private int swatchSize(int inner) {
        for (int size : new int[]{SWATCH, SWATCH_SMALL}) {
            int columns = Math.max(1, (inner + SWATCH_GAP) / (size + SWATCH_GAP));
            int rows = (PALETTE.length + columns - 1) / columns;
            if (this.swatchTop + rows * (size + SWATCH_GAP) - SWATCH_GAP <= this.paneY + this.paneH - 16) {
                return size;
            }
        }
        return 0;
    }

    private void drawStatus(GuiGraphicsExtractor context, Font font, int tx, int inner) {
        String text = this.status.isEmpty()
                ? "Range " + XrayManager.getDisplayRange() + " blocks  ·  " + this.ids.size() + " blocks tracked"
                + (CaveFinderModule.INSTANCE.isEnabled() ? "  ·  " + CaveFinderModule.describe() : "")
                : this.status;
        context.text(font, ThemeDraw.fit(font, text, inner), tx, this.paneY + this.paneH - 14,
                this.status.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT_MUTED, false);
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (this.list.handleMouseClick(mouseX, mouseY)) {
            if (this.list.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.list.selectedIndex();
            if (index >= 0 && index < this.ids.size()) {
                selectedId = this.ids.get(index);
                this.armedRemove = null;
                this.status = "";
                this.hexFor = null;
            }
            return true;
        }
        XrayManager.XrayBlockConfig cfg = selected();
        if (cfg == null) {
            return false;
        }
        int inner = this.paneW - Theme.GAP_M * 2;
        int tx = this.paneX + Theme.GAP_M;
        int size = swatchSize(inner);
        int columns = Math.max(1, (inner + SWATCH_GAP) / (size + SWATCH_GAP));
        for (int i = 0; i < PALETTE.length && size > 0; i++) {
            int sx = tx + (i % columns) * (size + SWATCH_GAP);
            int sy = this.swatchTop + (i / columns) * (size + SWATCH_GAP);
            if (mouseX >= sx && mouseX < sx + size && mouseY >= sy && mouseY < sy + size) {
                cfg.color = PALETTE[i];
                XrayManager.save();
                this.hexFor = null;
                return true;
            }
        }
        return false;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.list.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }
}
