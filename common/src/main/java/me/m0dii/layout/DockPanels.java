package me.m0dii.layout;

import me.m0dii.gui.theme.Theme;
import me.m0dii.modules.Module;
import me.m0dii.modules.clickgui.ModuleCategory;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.commandhistory.CommandHistoryManager;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab;
import me.m0dii.modules.messagehistory.MessageHistoryManager;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** The dock's built-in pages. */
public final class DockPanels {
    private DockPanels() {
    }

    public static List<DockPanel> all() {
        List<DockPanel> panels = new java.util.ArrayList<>();
        if (ModConfig.dockSideModules != 0) {
            panels.add(new Modules());
        }
        if (ModConfig.dockSideNearby != 0) {
            panels.add(new Nearby());
        }
        for (DockData.Page page : DockData.pages()) {
            panels.add(new CustomDockPanel(page));
        }
        if (ModConfig.dockSideCommands != 0) {
            panels.add(new Commands());
        }
        if (ModConfig.dockSideMessages != 0) {
            panels.add(new Messages());
        }
        if (ModConfig.dockSideWaypoints != 0) {
            panels.add(new Waypoints());
        }
        panels.add(new Layout());
        return panels;
    }

    /** Which dock a panel belongs in: {@link ClientDock.Side#LEFT} or {@link ClientDock.Side#RIGHT}. */
    static ClientDock.Side sideOf(DockPanel panel) {
        int side = switch (panel.id()) {
            case "modules" -> ModConfig.dockSideModules;
            case "nearby" -> ModConfig.dockSideNearby;
            case "commands" -> ModConfig.dockSideCommands;
            case "messages" -> ModConfig.dockSideMessages;
            case "waypoints" -> ModConfig.dockSideWaypoints;
            case "layout" -> ModConfig.dockSideLayout;
            default -> {
                for (DockData.Page page : DockData.pages()) {
                    if (page.id.equals(panel.id())) {
                        yield page.left ? 2 : 1;
                    }
                }
                yield 1;
            }
        };
        return side == 2 ? ClientDock.Side.LEFT : ClientDock.Side.RIGHT;
    }

    /** Every module grouped by category, each with a switch. */
    private static final class Modules extends DockPanel {
        @Override
        public String id() {
            return "modules";
        }

        @Override
        public String icon() {
            return "sliders";
        }

        @Override
        public String title() {
            return "Modules";
        }

        @Override
        public Tab fullPage() {
            return Tab.CONFIGURATION;
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            for (ModuleCategory category : ModuleRegistry.getCategories()) {
                rows.add(Row.header(category.getName()));
                for (Module module : category.getModules()) {
                    rows.add(Row.toggle(module.getDisplayName(), module.isEnabled(), module::toggleEnabled));
                }
            }
            return rows;
        }
    }

    /** Entities around you, grouped by kind and sorted by distance; a click copies their coordinates. */
    private static final class Nearby extends DockPanel {
        @Override
        public String id() {
            return "nearby";
        }

        @Override
        public String icon() {
            return "radar";
        }

        @Override
        public String title() {
            return "Nearby";
        }

        @Override
        public Tab fullPage() {
            return Tab.ENTITY_RADAR;
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            rows.add(Row.toggle("Radar overlay", EntityRadarModule.INSTANCE.isEnabled(), EntityRadarModule.INSTANCE::toggleEnabled));
            var player = Minecraft.getInstance().player;
            if (player == null) {
                return rows;
            }
            List<Entity> entities = EntityRadarModule.INSTANCE.getEntities();
            for (EntityRadarModule.Category category : EntityRadarModule.Category.values()) {
                List<Entity> inCategory = entities.stream().filter(e -> EntityRadarModule.categoryOf(e) == category).toList();
                if (inCategory.isEmpty()) {
                    continue;
                }
                rows.add(Row.header(category.label + " (" + inCategory.size() + ")"));
                for (Entity entity : inCategory) {
                    int color = switch (category) {
                        case HOSTILE -> Theme.DANGER;
                        case NEUTRAL -> Theme.WARNING;
                        case PASSIVE -> Theme.SUCCESS;
                        default -> 0;
                    };
                    String coords = String.format(java.util.Locale.ROOT, "%d %d %d", (int) entity.getX(), (int) entity.getY(), (int) entity.getZ());
                    rows.add(Row.text(entity.getName().getString(), (int) entity.distanceTo(player) + "m", color,
                            chat -> Minecraft.getInstance().keyboardHandler.setClipboard(coords)));
                }
            }
            return rows;
        }
    }

    /** Recently sent commands; a click puts one into the chat box when chat is open. */
    private static final class Commands extends DockPanel {
        @Override
        public String id() {
            return "commands";
        }

        @Override
        public String icon() {
            return "slash";
        }

        @Override
        public String title() {
            return "Commands";
        }

        @Override
        public Tab fullPage() {
            return Tab.COMMAND_HISTORY;
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            rows.add(Row.header("Recent - click to reuse"));
            for (String command : CommandHistoryManager.getHistory()) {
                String shown = command.startsWith("/") ? command : "/" + command;
                rows.add(Row.text(shown, "", 0, chat -> {
                    if (chat.isOpen()) {
                        chat.accept(shown);
                    } else {
                        Minecraft.getInstance().keyboardHandler.setClipboard(shown);
                    }
                }));
            }
            return rows;
        }
    }

    /** Recently received chat messages; a click copies one. */
    private static final class Messages extends DockPanel {
        @Override
        public String id() {
            return "messages";
        }

        @Override
        public String icon() {
            return "chat";
        }

        @Override
        public String title() {
            return "Messages";
        }

        @Override
        public Tab fullPage() {
            return Tab.MESSAGE_HISTORY;
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            rows.add(Row.header("Recent - click to copy"));
            for (String message : MessageHistoryManager.getHistory()) {
                rows.add(Row.text(message, "", 0, chat -> Minecraft.getInstance().keyboardHandler.setClipboard(message)));
            }
            return rows;
        }
    }

    /** Waypoints of this world with their distance; a click starts tracking one. */
    private static final class Waypoints extends DockPanel {
        @Override
        public String id() {
            return "waypoints";
        }

        @Override
        public String icon() {
            return "pin";
        }

        @Override
        public String title() {
            return "Waypoints";
        }

        @Override
        public Tab fullPage() {
            return Tab.WAYPOINTS;
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            var player = Minecraft.getInstance().player;
            WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
            rows.add(Row.header("Click to track, click again to stop"));
            for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
                String distance = "";
                Vec3 at = waypoint.position;
                if (player != null && at != null) {
                    distance = (int) player.position().distanceTo(at) + "m";
                }
                boolean isTracked = tracked != null && tracked.id != null && tracked.id.equals(waypoint.id);
                rows.add(Row.text(waypoint.name, isTracked ? "tracking" : distance,
                        isTracked ? Theme.SUCCESS : 0,
                        chat -> WaypointHandler.track(isTracked ? "off" : waypoint.id)));
            }
            return rows;
        }
    }

    /** The layout itself: margins around the game view and an off switch. */
    private static final class Layout extends DockPanel {
        @Override
        public String id() {
            return "layout";
        }

        @Override
        public String icon() {
            return "canvas";
        }

        @Override
        public String title() {
            return "Layout";
        }

        @Override
        public Tab fullPage() {
            return Tab.CANVAS;
        }

        private static Row margin(String label, IntSupplier get, IntConsumer set, int max) {
            return Row.step(label, String.valueOf(get.getAsInt()),
                    () -> {
                        ModConfig.updateAndSave(() -> set.accept(Math.max(0, get.getAsInt() - 10)));
                        ClientDock.relayout();
                    },
                    () -> {
                        ModConfig.updateAndSave(() -> set.accept(Math.min(max, get.getAsInt() + 10)));
                        ClientDock.relayout();
                    });
        }

        /** A page's dock: steps through off (when allowed), right and left. */
        private static Row sideRow(String label, IntSupplier get, IntConsumer set, boolean canHide) {
            int[] order = canHide ? new int[]{0, 1, 2} : new int[]{1, 2};
            String[] names = {"Off", "Right", "Left"};
            Runnable plus = () -> cycle(get, set, order, 1);
            Runnable minus = () -> cycle(get, set, order, order.length - 1);
            return Row.step(label, names[get.getAsInt()], minus, plus);
        }

        private static void cycle(IntSupplier get, IntConsumer set, int[] order, int by) {
            int at = 0;
            for (int i = 0; i < order.length; i++) {
                if (order[i] == get.getAsInt()) {
                    at = i;
                }
            }
            int next = order[(at + by) % order.length];
            ModConfig.updateAndSave(() -> set.accept(next));
            ClientDock.reload();
        }

        @Override
        protected List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            rows.add(Row.header("Game view"));
            rows.add(Row.toggle("Client layout", ModConfig.viewportEnabled,
                    () -> ModConfig.updateAndSave(() -> ModConfig.viewportEnabled = !ModConfig.viewportEnabled)));
            rows.add(Row.step("Font size %", String.valueOf(ModConfig.dockFontPercent),
                    () -> ModConfig.updateAndSave(() -> ModConfig.dockFontPercent = Math.max(75, ModConfig.dockFontPercent - 25)),
                    () -> ModConfig.updateAndSave(() -> ModConfig.dockFontPercent = Math.min(200, ModConfig.dockFontPercent + 25))));
            rows.add(Row.header("Pages"));
            rows.add(sideRow("Modules", () -> ModConfig.dockSideModules, v -> ModConfig.dockSideModules = v, true));
            rows.add(sideRow("Nearby", () -> ModConfig.dockSideNearby, v -> ModConfig.dockSideNearby = v, true));
            rows.add(sideRow("Commands", () -> ModConfig.dockSideCommands, v -> ModConfig.dockSideCommands = v, true));
            rows.add(sideRow("Messages", () -> ModConfig.dockSideMessages, v -> ModConfig.dockSideMessages = v, true));
            rows.add(sideRow("Waypoints", () -> ModConfig.dockSideWaypoints, v -> ModConfig.dockSideWaypoints = v, true));
            rows.add(sideRow("Layout", () -> ModConfig.dockSideLayout, v -> ModConfig.dockSideLayout = v, false));
            for (DockData.Page page : DockData.pages()) {
                rows.add(sideRow(page.name, () -> page.left ? 2 : 1, v -> {
                    page.left = v == 2;
                    DockData.save();
                }, false));
            }
            rows.add(Row.header("Margins (GUI px)"));
            rows.add(margin("Left", () -> ModConfig.viewportMarginLeft, v -> ModConfig.viewportMarginLeft = v, 400));
            rows.add(margin("Top", () -> ModConfig.viewportMarginTop, v -> ModConfig.viewportMarginTop = v, 200));
            rows.add(margin("Right", () -> ModConfig.viewportMarginRight, v -> ModConfig.viewportMarginRight = v, 400));
            rows.add(margin("Bottom", () -> ModConfig.viewportMarginBottom, v -> ModConfig.viewportMarginBottom = v, 200));
            return rows;
        }
    }
}
