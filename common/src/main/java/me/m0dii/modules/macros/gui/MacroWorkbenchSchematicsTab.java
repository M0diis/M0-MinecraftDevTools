package me.m0dii.modules.macros.gui;

import me.m0dii.gui.local.ToolbarFlow;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.UiBoundTextField;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.schematics.PrinterModule;
import me.m0dii.modules.schematics.SchematicFiles;
import me.m0dii.modules.schematics.SchematicModule;
import me.m0dii.modules.schematics.SchematicSession;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Workbench "Schematics" tab: the files in the schematics folder, saving the WorldEdit selection, placing the loaded
 * schematic and the materials it needs.
 */
final class MacroWorkbenchSchematicsTab {
    private static final int GAP = Theme.GAP_S;
    private static final int ROW = Theme.CONTROL_H + Theme.GAP_S;
    private static final int SAVE_W = 90;

    /** Remembered across workbench re-inits. */
    private static String selectedName;
    private static String saveName = "";
    private static final String[] PAGES = {"Place", "Move", "Paste", "Printer"};
    private static int page;

    private final List<Button> pageButtons = new ArrayList<>();
    private final List<PageWidget> pageWidgets = new ArrayList<>();
    private final List<Stepper> steppers = new ArrayList<>();
    private Button printerToggle;
    private Button printerOrder;
    private int[] pageBottoms = new int[PAGES.length];

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList files = new UiSelectionList(0, 0, 1, 1);
    private final me.m0dii.gui.local.MaterialTable materials = new me.m0dii.gui.local.MaterialTable();
    private final List<String> names = new ArrayList<>();
    private final List<Button> placementButtons = new ArrayList<>();

    private UiBoundTextField nameField;
    private Button saveButton;
    private Button loadButton;
    private String status = "";
    private String overwriteArmed;
    private int materialsAge;
    private int controlsBottom;

    MacroWorkbenchSchematicsTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.files.setEmptyText("No .litematic or .schem files");
        this.materials.setEmptyText("");
        this.materials.setSelectable(false);
        this.files.setAllowNoSelection(true);
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private int listWidth() {
        return Math.clamp(Math.round(this.owner.contentWidth() * 0.32f), 110, 220);
    }

    void initWidgets() {
        this.placementButtons.clear();
        int left = this.owner.contentLeft();
        int bottom = this.owner.contentBottom();
        int listW = listWidth();
        int x = left + listW + Theme.GAP_L;
        int width = this.owner.contentRight() - x;
        int y = this.owner.contentTop();

        // Loading goes straight to the adjust screen, since the workbench covers the world.
        this.loadButton = register(ThemedWidgets.primary(Button.builder(Component.literal("Load"),
                        b -> load())
                .bounds(left, bottom - Theme.CONTROL_H, listW, Theme.CONTROL_H).build()));

        // Controls flow left to right and wrap, so a narrow page still shows every one of them whole.
        ToolbarFlow flow = new ToolbarFlow(x, x + width, y, Theme.CONTROL_H, GAP);
        boolean narrow = width < 220;
        this.nameField = new UiBoundTextField(this.owner.workbenchTextRenderer(), x, y,
                narrow ? width : width - SAVE_W - GAP, Theme.CONTROL_H, "Name for the selection")
                .setMaxLength(100)
                .setSaveConsumer(value -> saveName = value == null ? "" : value);
        this.nameField.setText(saveName);
        register(this.nameField.widget());
        flow.place(this.nameField.widget(), narrow ? width : width - SAVE_W - GAP);
        this.saveButton = register(Button.builder(Component.literal("Save selection"), b -> save())
                .bounds(x, y, SAVE_W, Theme.CONTROL_H).build());
        flow.place(this.saveButton, narrow ? width : SAVE_W);

        Font font = this.owner.workbenchTextRenderer();
        // The controls are split into pages so a short window still has room for the info and the materials.
        this.pageButtons.clear();
        this.pageWidgets.clear();
        ToolbarFlow pageStrip = new ToolbarFlow(x, x + width, flow.bottom() + GAP, Theme.CONTROL_H, GAP);
        for (int i = 0; i < PAGES.length; i++) {
            int index = i;
            Button tab = register(Button.builder(Component.literal(PAGES[i]), b -> page = index)
                    .bounds(x, y, 40, Theme.CONTROL_H).build());
            this.pageButtons.add(tab);
            pageStrip.place(tab, Math.max(36, font.width(PAGES[i]) + 14));
        }
        int pageTop = pageStrip.bottom() + GAP;
        int[] bottoms = new int[PAGES.length];

        List<List<Action>> pages = List.of(
                List.of(action("Adjust", SchematicModule.INSTANCE::openAdjustScreen),
                        action("Tools", () -> {
                            net.minecraft.client.Minecraft.getInstance().gui.setScreen(
                                    new me.m0dii.modules.schematics.SchematicToolsScreen(this.owner));
                            return "";
                        }),
                        action("Undo", SchematicSession::undo),
                        action("Redo", SchematicSession::redo),
                        action("Here", SchematicSession::moveToPlayer),
                        action("Rotate", SchematicSession::rotate),
                        action("Mirror", SchematicSession::mirror),
                        action("Unload", SchematicSession::unload)),
                moveActions(),
                List.of(action("Paste", () -> SchematicSession.paste(false)),
                        action("Paste + air", () -> SchematicSession.paste(true))));
        for (int p = 0; p < pages.size(); p++) {
            ToolbarFlow pageFlow = new ToolbarFlow(x, x + width, pageTop, Theme.CONTROL_H, GAP);
            for (Action action : pages.get(p)) {
                Button button = register(Button.builder(Component.literal(action.label()), b -> run(action.run()))
                        .bounds(x, y, 40, Theme.CONTROL_H).build());
                this.placementButtons.add(button);
                this.pageWidgets.add(new PageWidget(p, button));
                // Wide enough for the label, and never so narrow that a click is hard to land.
                pageFlow.place(button, Math.max(26, font.width(action.label()) + 14));
            }
            bottoms[p] = pageFlow.bottom();
        }
        ToolbarFlow printerFlow = new ToolbarFlow(x, x + width, pageTop, Theme.CONTROL_H, GAP);
        this.printerToggle = register(Button.builder(Component.literal("Printer"),
                b -> PrinterModule.INSTANCE.toggleEnabled()).bounds(x, y, 90, Theme.CONTROL_H).build());
        this.pageWidgets.add(new PageWidget(3, this.printerToggle));
        printerFlow.place(this.printerToggle, 90);
        Button order = register(Button.builder(Component.literal("Order"), b -> ModConfig.updateAndSave(
                () -> ModConfig.printerOrder = ModConfig.PrinterOrder.values()[
                        (ModConfig.printerOrder.ordinal() + 1) % ModConfig.PrinterOrder.values().length]))
                .bounds(x, y, 90, Theme.CONTROL_H).build());
        this.pageWidgets.add(new PageWidget(3, order));
        this.printerOrder = order;
        printerFlow.place(order, 110);
        this.steppers.clear();
        stepper(printerFlow, font, "Per tick", 1, 8, 1, () -> ModConfig.printerBlocksPerTick,
                v -> ModConfig.printerBlocksPerTick = v, 1, "t");
        stepper(printerFlow, font, "Delay", 0, 40, 1, () -> ModConfig.printerDelayTicks,
                v -> ModConfig.printerDelayTicks = v, 0, "t");
        stepper(printerFlow, font, "Retry", 5, 100, 5, () -> ModConfig.printerRetryTicks,
                v -> ModConfig.printerRetryTicks = v, 20, "t");
        stepper(printerFlow, font, "Reach", 2, 12, 1, () -> (int) (ModConfig.printerReach * 2),
                v -> ModConfig.printerReach = v / 2.0, 12, " blocks/2");
        bottoms[3] = printerFlow.bottom();
        this.pageBottoms = bottoms;
        reload();
    }

    private List<Action> moveActions() {
        List<Action> actions = new ArrayList<>();
        String[] labels = {"X-", "X+", "Y-", "Y+", "Z-", "Z+"};
        Direction[] directions = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
        for (int i = 0; i < labels.length; i++) {
            Direction direction = directions[i];
            actions.add(action(labels[i], () -> SchematicSession.move(direction, shiftDown() ? 10 : 1)));
        }
        actions.add(action("Layer -", () -> SchematicSession.stepLayer(-1)));
        actions.add(action("Layer +", () -> SchematicSession.stepLayer(1)));
        return actions;
    }

    /** A "-", value, "+" trio; the value button resets to the default. Values are in the unit of the getter. */
    private void stepper(ToolbarFlow flow, Font font, String label, int min, int max, int step,
                         java.util.function.IntSupplier getter, java.util.function.IntConsumer setter, int reset,
                         String unit) {
        Stepper stepper = new Stepper(label, unit, getter);
        Button minus = register(Button.builder(Component.literal("-"),
                b -> ModConfig.updateAndSave(() -> setter.accept(Math.max(min, getter.getAsInt() - step))))
                .bounds(0, 0, 20, Theme.CONTROL_H).build());
        Button value = register(Button.builder(Component.literal(label),
                b -> ModConfig.updateAndSave(() -> setter.accept(reset)))
                .bounds(0, 0, 100, Theme.CONTROL_H).build());
        Button plus = register(Button.builder(Component.literal("+"),
                b -> ModConfig.updateAndSave(() -> setter.accept(Math.min(max, getter.getAsInt() + step))))
                .bounds(0, 0, 20, Theme.CONTROL_H).build());
        value.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Click to reset")));
        stepper.value = value;
        this.steppers.add(stepper);
        for (Button button : List.of(minus, value, plus)) {
            this.pageWidgets.add(new PageWidget(3, button));
        }
        flow.place(minus, 20);
        flow.place(value, 100);
        flow.place(plus, 20);
    }

    private static final class Stepper {
        private final String label;
        private final String unit;
        private final java.util.function.IntSupplier getter;
        private Button value;

        private Stepper(String label, String unit, java.util.function.IntSupplier getter) {
            this.label = label;
            this.unit = unit;
            this.getter = getter;
        }

        String text() {
            int raw = this.getter.getAsInt();
            // Reach is stored in half blocks by its getter.
            if (this.unit.equals(" blocks/2")) {
                return this.label + ": " + (raw / 2.0);
            }
            return this.label + ": " + raw + this.unit;
        }
    }

    private record PageWidget(int page, AbstractWidget widget) {
    }

    private record Action(String label, Supplier<String> run) {
    }

    private static Action action(String label, Supplier<String> run) {
        return new Action(label, run);
    }

    private boolean shiftDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    private void run(Supplier<String> action) {
        if (!SchematicModule.INSTANCE.isEnabled()) {
            this.status = "The Schematics module is off (Settings > Modules).";
            return;
        }
        this.status = action.get();
        this.materialsAge = 0;
    }

    private void load() {
        SchematicSession.Placement previous = SchematicSession.placement();
        run(() -> SchematicSession.load(selectedName));
        if (SchematicModule.INSTANCE.isEnabled() && SchematicSession.placement() != previous) {
            SchematicModule.INSTANCE.openAdjustScreen();
        }
    }

    private void save() {
        String name = saveName.trim();
        if (name.isEmpty()) {
            this.status = "Type a name first.";
            return;
        }
        // Replacing a file takes a second click.
        boolean overwrite = name.equals(this.overwriteArmed);
        this.overwriteArmed = null;
        SchematicSession.saveSelection(name, overwrite, message -> {
            this.status = message;
            if (message.endsWith("already exists.")) {
                this.overwriteArmed = name;
                this.status = message + " Click Save again to replace it.";
            }
            reload();
        });
    }

    void reload() {
        this.names.clear();
        this.names.addAll(SchematicFiles.list());
        this.files.setRows(this.names);
        this.files.setSelectedIndex(this.names.indexOf(selectedName));
        if (!this.names.contains(selectedName)) {
            selectedName = null;
        }
        this.materialsAge = 0;
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        int left = this.owner.contentLeft();
        int top = this.owner.contentTop();
        int bottom = this.owner.contentBottom();
        int listW = listWidth();
        this.files.setBounds(left, top, listW, bottom - Theme.CONTROL_H - GAP - top);
        this.files.extractRenderState(context, font, mouseX, mouseY);

        SchematicSession.Placement placement = SchematicSession.placement();
        this.loadButton.active = selectedName != null;
        this.placementButtons.forEach(button -> button.active = placement != null);
        for (PageWidget pageWidget : this.pageWidgets) {
            boolean shown = pageWidget.page() == page;
            pageWidget.widget().visible = shown;
            if (!shown) {
                pageWidget.widget().active = false;
            } else if (pageWidget.page() == 3) {
                pageWidget.widget().active = true;
            }
        }
        for (int i = 0; i < this.pageButtons.size(); i++) {
            ThemedWidgets.selected(this.pageButtons.get(i), i == page);
        }
        this.controlsBottom = this.pageBottoms[page];
        this.printerToggle.setMessage(Component.literal("Printer: " + (PrinterModule.INSTANCE.isEnabled() ? "ON" : "OFF")));
        ThemedWidgets.selected(this.printerToggle, PrinterModule.INSTANCE.isEnabled());
        this.printerOrder.setMessage(Component.literal("Order: " + ModConfig.printerOrder.name().toLowerCase(
                java.util.Locale.ROOT).replace('_', ' ')));
        this.steppers.forEach(stepper -> stepper.value.setMessage(Component.literal(stepper.text())));

        int x = left + listW + Theme.GAP_L;
        int width = this.owner.contentRight() - x;
        int y = this.controlsBottom + GAP;
        String info = "Nothing loaded. Pick a file and press Load.";
        if (placement != null) {
            int layer = SchematicSession.layer();
            info = placement.file() + "  ·  " + placement.schematic().sizeX() + "x" + placement.schematic().sizeY() + "x"
                    + placement.schematic().sizeZ() + " at " + placement.origin().toShortString() + "  ·  "
                    + SchematicSession.degrees(placement.rotation()) + "°  ·  "
                    + (layer < 0 ? "all layers" : "layer " + (layer + 1));
        }
        context.text(font, ThemeDraw.fit(font, info, width), x, y, Theme.TEXT, false);
        String message = this.status.isEmpty()
                ? "Adjust shows the placement in the world. Paste needs operator rights." : this.status;
        int textY = y + 11;
        for (var line : font.split(Component.literal(message), width).stream().limit(2).toList()) {
            context.text(font, line, x, textY, Theme.TEXT_MUTED, false);
            textY += 10;
        }

        // Counting walks the whole schematic, so it is only refreshed now and then.
        if (this.materialsAge-- <= 0) {
            this.materialsAge = 120;
            this.materials.setRows(SchematicSession.materials().stream()
                    .map(material -> me.m0dii.gui.local.MaterialTable.Row.item(material.item().getDefaultInstance(),
                            material.item().getDefaultInstance().getHoverName().getString(), material.required(),
                            material.placed(), material.inInventory(), material.missing(), -1, false))
                    .toList());
        }
        int listY = textY + 3;
        if (bottom - listY > 20) {
            this.materials.setBounds(x, listY, width, bottom - listY);
            this.materials.extractRenderState(context, font, mouseX, mouseY);
        }
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT && this.materials.handleMouseClick(mouseX, mouseY)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !this.files.handleMouseClick(mouseX, mouseY)) {
            return false;
        }
        if (this.files.lastClickWasScrollbar()) {
            return true;
        }
        int index = this.files.selectedIndex();
        selectedName = index >= 0 && index < this.names.size() ? this.names.get(index) : null;
        return true;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.files.handleMouseScroll(mouseX, mouseY, verticalAmount)
                || this.materials.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }
}
