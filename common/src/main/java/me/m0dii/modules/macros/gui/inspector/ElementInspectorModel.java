package me.m0dii.modules.macros.gui.inspector;

import me.m0dii.modules.chat.SecondaryChatSettings;
import me.m0dii.modules.macros.gui.MacroWorkbenchActionSuggestions;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import me.m0dii.modules.macros.hud.MacroInventoryWidgetSupport;
import me.m0dii.modules.macros.hud.StatusFormat;
import me.m0dii.modules.macros.MacroPlaceholderCatalog;
import me.m0dii.modules.map.MapShape;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.pickup.PickupFeedSettings;
import me.m0dii.modules.state.ModuleStateStore;

import java.util.*;
import java.util.function.*;

import static me.m0dii.modules.macros.gui.inspector.InspectorRow.*;

/** Which controls an element of the HUD canvas has, in tabs. */
public final class ElementInspectorModel {

    /** Elements drawn by another module, shown on the canvas to move and style them. */
    public enum External {
        NONE, SECONDARY_CHAT, NBT_INSPECTOR, MACRO_KEYBINDS, PICKUP_NOTIFIER, MINIMAP
    }

    /** What the model needs from the canvas screen. */
    public interface Host {
        External external(HudElement element);

        /** Changes the anchor without moving the element on screen. */
        void reanchor(HudElement element, MacroHudDataHandler.Anchor anchor);

        /** Keeps the element on screen after its size or position changed. */
        void keepOnScreen(HudElement element);

        boolean moduleActive(HudElement element);

        void enableModule(HudElement element);
    }

    public record Tab(String name, List<InspectorRow> rows) {
    }

    private ElementInspectorModel() {
    }

    public static String title(HudElement element, External external) {
        return switch (external) {
            case SECONDARY_CHAT -> "Secondary Chat";
            case NBT_INSPECTOR -> "NBT Inspector";
            case MACRO_KEYBINDS -> "Macro Keybinds";
            case PICKUP_NOTIFIER -> "Pick-up Notifier";
            case MINIMAP -> "Minimap";
            case NONE -> typeName(element.type);
        };
    }

    public static String typeName(MacroHudDataHandler.ElementType type) {
        return switch (type) {
            case BUTTON -> "Button";
            case TEXT -> "Text";
            case MACRO_KEYBINDS -> "Macro List";
            case ICON -> "Icon";
            case BAR -> "Bar";
            case VALUE -> "Value";
            case LIST -> "List";
            case INVENTORY -> "Inventory";
            case SHAPE -> "Shape";
            case STATE_BADGE -> "State Badge";
            case REDSTONE_TIMELINE -> "Redstone Timeline";
            case STATUS -> "Status";
        };
    }

    public static List<Tab> tabs(HudElement element, Host host) {
        External external = host.external(element);
        List<Tab> tabs = new ArrayList<>();
        List<InspectorRow> content = external == External.NONE
                ? content(element, host) : externalContent(element, external, host);
        tabs.add(new Tab("Content", content));
        tabs.add(new Tab("Style", style(element, external)));
        tabs.add(new Tab("Layout", layout(element, external, host)));
        return tabs;
    }

    // ---- content ------------------------------------------------------------------------------------------------

    private static List<InspectorRow> content(HudElement e, Host host) {
        List<InspectorRow> rows = new ArrayList<>();
        switch (e.type) {
            case BUTTON -> {
                boolean script = e.buttonExecutionMode != MacroHudDataHandler.ButtonExecutionMode.COMMAND;
                rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
                rows.add(new Heading("When clicked"));
                rows.add(choice("exec", "Run as", List.of("Command", "Groovy", "Kotlin", "JavaScript"),
                        MacroHudDataHandler.ButtonExecutionMode.values(), () -> e.buttonExecutionMode,
                        v -> e.buttonExecutionMode = v));
                rows.add(new Text("action", script ? "Script" : "Commands, one per line",
                        () -> e.buttonAction, v -> e.buttonAction = v, 7, script, null));
                if (script) {
                    rows.add(toggle("async", "Run in background", () -> e.runScriptsAsync, v -> e.runScriptsAsync = v));
                } else {
                    rows.add(new Hint("/cmd runs a command, msg: shows a message, say: chats, copy: copies. "
                            + "{placeholders} are filled in."));
                }
            }
            case TEXT -> {
                rows.add(new Text("text", "Text", () -> e.text, v -> e.text = v, 8, false, null));
                rows.add(new Hint("Use {placeholders} such as {player.name} or {client.fps}, and & colour codes."));
            }
            case MACRO_KEYBINDS -> {
                rows.add(text("title", "Title", () -> e.text, v -> e.text = v));
                rows.add(new Hint("Lists every macro that has a key, below the title."));
            }
            case ICON -> icon(rows, e);
            case BAR -> {
                rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
                rows.add(source(e, "Value from"));
                rows.add(choice("maxSource", "Maximum from",
                        Arrays.stream(MacroPlaceholderCatalog.BAR_MAX_SOURCE_PRESETS)
                                .map(v -> v.isBlank() ? "Fixed number" : v).toList(),
                        MacroPlaceholderCatalog.BAR_MAX_SOURCE_PRESETS, () -> nullToEmpty(e.sourceTokenMax),
                        v -> e.sourceTokenMax = v));
                rows.add(new Heading("Range"));
                rows.add(number("min", "Minimum", () -> e.minValue, v -> e.minValue = v, -1_000_000, 1_000_000, 1, 1));
                rows.add(number("max", "Maximum", () -> e.maxValue,
                        v -> e.maxValue = Math.max(v, e.minValue + 1), -1_000_000, 1_000_000, 1, 1));
                rows.add(new Heading("Look"));
                rows.add(toggle("segmented", "Segmented", () -> e.segmented, v -> e.segmented = v));
                if (e.segmented) {
                    rows.add(integer("segments", "Segments", () -> e.segments, v -> e.segments = v, 1, 120));
                }
                rows.add(color("colorStart", "Fill colour", () -> e.colorStart, v -> e.colorStart = v));
                rows.add(color("colorEnd", "End colour", () -> e.colorEnd, v -> e.colorEnd = v));
            }
            case VALUE -> {
                rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
                rows.add(source(e, "Value from"));
                rows.add(text("prefix", "Text before", () -> e.prefix, v -> e.prefix = v));
                rows.add(text("suffix", "Text after", () -> e.suffix, v -> e.suffix = v));
                rows.add(new Heading("Warnings"));
                rows.add(number("warn", "Warn below", () -> e.warnThreshold, v -> e.warnThreshold = v,
                        -1_000_000, 1_000_000, 1, 1));
                rows.add(color("warnColor", "Warn colour", () -> e.colorWarn, v -> e.colorWarn = v));
                rows.add(number("crit", "Critical below", () -> e.critThreshold, v -> e.critThreshold = v,
                        -1_000_000, 1_000_000, 1, 1));
                rows.add(color("critColor", "Critical colour", () -> e.colorCrit, v -> e.colorCrit = v));
            }
            case LIST -> {
                rows.add(text("label", "Title", () -> e.label, v -> e.label = v));
                rows.add(source(e, "Entries from"));
                rows.add(integer("maxLines", "Most lines", () -> e.maxLines, v -> e.maxLines = v, 1, 200));
                rows.add(integer("scroll", "Skip first", () -> e.listScroll, v -> e.listScroll = v, 0, 500));
            }
            case INVENTORY -> {
                rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
                rows.add(choice("mode", "Shows", Arrays.stream(MacroHudDataHandler.InventoryDisplayMode.values())
                                .map(MacroInventoryWidgetSupport::modeLabel).toList(),
                        MacroHudDataHandler.InventoryDisplayMode.values(), () -> e.inventoryDisplayMode == null
                                ? MacroHudDataHandler.InventoryDisplayMode.HOTBAR : e.inventoryDisplayMode, v -> {
                            if (v != e.inventoryDisplayMode) {
                                e.inventoryDisplayMode = v;
                                MacroInventoryWidgetSupport.applyDefaultSize(e);
                                host.keepOnScreen(e);
                            }
                        }));
                rows.add(choice("slots", "Slot style", Arrays.stream(MacroHudDataHandler.InventorySlotStyle.values())
                                .map(MacroInventoryWidgetSupport::slotStyleLabel).toList(),
                        MacroHudDataHandler.InventorySlotStyle.values(), () -> e.inventorySlotStyle == null
                                ? MacroHudDataHandler.InventorySlotStyle.DEFAULT : e.inventorySlotStyle, v -> {
                            if (v != e.inventorySlotStyle) {
                                e.inventorySlotStyle = v;
                                MacroInventoryWidgetSupport.applyDefaultSize(e);
                                host.keepOnScreen(e);
                            }
                        }));
                rows.add(toggle("count", "Item counts", () -> e.inventoryShowCount == null || e.inventoryShowCount,
                        v -> e.inventoryShowCount = v));
            }
            case SHAPE -> {
                rows.add(choice("shape", "Shape", pretty(MacroPlaceholderCatalog.SHAPE_TYPE_PRESETS),
                        MacroPlaceholderCatalog.SHAPE_TYPE_PRESETS, () -> e.shapeType, v -> e.shapeType = v));
                rows.add(toggle("filled", "Filled", () -> e.shapeFilled, v -> e.shapeFilled = v));
                rows.add(slider("radius", "Corner radius", () -> e.shapeRadius,
                        v -> e.shapeRadius = (int) v, 0, 64, 1, 0, ""));
                rows.add(slider("thickness", "Line width", () -> e.shapeThickness,
                        v -> e.shapeThickness = (int) v, 1, 24, 1, 0, ""));
                rows.add(new Hint("The shape uses the text colour from the Style tab."));
            }
            case STATE_BADGE -> {
                rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
                rows.add(source(e, "State from"));
                rows.add(toggle("showValue", "Show raw value", () -> e.stateShowValue, v -> e.stateShowValue = v));
                rows.add(new Heading("On"));
                rows.add(text("onText", "Text", () -> e.stateOnText, v -> e.stateOnText = v));
                rows.add(color("onColor", "Colour", () -> e.colorStart, v -> e.colorStart = v));
                rows.add(text("trueValues", "Values meaning on (comma separated)",
                        () -> e.stateTrueValues, v -> e.stateTrueValues = v));
                rows.add(new Heading("Off"));
                rows.add(text("offText", "Text", () -> e.stateOffText, v -> e.stateOffText = v));
                rows.add(color("offColor", "Colour", () -> e.colorEnd, v -> e.colorEnd = v));
                rows.add(text("falseValues", "Values meaning off (comma separated)",
                        () -> e.stateFalseValues, v -> e.stateFalseValues = v));
            }
            case REDSTONE_TIMELINE -> {
                rows.add(integer("rows", "Tracks", () -> e.maxLines, v -> e.maxLines = v, 1, 24));
                rows.add(slider("window", "Time shown", () -> e.timelineWindowTicks,
                        v -> e.timelineWindowTicks = (int) v, 20, 1200, 10, 0, " ticks"));
                rows.add(toggle("labels", "Track names", () -> e.timelineShowLabels, v -> e.timelineShowLabels = v));
                rows.add(color("signal", "Signal colour", () -> e.colorStart, v -> e.colorStart = v));
                rows.add(new Hint("Shows the busiest tracks of /rstimeline."));
            }
            case STATUS -> status(rows, e, host);
        }
        return rows;
    }

    private static void icon(List<InspectorRow> rows, HudElement e) {
        rows.add(text("label", "Label", () -> e.label, v -> e.label = v));
        rows.add(choice("kind", "Kind", pretty(MacroPlaceholderCatalog.ICON_KIND_PRESETS),
                MacroPlaceholderCatalog.ICON_KIND_PRESETS, () -> e.iconKind, v -> {
                    if (!v.equalsIgnoreCase(e.iconKind)) {
                        e.iconKind = v;
                        if ("entity_model".equalsIgnoreCase(v) && (nullToEmpty(e.iconId).isBlank()
                                || "minecraft:stone".equalsIgnoreCase(e.iconId))) {
                            e.iconId = "minecraft:player";
                        }
                    }
                }));
        rows.add(new Text("iconId", "Id (type to search)", () -> e.iconId, v -> {
            e.iconId = v;
            e.sourceToken = "";
        }, 1, false, typed -> MacroWorkbenchActionSuggestions.forAction(e, typed)));
        if ("entity_model".equalsIgnoreCase(e.iconKind)) {
            rows.add(new Heading("Model"));
            rows.add(slider("zoom", "Zoom", () -> e.modelZoom, v -> e.modelZoom = (float) v, 0.2, 2.5, 0.05, 2, "x"));
            rows.add(slider("yaw", "Turn", () -> e.modelYaw, v -> e.modelYaw = (float) v, -180, 180, 5, 0, "°"));
            rows.add(slider("pitch", "Tilt", () -> e.modelPitch, v -> e.modelPitch = (float) v, -90, 90, 5, 0, "°"));
            rows.add(integer("offsetX", "Move right", () -> e.modelOffsetX, v -> e.modelOffsetX = v, -200, 200));
            rows.add(integer("offsetY", "Move down", () -> e.modelOffsetY, v -> e.modelOffsetY = v, -200, 200));
            rows.add(toggle("autoFit", "Fit to box", () -> e.modelAutoFit, v -> e.modelAutoFit = v));
            rows.add(toggle("followLook", "Follow where you look", () -> e.modelFollowLook,
                    v -> e.modelFollowLook = v));
        } else {
            rows.add(new Heading("Overlays"));
            rows.add(toggle("iconCount", "Item count", () -> e.iconShowCount, v -> e.iconShowCount = v));
            rows.add(toggle("durability", "Durability", () -> e.iconShowDurability, v -> e.iconShowDurability = v));
            rows.add(toggle("cooldown", "Cooldown", () -> e.iconShowCooldown, v -> e.iconShowCooldown = v));
        }
    }

    private static void status(List<InspectorRow> rows, HudElement e, Host host) {
        StatusFormat.Kind[] kinds = StatusFormat.Kind.values();
        StatusFormat.TextMode[] modes = StatusFormat.TextMode.values();
        rows.add(choice("statusKind", "Shows", Arrays.stream(kinds).map(k -> k.label).toList(), kinds,
                () -> StatusFormat.Kind.parse(e.statusKind), v -> {
                    if (v != StatusFormat.Kind.parse(e.statusKind)) {
                        e.statusKind = v.name();
                        applyStatusSize(e);
                        host.keepOnScreen(e);
                    }
                }));
        rows.add(choice("statusMode", "Text", Arrays.stream(modes).map(m -> m.label).toList(), modes,
                () -> StatusFormat.TextMode.parse(e.statusTextMode), v -> e.statusTextMode = v.name()));
        rows.add(toggle("horizontal", "Side by side", () -> e.statusHorizontal, v -> {
            if (v != e.statusHorizontal) {
                e.statusHorizontal = v;
                applyStatusSize(e);
                host.keepOnScreen(e);
            }
        }));
        rows.add(new Heading("Warnings"));
        rows.add(slider("warnPercent", "Warn below", () -> e.statusWarnPercent,
                v -> e.statusWarnPercent = (int) v, 1, 100, 1, 0, "%"));
        rows.add(color("warnColor", "Warn colour", () -> e.colorWarn, v -> e.colorWarn = v));
        rows.add(new Hint(switch (StatusFormat.Kind.parse(e.statusKind)) {
            case ARMOR -> "Armor pieces with durability; low pieces blink.";
            case HELD -> "Main hand and off hand items.";
            case EFFECTS -> "Active effects with timers; hidden when there are none.";
            case ALERT -> "Only appears when gear is below the warn level.";
        }));
    }

    /** Resizes a status widget to fit its kind and orientation (it can still be resized on the canvas). */
    private static void applyStatusSize(HudElement e) {
        switch (StatusFormat.Kind.parse(e.statusKind)) {
            case ARMOR -> {
                e.width = e.statusHorizontal ? 96 : 110;
                e.height = e.statusHorizontal ? 32 : 76;
            }
            case HELD -> {
                e.width = e.statusHorizontal ? 52 : 110;
                e.height = e.statusHorizontal ? 32 : 40;
            }
            case EFFECTS -> {
                e.width = e.statusHorizontal ? 112 : 150;
                e.height = e.statusHorizontal ? 32 : 40;
            }
            case ALERT -> {
                e.width = 150;
                e.height = 32;
            }
        }
    }

    private static List<InspectorRow> externalContent(HudElement e, External external, Host host) {
        List<InspectorRow> rows = new ArrayList<>();
        if (!host.moduleActive(e)) {
            rows.add(new Hint("This element is switched off, so it is not shown in game."));
            rows.add(new Action("enable", "Switch it on", () -> host.enableModule(e)));
        }
        switch (external) {
            case MINIMAP -> minimap(rows);
            case SECONDARY_CHAT -> secondaryChat(rows);
            case PICKUP_NOTIFIER -> pickup(rows);
            case NBT_INSPECTOR -> rows.add(new Hint("Shows the NBT of what you look at. Change its look on the "
                    + "Style tab, what it shows in the module browser."));
            case MACRO_KEYBINDS -> rows.add(new Hint("Lists your macro keys. Change its look on the Style tab, "
                    + "the macros on the Macros tab."));
            case NONE -> {
                // not external
            }
        }
        return rows;
    }

    private static void minimap(List<InspectorRow> rows) {
        MinimapModule map = MinimapModule.INSTANCE;
        Consumer<Runnable> change = update -> {
            update.run();
            ModuleStateStore.onSettingsChanged(map);
        };
        rows.add(new Heading("Map"));
        rows.add(choice("mapShape", "Shape", Arrays.stream(MapShape.values()).map(MapShape::getLabel).toList(),
                MapShape.values(), map::getShape, v -> change.accept(() -> map.setShape(v))));
        rows.add(choice("mapZoom", "Zoom", List.of("0.5x", "1x", "2x", "4x", "8x"), new Integer[]{0, 1, 2, 3, 4},
                map::getZoom, v -> change.accept(() -> map.setZoom(v))));
        rows.add(toggle("mapRotate", "Rotate with view", map::isRotate, v -> change.accept(() -> map.setRotate(v))));
        rows.add(choice("mapCompass", "Directions", List.of("All", "North", "None"), MinimapModule.Compass.values(),
                map::getCompass, v -> change.accept(() -> map.setCompass(v))));
        rows.add(choice("mapCave", "Cave mode", List.of("Auto", "Off", "On"), MinimapModule.CaveMode.values(),
                map::getCaveMode, v -> change.accept(() -> map.setCaveMode(v))));
        rows.add(toggle("mapChunks", "Chunk grid", map::isChunkGrid, v -> change.accept(() -> map.setChunkGrid(v))));
        rows.add(toggle("mapSlime", "Slime chunks", map::isSlimeChunks,
                v -> change.accept(() -> map.setSlimeChunks(v))));
        rows.add(new Heading("Markers"));
        rows.add(toggle("mapWaypoints", "Waypoints", map::isWaypoints,
                v -> change.accept(() -> map.setWaypoints(v))));
        rows.add(choice("mapIcons", "Icons", List.of("Dots", "Heads"), new Boolean[]{false, true},
                map::isMobHeads, v -> change.accept(() -> map.setMobHeads(v))));
        rows.add(slider("mapIconSize", "Icon size", map::getIconSize,
                v -> change.accept(() -> map.setIconSize((int) v)), 6, 16, 1, 0, ""));
        rows.add(toggle("mapPlayers", "Players", map::isPlayers, v -> change.accept(() -> map.setPlayers(v))));
        rows.add(toggle("mapHostiles", "Hostile mobs", map::isHostiles,
                v -> change.accept(() -> map.setHostiles(v))));
        rows.add(toggle("mapPassives", "Other mobs", map::isPassives,
                v -> change.accept(() -> map.setPassives(v))));
        rows.add(toggle("mapItems", "Dropped items", map::isItems, v -> change.accept(() -> map.setItems(v))));
        rows.add(slider("mapHeight", "Height range", map::getEntityHeightRange,
                v -> change.accept(() -> map.setEntityHeightRange((int) v)), 8, 128, 8, 0, ""));
        rows.add(new Heading("Text below the map"));
        rows.add(toggle("mapCoords", "Coordinates", map::isShowCoordinates,
                v -> change.accept(() -> map.setShowCoordinates(v))));
        rows.add(toggle("mapDirection", "Direction and chunk", map::isShowDirection,
                v -> change.accept(() -> map.setShowDirection(v))));
        rows.add(toggle("mapBiome", "Biome", map::isShowBiome, v -> change.accept(() -> map.setShowBiome(v))));
        rows.add(toggle("mapLight", "Light level", map::isShowLight,
                v -> change.accept(() -> map.setShowLight(v))));
        rows.add(toggle("mapTime", "World time", map::isShowTime, v -> change.accept(() -> map.setShowTime(v))));
    }

    private static void secondaryChat(List<InspectorRow> rows) {
        Supplier<SecondaryChatSettings.Data> data = SecondaryChatSettings::get;
        Consumer<Runnable> change = SecondaryChatSettings::updateAndSave;
        rows.add(new Heading("Messages"));
        rows.add(choice("chatMode", "Matching", List.of("Copy", "Move"),
                new SecondaryChatSettings.InterceptMode[]{SecondaryChatSettings.InterceptMode.COPY,
                        SecondaryChatSettings.InterceptMode.MOVE},
                () -> data.get().interceptMode, v -> change.accept(() -> data.get().interceptMode = v)));
        rows.add(new Text("chatRegex", "Patterns for incoming messages (one regex per line)",
                () -> String.join("\n", data.get().regexList == null ? List.of() : data.get().regexList),
                v -> change.accept(() -> data.get().regexList = new ArrayList<>(v.lines()
                        .filter(line -> !line.isBlank()).toList())), 5, false, null));
        rows.add(text("chatOutgoing", "Pattern for outgoing messages",
                () -> data.get().outgoingRegex, v -> change.accept(() -> data.get().outgoingRegex = v)));
        rows.add(integer("chatLines", "Kept lines", () -> data.get().maxLines,
                v -> change.accept(() -> data.get().maxLines = v), 10, 500, 10));
        rows.add(new Heading("Visibility"));
        rows.add(toggle("chatGui", "Show while a screen is open", () -> data.get().showWhileGuiOpen,
                v -> change.accept(() -> data.get().showWhileGuiOpen = v)));
        rows.add(toggle("chatFade", "Fade out", () -> data.get().fadeEnabled,
                v -> change.accept(() -> data.get().fadeEnabled = v)));
        if (data.get().fadeEnabled) {
            rows.add(slider("chatFadeTime", "Fade after", () -> data.get().fadeDurationMs / 1000.0,
                    v -> change.accept(() -> data.get().fadeDurationMs = (int) (v * 1000)), 1, 120, 1, 0, " s"));
            rows.add(slider("chatMinAlpha", "Faded opacity", () -> Math.round(data.get().minAlpha * 100 / 255.0),
                    v -> change.accept(() -> data.get().minAlpha = (int) Math.round(v * 255 / 100)),
                    0, 100, 1, 0, "%"));
            rows.add(toggle("chatHover", "Full opacity on hover", () -> data.get().resetTransparencyWhenHovered,
                    v -> change.accept(() -> data.get().resetTransparencyWhenHovered = v)));
        }
        rows.add(toggle("chatOpaque", "Full opacity while chat is open", () -> data.get().noTransparencyWhenChatOpen,
                v -> change.accept(() -> data.get().noTransparencyWhenChatOpen = v)));
    }

    private static void pickup(List<InspectorRow> rows) {
        Consumer<Runnable> change = PickupFeedSettings::updateAndSave;
        rows.add(slider("pickupDuration", "Shown for", () -> PickupFeedSettings.get().durationMs / 1000.0,
                v -> change.accept(() -> PickupFeedSettings.get().durationMs = (int) Math.round(v * 1000)),
                1, 15, 0.25, 2, " s"));
        rows.add(integer("pickupLines", "Most entries", () -> PickupFeedSettings.get().maxLines,
                v -> change.accept(() -> PickupFeedSettings.get().maxLines = v), 1, 40));
        rows.add(slider("pickupIcon", "Icon size", () -> PickupFeedSettings.get().iconScale,
                v -> change.accept(() -> PickupFeedSettings.get().iconScale = (float) v), 0.5, 2.5, 0.05, 2, "x"));
        rows.add(choice("pickupStyle", "Style", List.of("Classic", "Card", "Compact", "Minimal"),
                PickupFeedSettings.Style.values(), () -> PickupFeedSettings.get().style,
                v -> change.accept(() -> PickupFeedSettings.get().style = v)));
        rows.add(choice("pickupAnimation", "Animation", List.of("Slide", "Fade", "None"),
                PickupFeedSettings.Animation.values(), () -> PickupFeedSettings.get().animation,
                v -> change.accept(() -> PickupFeedSettings.get().animation = v)));
        rows.add(toggle("pickupName", "Show names", () -> PickupFeedSettings.get().showName,
                v -> change.accept(() -> PickupFeedSettings.get().showName = v)));
        rows.add(toggle("pickupTotal", "Show inventory total", () -> PickupFeedSettings.get().showTotal,
                v -> change.accept(() -> PickupFeedSettings.get().showTotal = v)));
        rows.add(choice("pickupDirection", "New entries go", List.of("Up", "Down"),
                new PickupFeedSettings.Direction[]{PickupFeedSettings.Direction.UP, PickupFeedSettings.Direction.DOWN},
                () -> PickupFeedSettings.get().direction,
                v -> change.accept(() -> PickupFeedSettings.get().direction = v)));
    }

    // ---- style and layout ---------------------------------------------------------------------------------------

    private static List<InspectorRow> style(HudElement e, External external) {
        boolean own = external == External.NONE;
        List<InspectorRow> rows = new ArrayList<>();
        rows.add(new Heading("Text"));
        rows.add(color("textColor", "Colour", () -> e.textColor, v -> e.textColor = v));
        double minScale = external == External.SECONDARY_CHAT ? 0.1 : 0.5;
        rows.add(slider("fontScale", "Size", () -> e.fontScale, v -> e.fontScale = (float) v,
                minScale, 4.0, 0.05, 2, "x"));
        rows.add(integer("lineHeight", "Line height", () -> e.lineHeight, v -> e.lineHeight = v,
                external == External.SECONDARY_CHAT ? 1 : 6, external == External.SECONDARY_CHAT ? 30 : 24));

        rows.add(new Heading("Background"));
        rows.add(toggle("background", "Draw background", () -> e.drawBackground, v -> e.drawBackground = v));
        if (e.drawBackground) {
            // Canvas elements of other modules keep their opacity in the colour only.
            IntSupplier current = () -> own
                    ? (Math.clamp(e.backgroundAlpha, 0, 255) << 24) | (e.backgroundColor & 0xFFFFFF)
                    : e.backgroundColor;
            IntConsumer apply = argb -> {
                e.backgroundColor = argb;
                e.backgroundAlpha = argb >>> 24;
                e.backgroundOpaque = false;
            };
            rows.add(color("backgroundColor", "Colour", current,
                    argb -> {
                        if (argb != current.getAsInt()) {
                            apply.accept(argb);
                        }
                    }));
            rows.add(slider("backgroundOpacity", "Opacity", () -> Math.round((current.getAsInt() >>> 24) * 100 / 255.0),
                    v -> {
                        if (v != Math.round((current.getAsInt() >>> 24) * 100 / 255.0)) {
                            apply.accept(((int) Math.round(v * 255 / 100) << 24) | (current.getAsInt() & 0xFFFFFF));
                        }
                    }, 0, 100, 1, 0, "%"));
        }

        rows.add(new Heading("Border"));
        rows.add(toggle("border", "Draw border", () -> e.drawBorder, v -> e.drawBorder = v));
        if (e.drawBorder) {
            if (own) {
                rows.add(choice("borderSides", "Sides", List.of("All", "Left", "Right", "Top", "Bottom"),
                        MacroHudDataHandler.BorderMode.values(),
                        () -> e.borderMode == null ? MacroHudDataHandler.BorderMode.FULL : e.borderMode,
                        v -> e.borderMode = v));
            }
            rows.add(color("borderColor", "Colour", () -> e.borderColor, v -> e.borderColor = v));
        }
        return rows;
    }

    private static List<InspectorRow> layout(HudElement e, External external, Host host) {
        List<InspectorRow> rows = new ArrayList<>();
        rows.add(new Heading("Position"));
        rows.add(new Anchor("anchor", "Stick to", () -> e.anchor, v -> {
            if (v != e.anchor) {
                host.reanchor(e, v);
            }
        }));
        rows.add(integer("x", "X offset", () -> e.x, v -> {
            e.x = v;
            host.keepOnScreen(e);
        }, -10_000, 10_000));
        rows.add(integer("y", "Y offset", () -> e.y, v -> {
            e.y = v;
            host.keepOnScreen(e);
        }, -10_000, 10_000));
        rows.add(integer("width", "Width", () -> e.width, v -> {
            e.width = v;
            host.keepOnScreen(e);
        }, 8, 4000));
        rows.add(integer("height", "Height", () -> e.height, v -> {
            e.height = v;
            host.keepOnScreen(e);
        }, 8, 4000));
        rows.add(new Hint("You can also drag the element, or its corner, while this panel is open."));

        rows.add(new Heading("Content alignment"));
        rows.add(choice("alignX", "Horizontal", List.of("Left", "Center", "Right"),
                MacroHudDataHandler.HorizontalAlign.values(), () -> e.horizontalAlign, v -> e.horizontalAlign = v));
        rows.add(choice("alignY", "Vertical", List.of("Top", "Middle", "Bottom"),
                MacroHudDataHandler.VerticalAlign.values(), () -> e.verticalAlign, v -> e.verticalAlign = v));

        rows.add(new Heading("Visibility"));
        rows.add(toggle("visible", "Visible", () -> e.visible, v -> e.visible = v));
        if (external == External.NONE) {
            rows.add(choice("visibility", "Show when",
                    List.of("Always", "Chat open", "Inventory", "Any container", "Chest", "Screen type"),
                    MacroHudDataHandler.VisibilityMode.values(), () -> e.visibilityMode, v -> e.visibilityMode = v));
            if (e.visibilityMode == MacroHudDataHandler.VisibilityMode.SCREEN) {
                rows.add(text("screenType", "Screen class name contains",
                        () -> e.visibilityScreenType, v -> e.visibilityScreenType = v));
            }
        }
        rows.add(integer("layer", "Layer (draw order)", () -> e.zIndex, v -> e.zIndex = v, -9999, 9999));
        return rows;
    }

    // ---- row helpers --------------------------------------------------------------------------------------------

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static List<String> pretty(String[] ids) {
        return Arrays.stream(ids).map(id -> {
            String words = id.replace('_', ' ');
            return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
        }).toList();
    }

    private static Text source(HudElement e, String label) {
        return new Text("source", label + " (type to search)", () -> e.sourceToken, v -> e.sourceToken = v, 1, false,
                typed -> MacroWorkbenchActionSuggestions.forAction(e, typed));
    }

    private static Text text(String id, String label, Supplier<String> get, Consumer<String> set) {
        return new Text(id, label, () -> nullToEmpty(get.get()), set, 1, false, null);
    }

    private static Toggle toggle(String id, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return new Toggle(id, label, get, set);
    }

    private static Color color(String id, String label, IntSupplier get, IntConsumer set) {
        return new Color(id, label, get, set);
    }

    private static InspectorRow.Number number(String id, String label, DoubleSupplier get, DoubleConsumer set,
                                              double min, double max, double step, int decimals) {
        return new InspectorRow.Number(id, label, get, set, min, max, step, decimals, "", false);
    }

    private static InspectorRow.Number integer(String id, String label, IntSupplier get, IntConsumer set,
                                               int min, int max) {
        return integer(id, label, get, set, min, max, 1);
    }

    private static InspectorRow.Number integer(String id, String label, IntSupplier get, IntConsumer set,
                                               int min, int max, int step) {
        return new InspectorRow.Number(id, label, get::getAsInt, v -> set.accept((int) v), min, max, step, 0, "",
                false);
    }

    private static InspectorRow.Number slider(String id, String label, DoubleSupplier get, DoubleConsumer set,
                                              double min, double max, double step, int decimals, String suffix) {
        return new InspectorRow.Number(id, label, get, set, min, max, step, decimals, suffix, true);
    }

    private static <T> Choice choice(String id, String label, List<String> options, T[] values, Supplier<T> get,
                                     Consumer<T> set) {
        List<T> list = Arrays.asList(values);
        return new Choice(id, label, options, () -> Math.max(0, list.indexOf(get.get())), index -> {
            if (index >= 0 && index < list.size()) {
                set.accept(list.get(index));
            }
        });
    }
}
