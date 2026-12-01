package me.m0dii.modules.debugdraw;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Debug Draw editor: one tab to create and change drawn shapes, one for the selection type and its looks. Only the
 * fields that the chosen shape uses are shown.
 */
public final class DebugDrawScreen extends Screen implements ThemedScreen {
    private static final int MARGIN = 8;
    private static final int PAD = 6;
    private static final int HEADER_H = 28;
    private static final int FOOTER_H = 16;
    private static final int GAP = Theme.GAP_S;
    private static final int LIST_ROW = 14;
    private static final int SWATCH = 11;
    private static final int[] PALETTE = {0xFF5555, 0xFF9E40, 0xFFF24D, 0x59FF59, 0x33FFAA, 0x40E0FF, 0x4C8BF5,
            0xB070FF, 0xFF66CC, 0xFFFFFF, 0x9E9E9E};

    enum Tab {
        SHAPES, SELECTION
    }

    enum Kind {
        LINE("From", true, false, false, false),
        BOX("From", true, false, false, false),
        CIRCLE("Centre", false, true, false, true),
        SPHERE("Centre", false, true, false, true),
        CYLINDER("Base", false, true, true, true),
        CONE("Base", false, true, true, true),
        PYRAMID("Base", false, true, true, false),
        DIAMOND("Centre", false, true, false, false);

        private final String first;
        private final boolean second;
        private final boolean radius;
        private final boolean height;
        private final boolean segments;

        Kind(String first, boolean second, boolean radius, boolean height, boolean segments) {
            this.first = first;
            this.second = second;
            this.radius = radius;
            this.height = height;
            this.segments = segments;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Kind byId(String id) {
            for (Kind kind : values()) {
                if (kind.id().equals(id)) {
                    return kind;
                }
            }
            return LINE;
        }
    }

    /** What is typed into the form; kept while the screen is closed. */
    private static final class Form {
        private Kind kind = Kind.BOX;
        private final String[] from = {"~", "~", "~"};
        private final String[] to = {"~3", "~2", "~3"};
        private String radius = "3";
        private String height = "4";
        private String segments = "36";
        private String color = "#33FFAA";
        private String seconds = "60";
    }

    private static final Form FORM = new Form();
    private static Tab lastTab = Tab.SHAPES;

    /** A clickable colour square. */
    private record Swatch(int x, int y, int rgb) {
    }

    /** A text drawn next to widgets. */
    private record Label(String text, int x, int y, int width, int color) {
    }

    private record Card(int x, int y, int width, int height) {
    }

    private final Screen parent;
    private final List<DebugDrawManager.ShapeDescriptor> shapes = new ArrayList<>();
    private final List<Swatch> swatches = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<Card> cards = new ArrayList<>();
    private final List<EditBox> colorFields = new ArrayList<>();
    private Tab tab;
    /** The shape being edited, or -1 while the form describes a new one. */
    private int selectedId = -1;
    private int listScroll;
    private Card list;
    private DebugDrawManager.SelectionColorSlot colorSlot = DebugDrawManager.SelectionColorSlot.BOX;
    private int colorRowsY;
    private int colorRowH;
    private String status = "";
    /** Label column width; narrower on a small screen, together with shorter captions. */
    private int labelW = 48;
    private boolean narrow;

    private DebugDrawScreen(Screen parent, Tab tab) {
        super(Component.literal("Debug Draw"));
        this.parent = parent;
        this.tab = tab;
    }

    /** The editor on the tab used last. */
    public static Screen create(Screen parent) {
        return new DebugDrawScreen(parent, lastTab);
    }

    /** The editor on the selection tab. */
    public static Screen selection(Screen parent) {
        return new DebugDrawScreen(parent, Tab.SELECTION);
    }

    // ---- layout -------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        swatches.clear();
        labels.clear();
        cards.clear();
        colorFields.clear();
        list = null;
        lastTab = tab;
        narrow = width < 400;
        labelW = narrow ? 36 : 48;

        int tabX = MARGIN + font.width("Debug Draw") + Theme.GAP_L;
        for (Tab each : Tab.values()) {
            String name = each == Tab.SHAPES ? "Shapes" : "Selection";
            int w = font.width(name) + 16;
            ThemedWidgets.selected(button(name, tabX, 6, w, () -> {
                tab = each;
                rebuildWidgets();
            }), each == tab);
            tabX += w + GAP;
        }
        button("Done", width - MARGIN - 48, 6, 48, this::onClose);

        int top = HEADER_H;
        int bottom = height - FOOTER_H;
        if (tab == Tab.SHAPES) {
            initShapes(top, bottom);
        } else {
            initSelection(top, bottom);
        }
    }

    private Button button(String text, int x, int y, int w, Runnable action) {
        return button(text, x, y, w, Theme.CONTROL_H, action);
    }

    private Button button(String text, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> action.run())
                .bounds(x, y, Math.max(1, w), h).build());
    }

    private EditBox field(int x, int y, int w, int h, String value, Consumer<String> save) {
        EditBox box = new EditBox(font, x, y, Math.max(1, w), h, Component.empty());
        box.setMaxLength(32);
        box.setValue(value);
        box.setResponder(save);
        return addRenderableWidget(box);
    }

    private void label(String text, int x, int y, int w, int color) {
        labels.add(new Label(text, x, y, w, color));
    }

    // ---- shapes tab ----------------------------------------------------------------------------------------------

    private void initShapes(int top, int bottom) {
        int listW = Math.clamp(width * 3 / 10, narrow ? 104 : 112, 190);
        int buttonRows = 2 * (Theme.CONTROL_H + GAP);
        list = new Card(MARGIN, top, listW, bottom - top - buttonRows);
        int y = list.y() + list.height() + GAP;
        int half = (listW - GAP) / 2;
        button("New", MARGIN, y, half, this::newShape);
        ThemedWidgets.danger(button("Delete", MARGIN + half + GAP, y, listW - half - GAP, this::deleteShape)).active =
                selectedId >= 0;
        y += Theme.CONTROL_H + GAP;
        int third = (listW - GAP * 2) / 3;
        button("Save", MARGIN, y, third, this::saveShapes);
        button("Load", MARGIN + third + GAP, y, third, this::loadShapes);
        ThemedWidgets.danger(button("Clear", MARGIN + (third + GAP) * 2, y, listW - (third + GAP) * 2,
                this::clearShapes));

        int x = MARGIN + listW + MARGIN;
        Card form = new Card(x, top, width - x - MARGIN, bottom - top);
        cards.add(form);
        int inner = form.width() - PAD * 2;
        int left = x + PAD;
        int fieldX = left + labelW;
        int fieldW = inner - labelW;
        int rowH = Math.clamp((form.height() - PAD * 2) / 8, Theme.CONTROL_H + 1, Theme.CONTROL_H + GAP);
        int row = top + PAD;
        Kind kind = FORM.kind;

        label("Shape", left, row, labelW, Theme.TEXT_MUTED);
        button("◀", fieldX, row, 18, () -> stepKind(-1));
        ThemedWidgets.ghost(button(capital(kind.id()), fieldX + 18 + GAP, row, Math.min(90, fieldW - 36 - GAP * 2),
                () -> stepKind(1)));
        button("▶", fieldX + 18 + GAP * 2 + Math.min(90, fieldW - 36 - GAP * 2), row, 18, () -> stepKind(1));
        row += rowH;

        positionRow(kind.first, FORM.from, left, fieldX, fieldW, row);
        row += rowH;
        if (kind.second) {
            positionRow("To", FORM.to, left, fieldX, fieldW, row);
            row += rowH;
        }
        if (kind.radius) {
            int each = Math.min(64, (fieldW - labelW - GAP) / 2);
            label("Radius", left, row, labelW, Theme.TEXT_MUTED);
            field(fieldX, row, each, Theme.CONTROL_H, FORM.radius, v -> FORM.radius = v);
            if (kind.height) {
                int heightX = fieldX + each + Theme.GAP_M;
                label("Height", heightX, row, labelW, Theme.TEXT_MUTED);
                field(heightX + labelW - GAP, row, each, Theme.CONTROL_H, FORM.height, v -> FORM.height = v);
            }
            row += rowH;
        }
        if (kind.segments) {
            label(narrow ? "Seg." : "Segments", left, row, labelW, Theme.TEXT_MUTED);
            field(fieldX, row, Math.min(64, fieldW), Theme.CONTROL_H, FORM.segments, v -> FORM.segments = v);
            row += rowH;
        }

        label("Colour", left, row, labelW, Theme.TEXT_MUTED);
        EditBox color = field(fieldX, row, 56, Theme.CONTROL_H, FORM.color, v -> FORM.color = v);
        colorFields.add(color);
        addPalette(fieldX + 56 + Theme.GAP_M, row + 3, fieldW - 56 - Theme.GAP_M);
        row += rowH;

        label(narrow ? "Lasts" : "Lasts (s)", left, row, labelW, Theme.TEXT_MUTED);
        EditBox seconds = field(fieldX, row, 48, Theme.CONTROL_H, FORM.seconds, v -> FORM.seconds = v);
        int quickX = fieldX + 48 + GAP;
        for (String[] quick : new String[][]{{"20s", "20"}, {"5m", "300"}, {"1h", "3600"}}) {
            if (quickX + 28 <= left + inner) {
                button(quick[0], quickX, row, 28, () -> seconds.setValue(quick[1]));
                quickX += 28 + GAP;
            }
        }

        int actionY = form.y() + form.height() - PAD - Theme.CONTROL_H;
        int primaryW = Math.min(110, (inner - GAP) / 2);
        ThemedWidgets.primary(button(selectedId < 0 ? "Draw" : "Apply to #" + selectedId, left, actionY, primaryW,
                this::apply));
        button("Use selection", left + primaryW + GAP, actionY, Math.min(110, inner - primaryW - GAP),
                this::useSelection);
        refreshShapes();
    }

    private void positionRow(String name, String[] values, int left, int fieldX, int fieldW, int y) {
        label(name, left, y, labelW, Theme.TEXT_MUTED);
        int buttonW = narrow ? 24 : 30;
        int each = Math.min(60, (fieldW - (buttonW + GAP) * 2 - GAP * 2) / 3);
        EditBox[] boxes = new EditBox[3];
        for (int i = 0; i < 3; i++) {
            int axis = i;
            boxes[i] = field(fieldX + i * (each + GAP), y, each, Theme.CONTROL_H, values[i], v -> values[axis] = v);
        }
        int x = fieldX + 3 * (each + GAP);
        button(narrow ? "Me" : "Here", x, y, buttonW, () -> fill(boxes, minecraft.player == null ? null
                : minecraft.player.blockPosition()));
        button(narrow ? "Aim" : "Look", x + buttonW + GAP, y, buttonW, () -> fill(boxes, lookedAt()));
    }

    private BlockPos lookedAt() {
        return minecraft.hitResult instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS
                ? hit.getBlockPos() : null;
    }

    private void fill(EditBox[] boxes, BlockPos pos) {
        if (pos == null) {
            status = "No block under the crosshair.";
            return;
        }
        boxes[0].setValue(String.valueOf(pos.getX()));
        boxes[1].setValue(String.valueOf(pos.getY()));
        boxes[2].setValue(String.valueOf(pos.getZ()));
    }

    private void addPalette(int x, int y, int room) {
        for (int i = 0; i < PALETTE.length && (i + 1) * (SWATCH + 2) <= room; i++) {
            swatches.add(new Swatch(x + i * (SWATCH + 2), y, PALETTE[i]));
        }
    }

    private void stepKind(int step) {
        Kind[] kinds = Kind.values();
        FORM.kind = kinds[Math.floorMod(FORM.kind.ordinal() + step, kinds.length)];
        rebuildWidgets();
    }

    private void refreshShapes() {
        shapes.clear();
        shapes.addAll(DebugDrawManager.getActiveShapeDescriptors());
    }

    private void newShape() {
        selectedId = -1;
        status = "New shape.";
        rebuildWidgets();
    }

    private void select(DebugDrawManager.ShapeDescriptor shape) {
        selectedId = shape.id();
        FORM.kind = Kind.byId(shape.type());
        set(FORM.from, shape.x1(), shape.y1(), shape.z1());
        if (FORM.kind.second) {
            set(FORM.to, shape.x2(), shape.y2(), shape.z2());
        }
        if (FORM.kind.radius) {
            FORM.radius = number(shape.radius());
        }
        if (FORM.kind.height) {
            FORM.height = number(shape.height());
        }
        if (FORM.kind.segments) {
            FORM.segments = String.valueOf(Math.max(8, shape.segments()));
        }
        FORM.color = DebugDrawManager.formatColor(shape.rgb());
        FORM.seconds = String.valueOf(Math.round(Math.ceil(shape.secondsRemaining())));
        status = "Editing #" + shape.id() + ". Change values and press Apply.";
        rebuildWidgets();
    }

    private static void set(String[] target, double x, double y, double z) {
        target[0] = number(x);
        target[1] = number(y);
        target[2] = number(z);
    }

    /** At most three decimals, and none for whole numbers. */
    static String number(double value) {
        String text = String.format(Locale.ROOT, "%.3f", value);
        return text.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** Draws a new shape, or applies the form to the selected one. */
    private void apply() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            status = "Join a world first.";
            return;
        }
        DebugDrawManager.ShapeDescriptor shape;
        try {
            Kind kind = FORM.kind;
            shape = new DebugDrawManager.ShapeDescriptor(selectedId, kind.id(),
                    DrawClientCommand.parseColorToken(FORM.color), Math.max(0.5, Double.parseDouble(FORM.seconds.trim())),
                    kind.segments ? Math.max(8, Integer.parseInt(FORM.segments.trim())) : 36,
                    coordinate(FORM.from[0], client.player.getX()), coordinate(FORM.from[1], client.player.getY()),
                    coordinate(FORM.from[2], client.player.getZ()),
                    kind.second ? coordinate(FORM.to[0], client.player.getX()) : 0,
                    kind.second ? coordinate(FORM.to[1], client.player.getY()) : 0,
                    kind.second ? coordinate(FORM.to[2], client.player.getZ()) : 0,
                    kind.radius ? Math.max(0.05, Double.parseDouble(FORM.radius.trim())) : 0,
                    kind.height ? Math.max(0.05, Double.parseDouble(FORM.height.trim())) : 0);
        } catch (RuntimeException e) {
            status = "Check the values: " + e.getMessage();
            return;
        }
        if (selectedId >= 0 && DebugDrawManager.updateShape(shape)) {
            status = "Updated #" + selectedId + ".";
        } else {
            selectedId = add(shape);
            status = "Drew " + shape.type() + " #" + selectedId + ".";
        }
        rebuildWidgets();
    }

    private static int add(DebugDrawManager.ShapeDescriptor d) {
        return switch (Kind.byId(d.type())) {
            case LINE -> DebugDrawManager.addLine(d.x1(), d.y1(), d.z1(), d.x2(), d.y2(), d.z2(), d.rgb(),
                    d.secondsRemaining());
            case BOX -> DebugDrawManager.addBox(d.x1(), d.y1(), d.z1(), d.x2(), d.y2(), d.z2(), d.rgb(),
                    d.secondsRemaining());
            case CIRCLE -> DebugDrawManager.addCircle(d.x1(), d.y1(), d.z1(), d.radius(), d.rgb(),
                    d.secondsRemaining(), d.segments());
            case SPHERE -> DebugDrawManager.addSphere(d.x1(), d.y1(), d.z1(), d.radius(), d.rgb(),
                    d.secondsRemaining(), d.segments());
            case CYLINDER -> DebugDrawManager.addCylinder(d.x1(), d.y1(), d.z1(), d.radius(), d.height(), d.rgb(),
                    d.secondsRemaining(), d.segments());
            case CONE -> DebugDrawManager.addCone(d.x1(), d.y1(), d.z1(), d.radius(), d.height(), d.rgb(),
                    d.secondsRemaining(), d.segments());
            case PYRAMID -> DebugDrawManager.addPyramid(d.x1(), d.y1(), d.z1(), d.radius(), d.height(), d.rgb(),
                    d.secondsRemaining());
            case DIAMOND -> DebugDrawManager.addDiamond(d.x1(), d.y1(), d.z1(), d.radius(), d.rgb(),
                    d.secondsRemaining());
        };
    }

    /** A number, or {@code ~} / {@code ~n} relative to the player. */
    static double coordinate(String token, double base) {
        String text = token.trim();
        if (text.startsWith("~")) {
            return base + (text.length() == 1 ? 0 : Double.parseDouble(text.substring(1)));
        }
        return Double.parseDouble(text);
    }

    private void useSelection() {
        DebugDrawManager.SelectionBounds bounds = DebugDrawManager.getSelectionBounds();
        if (bounds == null) {
            status = "Make a selection first.";
            return;
        }
        Kind kind = FORM.kind;
        if (kind.second) {
            set(FORM.from, bounds.min().getX(), bounds.min().getY(), bounds.min().getZ());
            set(FORM.to, bounds.max().getX() + 1, bounds.max().getY() + 1, bounds.max().getZ() + 1);
        } else {
            boolean fromBase = kind.height;
            set(FORM.from, bounds.centerX(), fromBase ? bounds.min().getY() : bounds.centerY(), bounds.centerZ());
            FORM.radius = number(Math.min(bounds.sizeX(), bounds.sizeZ()) / 2.0);
            FORM.height = number(bounds.sizeY());
        }
        status = "Filled in from the selection.";
        rebuildWidgets();
    }

    private void deleteShape() {
        if (selectedId >= 0 && DebugDrawManager.remove(selectedId)) {
            status = "Deleted #" + selectedId + ".";
        }
        selectedId = -1;
        rebuildWidgets();
    }

    private void saveShapes() {
        int saved = DebugDrawManager.saveToDisk();
        status = saved >= 0 ? "Saved " + saved + " shapes." : "Could not save.";
    }

    private void loadShapes() {
        int loaded = DebugDrawManager.loadFromDisk();
        status = loaded >= 0 ? "Loaded " + loaded + " shapes." : "Could not load.";
        selectedId = -1;
        rebuildWidgets();
    }

    private void clearShapes() {
        status = "Removed " + DebugDrawManager.clear() + " shapes.";
        selectedId = -1;
        rebuildWidgets();
    }

    // ---- selection tab --------------------------------------------------------------------------------------------

    private void initSelection(int top, int bottom) {
        int leftW = narrow ? (width - MARGIN * 3) * 52 / 100 : (width - MARGIN * 3) / 2;
        Card types = new Card(MARGIN, top, leftW, bottom - top);
        Card colors = new Card(MARGIN * 2 + leftW, top, width - MARGIN * 3 - leftW, bottom - top);
        cards.add(types);
        cards.add(colors);
        int rowH = Math.clamp((bottom - top - 36) / 9, 16, Theme.CONTROL_H + GAP);
        int h = rowH - 2;

        int x = types.x() + PAD;
        int inner = types.width() - PAD * 2;
        int y = top + PAD;
        label("SELECTION TYPE", x, y - 4, inner, Theme.TEXT_DIM);
        y += 10;
        RegionSelection.Mode[] modes = RegionSelection.Mode.values();
        int columns = narrow ? 3 : 4;
        int each = (inner - GAP * (columns - 1)) / columns;
        for (int i = 0; i < modes.length; i++) {
            RegionSelection.Mode mode = modes[i];
            ThemedWidgets.selected(button(capital(mode.id()), x + (i % columns) * (each + GAP),
                    y + (i / columns) * rowH, each, h, () -> change(() -> DebugDrawManager.setSelectionMode(mode))),
                    mode == DebugDrawManager.getSelectionMode());
        }
        y += rowH * Math.ceilDiv(modes.length, columns);
        // Two lines of help for the chosen type.
        label(DebugDrawManager.getSelectionMode().help(), x, y, inner, Theme.TEXT_MUTED);
        y += 24;

        int half = (inner - GAP) / 2;
        boolean enabled = DebugDrawManager.isSelectionEnabled();
        ThemedWidgets.selected(button("Clicks: " + (enabled ? "on" : "off"), x, y, half, h,
                () -> change(() -> DebugDrawManager.setSelectionEnabled(!enabled))), enabled);
        boolean any = DebugDrawManager.isSelectionUseAnyClick();
        button(any ? "Any item" : "Wand only", x + half + GAP, y, inner - half - GAP, h,
                () -> change(() -> DebugDrawManager.setSelectionUseAnyClick(!any)));
        y += rowH;
        DebugDrawManager.Detail[] details = DebugDrawManager.Detail.values();
        for (int i = 0; i < details.length; i++) {
            DebugDrawManager.Detail detail = details[i];
            boolean shown = DebugDrawManager.isDetailShown(detail);
            ThemedWidgets.selected(button(detail.label(), x + (i % 2) * (half + GAP), y + (i / 2) * rowH,
                    i % 2 == 0 ? half : inner - half - GAP, h,
                    () -> change(() -> DebugDrawManager.setDetailShown(detail, !shown))), shown);
        }
        y += rowH * 2;
        ThemedWidgets.danger(button("Clear selection", x, y, inner, h,
                () -> change(DebugDrawManager::clearSelectionPositions)));

        int cx = colors.x() + PAD;
        int cw = colors.width() - PAD * 2;
        int cy = top + PAD;
        label("COLOURS", cx, cy - 4, cw, Theme.TEXT_DIM);
        cy += 10;
        colorRowsY = cy;
        colorRowH = rowH;
        for (DebugDrawManager.SelectionColorSlot slot : DebugDrawManager.SelectionColorSlot.values()) {
            label(slotName(slot), cx + SWATCH + 6, cy - 1, cw - SWATCH - 70, slot == colorSlot ? Theme.TEXT : Theme.TEXT_MUTED);
            EditBox box = field(cx + cw - 58, cy, 58, h,
                    DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(slot)), v -> typedColor(slot, v));
            colorFields.add(box);
            cy += rowH;
        }
        addPalette(cx, cy + 2, cw);
        cy += rowH;
        List<SelectionStyle.Theme> themes = SelectionStyle.THEMES;
        SelectionStyle.Theme current = DebugDrawManager.currentSelectionTheme();
        int perRow = narrow ? 2 : 3;
        int themeW = (cw - GAP * (perRow - 1)) / perRow;
        for (int i = 0; i < themes.size(); i++) {
            SelectionStyle.Theme theme = themes.get(i);
            ThemedWidgets.selected(button(theme.name(), cx + (i % perRow) * (themeW + GAP), cy + (i / perRow) * rowH, themeW, h,
                    () -> change(() -> DebugDrawManager.applySelectionTheme(theme))), theme == current);
        }
    }

    private String slotName(DebugDrawManager.SelectionColorSlot slot) {
        // Short names where the card is narrow.
        return switch (slot) {
            case POS1 -> narrow ? "First" : "First corner";
            case POS2 -> narrow ? "Others" : "Other corners";
            case CONNECTOR -> narrow ? "Line" : "Corner line";
            case BOX -> narrow ? "Box" : "Bounding box";
            case GRID -> "Grid";
            case SHAPE -> narrow ? "Shape" : "Shape outline";
        };
    }

    private void typedColor(DebugDrawManager.SelectionColorSlot slot, String value) {
        if (value.trim().matches("#?[0-9a-fA-F]{6}")) {
            colorSlot = slot;
            DebugDrawManager.setSelectionColor(slot, Integer.parseInt(value.trim().replace("#", ""), 16));
            DebugDrawManager.saveSelection();
        }
    }

    /** Applies a selection setting, stores it and redraws the buttons. */
    private void change(Runnable change) {
        change.run();
        DebugDrawManager.saveSelection();
        rebuildWidgets();
    }

    // ---- drawing and input ----------------------------------------------------------------------------------------

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, Theme.SCRIM);
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.text(font, "Debug Draw", MARGIN, 11, Theme.TEXT, false);
        cards.forEach(card -> ThemeDraw.card(context, card.x(), card.y(), card.width(), card.height()));
        if (list != null) {
            drawList(context, mouseX, mouseY);
        }
        for (Label label : labels) {
            if (tab == Tab.SELECTION && label.color() == Theme.TEXT_MUTED && label.width() > labelW * 2
                    && font.width(label.text()) > label.width()) {
                // The type's help text may take two lines.
                int y = label.y();
                for (var line : font.split(Component.literal(label.text()), label.width()).stream().limit(2).toList()) {
                    context.text(font, line, label.x(), y, label.color(), false);
                    y += 10;
                }
            } else {
                context.text(font, ThemeDraw.fit(font, label.text(), label.width()), label.x(), label.y() + 5,
                        label.color(), false);
            }
        }
        if (tab == Tab.SELECTION) {
            drawColorRows(context);
        }
        for (Swatch swatch : swatches) {
            boolean hovered = over(mouseX, mouseY, swatch);
            context.fill(swatch.x() - 1, swatch.y() - 1, swatch.x() + SWATCH + 1, swatch.y() + SWATCH + 1,
                    hovered ? Theme.TEXT : Theme.BORDER);
            context.fill(swatch.x(), swatch.y(), swatch.x() + SWATCH, swatch.y() + SWATCH, 0xFF000000 | swatch.rgb());
        }
        String footer = status.isEmpty() && tab == Tab.SELECTION ? selectionSummary() : status;
        context.text(font, ThemeDraw.fit(font, footer, width - MARGIN * 2), MARGIN, height - 11, Theme.ACCENT_TEXT, false);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    private void drawColorRows(GuiGraphicsExtractor context) {
        Card colors = cards.getLast();
        int x = colors.x() + PAD;
        int y = colorRowsY;
        for (DebugDrawManager.SelectionColorSlot slot : DebugDrawManager.SelectionColorSlot.values()) {
            if (slot == colorSlot) {
                ThemeDraw.box(context, colors.x() + 2, y - 1, colors.width() - 4, colorRowH, Theme.ACCENT_SOFT);
            }
            int sy = y + (colorRowH - 2 - SWATCH) / 2;
            context.fill(x - 1, sy - 1, x + SWATCH + 1, sy + SWATCH + 1, Theme.BORDER_STRONG);
            context.fill(x, sy, x + SWATCH, sy + SWATCH, 0xFF000000 | DebugDrawManager.getSelectionColor(slot));
            y += colorRowH;
        }
    }

    private static String selectionSummary() {
        DebugDrawManager.SelectionBounds bounds = DebugDrawManager.getSelectionBounds();
        if (bounds == null) {
            return "Nothing selected. Pick a colour row, then a swatch or type a hex value.";
        }
        return String.format(Locale.ROOT, "%d × %d × %d  ·  from %s to %s", bounds.sizeX(), bounds.sizeY(),
                bounds.sizeZ(), bounds.min().toShortString(), bounds.max().toShortString());
    }

    private void drawList(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        refreshShapes();
        ThemeDraw.card(context, list.x(), list.y(), list.width(), list.height());
        if (shapes.isEmpty()) {
            context.text(font, ThemeDraw.fit(font, "No shapes yet.", list.width() - 12), list.x() + 6, list.y() + 7,
                    Theme.TEXT_DIM, false);
            return;
        }
        listScroll = Math.clamp(listScroll, 0, Math.max(0, shapes.size() - visibleRows()));
        int end = Math.min(shapes.size(), listScroll + visibleRows());
        for (int i = listScroll; i < end; i++) {
            DebugDrawManager.ShapeDescriptor shape = shapes.get(i);
            int y = list.y() + 3 + (i - listScroll) * LIST_ROW;
            boolean selected = shape.id() == selectedId;
            boolean hovered = mouseX >= list.x() && mouseX < list.x() + list.width() && mouseY >= y
                    && mouseY < y + LIST_ROW;
            if (selected || hovered) {
                ThemeDraw.box(context, list.x() + 2, y, list.width() - 4, LIST_ROW,
                        selected ? Theme.ACCENT_SOFT : Theme.SURFACE_HOVER);
            }
            context.fill(list.x() + 6, y + 3, list.x() + 14, y + 11, 0xFF000000 | shape.rgb());
            String left = Math.round(Math.ceil(shape.secondsRemaining())) + "s";
            int leftW = font.width(left);
            context.text(font, left, list.x() + list.width() - leftW - 6, y + 3, Theme.TEXT_DIM, false);
            context.text(font, ThemeDraw.fit(font, "#" + shape.id() + " " + capital(shape.type()),
                    list.width() - leftW - 28), list.x() + 18, y + 3, selected ? Theme.TEXT : Theme.TEXT_MUTED, false);
        }
    }

    private int visibleRows() {
        return Math.max(1, (list.height() - 6) / LIST_ROW);
    }

    private static boolean over(double x, double y, Swatch swatch) {
        return x >= swatch.x() && x < swatch.x() + SWATCH && y >= swatch.y() && y < swatch.y() + SWATCH;
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean doubled) {
        for (Swatch swatch : swatches) {
            if (over(click.x(), click.y(), swatch)) {
                int index = tab == Tab.SELECTION ? colorSlot.ordinal() : 0;
                colorFields.get(index).setValue(DebugDrawManager.formatColor(swatch.rgb()));
                return true;
            }
        }
        if (list != null && click.x() >= list.x() && click.x() < list.x() + list.width() && click.y() >= list.y() + 3
                && click.y() < list.y() + list.height()) {
            int index = listScroll + (int) (click.y() - list.y() - 3) / LIST_ROW;
            if (index >= 0 && index < shapes.size()) {
                select(shapes.get(index));
            }
            return true;
        }
        if (tab == Tab.SELECTION && !cards.isEmpty()) {
            Card colors = cards.getLast();
            int row = (int) Math.floor((click.y() - colorRowsY + 1) / colorRowH);
            DebugDrawManager.SelectionColorSlot[] slots = DebugDrawManager.SelectionColorSlot.values();
            if (click.x() >= colors.x() && click.x() < colors.x() + colors.width() && row >= 0 && row < slots.length) {
                colorSlot = slots[row];
                // The hex field still gets the click.
                boolean handled = super.mouseClicked(click, doubled);
                if (!handled) {
                    rebuildWidgets();
                }
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (list != null && mouseX >= list.x() && mouseX < list.x() + list.width() && scrollY != 0) {
            listScroll = Math.max(0, listScroll - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
