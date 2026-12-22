package me.m0dii.modules.macros.gui;

import me.m0dii.gui.theme.Notices;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.map.WorldMapModule;
import me.m0dii.modules.state.ModuleStateStore;
import me.m0dii.modules.waypoints.WaypointHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Workbench "Waypoints" tab: every waypoint of the world with search, a category filter, and the actions that used to
 * need commands (track, teleport, rename, change category, delete) plus category management.
 */
final class MacroWorkbenchWaypointsTab {
    private static final int GAP = Theme.GAP_S;
    private static final int ROW = Theme.CONTROL_H + Theme.GAP_S;

    /** Remembered across workbench re-inits. */
    private static String selectedCategory;
    private static String selectedWaypointId;
    private static String query = "";

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList categoryList = new UiSelectionList(0, 0, 1, 1);
    private final UiSelectionList waypointList = new UiSelectionList(0, 0, 1, 1);
    private final List<String> categoryNames = new ArrayList<>();
    private final List<WaypointHandler.Waypoint> shown = new ArrayList<>();

    private EditBox searchBox;
    private EditBox categoryField;
    private EditBox nameField;
    private Button addHereButton;
    private Button categoryNew;
    private Button categoryRename;
    private Button categoryDelete;
    private Button categoryVisibility;
    private Button renameButton;
    private Button categoryButton;
    private Button trackButton;
    private Button teleportButton;
    private Button copyButton;
    private Button deleteButton;
    private record Cell(String name, String coords, String distance, String category, int color, int textColor) {
    }

    private enum Popup { NONE, CATEGORY, COLOR }

    private static final int[] PALETTE = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x00AA77, 0x55FFFF, 0x5599FF, 0xAA77FF,
            0xFF55FF, 0xFFFFFF, 0xAAAAAA, 0x996633};
    private static final int HEADER_H = 11;

    private final List<Cell> cells = new ArrayList<>();
    private int coordsW;
    private int distW;
    private int categoryW;
    private Popup popup = Popup.NONE;
    private Button colorButton;
    private int popupX;
    private int popupBottom;
    private String status = "";
    private String armedDelete;
    private String armedCategoryDelete;
    private String filledFor;
    private int age;
    private int actionsTop;

    MacroWorkbenchWaypointsTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.waypointList.setEmptyText("No waypoints match. Press + Here to add one.");
        this.waypointList.setRowHeight(16);
        this.waypointList.setAllowNoSelection(true);
        this.waypointList.setRowPainter(this::paintRow);
        this.categoryList.setRowHeight(16);
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private int leftWidth() {
        return Math.clamp(Math.round(this.owner.contentWidth() * 0.3f), 120, 210);
    }

    private Button button(String label, Runnable action, int width) {
        return register(Button.builder(Component.literal(label), b -> action.run())
                .bounds(0, 0, width, Theme.CONTROL_H).build());
    }

    void initWidgets() {
        Font font = this.owner.workbenchTextRenderer();
        int left = this.owner.contentLeft();
        int top = this.owner.contentTop();
        int bottom = this.owner.contentBottom();
        int leftW = leftWidth();
        int x = left + leftW + Theme.GAP_L;
        int width = this.owner.contentRight() - x;

        // Left: category management along the bottom.
        int stackTop = bottom - ROW * 3 + GAP;
        this.categoryField = register(new EditBox(font, left, stackTop, leftW, Theme.CONTROL_H, Component.literal("Category name")));
        this.categoryField.setHint(Component.literal("Category name…"));
        this.categoryField.setMaxLength(WaypointHandler.MAX_CATEGORY_NAME);
        int half = (leftW - GAP) / 2;
        int row1 = stackTop + ROW;
        int row2 = row1 + ROW;
        this.categoryNew = button("New", this::newCategory, half);
        this.categoryNew.setPosition(left, row1);
        this.categoryRename = button("Rename", this::renameCategory, half);
        this.categoryRename.setPosition(left + half + GAP, row1);
        this.categoryDelete = ThemedWidgets.danger(button("Delete", this::deleteCategory, half));
        this.categoryDelete.setPosition(left, row2);
        this.categoryVisibility = button("Hide", this::toggleCategoryVisible, half);
        this.categoryVisibility.setPosition(left + half + GAP, row2);

        // Right: search and add on top, the actions for the selected waypoint along the bottom.
        int addW = 64;
        this.searchBox = register(new EditBox(font, x, top, width - addW - GAP, Theme.CONTROL_H, Component.literal("Search waypoints")));
        this.searchBox.setHint(Component.literal("Search waypoints…"));
        this.searchBox.setMaxLength(64);
        this.searchBox.setValue(query);
        this.searchBox.setResponder(value -> {
            query = value == null ? "" : value;
            refresh();
        });
        this.addHereButton = ThemedWidgets.primary(button("+ Here", this::addHere, addW));
        this.addHereButton.setPosition(x + width - addW, top);

        int renameW = 64;
        this.nameField = register(new EditBox(font, x, 0, width - renameW - GAP, Theme.CONTROL_H, Component.literal("Waypoint name")));
        this.nameField.setHint(Component.literal("Waypoint name…"));
        this.nameField.setMaxLength(48);
        this.renameButton = button("Rename", this::renameWaypoint, renameW);

        this.categoryButton = button("Category", () -> togglePopup(Popup.CATEGORY), 110);
        this.colorButton = button("Color", () -> togglePopup(Popup.COLOR), 56);
        this.trackButton = button("Track", this::track, 56);
        this.teleportButton = button("Teleport", this::teleport, 64);
        this.copyButton = button("Copy xyz", this::copyCoords, 64);
        this.deleteButton = ThemedWidgets.danger(button("Delete", this::deleteWaypoint, 56));
        List<Button> flowButtons = List.of(this.categoryButton, this.colorButton, this.trackButton, this.teleportButton, this.copyButton, this.deleteButton);

        // Two passes: measure how many rows the buttons wrap to, then place them so the block ends at the bottom.
        ToolbarFlow measure = new ToolbarFlow(x, x + width, 0, Theme.CONTROL_H, GAP);
        for (Button b : flowButtons) {
            measure.place(b, b.getWidth());
        }
        int flowHeight = measure.bottom();
        int flowTop = bottom - flowHeight;
        ToolbarFlow flow = new ToolbarFlow(x, x + width, flowTop, Theme.CONTROL_H, GAP);
        for (Button b : flowButtons) {
            flow.place(b, b.getWidth());
        }
        this.nameField.setY(flowTop - ROW);
        this.renameButton.setPosition(x + width - renameW, flowTop - ROW);
        this.actionsTop = flowTop - ROW - 12;

        this.armedDelete = null;
        this.armedCategoryDelete = null;
        this.filledFor = null;
        refresh();
    }

    // ---- data -----------------------------------------------------------------------------------------------------

    private WaypointHandler.Waypoint selected() {
        if (selectedWaypointId == null) {
            return null;
        }
        for (WaypointHandler.Waypoint waypoint : this.shown) {
            if (selectedWaypointId.equals(waypoint.id)) {
                return waypoint;
            }
        }
        return null;
    }

    void refresh() {
        List<WaypointHandler.Waypoint> all = WaypointHandler.getWaypoints();

        // Categories: All, then every known one with its waypoint count.
        this.categoryNames.clear();
        this.categoryNames.add(null);
        this.categoryNames.addAll(WaypointHandler.categories());
        if (selectedCategory != null && !this.categoryNames.contains(selectedCategory)) {
            selectedCategory = null;
        }
        List<String> rows = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (String category : this.categoryNames) {
            long count = category == null ? all.size()
                    : all.stream().filter(w -> category.equals(WaypointHandler.categoryOf(w))).count();
            boolean hidden = category != null && WaypointHandler.HIDDEN_CATEGORIES.contains(category);
            rows.add((category == null ? "All waypoints" : category) + "  (" + count + ")" + (hidden ? "  ·  hidden" : ""));
            colors.add(hidden ? Theme.TEXT_DIM : category == null ? Theme.TEXT : Theme.TEXT_MUTED);
        }
        this.categoryList.setRowColors(colors);
        this.categoryList.setRows(rows);
        this.categoryList.setSelectedIndex(Math.max(0, this.categoryNames.indexOf(selectedCategory)));

        // Waypoints: filtered by category and search, nearest first within the current dimension.
        Minecraft mc = Minecraft.getInstance();
        String dimension = mc.level == null ? null : mc.level.dimension().identifier().toString();
        String needle = query.strip().toLowerCase(Locale.ROOT);
        this.shown.clear();
        for (WaypointHandler.Waypoint waypoint : all) {
            if (selectedCategory != null && !selectedCategory.equals(WaypointHandler.categoryOf(waypoint))) {
                continue;
            }
            if (!needle.isEmpty() && !waypoint.name.toLowerCase(Locale.ROOT).contains(needle)
                    && !WaypointHandler.categoryOf(waypoint).toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            this.shown.add(waypoint);
        }
        Vec3 player = mc.player == null ? Vec3.ZERO : mc.player.position();
        this.shown.sort((a, b) -> Double.compare(distance(a, dimension, player), distance(b, dimension, player)));

        WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
        List<String> waypointRows = new ArrayList<>();
        this.cells.clear();
        Font font = this.owner.workbenchTextRenderer();
        this.coordsW = font.width("Coordinates");
        this.distW = font.width("Distance");
        this.categoryW = font.width("Category");
        for (WaypointHandler.Waypoint waypoint : this.shown) {
            Vec3 at = dimension == null ? null : WaypointHandler.positionIn(waypoint, dimension);
            Vec3 own = at == null ? waypoint.position : at;
            String coords = String.format(Locale.ROOT, "%d, %d, %d", Math.round(own.x), Math.round(own.y), Math.round(own.z));
            String distance = at == null ? shortDimension(waypoint.dimension) : Math.round(at.distanceTo(player)) + "m";
            String category = WaypointHandler.categoryOf(waypoint);
            int textColor = tracked != null && tracked.id.equals(waypoint.id) ? Theme.ACCENT_TEXT
                    : WaypointHandler.isCategoryShown(waypoint) ? Theme.TEXT : Theme.TEXT_DIM;
            this.cells.add(new Cell(waypoint.name, coords, distance, category, 0xFF000000 | WaypointHandler.colorOf(waypoint), textColor));
            this.coordsW = Math.max(this.coordsW, font.width(coords));
            this.distW = Math.max(this.distW, font.width(distance));
            this.categoryW = Math.max(this.categoryW, font.width(category));
            waypointRows.add(waypoint.name);
        }
        this.waypointList.setRows(waypointRows);
        WaypointHandler.Waypoint current = selected();
        this.waypointList.setSelectedIndex(current == null ? -1 : this.shown.indexOf(current));
        this.age = 40;
    }

    private static double distance(WaypointHandler.Waypoint waypoint, String dimension, Vec3 player) {
        Vec3 at = dimension == null ? null : WaypointHandler.positionIn(waypoint, dimension);
        return at == null ? Double.MAX_VALUE : at.distanceToSqr(player);
    }

    private static String shortDimension(String dimension) {
        if (dimension == null) {
            return "unknown dimension";
        }
        int colon = dimension.indexOf(':');
        return "in " + (colon >= 0 ? dimension.substring(colon + 1) : dimension);
    }

    /** Column x offsets within a row of the given width: name, coordinates, distance (right-aligned) and category. */
    private int[] columns(int width) {
        int gap = 12;
        int min = 70;
        int category = width - this.categoryW;
        int distance = category - gap - this.distW;
        int coords = distance - gap - this.coordsW;
        if (coords < min) {
            coords = -1;
        }
        if (distance < min) {
            // Too narrow: drop the category column, then the distance.
            category = -1;
            distance = width - this.distW;
            if (distance < min) {
                distance = -1;
            }
            coords = -1;
        }
        return new int[]{0, coords, distance, category};
    }

    private void paintRow(GuiGraphicsExtractor context, Font font, int row, int x, int y, int width, int height,
                          boolean selected, boolean hovered) {
        if (row >= this.cells.size()) {
            return;
        }
        Cell cell = this.cells.get(row);
        int[] cols = columns(width);
        int textY = y + (height - 8) / 2;
        int swatch = Math.min(8, height - 4);
        context.fill(x, y + (height - swatch) / 2, x + swatch, y + (height - swatch) / 2 + swatch, cell.color());
        int nameEnd = (cols[1] >= 0 ? cols[1] : cols[2] >= 0 ? cols[2] : width) - 10;
        context.text(font, me.m0dii.gui.theme.ThemeDraw.fit(font, cell.name(), nameEnd - swatch - 5), x + swatch + 5, textY,
                cell.textColor(), false);
        int muted = selected || hovered ? Theme.TEXT : Theme.TEXT_MUTED;
        if (cols[1] >= 0) {
            context.text(font, cell.coords(), x + cols[1], textY, muted, false);
        }
        if (cols[2] >= 0) {
            context.text(font, cell.distance(), x + cols[2] + this.distW - font.width(cell.distance()), textY, muted, false);
        }
        if (cols[3] >= 0) {
            context.text(font, me.m0dii.gui.theme.ThemeDraw.fit(font, cell.category(), width - cols[3]), x + cols[3], textY,
                    Theme.TEXT_DIM, false);
        }
    }

    private void togglePopup(Popup next) {
        this.popup = this.popup == next ? Popup.NONE : next;
        Button anchor = next == Popup.CATEGORY ? this.categoryButton : this.colorButton;
        this.popupX = anchor.getX();
        this.popupBottom = this.nameField.getY() - 3;
    }

    private void assignCategory(String category) {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint != null && WaypointHandler.setCategory(waypoint.id, category)) {
            this.status = "Moved to " + category + ".";
        }
        this.popup = Popup.NONE;
        refresh();
    }

    private void assignColor(Integer rgb) {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint != null && WaypointHandler.setColor(waypoint.id, rgb)) {
            this.status = rgb == null ? "Colour reset." : "Colour changed.";
        }
        this.popup = Popup.NONE;
        refresh();
    }

    private int[] popupBox() {
        if (this.popup == Popup.CATEGORY) {
            List<String> names = WaypointHandler.categories();
            int rows = Math.min(names.size(), 9);
            int h = rows * 14 + 6;
            int w = 130;
            return new int[]{this.popupX, this.popupBottom - h, w, h};
        }
        int h = 3 * 16 + 14 + 10;
        return new int[]{this.popupX, this.popupBottom - h, 4 * 16 + 8, h};
    }

    private void renderPopup(GuiGraphicsExtractor context, Font font, int mouseX, int mouseY) {
        int[] box = popupBox();
        context.nextStratum();
        me.m0dii.gui.theme.ThemeDraw.card(context, box[0], box[1], box[2], box[3]);
        if (this.popup == Popup.CATEGORY) {
            WaypointHandler.Waypoint waypoint = selected();
            String current = waypoint == null ? "" : WaypointHandler.categoryOf(waypoint);
            List<String> names = WaypointHandler.categories();
            for (int i = 0; i < Math.min(names.size(), 9); i++) {
                int ry = box[1] + 3 + i * 14;
                boolean over = mouseX >= box[0] && mouseX < box[0] + box[2] && mouseY >= ry && mouseY < ry + 14;
                if (names.get(i).equals(current)) {
                    context.fill(box[0] + 2, ry, box[0] + box[2] - 2, ry + 14, Theme.ACCENT_SOFT);
                } else if (over) {
                    context.fill(box[0] + 2, ry, box[0] + box[2] - 2, ry + 14, Theme.SURFACE_HOVER);
                }
                context.text(font, me.m0dii.gui.theme.ThemeDraw.fit(font, names.get(i), box[2] - 12), box[0] + 6, ry + 3,
                        names.get(i).equals(current) ? Theme.TEXT : Theme.TEXT_MUTED, false);
            }
        } else {
            for (int i = 0; i < PALETTE.length; i++) {
                int sx = box[0] + 4 + (i % 4) * 16;
                int sy = box[1] + 4 + (i / 4) * 16;
                boolean over = mouseX >= sx && mouseX < sx + 14 && mouseY >= sy && mouseY < sy + 14;
                context.fill(sx - 1, sy - 1, sx + 15, sy + 15, over ? Theme.TEXT : Theme.BORDER);
                context.fill(sx, sy, sx + 14, sy + 14, 0xFF000000 | PALETTE[i]);
            }
            int ry = box[1] + 4 + 3 * 16 + 1;
            boolean over = mouseX >= box[0] + 4 && mouseX < box[0] + box[2] - 4 && mouseY >= ry && mouseY < ry + 12;
            context.fill(box[0] + 4, ry, box[0] + box[2] - 4, ry + 12, over ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED);
            me.m0dii.gui.theme.ThemeDraw.textCentered(context, font, "Automatic", box[0] + 4, ry, box[2] - 8, 12, Theme.TEXT_MUTED);
        }
    }

    /** Returns true when the click was inside the popup (and used); a click elsewhere closes it. */
    private boolean popupClick(double mx, double my) {
        int[] box = popupBox();
        boolean inside = mx >= box[0] && mx < box[0] + box[2] && my >= box[1] && my < box[1] + box[3];
        if (!inside) {
            this.popup = Popup.NONE;
            return false;
        }
        if (this.popup == Popup.CATEGORY) {
            List<String> names = WaypointHandler.categories();
            int index = (int) ((my - box[1] - 3) / 14);
            if (index >= 0 && index < Math.min(names.size(), 9)) {
                assignCategory(names.get(index));
            }
            return true;
        }
        for (int i = 0; i < PALETTE.length; i++) {
            int sx = box[0] + 4 + (i % 4) * 16;
            int sy = box[1] + 4 + (i / 4) * 16;
            if (mx >= sx && mx < sx + 14 && my >= sy && my < sy + 14) {
                assignColor(PALETTE[i]);
                return true;
            }
        }
        int ry = box[1] + 4 + 3 * 16 + 1;
        if (my >= ry && my < ry + 12) {
            assignColor(null);
        }
        return true;
    }

    // ---- actions --------------------------------------------------------------------------------------------------

    private void addHere() {
        int before = WaypointHandler.getWaypoints().size();
        WaypointHandler.addWaypoint();
        refresh();
        List<WaypointHandler.Waypoint> all = WaypointHandler.getWaypoints();
        if (all.size() > before) {
            selectedWaypointId = all.get(all.size() - 1).id;
            if (selectedCategory != null) {
                // The new one is in General; keep it visible.
                selectedCategory = null;
            }
            refresh();
            this.status = "Added " + all.get(all.size() - 1).name + ".";
        }
    }

    private void renameWaypoint() {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint == null) {
            return;
        }
        WaypointHandler.renameWaypoint(waypoint.id, this.nameField.getValue());
        this.status = "Renamed.";
        this.filledFor = null;
        refresh();
    }

    private void cycleCategory() {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint == null || waypoint.death) {
            return;
        }
        this.status = "Moved to " + WaypointHandler.cycleCategory(waypoint) + ".";
        refresh();
    }

    private void track() {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint == null) {
            return;
        }
        WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
        boolean already = tracked != null && tracked.id.equals(waypoint.id);
        WaypointHandler.track(already ? "off" : waypoint.id);
        this.status = already ? "Stopped tracking." : "Tracking " + waypoint.name + ".";
        refresh();
    }

    private void teleport() {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint == null) {
            return;
        }
        WaypointHandler.teleportToWaypoint(waypoint.id);
        this.owner.onClose();
    }

    private void copyCoords() {
        WaypointHandler.Waypoint waypoint = selected();
        Minecraft mc = Minecraft.getInstance();
        if (waypoint == null) {
            return;
        }
        Notices.copy(String.format(Locale.ROOT, "%d %d %d",
                Math.round(waypoint.position.x), Math.round(waypoint.position.y), Math.round(waypoint.position.z)));
        this.status = "Coordinates copied.";
    }

    private void deleteWaypoint() {
        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint == null) {
            return;
        }
        // Deleting takes a second click on the same waypoint.
        if (!waypoint.id.equals(this.armedDelete)) {
            this.armedDelete = waypoint.id;
            this.status = "Click Delete again to remove " + waypoint.name + ".";
            return;
        }
        this.armedDelete = null;
        WaypointHandler.deleteWaypoint(waypoint.id);
        selectedWaypointId = null;
        this.status = "Deleted " + waypoint.name + ".";
        refresh();
    }

    private void newCategory() {
        String error = WaypointHandler.addCategory(this.categoryField.getValue());
        if (error != null) {
            this.status = error;
            return;
        }
        selectedCategory = this.categoryField.getValue().strip();
        this.status = "Added category " + selectedCategory + ".";
        this.categoryField.setValue("");
        refresh();
    }

    private void renameCategory() {
        if (selectedCategory == null) {
            this.status = "Pick a category on the left to rename.";
            return;
        }
        String name = this.categoryField.getValue().strip();
        String error = WaypointHandler.renameCategory(selectedCategory, name);
        if (error != null) {
            this.status = error;
            return;
        }
        ModuleStateStore.onSettingsChanged(WorldMapModule.INSTANCE);
        selectedCategory = name;
        this.status = "Renamed to " + name + ".";
        this.categoryField.setValue("");
        refresh();
    }

    private void deleteCategory() {
        if (selectedCategory == null || !WaypointHandler.isEditableCategory(selectedCategory)) {
            this.status = "Pick one of your own categories to delete.";
            return;
        }
        if (!selectedCategory.equals(this.armedCategoryDelete)) {
            this.armedCategoryDelete = selectedCategory;
            this.status = "Click Delete again: its waypoints move to General.";
            return;
        }
        WaypointHandler.deleteCategory(selectedCategory);
        ModuleStateStore.onSettingsChanged(WorldMapModule.INSTANCE);
        this.status = "Deleted category " + selectedCategory + ".";
        this.armedCategoryDelete = null;
        selectedCategory = null;
        refresh();
    }

    private void toggleCategoryVisible() {
        if (selectedCategory == null) {
            this.status = "Pick a category on the left first.";
            return;
        }
        boolean hidden = WaypointHandler.HIDDEN_CATEGORIES.contains(selectedCategory);
        WaypointHandler.setCategoryShown(selectedCategory, hidden);
        ModuleStateStore.onSettingsChanged(WorldMapModule.INSTANCE);
        this.status = (hidden ? "Showing " : "Hiding ") + selectedCategory + " on the maps and in the world.";
        refresh();
    }

    // ---- rendering and input --------------------------------------------------------------------------------------

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        if (this.age-- <= 0) {
            refresh();
        }
        int left = this.owner.contentLeft();
        int top = this.owner.contentTop();
        int leftW = leftWidth();
        int x = left + leftW + Theme.GAP_L;
        int stackTop = this.owner.contentBottom() - ROW * 3 + GAP;
        this.categoryList.setBounds(left, top, leftW, Math.max(30, stackTop - GAP - top));
        this.categoryList.extractRenderState(context, font, mouseX, mouseY);
        this.waypointList.setBounds(x, top + ROW + HEADER_H, this.owner.contentRight() - x,
                Math.max(30, this.actionsTop - top - ROW - HEADER_H - 2));
        this.waypointList.extractRenderState(context, font, mouseX, mouseY);
        int listW = this.owner.contentRight() - x;
        int[] cols = columns(listW - 20);
        int headY = top + ROW + 1;
        int headX = x + 8;
        context.text(font, "Name", headX + 13, headY, Theme.TEXT_DIM, false);
        if (cols[1] >= 0) {
            context.text(font, "Coordinates", headX + cols[1], headY, Theme.TEXT_DIM, false);
        }
        if (cols[2] >= 0) {
            context.text(font, "Distance", headX + cols[2] + this.distW - font.width("Distance"), headY, Theme.TEXT_DIM, false);
        }
        if (cols[3] >= 0) {
            context.text(font, "Category", headX + cols[3], headY, Theme.TEXT_DIM, false);
        }

        WaypointHandler.Waypoint waypoint = selected();
        if (waypoint != null && !waypoint.id.equals(this.filledFor)) {
            this.filledFor = waypoint.id;
            this.nameField.setValue(waypoint.name);
        }
        boolean has = waypoint != null;
        this.renameButton.active = has;
        this.nameField.active = has;
        this.categoryButton.active = has && !waypoint.death;
        this.categoryButton.setMessage(Component.literal(has ? "Category: " + WaypointHandler.categoryOf(waypoint) + " \u25be" : "Category"));
        this.colorButton.active = has;
        if (!has) {
            this.popup = Popup.NONE;
        }
        WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
        this.trackButton.active = has;
        this.trackButton.setMessage(Component.literal(has && tracked != null && tracked.id.equals(waypoint.id) ? "Untrack" : "Track"));
        this.teleportButton.active = has;
        this.copyButton.active = has;
        this.deleteButton.active = has;
        this.deleteButton.setMessage(Component.literal(has && waypoint.id.equals(this.armedDelete) ? "Confirm?" : "Delete"));

        boolean editable = selectedCategory != null && WaypointHandler.isEditableCategory(selectedCategory);
        this.categoryRename.active = editable;
        this.categoryDelete.active = editable;
        this.categoryDelete.setMessage(Component.literal(editable && selectedCategory.equals(this.armedCategoryDelete) ? "Confirm?" : "Delete"));
        this.categoryVisibility.active = selectedCategory != null;
        this.categoryVisibility.setMessage(Component.literal(selectedCategory != null
                && WaypointHandler.HIDDEN_CATEGORIES.contains(selectedCategory) ? "Show" : "Hide"));

        if (!this.status.isEmpty()) {
            context.text(font, me.m0dii.gui.theme.ThemeDraw.fit(font, this.status, this.owner.contentRight() - x), x,
                    this.actionsTop + 1, Theme.TEXT_MUTED, false);
        } else if (has) {
            Vec3 at = waypoint.position;
            String info = String.format(Locale.ROOT, "%s  ·  %d, %d, %d  ·  %s", waypoint.name, Math.round(at.x),
                    Math.round(at.y), Math.round(at.z), shortDimension(waypoint.dimension).replace("in ", ""));
            context.text(font, me.m0dii.gui.theme.ThemeDraw.fit(font, info, this.owner.contentRight() - x), x,
                    this.actionsTop + 1, Theme.TEXT_MUTED, false);
        }
        if (this.popup != Popup.NONE) {
            renderPopup(context, font, mouseX, mouseY);
        }
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (this.popup != Popup.NONE && popupClick(mouseX, mouseY)) {
            return true;
        }
        if (this.categoryList.handleMouseClick(mouseX, mouseY)) {
            if (this.categoryList.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.categoryList.selectedIndex();
            if (index >= 0 && index < this.categoryNames.size()) {
                selectedCategory = this.categoryNames.get(index);
                this.armedCategoryDelete = null;
                refresh();
            }
            return true;
        }
        if (this.waypointList.handleMouseClick(mouseX, mouseY)) {
            if (this.waypointList.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.waypointList.selectedIndex();
            if (index >= 0 && index < this.shown.size()) {
                selectedWaypointId = this.shown.get(index).id;
                this.filledFor = null;
                this.armedDelete = null;
                this.status = "";
            }
            return true;
        }
        return false;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.categoryList.handleMouseScroll(mouseX, mouseY, verticalAmount)
                || this.waypointList.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }
}
