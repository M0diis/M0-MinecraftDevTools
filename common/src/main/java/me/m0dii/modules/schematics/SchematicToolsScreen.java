package me.m0dii.modules.schematics;

import me.m0dii.gui.theme.Notices;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiBoundTextField;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.modules.schematics.materials.MaterialList;
import me.m0dii.modules.schematics.verify.BlockEquivalence;
import me.m0dii.modules.schematics.verify.SchematicVerifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Everything to do with the loaded schematic besides placing it: the material list with what is missing (and what
 * that is as raw materials), the check of the build against the world, and edits: swapping blocks, tilting, layer
 * pastes, undo and redo, and the rules for blocks that count as the same.
 */
public final class SchematicToolsScreen extends Screen implements ThemedScreen {
    private static final int PAD = 8;
    private static final int BAR_H = 10;

    private enum Tab {
        MATERIALS("Materials"), VERIFY("Check build"), EDIT("Edit");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private enum MaterialView {
        ITEMS("Items"), RAW_ALL("Raw, everything"), RAW_MISSING("Raw, missing");

        final String label;

        MaterialView(String label) {
            this.label = label;
        }
    }

    private static Tab tab = Tab.MATERIALS;
    private static MaterialView materialView = MaterialView.ITEMS;
    private static boolean onlyMissing;
    private static boolean showBlocks;

    private final Screen parent;
    private final List<AbstractWidget> tabWidgets = new ArrayList<>();
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);
    private final UiSelectionList rules = new UiSelectionList(0, 0, 1, 1);
    private final me.m0dii.gui.local.MaterialTable table = new me.m0dii.gui.local.MaterialTable();
    private final List<Button> tabButtons = new ArrayList<>();
    private List<SchematicSession.Material> materialRows = List.of();
    private List<SchematicVerifier.Error> errorRows = List.of();
    private EditBox amountBox;
    private EditBox fromBox;
    private EditBox toBox;
    private EditBox layerFromBox;
    private EditBox layerToBox;
    private EditBox ruleBox;
    private EditBox propertyBox;
    private Button undoButton;
    private Button redoButton;
    private Button liveButton;
    private String status = "";
    private int refreshAge;
    private int listTop;
    private int controlsBottom;

    public SchematicToolsScreen(Screen parent) {
        super(Component.literal("Schematic tools"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        tabButtons.clear();
        tabWidgets.clear();
        ToolbarFlow flow = new ToolbarFlow(PAD, this.width - PAD, 20, 18, 4);
        for (Tab each : Tab.values()) {
            Button button = Button.builder(Component.literal(each.label), b -> {
                tab = each;
                rebuildWidgets();
            }).bounds(0, 0, 10, 18).build();
            button.active = each != tab;
            tabButtons.add(this.addRenderableWidget(flow.place(button, this.font.width(each.label) + 16)));
        }
        this.addRenderableWidget(flow.place(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(0, 0, 10, 18).build(), 46));
        ToolbarFlow tools = new ToolbarFlow(PAD, this.width - PAD, flow.bottom() + 6, 18, 4);
        switch (tab) {
            case MATERIALS -> initMaterials(tools);
            case VERIFY -> initVerify(tools);
            case EDIT -> initEdit(tools);
        }
        controlsBottom = tools.bottom();
        listTop = controlsBottom + 8;
        refreshAge = 0;
    }

    private <T extends AbstractWidget> T add(ToolbarFlow flow, T widget, int width) {
        tabWidgets.add(widget);
        return this.addRenderableWidget(flow.place(widget, width));
    }

    private Button button(ToolbarFlow flow, String label, int width, Supplier<String> action) {
        Button button = Button.builder(Component.literal(label), b -> run(action)).bounds(0, 0, 10, 18).build();
        return add(flow, button, Math.max(width, this.font.width(label) + 12));
    }

    private EditBox box(ToolbarFlow flow, String hint, int width) {
        UiBoundTextField field = new UiBoundTextField(this.font, 0, 0, width, 18, hint).setMaxLength(120);
        field.widget().setHint(Component.literal(hint));
        return add(flow, field.widget(), width);
    }

    private void run(Supplier<String> action) {
        if (!SchematicModule.INSTANCE.isEnabled()) {
            status = "The Schematics module is off.";
            return;
        }
        status = action.get();
        refreshAge = 0;
        updateLabels();
    }

    // ---- materials tab ----

    private void initMaterials(ToolbarFlow flow) {
        button(flow, "View: " + materialView.label, 100, () -> {
            materialView = MaterialView.values()[(materialView.ordinal() + 1) % MaterialView.values().length];
            if (materialView != MaterialView.ITEMS && !SchematicSession.canBreakDown()) {
                materialView = MaterialView.ITEMS;
                return "Breaking items down needs the recipes, which only a singleplayer world has.";
            }
            rebuildWidgets();
            return "";
        });
        button(flow, onlyMissing ? "Show: missing" : "Show: all", 80, () -> {
            onlyMissing = !onlyMissing;
            rebuildWidgets();
            return "";
        });
        if (materialView == MaterialView.ITEMS) {
            amountBox = box(flow, "amount", 60);
            button(flow, "Set amount", 70, () -> editSelected(true));
            button(flow, "Leave out", 62, () -> editSelected(false));
            button(flow, "Restore", 56, () -> {
                int index = table.selectedSource();
                if (index < 0 || index >= materialRows.size()) {
                    return SchematicSession.resetMaterials(null);
                }
                return SchematicSession.resetMaterials(itemId(materialRows.get(index)));
            });
        }
    }

    private static String itemId(SchematicSession.Material material) {
        return BuiltInRegistries.ITEM.getKey(material.item()).toString();
    }

    private String editSelected(boolean setAmount) {
        int index = table.selectedSource();
        if (index < 0 || index >= materialRows.size()) {
            return "Pick an item in the list first.";
        }
        String id = itemId(materialRows.get(index));
        if (!setAmount) {
            return SchematicSession.ignoreMaterial(id, true);
        }
        try {
            return SchematicSession.setMaterialAmount(id, Long.parseLong(amountBox.getValue().trim()));
        } catch (NumberFormatException e) {
            return "Type a whole number first.";
        }
    }

    private void refreshMaterials() {
        List<SchematicSession.Material> rows = switch (materialView) {
            case ITEMS -> SchematicSession.materials();
            case RAW_ALL -> SchematicSession.rawMaterials(false);
            case RAW_MISSING -> SchematicSession.rawMaterials(true);
        };
        if (onlyMissing || materialView == MaterialView.RAW_MISSING) {
            rows = rows.stream().filter(material -> material.missing() > 0).toList();
        }
        materialRows = rows;
        var tableRows = new ArrayList<me.m0dii.gui.local.MaterialTable.Row>();
        boolean raw = materialView != MaterialView.ITEMS;
        for (int i = 0; i < rows.size(); i++) {
            SchematicSession.Material material = rows.get(i);
            if (!raw) {
                String id = itemId(material);
                tableRows.add(me.m0dii.gui.local.MaterialTable.Row.item(material.item().getDefaultInstance(),
                        material.item().getDefaultInstance().getHoverName().getString(), material.required(),
                        material.placed(), material.inInventory(), material.missing(), i,
                        SchematicSession.materialEdits().isEdited(id)));
            }
        }
        if (raw) {
            // What the build needs, and under each item what it is made of; the raw totals follow.
            List<SchematicSession.Material> items = SchematicSession.materials().stream()
                    .filter(material -> materialView == MaterialView.RAW_ALL || material.missing() > 0).toList();
            tableRows.add(me.m0dii.gui.local.MaterialTable.Row.heading("In the build"));
            for (SchematicSession.Material material : items) {
                long amount = materialView == MaterialView.RAW_MISSING ? material.missing() : material.required();
                tableRows.add(me.m0dii.gui.local.MaterialTable.Row.item(material.item().getDefaultInstance(),
                        material.item().getDefaultInstance().getHoverName().getString(), amount, material.placed(),
                        material.inInventory(), material.missing(), -1, false));
                for (SchematicSession.Material part : SchematicSession.breakDown(material.item(), amount)) {
                    tableRows.add(me.m0dii.gui.local.MaterialTable.Row.child(part.item().getDefaultInstance(),
                            part.item().getDefaultInstance().getHoverName().getString(), part.required(),
                            part.inInventory(), Math.max(0, part.required() - part.inInventory())));
                }
            }
            if (!rows.isEmpty()) {
                tableRows.add(me.m0dii.gui.local.MaterialTable.Row.heading("Raw materials in total"));
                for (SchematicSession.Material total : rows) {
                    tableRows.add(me.m0dii.gui.local.MaterialTable.Row.item(total.item().getDefaultInstance(),
                            total.item().getDefaultInstance().getHoverName().getString(), total.required(), 0,
                            total.inInventory(), total.missing(), -1, false));
                }
            }
        }
        table.setShowPlaced(!raw);
        table.setSelectable(!raw);
        table.setRows(tableRows);
        table.setEmptyText(SchematicSession.placement() == null ? "Load a schematic first." : "Nothing to show.");
    }

    // ---- verify tab ----

    private void initVerify(ToolbarFlow flow) {
        button(flow, "Check now", 70, SchematicSession::startVerify);
        liveButton = button(flow, "", 80, () -> SchematicSession.setVerifyLive(!SchematicSession.verifyLive()));
        button(flow, showBlocks ? "List: blocks" : "List: errors", 84, () -> {
            showBlocks = !showBlocks;
            refreshAge = 0;
            return "";
        });
        updateLabels();
    }

    private void refreshVerify() {
        SchematicVerifier.Report report = SchematicSession.verification();
        List<String> lines = new ArrayList<>();
        errorRows = List.of();
        if (report != null) {
            if (showBlocks) {
                for (SchematicVerifier.BlockLine block : report.blocks()) {
                    lines.add(String.format(Locale.ROOT, "%-34s %6d blocks   %6d right   %6d missing   %6d wrong",
                            block.block(), block.total(), block.correct(), block.missing(), block.wrong()));
                }
            } else {
                errorRows = report.errors();
                SchematicSession.Placement placement = SchematicSession.placement();
                for (SchematicVerifier.Error error : errorRows) {
                    BlockPos at = placement == null ? new BlockPos(error.x(), error.y(), error.z())
                            : placement.origin().offset(error.x(), error.y(), error.z());
                    lines.add(String.format(Locale.ROOT, "%-14s %-13s wants %s%s", at.toShortString(),
                            error.status().name().toLowerCase(Locale.ROOT).replace('_', ' '), describe(error.expected()),
                            error.actual() == null ? "" : "  has " + describe(error.actual())));
                }
            }
        }
        list.setRows(lines);
        list.setEmptyText(SchematicSession.placement() == null ? "Load a schematic first."
                : report == null ? "Press Check now." : showBlocks ? "No blocks." : "No mistakes found.");
    }

    private static String describe(BlockState state) {
        return BlockEquivalence.name(state.getBlock());
    }

    // ---- edit tab ----

    private void initEdit(ToolbarFlow flow) {
        undoButton = button(flow, "Undo", 70, SchematicSession::undo);
        redoButton = button(flow, "Redo", 70, SchematicSession::redo);
        button(flow, "Tilt X ↶", 56, () -> SchematicSession.tilt(Direction.Axis.X, -1));
        button(flow, "Tilt X ↷", 56, () -> SchematicSession.tilt(Direction.Axis.X, 1));
        button(flow, "Tilt Z ↶", 56, () -> SchematicSession.tilt(Direction.Axis.Z, -1));
        button(flow, "Tilt Z ↷", 56, () -> SchematicSession.tilt(Direction.Axis.Z, 1));

        fromBox = box(flow, "swap this block…", 130);
        toBox = box(flow, "…for this one", 130);
        button(flow, "Swap", 46, () -> {
            Block from = blockOf(fromBox.getValue());
            Block to = blockOf(toBox.getValue());
            return from == null || to == null ? "Type two block names, like oak_stairs." : SchematicSession.swapBlock(from, to);
        });

        layerFromBox = box(flow, "from layer", 62);
        layerToBox = box(flow, "to layer", 62);
        button(flow, "Paste layers", 76, () -> pasteLayers(false));
        button(flow, "Paste layers + air", 104, () -> pasteLayers(true));

        ruleBox = box(flow, "blocks that count as the same (2 to 4)", 220);
        button(flow, "Add rule", 60, this::addRule);
        button(flow, "Remove block", 84, () -> {
            Block block = blockOf(ruleBox.getValue().trim().split("[\\s,]+")[0]);
            if (block == null) {
                return "Type the block to take out of its rule.";
            }
            boolean[] found = {false};
            String error = SchematicSession.changeEquivalence(equivalence -> found[0] = equivalence.removeBlock(block));
            return !error.isEmpty() ? error : found[0] ? "Removed." : "That block is in no rule.";
        });
        propertyBox = box(flow, "property to ignore", 120);
        button(flow, "Ignore", 50, () -> changeProperty(true));
        button(flow, "Compare", 54, () -> changeProperty(false));
        updateLabels();
    }

    private String pasteLayers(boolean air) {
        try {
            int from = Integer.parseInt(layerFromBox.getValue().trim());
            int to = layerToBox.getValue().isBlank() ? from : Integer.parseInt(layerToBox.getValue().trim());
            return SchematicSession.pasteLayers(from, to, air);
        } catch (NumberFormatException e) {
            return "Type the layer numbers first (from 1 at the bottom).";
        }
    }

    private String addRule() {
        List<Block> blocks = new ArrayList<>();
        for (String word : ruleBox.getValue().trim().split("[\\s,]+")) {
            if (word.isEmpty()) {
                continue;
            }
            Block block = blockOf(word);
            if (block == null) {
                return "Unknown block: " + word;
            }
            blocks.add(block);
        }
        String error = SchematicSession.changeEquivalence(equivalence -> equivalence.addGroup(blocks));
        return error.isEmpty() ? "Rule added." : error;
    }

    private String changeProperty(boolean ignore) {
        String name = propertyBox.getValue().trim();
        if (name.isEmpty()) {
            return "Type a property name, like waterlogged or powered.";
        }
        String error = SchematicSession.changeEquivalence(equivalence -> equivalence.ignoreProperty(name, ignore));
        return error.isEmpty() ? (ignore ? name + " is no longer compared." : name + " is compared.") : error;
    }

    private static Block blockOf(String text) {
        String id = text.trim();
        if (id.isEmpty()) {
            return null;
        }
        Identifier identifier = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
        return identifier == null ? null : BuiltInRegistries.BLOCK.getOptional(identifier).orElse(null);
    }

    private void refreshRules() {
        List<String> lines = new ArrayList<>(SchematicSession.equivalence().toLines());
        rules.setRows(lines);
        rules.setEmptyText("No rules yet. A rule makes blocks count as the same when the build is checked.");
    }

    // ---- shared ----

    private void updateLabels() {
        if (liveButton != null) {
            liveButton.setMessage(Component.literal(SchematicSession.verifyLive() ? "Live: on" : "Live: off"));
        }
        if (undoButton != null) {
            var undo = SchematicSession.history().peekUndo();
            var redo = SchematicSession.history().peekRedo();
            undoButton.active = undo != null;
            redoButton.active = redo != null;
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Background and widgets first (the background blurs, which may happen once per frame); text goes on top.
        super.extractRenderState(context, mouseX, mouseY, delta);
        SchematicSession.Placement placement = SchematicSession.placement();
        String title = placement == null ? "No schematic loaded"
                : placement.file() + "  " + placement.schematic().sizeX() + "x" + placement.schematic().sizeY() + "x"
                + placement.schematic().sizeZ();
        context.text(this.font, title, PAD, 8, Theme.TEXT);
        if (refreshAge-- <= 0) {
            refreshAge = 20;
            switch (tab) {
                case MATERIALS -> refreshMaterials();
                case VERIFY -> refreshVerify();
                case EDIT -> refreshRules();
            }
            updateLabels();
        }
        int y = listTop;
        int right = this.width - PAD;
        int bottom = this.height - 22;
        switch (tab) {
            case VERIFY -> y = renderVerifySummary(context, y, right, mouseX, mouseY);
            case MATERIALS -> y = renderMaterialNotes(context, y);
            case EDIT -> y = renderEditNotes(context, y);
        }
        if (tab == Tab.EDIT) {
            rules.setBounds(PAD, y, right - PAD, Math.max(20, bottom - y));
            rules.extractRenderState(context, this.font, mouseX, mouseY);
        } else if (tab == Tab.MATERIALS) {
            table.setBounds(PAD, y, right - PAD, Math.max(20, bottom - y));
            table.extractRenderState(context, this.font, mouseX, mouseY);
        } else {
            list.setBounds(PAD, y, right - PAD, Math.max(20, bottom - y));
            list.extractRenderState(context, this.font, mouseX, mouseY);
        }
        String shown = status.isEmpty() ? "" : status;
        context.text(this.font, ThemeDraw.fit(this.font, shown, this.width - 2 * PAD), PAD, this.height - 14,
                Theme.ACCENT_TEXT);
    }

    private int renderMaterialNotes(GuiGraphicsExtractor context, int y) {
        String note;
        if (materialView == MaterialView.ITEMS) {
            long containers = SchematicSession.requiredLines().stream().mapToLong(MaterialList.Line::containers).sum();
            long entities = SchematicSession.requiredLines().stream().mapToLong(MaterialList.Line::entities).sum();
            note = "Counts blocks, " + containers + " items inside containers and " + entities
                    + " for entities. * marks edited rows; click a row to edit it.";
        } else {
            note = "Raw materials, broken down through crafting recipes (planks into logs, and so on).";
        }
        context.text(this.font, ThemeDraw.fit(this.font, note, this.width - 2 * PAD), PAD, y, Theme.TEXT_DIM);
        return y + 12;
    }

    private int renderEditNotes(GuiGraphicsExtractor context, int y) {
        var undo = SchematicSession.history().peekUndo();
        var redo = SchematicSession.history().peekRedo();
        String note = "Undo: " + (undo == null ? "nothing" : undo.label()) + "   Redo: "
                + (redo == null ? "nothing" : redo.label())
                + "   Layers count from 1 at the bottom. Rules are saved in schematics/equivalence.txt.";
        context.text(this.font, ThemeDraw.fit(this.font, note, this.width - 2 * PAD), PAD, y, Theme.TEXT_DIM);
        return y + 12;
    }

    private int renderVerifySummary(GuiGraphicsExtractor context, int y, int right, int mouseX, int mouseY) {
        SchematicVerifier.Report report = SchematicSession.verification();
        if (report == null) {
            return y;
        }
        double running = SchematicSession.verifyProgress();
        String text = String.format(Locale.ROOT, "%.1f%% right (%d of %d)   missing %d   wrong %d   extra %d%s%s",
                report.progress() * 100, report.correct(), report.total(), report.missing(), report.wrong(),
                report.extra(), report.unloaded() > 0 ? "   not loaded " + report.unloaded() : "",
                running >= 0 ? String.format(Locale.ROOT, "   (checking %.0f%%)", running * 100) : "");
        context.text(this.font, ThemeDraw.fit(this.font, text, right - PAD), PAD, y, Theme.TEXT);
        y += 12;
        int width = right - PAD;
        ThemeDraw.box(context, PAD, y, width, BAR_H, Theme.SURFACE_RAISED);
        ThemeDraw.box(context, PAD, y, Math.max(0, (int) Math.round(width * report.progress())), BAR_H, 0xFF3FA55B);
        y += BAR_H + 4;
        // One column per layer, from the bottom of the build to the top: how finished that layer is.
        int layers = report.layerTotal().length;
        int chartH = 28;
        ThemeDraw.box(context, PAD, y, width, chartH, Theme.SURFACE_RAISED);
        if (layers > 0) {
            double column = (double) width / layers;
            int hovered = -1;
            for (int layer = 0; layer < layers; layer++) {
                if (report.layerTotal()[layer] == 0) {
                    continue;
                }
                double done = (double) report.layerCorrect()[layer] / report.layerTotal()[layer];
                int x0 = PAD + (int) Math.floor(layer * column);
                int x1 = Math.max(x0 + 1, PAD + (int) Math.floor((layer + 1) * column) - (column > 3 ? 1 : 0));
                int color = done >= 1 ? 0xFF3FA55B : done > 0 ? 0xFFD9A441 : 0xFF8A4A4A;
                int h = Math.max(2, (int) Math.round(chartH * (done >= 1 ? 1 : Math.max(0.15, done))));
                context.fill(x0, y + chartH - h, x1, y + chartH, color);
                if (mouseX >= x0 && mouseX < x1 && mouseY >= y && mouseY < y + chartH) {
                    hovered = layer;
                }
            }
            String caption = hovered >= 0 ? String.format(Locale.ROOT, "Layer %d: %d of %d right", hovered + 1,
                    report.layerCorrect()[hovered], report.layerTotal()[hovered])
                    : "Layers, bottom to top: green finished, amber started, red untouched."
                    + (report.firstUnfinishedLayer() >= 0 ? " First unfinished: layer "
                    + (report.firstUnfinishedLayer() + 1) + "." : "");
            context.text(this.font, ThemeDraw.fit(this.font, caption, width), PAD, y + chartH + 3, Theme.TEXT_DIM);
        }
        return y + chartH + 16;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        if (tab == Tab.EDIT) {
            return rules.handleMouseClick(click.x(), click.y());
        }
        if (tab == Tab.MATERIALS) {
            return table.handleMouseClick(click.x(), click.y());
        }
        if (!list.handleMouseClick(click.x(), click.y())) {
            return false;
        }
        if (list.lastClickWasScrollbar()) {
            return true;
        }
        int index = list.selectedIndex();
        if (tab == Tab.VERIFY && !showBlocks && index >= 0 && index < errorRows.size()) {
            SchematicVerifier.Error error = errorRows.get(index);
            SchematicSession.Placement placement = SchematicSession.placement();
            BlockPos at = placement == null ? BlockPos.ZERO
                    : placement.origin().offset(error.x(), error.y(), error.z());
            Notices.copy("/tp @s " + at.getX() + " " + at.getY() + " " + at.getZ());
            status = "Copied a /tp command to " + at.toShortString() + ".";
        } else if (tab == Tab.MATERIALS && materialView == MaterialView.ITEMS && index >= 0
                && index < materialRows.size() && amountBox != null) {
            amountBox.setValue(String.valueOf(materialRows.get(index).required()));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (tab == Tab.MATERIALS ? table.handleMouseScroll(mouseX, mouseY, verticalAmount)
                : (tab == Tab.EDIT ? rules : list).handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
}
