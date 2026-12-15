package me.m0dii.modules.map;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import lombok.Setter;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.Module;
import me.m0dii.modules.NumericSetting;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** The minimap HUD widget. Position, size and style come from the HUD canvas, everything else from here. */
@Getter
@Setter
public class MinimapModule extends Module implements PersistentSettings, NumericSetting.Provider {
    public static final MinimapModule INSTANCE = new MinimapModule();

    private static final double[] ZOOM_LEVELS = {0.5, 1.0, 2.0, 4.0, 8.0};

    public enum CaveMode {
        AUTO, OFF, ON
    }

    /** Which direction letters are written on the rim. */
    public enum Compass {
        ALL, NORTH, OFF
    }

    private int zoom = 2;
    private MapShape shape = MapShape.CIRCLE;
    private boolean rotate = true;
    private Compass compass = Compass.ALL;
    private boolean mobHeads = false;
    private int iconSize = 8;
    private CaveMode caveMode = CaveMode.AUTO;
    private boolean waypoints = true;
    private boolean players = true;
    private boolean hostiles = true;
    private boolean passives = true;
    private boolean items = false;
    private int entityHeightRange = 24;
    private boolean chunkGrid = false;
    private boolean slimeChunks = false;
    private boolean showCoordinates = true;
    private boolean showDirection = true;
    private boolean showBiome = true;
    private boolean showLight = false;
    private boolean showTime = false;

    private MinimapModule() {
        super("minimap", "Minimap", false);
    }

    @Override
    protected void onUserEnabled() {
        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.place(
                me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_MINIMAP, me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultMinimapCanvas);
    }

    @Override
    public void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "minimap"),
                (ctx, tick) -> me.m0dii.layout.ClientViewport.wholeWindow(ctx, () -> me.m0dii.modules.hudcanvas.HudDim.run(
                        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_MINIMAP,
                        me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultMinimapCanvas, () -> onHudRender(ctx, tick))));

        registerZoomKey(KeybindCatalog.MINIMAP_ZOOM_IN, 1);
        registerZoomKey(KeybindCatalog.MINIMAP_ZOOM_OUT, -1);
        // Registered last: the module browser shows the last key of a module.
        registerPressedKeybind(KeybindCatalog.MINIMAP_TOGGLE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.MINIMAP_TOGGLE.defaultKey(), client -> toggleEnabled());
    }

    private void registerZoomKey(KeybindCatalog.KeybindSpec spec, int step) {
        registerPressedKeybind(spec.translationKey(), InputConstants.Type.KEYBOARD, spec.defaultKey(), client -> {
            if (isEnabled() && client.gui.screen() == null) {
                setZoom(zoom + step);
                me.m0dii.modules.state.ModuleStateStore.onModuleToggled(this);
                if (client.player != null) {
                    client.player.sendOverlayMessage(Component.literal("Minimap zoom " + zoomLabel()));
                }
            }
        });
    }

    private void onHudRender(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        // The world map covers it, and the canvas editor draws its own copy that follows the mouse.
        if (!isEnabled() || client.player == null || client.gui.screen() instanceof WorldMapScreen
                || client.gui.screen() instanceof me.m0dii.modules.macros.gui.MacroWorkbenchScreen workbench
                && workbench.isCanvasOpen()) {
            return;
        }
        HudCanvasDataHandler.HudCanvasElement canvas = HudCanvasDataHandler.getMutableElement(
                HudCanvasDataHandler.ELEMENT_MINIMAP, MacroWorkbenchExternalProxies::defaultMinimapCanvas);
        if (!canvas.visible || !canvas.placed) {
            return;
        }
        int screenWidth = client.getWindow().getGuiScaledWidth();
        int screenHeight = client.getWindow().getGuiScaledHeight();
        int width = Math.min(canvas.width, screenWidth);
        int height = Math.min(canvas.height, screenHeight);
        int x = switch (canvas.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> canvas.x;
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER -> (screenWidth - width) / 2 + canvas.x;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> screenWidth - width - canvas.x;
        };
        int y = switch (canvas.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> canvas.y;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT -> (screenHeight - height) / 2 + canvas.y;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenHeight - height - canvas.y;
        };
        MinimapRenderer.render(context, Math.clamp(x, 0, screenWidth - width), Math.clamp(y, 0, screenHeight - height),
                width, height, canvas, tickCounter.getGameTimeDeltaPartialTick(true));
    }

    /** Whether to record and show the cave level, given where the player is. */
    boolean useCaveMode(boolean underground) {
        return switch (caveMode) {
            case AUTO -> underground;
            case OFF -> false;
            case ON -> true;
        };
    }

    public double pixelsPerBlock() {
        return ZOOM_LEVELS[zoom];
    }

    boolean shows(MapEntities.Kind kind) {
        return switch (kind) {
            case PLAYER -> players;
            case HOSTILE -> hostiles;
            case PASSIVE -> passives;
            case ITEM -> items;
        };
    }

    /** Whether mob head icons are in use, so that models need to be looked at. */
    boolean wantsMobHeads() {
        return isEnabled() && mobHeads;
    }

    public void setZoom(int value) {
        zoom = Math.clamp(value, 0, ZOOM_LEVELS.length - 1);
    }

    private String zoomLabel() {
        double value = pixelsPerBlock();
        return (value < 1 ? "0.5" : Integer.toString((int) value)) + "x";
    }

    /** One line of the settings list and what selecting it does. */
    private record Row(String label, Runnable action) {
    }

    private static final int ZOOM_ROW = 0;
    private static final int ICON_SIZE_ROW = 10;
    private static final int HEIGHT_ROW = 11;

    private List<Row> rows() {
        String radar = MapPermissions.entities() ? "" : " (needs server opt-in)";
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Zoom level: " + (zoom + 1), () -> setZoom((zoom + 1) % ZOOM_LEVELS.length)));
        rows.add(new Row("Shape: " + shape.getLabel(), () -> shape = next(shape)));
        rows.add(new Row("Rotate with view: " + onOff(rotate), () -> rotate = !rotate));
        rows.add(new Row("Compass letters: " + switch (compass) {
            case ALL -> "All";
            case NORTH -> "North only";
            case OFF -> "None";
        }, () -> compass = next(compass)));
        rows.add(new Row("Cave mode: " + caveMode + (MapPermissions.caves() ? "" : " (needs server opt-in)"),
                () -> caveMode = next(caveMode)));
        rows.add(new Row("Waypoints: " + onOff(waypoints), () -> waypoints = !waypoints));
        rows.add(new Row("Show players: " + onOff(players) + radar, () -> players = !players));
        rows.add(new Row("Show hostile mobs: " + onOff(hostiles) + radar, () -> hostiles = !hostiles));
        rows.add(new Row("Show other mobs: " + onOff(passives) + radar, () -> passives = !passives));
        rows.add(new Row("Icons: " + (mobHeads ? "Mob heads and items" : "Dots"), () -> mobHeads = !mobHeads));
        rows.add(new Row("Icon size: " + iconSize, () -> iconSize = iconSize >= 16 ? 6 : iconSize + 2));
        rows.add(new Row("Mob height range: " + entityHeightRange,
                () -> entityHeightRange = entityHeightRange >= 128 ? 8 : entityHeightRange + 8));
        rows.add(new Row("Show dropped items: " + onOff(items) + radar, () -> items = !items));
        rows.add(new Row("Chunk grid: " + onOff(chunkGrid), () -> chunkGrid = !chunkGrid));
        rows.add(new Row("Slime chunks (singleplayer): " + onOff(slimeChunks), () -> slimeChunks = !slimeChunks));
        rows.add(new Row("Coordinates: " + onOff(showCoordinates), () -> showCoordinates = !showCoordinates));
        rows.add(new Row("Direction and chunk: " + onOff(showDirection), () -> showDirection = !showDirection));
        rows.add(new Row("Biome: " + onOff(showBiome), () -> showBiome = !showBiome));
        rows.add(new Row("Light level: " + onOff(showLight), () -> showLight = !showLight));
        rows.add(new Row("World time: " + onOff(showTime), () -> showTime = !showTime));
        rows.add(new Row("Move and resize (HUD canvas)", () -> getClient().gui.setScreen(
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(getClient().gui.screen(),
                        me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.CANVAS))));
        return rows;
    }

    private static <E extends Enum<E>> E next(E value) {
        E[] values = value.getDeclaringClass().getEnumConstants();
        return values[(value.ordinal() + 1) % values.length];
    }

    private static String onOff(boolean value) {
        return value ? "ON" : "OFF";
    }

    @Override
    public List<String> getSettingsDisplay() {
        return rows().stream().map(Row::label).toList();
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        List<Row> rows = rows();
        if (settingIndex >= 0 && settingIndex < rows.size()) {
            rows.get(settingIndex).action().run();
        }
    }

    @Override
    public List<NumericSetting> numericSettings() {
        return List.of(
                NumericSetting.of(ZOOM_ROW, "Zoom level", 1, ZOOM_LEVELS.length, 1, 0,
                        () -> zoom + 1, value -> setZoom((int) value - 1)),
                NumericSetting.of(ICON_SIZE_ROW, "Icon size", 6, 16, 1, 0,
                        () -> iconSize, value -> iconSize = (int) value),
                NumericSetting.of(HEIGHT_ROW, "Mob height range", 8, 128, 8, 0,
                        () -> entityHeightRange, value -> entityHeightRange = (int) value));
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("zoom", zoom);
        json.addProperty("shape", shape.name());
        json.addProperty("rotate", rotate);
        json.addProperty("compass", compass.name());
        json.addProperty("mobHeads", mobHeads);
        json.addProperty("iconSize", iconSize);
        json.addProperty("caveMode", caveMode.name());
        json.addProperty("waypoints", waypoints);
        json.addProperty("players", players);
        json.addProperty("hostiles", hostiles);
        json.addProperty("passives", passives);
        json.addProperty("items", items);
        json.addProperty("entityHeightRange", entityHeightRange);
        json.addProperty("chunkGrid", chunkGrid);
        json.addProperty("slimeChunks", slimeChunks);
        json.addProperty("showCoordinates", showCoordinates);
        json.addProperty("showDirection", showDirection);
        json.addProperty("showBiome", showBiome);
        json.addProperty("showLight", showLight);
        json.addProperty("showTime", showTime);
        return json;
    }

    private static <E extends Enum<E>> E readEnum(JsonObject json, String key, E fallback) {
        try {
            return Enum.valueOf(fallback.getDeclaringClass(),
                    PersistentSettings.readString(json, key, fallback.name()));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    @Override
    public void loadSettings(JsonObject json) {
        setZoom(PersistentSettings.readInt(json, "zoom", zoom, 0, ZOOM_LEVELS.length - 1));
        shape = readEnum(json, "shape", shape);
        rotate = PersistentSettings.readBoolean(json, "rotate", rotate);
        compass = readEnum(json, "compass", compass);
        mobHeads = PersistentSettings.readBoolean(json, "mobHeads", mobHeads);
        iconSize = PersistentSettings.readInt(json, "iconSize", iconSize, 6, 16);
        caveMode = readEnum(json, "caveMode", caveMode);
        waypoints = PersistentSettings.readBoolean(json, "waypoints", waypoints);
        players = PersistentSettings.readBoolean(json, "players", players);
        hostiles = PersistentSettings.readBoolean(json, "hostiles", hostiles);
        passives = PersistentSettings.readBoolean(json, "passives", passives);
        items = PersistentSettings.readBoolean(json, "items", items);
        entityHeightRange = PersistentSettings.readInt(json, "entityHeightRange", entityHeightRange, 8, 128);
        chunkGrid = PersistentSettings.readBoolean(json, "chunkGrid", chunkGrid);
        slimeChunks = PersistentSettings.readBoolean(json, "slimeChunks", slimeChunks);
        showCoordinates = PersistentSettings.readBoolean(json, "showCoordinates", showCoordinates);
        showDirection = PersistentSettings.readBoolean(json, "showDirection", showDirection);
        showBiome = PersistentSettings.readBoolean(json, "showBiome", showBiome);
        showLight = PersistentSettings.readBoolean(json, "showLight", showLight);
        showTime = PersistentSettings.readBoolean(json, "showTime", showTime);
    }
}
