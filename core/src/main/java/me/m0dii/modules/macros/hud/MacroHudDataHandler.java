package me.m0dii.modules.macros.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.m0dii.ModInfo;
import me.m0dii.modules.macros.MacroPlaceholderCatalog;
import me.m0dii.utils.ConfigFileSafety;
import me.m0dii.platform.Platform;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class MacroHudDataHandler {

    private static final Path CONFIG_FILE = Platform.configDir().resolve("m0-dev-tools-macro-hud.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static HudConfig config = defaults();

    private MacroHudDataHandler() {
    }

    public enum ElementType {
        BUTTON,
        TEXT,
        MACRO_KEYBINDS,
        ICON,
        BAR,
        VALUE,
        LIST,
        INVENTORY,
        SHAPE,
        STATE_BADGE,
        REDSTONE_TIMELINE,
        STATUS,
        RADIAL_GAUGE,
        SPARKLINE,
        CROSSHAIR,
        COMPASS,
        GROUP_BOX,
        IMAGE
    }

    public enum VisibilityMode {
        ALWAYS,
        CHAT,
        INVENTORY,
        CONTAINER,
        CHEST,
        SCREEN
    }

    /** How the screen class name is compared with the text of the Screen type visibility rule. */
    public enum ScreenMatch {
        CONTAINS,
        NOT_CONTAINS,
        EQUALS,
        NOT_EQUALS,
        STARTS_WITH,
        NOT_STARTS_WITH
    }

    /** How bars, gauges and graphs pick their colour between the start and end colour. */
    public enum ColorMode {
        /** Only the start colour. */
        SOLID,
        /** The colour changes along the bar, ring or line. */
        ALONG,
        /** The whole fill takes the colour for the current value: start when empty, end when full. */
        BY_VALUE
    }

    public enum AnimType {
        NONE,
        BLINK,
        PULSE,
        BOUNCE,
        SHAKE,
        SLIDE_LEFT,
        SLIDE_RIGHT,
        SLIDE_UP,
        SLIDE_DOWN
    }

    public enum AnimTrigger {
        /** Loops all the time. */
        ALWAYS,
        /** Plays while the animation condition holds. */
        WHEN,
        /** Plays once each time the element appears. */
        ON_SHOW
    }

    public enum ButtonExecutionMode {
        COMMAND,
        GROOVY_SCRIPT,
        KOTLIN_SCRIPT,
        JAVASCRIPT_SCRIPT
    }

    public enum BorderMode {
        FULL,
        LEFT,
        RIGHT,
        TOP,
        BOTTOM
    }

    /** How an element's box is drawn. FLAT keeps the colour/border settings; the others mimic vanilla widgets. */
    public enum ElementStyle {
        FLAT,
        ROUNDED,
        VANILLA_PANEL,
        VANILLA_INSET,
        VANILLA_BUTTON,
        VANILLA_TOOLTIP
    }

    public enum ShapeGradient {
        NONE,
        VERTICAL,
        HORIZONTAL
    }

    public enum HorizontalAlign {
        LEFT,
        CENTER,
        RIGHT
    }

    public enum VerticalAlign {
        TOP,
        CENTER,
        BOTTOM
    }

    public enum InventoryDisplayMode {
        HOTBAR,
        INVENTORY,
        ARMOR,
        ARMOR_ONLY,
        OFFHAND
    }

    public enum InventorySlotStyle {
        DEFAULT,
        MINECRAFT,
        HOTBAR
    }

    public enum Anchor {
        TOP_LEFT,
        TOP_CENTER,
        TOP_RIGHT,
        MIDDLE_LEFT,
        MIDDLE_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_CENTER,
        BOTTOM_RIGHT,
        MIDDLE_CENTER,
        // Legacy center anchor kept for old saved configs.
        CENTER
    }

    public static final class HudElement {
        public String id = shortId();
        public ElementType type = ElementType.BUTTON;
        public String label = "Button";
        public String text = "Text";
        public String macroId = "";
        // Optional direct action for button elements (e.g. "/say hi", "msg:hello", "cmd:/spawn").
        public String buttonAction = "";
        public ButtonExecutionMode buttonExecutionMode = ButtonExecutionMode.COMMAND;
        public boolean runScriptsAsync = true;
        // Position offsets relative to the selected anchor.
        public int x = 20;
        public int y = 60;
        public Anchor anchor = Anchor.TOP_LEFT;
        public int width = 110;
        public int height = 20;
        public int lineHeight = 9;
        public float fontScale = 1.0f;
        public int zIndex = 0;
        public int backgroundColor = 0xAA101010;
        public int backgroundAlpha = 0xAA;
        public int borderColor = 0xFFFFFFFF;
        public int textColor = 0xFFFFFFFF;
        public boolean drawBackground = true;
        public boolean backgroundOpaque = false;
        public boolean drawBorder = true;
        public BorderMode borderMode = BorderMode.FULL;
        public ElementStyle style = ElementStyle.FLAT;
        /** Space between the element's box and its frame, on every side. */
        public int margin = 0;
        /** Space between the frame and the text, used when the element has a box. */
        public int paddingX = 4;
        public int paddingY = 2;
        public int cornerRadius = 3;
        public HorizontalAlign horizontalAlign = HorizontalAlign.CENTER;
        public VerticalAlign verticalAlign = VerticalAlign.CENTER;
        public VisibilityMode visibilityMode = VisibilityMode.ALWAYS;
        public String visibilityScreenType = "";
        /** Extra rule, e.g. {client.fps} < 30 && {hand.id} contains pickaxe. Empty means always. */
        public String visibilityCondition = "";
        /** Id of the GROUP_BOX this element belongs to; x and y are then relative to that group. */
        public String parentId = "";
        public ScreenMatch visibilityScreenMatch = ScreenMatch.CONTAINS;
        public boolean visible = true;
        /** How visible the element is, in percent; it is shown fully while a screen in undimMask is open. */
        public int opacity = 100;
        /** Bits of {@link me.m0dii.modules.hudcanvas.HudDim}: chat (1), inventory and containers (2), any screen (4). */
        public int undimMask = 0;

        // Shared data source/config for advanced widget types.
        public String sourceToken = "";
        public String sourceTokenMax = "";
        public String prefix = "";
        public String suffix = "";
        public double minValue = 0.0;
        public double maxValue = 100.0;

        // BAR / VALUE coloring and thresholds.
        public int colorStart = 0xFF44FF44;
        public ColorMode colorMode = ColorMode.ALONG;
        /** Optional third colour halfway between the start and end colour. */
        public boolean useColorMid = false;
        public int colorMid = 0xFFFFFF44;
        public int colorEnd = 0xFFFF4444;
        public int colorWarn = 0xFFFFFF44;
        public int colorCrit = 0xFFFF4444;
        public double warnThreshold = 50.0;
        public double critThreshold = 20.0;
        public boolean segmented = false;
        public int segments = 10;

        // LIST behavior.
        public int maxLines = 6;
        public int listScroll = 0;

        // INVENTORY behavior.
        public InventoryDisplayMode inventoryDisplayMode = InventoryDisplayMode.HOTBAR;
        public Boolean inventoryShowCount = true;
        public InventorySlotStyle inventorySlotStyle = InventorySlotStyle.DEFAULT;

        // ICON behavior.
        public String iconKind = MacroPlaceholderCatalog.DEFAULT_ICON_KIND; // item|block|entity_model
        public String iconId = MacroPlaceholderCatalog.DEFAULT_ICON_ID;
        public boolean iconShowCount = true;
        public boolean iconShowDurability = true;
        public boolean iconShowCooldown = true;
        public float modelZoom = 0.85f;
        public float modelYaw = 0.0f;
        public float modelPitch = 0.0f;
        public int modelOffsetX = 0;
        public int modelOffsetY = 0;
        public boolean modelAutoFit = true;
        public boolean modelFollowLook = true;

        // SHAPE behavior.
        public String shapeType = MacroPlaceholderCatalog.DEFAULT_SHAPE_TYPE; // rect|rounded_rect|circle|line|triangle|cross|diamond
        public boolean shapeFilled = true;
        public int shapeRadius = 6;
        public int shapeThickness = 2;
        public int shapeRotation = 0;
        public int shapePoints = 5;
        public ShapeGradient shapeGradient = ShapeGradient.NONE;
        public int shapeFillEnd = 0xFF3A6BD0;

        // STATE badge behavior.
        public String stateOnText = "ON";
        public String stateOffText = "OFF";
        public String stateTrueValues = "true,on,yes,1,enabled,active";
        public String stateFalseValues = "false,off,no,0,disabled,idle";
        public boolean stateShowValue = true;

        // REDSTONE_TIMELINE behavior (rows use maxLines).
        public int timelineWindowTicks = 100;
        public boolean timelineShowLabels = true;

        // STATUS behavior: armor / held / effects / alert (see StatusFormat).
        public String statusKind = "ARMOR";
        public String statusTextMode = "PERCENT";
        public boolean statusHorizontal = false;
        public int statusWarnPercent = 15;

        // RADIAL_GAUGE: ring width is shapeThickness; angles are degrees clockwise from straight up.
        public int gaugeStart = 225;
        public int gaugeSweep = 270;
        public int trackColor = 0x44FFFFFF;

        // SPARKLINE: line width is shapeThickness, line colour is colorStart.
        // COMPASS: the strip shows compassRange degrees around where you face; colorStart marks the centre.
        // MACRO_KEYBINDS: the line format uses {name} {id} {key} {delay} {pending} {commands}.
        public String mkFormat = "{name} - [{key}] {pending}";
        public String mkSort = "created";
        /** When a macro has several runs waiting: "stacked" lists each run under it, "inline" only counts them. */
        public String mkRunsStyle = "stacked";
        public boolean mkShowTitle = true;
        public boolean mkHideUnbound = true;
        public int mkKeyColor = 0xFFFFD866;
        public int mkPendingColor = 0xFFFFAA00;

        public int compassRange = 180;
        public boolean compassShowDegrees = true;
        public String graphStyle = "line";
        public int graphSamples = 60;
        public int graphIntervalTicks = 10;
        public boolean graphAutoScale = true;
        public boolean graphFilled = true;
        public boolean graphShowValue = true;

        // CROSSHAIR: line width is shapeThickness, size is the smaller of width and height.
        public String crosshairStyle = "plus";
        public int crosshairGap = 3;
        public int crosshairColor = 0xFFFFFFFF;
        public int crosshairTargetColor = 0xFFFF5555;
        public boolean crosshairOutline = true;
        // Per target styles: "same" falls back to the next more general one, "none" hides the crosshair.
        public String crosshairBlockStyle = "same";
        public String crosshairMatchStyle = "same";
        public String crosshairEntityStyle = "same";
        public String crosshairHostileStyle = "same";
        public String crosshairPlayerStyle = "same";
        public String crosshairBlockList = "chest,barrel,shulker_box,furnace,crafting_table,anvil,enchanting_table";
        /** Transparent means the normal colour. */
        public int crosshairBlockColor = 0x00FFFFFF;
        /** Editor only: which target the preview pretends to look at. */
        public String crosshairPreview = "none";

        // Animation
        public AnimType animType = AnimType.NONE;
        public AnimTrigger animTrigger = AnimTrigger.ALWAYS;
        public String animCondition = "";
        public int animPeriodMs = 1000;
        public int animAmount = 6;

        // Text options
        public boolean textShadow = true;
        public boolean textOutline = false;
        public int textOutlineColor = 0xFF000000;
        public boolean textUppercase = false;

        // IMAGE: a texture id such as minecraft:textures/item/diamond.png, or file:name.png from the images folder
        public String imageSource = "";
        public boolean imageFlipX = false;
        public boolean imageFlipY = false;

        // GROUP_BOX
        public String groupKind = "box";
        public int groupHeaderColor = 0xFF2A303B;
    }

    public static final class HudConfig {
        public boolean enabled = true;
        public String activePresetId = "default";
        public Map<String, List<HudElement>> presetElements = new LinkedHashMap<>();
        public List<HudElement> elements = new ArrayList<>();
        /** Saved looks, by name. Only the style fields of these elements are used. */
        public Map<String, HudElement> templates = new LinkedHashMap<>();
    }

    public static void load() {
        if (!Files.exists(CONFIG_FILE)) {
            config = defaults();
            save();
            return;
        }

        try {
            HudConfig loaded = GSON.fromJson(Files.readString(CONFIG_FILE), HudConfig.class);
            config = sanitize(loaded == null ? defaults() : loaded);
        } catch (Exception e) {
            ModInfo.LOGGER.error("Failed to load macro HUD config: {}", e.getMessage());
            ConfigFileSafety.backupUnreadable(CONFIG_FILE, e);
            config = defaults();
        }
    }

    public static void save() {
        try {
            ConfigFileSafety.writeAtomically(CONFIG_FILE, GSON.toJson(sanitize(config)));
        } catch (IOException e) {
            ModInfo.LOGGER.error("Failed to save macro HUD config: {}", e.getMessage());
        }
    }

    public static @NotNull HudConfig getConfigCopy() {
        return deepCopy(sanitize(config));
    }

    public static String getActivePresetId() {
        return sanitize(config).activePresetId;
    }

    public static List<String> listPresetIds() {
        HudConfig cleaned = sanitize(config);
        return new ArrayList<>(cleaned.presetElements.keySet());
    }

    public static void setActivePresetId(String presetId) {
        HudConfig cleaned = sanitize(config);
        String id = sanitizePresetId(presetId, cleaned.activePresetId);
        if (!cleaned.presetElements.containsKey(id)) {
            return;
        }
        cleaned.activePresetId = id;
        cleaned.elements = deepCopyElements(cleaned.presetElements.get(id));
        config = cleaned;
        save();
    }

    public static void createPreset(String presetId, boolean copyActive) {
        HudConfig cleaned = sanitize(config);
        String id = sanitizePresetId(presetId, "preset_" + (cleaned.presetElements.size() + 1));
        if (cleaned.presetElements.containsKey(id)) {
            return;
        }
        List<HudElement> seed = copyActive
                ? deepCopyElements(cleaned.presetElements.getOrDefault(cleaned.activePresetId, List.of()))
                : new ArrayList<>();
        cleaned.presetElements.put(id, seed);
        cleaned.activePresetId = id;
        cleaned.elements = deepCopyElements(seed);
        config = cleaned;
        save();
    }

    public static void renamePreset(String fromId, String toId) {
        HudConfig cleaned = sanitize(config);
        if (cleaned.presetElements.isEmpty()) {
            return;
        }
        String from = sanitizePresetId(fromId, cleaned.activePresetId);
        if (!cleaned.presetElements.containsKey(from)) {
            return;
        }
        String target = sanitizePresetId(toId, from);
        if (from.equals(target) || cleaned.presetElements.containsKey(target)) {
            return;
        }
        Map<String, List<HudElement>> renamed = new LinkedHashMap<>();
        for (Map.Entry<String, List<HudElement>> e : cleaned.presetElements.entrySet()) {
            if (e.getKey().equals(from)) {
                renamed.put(target, deepCopyElements(e.getValue()));
            } else {
                renamed.put(e.getKey(), deepCopyElements(e.getValue()));
            }
        }
        cleaned.presetElements = renamed;
        if (cleaned.activePresetId.equals(from)) {
            cleaned.activePresetId = target;
        }
        cleaned.elements = deepCopyElements(cleaned.presetElements.get(cleaned.activePresetId));
        config = cleaned;
        save();
    }

    public static void deletePreset(String presetId) {
        HudConfig cleaned = sanitize(config);
        if (cleaned.presetElements.size() <= 1) {
            return;
        }
        String id = sanitizePresetId(presetId, cleaned.activePresetId);
        cleaned.presetElements.remove(id);
        if (!cleaned.presetElements.containsKey(cleaned.activePresetId)) {
            cleaned.activePresetId = cleaned.presetElements.keySet().stream().findFirst().orElse("default");
        }
        cleaned.elements = deepCopyElements(cleaned.presetElements.getOrDefault(cleaned.activePresetId, List.of()));
        config = cleaned;
        save();
    }

    public static void setConfig(@NotNull HudConfig next) {
        config = sanitize(next);
        save();
    }

    public static @NotNull HudElement copyElement(@NotNull HudElement element) {
        return cloneElement(element);
    }

    public static @NotNull HudElement createElement(ElementType type) {
        HudElement element = new HudElement();
        element.id = shortId();
        element.type = type;
        if (type == ElementType.TEXT) {
            element.width = 120;
            element.height = 12;
            element.lineHeight = 9;
            element.fontScale = 1.0f;
            element.backgroundColor = 0x00000000;
            element.borderColor = 0x00000000;
            element.drawBackground = false;
            element.drawBorder = false;
            element.horizontalAlign = HorizontalAlign.LEFT;
            element.verticalAlign = VerticalAlign.TOP;
        }
        if (type == ElementType.MACRO_KEYBINDS) {
            element.text = "Macro Keybinds";
            element.width = 220;
            element.height = 120;
            element.lineHeight = 9;
            element.fontScale = 1.0f;
            element.drawBackground = true;
            element.drawBorder = true;
            element.borderColor = 0xFFFFFFFF;
            element.horizontalAlign = HorizontalAlign.LEFT;
            element.verticalAlign = VerticalAlign.TOP;
        }
        if (type == ElementType.ICON) {
            element.label = "Icon";
            element.width = 22;
            element.height = 30;
            element.drawBackground = true;
            element.drawBorder = true;
            element.backgroundColor = 0xAA101010;
            element.borderColor = 0xFFFFFFFF;
            element.iconKind = MacroPlaceholderCatalog.DEFAULT_ICON_KIND;
            element.iconId = MacroPlaceholderCatalog.DEFAULT_ICON_ID;
        }
        if (type == ElementType.BAR) {
            element.label = "Bar";
            element.width = 150;
            element.height = 18;
            element.sourceToken = MacroPlaceholderCatalog.DEFAULT_BAR_SOURCE;
            element.sourceTokenMax = MacroPlaceholderCatalog.DEFAULT_BAR_MAX_SOURCE;
            element.minValue = 0.0;
            element.maxValue = 20.0;
            element.colorStart = 0xFF44FF44;
            element.colorEnd = 0xFFFF4444;
            element.segmented = false;
            element.segments = 10;
        }
        if (type == ElementType.VALUE) {
            element.label = "Value";
            element.width = 140;
            element.height = 24;
            element.sourceToken = MacroPlaceholderCatalog.DEFAULT_BAR_SOURCE;
            element.prefix = "HP: ";
            element.warnThreshold = 10.0;
            element.critThreshold = 5.0;
            element.colorWarn = 0xFFFFFF55;
            element.colorCrit = 0xFFFF5555;
            element.textColor = 0xFF55FF55;
            element.fontScale = 1.5f;
        }
        if (type == ElementType.LIST) {
            element.label = "List";
            element.width = 220;
            element.height = 96;
            element.sourceToken = MacroPlaceholderCatalog.DEFAULT_LIST_SOURCE;
            element.maxLines = 6;
            element.drawBackground = true;
            element.drawBorder = true;
            element.horizontalAlign = HorizontalAlign.LEFT;
            element.verticalAlign = VerticalAlign.TOP;
        }
        if (type == ElementType.INVENTORY) {
            element.label = "Inventory";
            element.width = 182;
            element.height = 22;
            element.drawBackground = true;
            element.drawBorder = true;
            element.inventoryDisplayMode = InventoryDisplayMode.HOTBAR;
        }
        if (type == ElementType.SHAPE) {
            element.label = "Shape";
            element.width = 120;
            element.height = 40;
            element.shapeType = MacroPlaceholderCatalog.DEFAULT_SHAPE_TYPE;
            element.shapeFilled = true;
            element.shapeRadius = 8;
            element.shapeThickness = 2;
            element.drawBackground = true;
            element.drawBorder = true;
            element.backgroundColor = 0x88202020;
            element.borderColor = 0xFFFFFFFF;
            element.text = "";
        }
        if (type == ElementType.STATE_BADGE) {
            element.label = "State";
            element.width = 90;
            element.height = 18;
            element.sourceToken = MacroPlaceholderCatalog.DEFAULT_STATE_SOURCE;
            element.stateOnText = "ON";
            element.stateOffText = "OFF";
            element.stateShowValue = true;
            element.colorStart = 0xFF3FBF3F;
            element.colorEnd = 0xFFBF3F3F;
            element.textColor = 0xFFFFFFFF;
            element.drawBackground = true;
            element.drawBorder = true;
        }
        if (type == ElementType.REDSTONE_TIMELINE) {
            element.label = "Redstone";
            element.width = 220;
            element.height = 70;
            element.maxLines = 5;
            element.timelineWindowTicks = 100;
            element.timelineShowLabels = true;
            element.drawBackground = true;
            element.drawBorder = true;
            element.backgroundColor = 0xB0101318;
            element.borderColor = 0xFF2A303B;
            element.colorStart = 0xFFE5534B;
            element.textColor = 0xFFE7EAF0;
        }
        if (type == ElementType.STATUS) {
            element.label = "Status";
            element.width = 110;
            element.height = 76;
            element.statusKind = "ARMOR";
            element.statusTextMode = "PERCENT";
            element.statusHorizontal = false;
            element.statusWarnPercent = 15;
            element.drawBackground = true;
            element.drawBorder = false;
            element.backgroundColor = 0x80101318;
            element.borderColor = 0xFF2A303B;
            element.colorWarn = 0xFFE5534B;
            element.textColor = 0xFFE7EAF0;
        }
        if (type == ElementType.RADIAL_GAUGE) {
            element.label = "Health";
            element.width = 64;
            element.height = 64;
            element.sourceToken = MacroPlaceholderCatalog.DEFAULT_BAR_SOURCE;
            element.sourceTokenMax = MacroPlaceholderCatalog.DEFAULT_BAR_MAX_SOURCE;
            element.minValue = 0.0;
            element.maxValue = 20.0;
            element.colorStart = 0xFFFF4444;
            element.colorEnd = 0xFF44FF44;
            element.shapeThickness = 7;
            element.drawBackground = false;
            element.drawBorder = false;
            element.textColor = 0xFFFFFFFF;
        }
        if (type == ElementType.SPARKLINE) {
            element.label = "FPS";
            element.width = 120;
            element.height = 40;
            element.sourceToken = "client.fps";
            element.colorStart = 0xFF62D26F;
            element.colorMode = ColorMode.SOLID;
            element.shapeThickness = 1;
            element.drawBackground = true;
            element.drawBorder = true;
            element.backgroundColor = 0xB0101318;
            element.borderColor = 0xFF2A303B;
            element.textColor = 0xFFE7EAF0;
        }
        if (type == ElementType.CROSSHAIR) {
            element.label = "Crosshair";
            element.width = 17;
            element.height = 17;
            element.anchor = Anchor.MIDDLE_CENTER;
            element.x = 0;
            element.y = 0;
            element.shapeThickness = 1;
            element.drawBackground = false;
            element.drawBorder = false;
        }
        if (type == ElementType.COMPASS) {
            element.label = "Compass";
            element.width = 180;
            element.height = 28;
            element.anchor = Anchor.TOP_CENTER;
            element.x = 0;
            element.y = 6;
            element.colorStart = 0xFFFF5555;
            element.drawBackground = true;
            element.drawBorder = false;
        }
        if (type == ElementType.IMAGE) {
            element.label = "Image";
            element.width = 32;
            element.height = 32;
            element.imageSource = "minecraft:textures/item/diamond.png";
            element.drawBackground = false;
            element.drawBorder = false;
        }
        if (type == ElementType.GROUP_BOX) {
            element.label = "Group";
            element.width = 160;
            element.height = 80;
            element.zIndex = -10;
            element.drawBackground = false;
            element.drawBorder = true;
            element.borderColor = 0xFF5A6478;
            element.textColor = 0xFFE7EAF0;
            element.backgroundColor = 0x40101318;
        }
        element.backgroundAlpha = (element.backgroundColor >>> 24) & 0xFF;
        return element;
    }

    private static HudConfig sanitize(@NotNull HudConfig source) {
        HudConfig cleaned = new HudConfig();
        cleaned.enabled = source.enabled;

        cleaned.presetElements = new LinkedHashMap<>();
        if (source.presetElements != null) {
            for (Map.Entry<String, List<HudElement>> entry : source.presetElements.entrySet()) {
                String id = sanitizePresetId(entry.getKey(), "preset_" + (cleaned.presetElements.size() + 1));
                if (!cleaned.presetElements.containsKey(id)) {
                    cleaned.presetElements.put(id, sanitizeElements(entry.getValue()));
                }
            }
        }

        List<HudElement> legacyElements = sanitizeElements(source.elements);
        if (cleaned.presetElements.isEmpty()) {
            cleaned.presetElements.put("default", legacyElements);
        }

        cleaned.activePresetId = sanitizePresetId(source.activePresetId, "default");
        if (!cleaned.presetElements.containsKey(cleaned.activePresetId)) {
            cleaned.activePresetId = cleaned.presetElements.keySet().stream().findFirst().orElse("default");
        }
        cleaned.elements = deepCopyElements(cleaned.presetElements.getOrDefault(cleaned.activePresetId, List.of()));

        cleaned.templates = new LinkedHashMap<>();
        if (source.templates != null) {
            for (Map.Entry<String, HudElement> entry : source.templates.entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
                    continue;
                }
                List<HudElement> one = sanitizeElements(List.of(entry.getValue()));
                if (!one.isEmpty()) {
                    cleaned.templates.put(entry.getKey().trim(), one.getFirst());
                }
            }
        }

        return cleaned;
    }

    private static List<HudElement> sanitizeElements(List<HudElement> rawElements) {
        List<HudElement> cleaned = new ArrayList<>();
        if (rawElements == null) {
            return cleaned;
        }
        for (HudElement raw : rawElements) {
            if (raw == null) {
                continue;
            }
            HudElement e = new HudElement();
            e.id = (raw.id == null || raw.id.isBlank()) ? shortId() : raw.id.trim();
            e.type = raw.type == null ? ElementType.BUTTON : raw.type;
            if (e.type == ElementType.ICON) {
                // Keep explicit empty labels for icon widgets; only null falls back to default.
                e.label = raw.label == null ? "Icon" : raw.label.trim();
            } else {
                e.label = safe(raw.label, "Button");
            }
            e.text = safe(raw.text, "Text");
            e.macroId = raw.macroId == null ? "" : raw.macroId.trim();
            e.buttonAction = raw.buttonAction == null ? "" : raw.buttonAction.trim();
            e.buttonExecutionMode = raw.buttonExecutionMode == null ? ButtonExecutionMode.COMMAND : raw.buttonExecutionMode;
            e.runScriptsAsync = raw.runScriptsAsync;
            if (e.buttonExecutionMode == ButtonExecutionMode.COMMAND && e.type == ElementType.BUTTON) {
                String actionLower = e.buttonAction.toLowerCase(Locale.ROOT);
                if (actionLower.startsWith("kotlin:") || actionLower.startsWith("kts:")) {
                    e.buttonExecutionMode = ButtonExecutionMode.KOTLIN_SCRIPT;
                } else if (actionLower.startsWith("javascript:") || actionLower.startsWith("js:")) {
                    e.buttonExecutionMode = ButtonExecutionMode.JAVASCRIPT_SCRIPT;
                } else if (actionLower.startsWith("groovy:")) {
                    e.buttonExecutionMode = ButtonExecutionMode.GROOVY_SCRIPT;
                }
            }
            e.x = Math.clamp(raw.x, -10000, 10000);
            e.y = Math.clamp(raw.y, -10000, 10000);
            e.anchor = raw.anchor == null ? Anchor.TOP_LEFT : raw.anchor;
            e.width = Math.clamp(raw.width, 1, 2000);
            e.height = Math.clamp(raw.height, 1, 1200);
            e.lineHeight = Math.clamp(raw.lineHeight, 6, 24);
            e.fontScale = Math.clamp(raw.fontScale, 0.5f, 4.0f);
            e.zIndex = Math.clamp(raw.zIndex, -9999, 9999);
            e.backgroundColor = raw.backgroundColor;
            int alphaFromColor = (raw.backgroundColor >>> 24) & 0xFF;
            e.backgroundAlpha = Math.clamp(raw.backgroundAlpha <= 0 ? alphaFromColor : raw.backgroundAlpha, 0, 255);
            e.borderColor = (raw.borderColor >>> 24) == 0 ? 0xFFFFFFFF : raw.borderColor;
            e.textColor = raw.textColor;
            e.drawBackground = raw.drawBackground;
            e.backgroundOpaque = raw.backgroundOpaque;
            e.drawBorder = raw.drawBorder;
            e.borderMode = raw.borderMode == null ? BorderMode.FULL : raw.borderMode;
            e.style = raw.style == null ? ElementStyle.FLAT : raw.style;
            e.colorMode = raw.colorMode == null ? ColorMode.ALONG : raw.colorMode;
            e.useColorMid = raw.useColorMid;
            e.colorMid = raw.colorMid;
            e.parentId = raw.parentId == null ? "" : raw.parentId.trim();
            e.visibilityCondition = raw.visibilityCondition == null ? "" : raw.visibilityCondition.trim();
            e.animType = raw.animType == null ? AnimType.NONE : raw.animType;
            e.animTrigger = raw.animTrigger == null ? AnimTrigger.ALWAYS : raw.animTrigger;
            e.animCondition = raw.animCondition == null ? "" : raw.animCondition.trim();
            e.animPeriodMs = raw.animPeriodMs == 0 ? 1000 : Math.clamp(raw.animPeriodMs, 100, 20000);
            e.animAmount = Math.clamp(raw.animAmount, 1, 400);
            e.textShadow = raw.textShadow;
            e.textOutline = raw.textOutline;
            e.textOutlineColor = raw.textOutlineColor == 0 ? 0xFF000000 : raw.textOutlineColor;
            e.textUppercase = raw.textUppercase;
            e.imageSource = raw.imageSource == null ? "" : raw.imageSource.trim();
            e.imageFlipX = raw.imageFlipX;
            e.imageFlipY = raw.imageFlipY;
            e.margin = Math.clamp(raw.margin, 0, 32);
            e.paddingX = Math.clamp(raw.paddingX, 0, 32);
            e.paddingY = Math.clamp(raw.paddingY, 0, 32);
            e.cornerRadius = Math.clamp(raw.cornerRadius, 0, 12);
            e.horizontalAlign = raw.horizontalAlign == null ? HorizontalAlign.CENTER : raw.horizontalAlign;
            e.verticalAlign = raw.verticalAlign == null ? VerticalAlign.CENTER : raw.verticalAlign;
            if (raw.visibilityMode == null || raw.visibilityMode == VisibilityMode.CHAT) {
                // Older configs used CHAT_ONLY semantics; keep that behavior.
                e.visibilityMode = raw.visibilityMode == null ? VisibilityMode.ALWAYS : VisibilityMode.CHAT;
            } else {
                e.visibilityMode = raw.visibilityMode;
            }
            e.visibilityScreenType = raw.visibilityScreenType == null ? "" : raw.visibilityScreenType.trim();
            e.visible = raw.visible;
            e.opacity = Math.clamp(raw.opacity, 0, 100);
            e.undimMask = raw.undimMask & 7;
            e.graphStyle = safe(raw.graphStyle, "line").toLowerCase();
            e.compassRange = raw.compassRange == 0 ? 180 : Math.clamp(raw.compassRange, 60, 360);
            e.compassShowDegrees = raw.compassShowDegrees;
            e.mkFormat = raw.mkFormat == null || raw.mkFormat.isBlank() ? "{name} - [{key}] {pending}" : raw.mkFormat;
            e.mkSort = safe(raw.mkSort, "created").toLowerCase();
            e.mkRunsStyle = safe(raw.mkRunsStyle, "stacked").toLowerCase();
            e.mkShowTitle = raw.mkShowTitle;
            e.mkHideUnbound = raw.mkHideUnbound;
            e.mkKeyColor = raw.mkKeyColor;
            e.mkPendingColor = raw.mkPendingColor;
            e.sourceToken = raw.sourceToken == null ? "" : raw.sourceToken.trim();
            e.sourceTokenMax = raw.sourceTokenMax == null ? "" : raw.sourceTokenMax.trim();
            e.prefix = raw.prefix == null ? "" : raw.prefix;
            e.suffix = raw.suffix == null ? "" : raw.suffix;
            e.minValue = Double.isFinite(raw.minValue) ? raw.minValue : 0.0;
            e.maxValue = Double.isFinite(raw.maxValue) ? raw.maxValue : 100.0;
            e.colorStart = raw.colorStart;
            e.colorEnd = raw.colorEnd;
            e.colorWarn = raw.colorWarn;
            e.colorCrit = raw.colorCrit;
            e.warnThreshold = Double.isFinite(raw.warnThreshold) ? raw.warnThreshold : 50.0;
            e.critThreshold = Double.isFinite(raw.critThreshold) ? raw.critThreshold : 20.0;
            e.segmented = raw.segmented;
            e.segments = Math.clamp(raw.segments, 1, 120);
            e.maxLines = Math.clamp(raw.maxLines, 1, 200);
            e.listScroll = Math.max(0, raw.listScroll);
            e.inventoryDisplayMode = raw.inventoryDisplayMode == null ? InventoryDisplayMode.HOTBAR : raw.inventoryDisplayMode;
            e.inventoryShowCount = raw.inventoryShowCount == null || raw.inventoryShowCount;
            e.inventorySlotStyle = raw.inventorySlotStyle == null ? InventorySlotStyle.DEFAULT : raw.inventorySlotStyle;
            e.iconKind = safe(raw.iconKind, MacroPlaceholderCatalog.DEFAULT_ICON_KIND).toLowerCase();
            e.iconId = safe(raw.iconId, MacroPlaceholderCatalog.DEFAULT_ICON_ID);
            if ("entity".equals(e.iconKind)) {
                e.iconKind = "entity_model";
            }
            if ("entity_model".equals(e.iconKind)
                    && (e.iconId.isBlank() || MacroPlaceholderCatalog.DEFAULT_ICON_ID.equalsIgnoreCase(e.iconId))) {
                e.iconId = MacroPlaceholderCatalog.DEFAULT_ENTITY_MODEL_ICON_ID;
            }
            e.iconShowCount = raw.iconShowCount;
            e.iconShowDurability = raw.iconShowDurability;
            e.iconShowCooldown = raw.iconShowCooldown;
            e.modelZoom = raw.modelZoom <= 0.0f ? 0.85f : Math.clamp(raw.modelZoom, 0.2f, 2.5f);
            e.modelYaw = Math.clamp(raw.modelYaw, -180.0f, 180.0f);
            e.modelPitch = Math.clamp(raw.modelPitch, -90.0f, 90.0f);
            e.modelOffsetX = Math.clamp(raw.modelOffsetX, -200, 200);
            e.modelOffsetY = Math.clamp(raw.modelOffsetY, -200, 200);
            e.modelAutoFit = raw.modelAutoFit || raw.modelZoom <= 0.0f;
            e.modelFollowLook = raw.modelFollowLook || raw.modelZoom <= 0.0f;
            e.shapeType = safe(raw.shapeType, MacroPlaceholderCatalog.DEFAULT_SHAPE_TYPE).toLowerCase();
            e.shapeFilled = raw.shapeFilled;
            e.shapeRadius = Math.clamp(raw.shapeRadius, 0, 64);
            e.shapeThickness = Math.clamp(raw.shapeThickness, 1, 24);
            e.shapeRotation = Math.floorMod(raw.shapeRotation, 360);
            e.shapePoints = raw.shapePoints == 0 ? 5 : Math.clamp(raw.shapePoints, 3, 12);
            e.shapeGradient = raw.shapeGradient == null ? ShapeGradient.NONE : raw.shapeGradient;
            e.shapeFillEnd = raw.shapeFillEnd == 0 ? 0xFF3A6BD0 : raw.shapeFillEnd;
            e.stateOnText = safe(raw.stateOnText, "ON");
            e.stateOffText = safe(raw.stateOffText, "OFF");
            e.stateTrueValues = safe(raw.stateTrueValues, "true,on,yes,1,enabled,active");
            e.stateFalseValues = safe(raw.stateFalseValues, "false,off,no,0,disabled,idle");
            e.stateShowValue = raw.stateShowValue;
            e.timelineWindowTicks = Math.clamp(raw.timelineWindowTicks, 20, 1200);
            e.timelineShowLabels = raw.timelineShowLabels;
            e.statusKind = StatusFormat.Kind.parse(raw.statusKind).name();
            e.statusTextMode = StatusFormat.TextMode.parse(raw.statusTextMode).name();
            e.statusHorizontal = raw.statusHorizontal;
            e.statusWarnPercent = Math.clamp(raw.statusWarnPercent, 1, 100);
            e.gaugeStart = Math.floorMod(raw.gaugeStart, 360);
            e.gaugeSweep = raw.gaugeSweep == 0 ? 270 : Math.clamp(raw.gaugeSweep, 10, 360);
            e.trackColor = raw.trackColor;
            e.graphSamples = raw.graphSamples == 0 ? 60 : Math.clamp(raw.graphSamples, 10, 300);
            e.graphIntervalTicks = raw.graphIntervalTicks == 0 ? 10 : Math.clamp(raw.graphIntervalTicks, 1, 200);
            e.graphAutoScale = raw.graphAutoScale;
            e.graphFilled = raw.graphFilled;
            e.graphShowValue = raw.graphShowValue;
            e.crosshairStyle = safe(raw.crosshairStyle, "plus").toLowerCase();
            e.crosshairGap = Math.clamp(raw.crosshairGap, 0, 64);
            e.crosshairColor = raw.crosshairColor;
            e.crosshairTargetColor = raw.crosshairTargetColor;
            e.crosshairOutline = raw.crosshairOutline;
            e.crosshairBlockStyle = safe(raw.crosshairBlockStyle, "same").toLowerCase();
            e.crosshairMatchStyle = safe(raw.crosshairMatchStyle, "same").toLowerCase();
            e.crosshairEntityStyle = safe(raw.crosshairEntityStyle, "same").toLowerCase();
            e.crosshairHostileStyle = safe(raw.crosshairHostileStyle, "same").toLowerCase();
            e.crosshairPlayerStyle = safe(raw.crosshairPlayerStyle, "same").toLowerCase();
            e.crosshairBlockList = raw.crosshairBlockList == null ? "" : raw.crosshairBlockList.trim();
            e.crosshairBlockColor = raw.crosshairBlockColor;
            e.crosshairPreview = safe(raw.crosshairPreview, "none").toLowerCase();
            e.visibilityScreenMatch = raw.visibilityScreenMatch == null ? ScreenMatch.CONTAINS : raw.visibilityScreenMatch;
            e.groupKind = safe(raw.groupKind, "box").toLowerCase();
            e.groupHeaderColor = raw.groupHeaderColor;
            if (e.type == ElementType.TEXT && "Open chat to click HUD buttons".equalsIgnoreCase(e.text)) {
                continue;
            }
            cleaned.add(e);
        }
        // A group that no longer exists leaves its members ungrouped.
        Set<String> groupIds = new HashSet<>();
        for (HudElement e : cleaned) {
            if (e.type == ElementType.GROUP_BOX) {
                groupIds.add(e.id);
            }
        }
        for (HudElement e : cleaned) {
            if (!e.parentId.isEmpty() && (e.parentId.equals(e.id) || !groupIds.contains(e.parentId))) {
                e.parentId = "";
            }
        }
        return cleaned;
    }

    private static String sanitizePresetId(String raw, String fallback) {
        String base = raw == null ? "" : raw.trim();
        if (base.isBlank()) {
            base = fallback == null || fallback.isBlank() ? "preset" : fallback.trim();
        }
        base = base.replaceAll("[^a-zA-Z0-9 _.-]", "_").trim();
        if (base.isBlank()) {
            base = "preset";
        }
        return base;
    }

    private static HudConfig deepCopy(HudConfig source) {
        HudConfig copy = new HudConfig();
        copy.enabled = source.enabled;
        copy.activePresetId = source.activePresetId;
        copy.presetElements = new LinkedHashMap<>();
        for (Map.Entry<String, List<HudElement>> entry : source.presetElements.entrySet()) {
            copy.presetElements.put(entry.getKey(), deepCopyElements(entry.getValue()));
        }
        copy.templates = new LinkedHashMap<>();
        if (source.templates != null) {
            for (Map.Entry<String, HudElement> entry : source.templates.entrySet()) {
                copy.templates.put(entry.getKey(), cloneElement(entry.getValue()));
            }
        }
        copy.elements = new ArrayList<>();
        for (HudElement e : source.elements) {
            HudElement cloned = cloneElement(e);
            copy.elements.add(cloned);
        }
        return copy;
    }

    private static List<HudElement> deepCopyElements(List<HudElement> elements) {
        List<HudElement> out = new ArrayList<>();
        if (elements == null) {
            return out;
        }
        for (HudElement e : elements) {
            out.add(cloneElement(e));
        }
        return out;
    }

    /** A deep copy of one element (same id). */
    public static HudElement cloneElement(HudElement e) {
        HudElement cloned = new HudElement();
        cloned.id = e.id;
        cloned.colorMode = e.colorMode;
        cloned.useColorMid = e.useColorMid;
        cloned.colorMid = e.colorMid;
        cloned.parentId = e.parentId;
        cloned.visibilityCondition = e.visibilityCondition;
        cloned.animType = e.animType;
        cloned.animTrigger = e.animTrigger;
        cloned.animCondition = e.animCondition;
        cloned.animPeriodMs = e.animPeriodMs;
        cloned.animAmount = e.animAmount;
        cloned.textShadow = e.textShadow;
        cloned.textOutline = e.textOutline;
        cloned.textOutlineColor = e.textOutlineColor;
        cloned.textUppercase = e.textUppercase;
        cloned.imageSource = e.imageSource;
        cloned.imageFlipX = e.imageFlipX;
        cloned.imageFlipY = e.imageFlipY;
        cloned.margin = e.margin;
        cloned.paddingX = e.paddingX;
        cloned.paddingY = e.paddingY;
        cloned.type = e.type;
        cloned.label = e.label;
        cloned.text = e.text;
        cloned.macroId = e.macroId;
        cloned.buttonAction = e.buttonAction;
        cloned.buttonExecutionMode = e.buttonExecutionMode;
        cloned.runScriptsAsync = e.runScriptsAsync;
        cloned.x = e.x;
        cloned.y = e.y;
        cloned.anchor = e.anchor;
        cloned.width = e.width;
        cloned.height = e.height;
        cloned.lineHeight = e.lineHeight;
        cloned.fontScale = e.fontScale;
        cloned.zIndex = e.zIndex;
        cloned.backgroundColor = e.backgroundColor;
        cloned.backgroundAlpha = e.backgroundAlpha;
        cloned.borderColor = e.borderColor;
        cloned.textColor = e.textColor;
        cloned.drawBackground = e.drawBackground;
        cloned.backgroundOpaque = e.backgroundOpaque;
        cloned.drawBorder = e.drawBorder;
        cloned.borderMode = e.borderMode;
        cloned.style = e.style;
        cloned.cornerRadius = e.cornerRadius;
        cloned.horizontalAlign = e.horizontalAlign;
        cloned.verticalAlign = e.verticalAlign;
        cloned.visibilityMode = e.visibilityMode;
        cloned.visibilityScreenType = e.visibilityScreenType;
        cloned.visible = e.visible;
        cloned.opacity = e.opacity;
        cloned.undimMask = e.undimMask;
        cloned.graphStyle = e.graphStyle;
        cloned.compassRange = e.compassRange;
        cloned.compassShowDegrees = e.compassShowDegrees;
        cloned.mkFormat = e.mkFormat;
        cloned.mkSort = e.mkSort;
        cloned.mkRunsStyle = e.mkRunsStyle;
        cloned.mkShowTitle = e.mkShowTitle;
        cloned.mkHideUnbound = e.mkHideUnbound;
        cloned.mkKeyColor = e.mkKeyColor;
        cloned.mkPendingColor = e.mkPendingColor;
        cloned.sourceToken = e.sourceToken;
        cloned.sourceTokenMax = e.sourceTokenMax;
        cloned.prefix = e.prefix;
        cloned.suffix = e.suffix;
        cloned.minValue = e.minValue;
        cloned.maxValue = e.maxValue;
        cloned.colorStart = e.colorStart;
        cloned.colorEnd = e.colorEnd;
        cloned.colorWarn = e.colorWarn;
        cloned.colorCrit = e.colorCrit;
        cloned.warnThreshold = e.warnThreshold;
        cloned.critThreshold = e.critThreshold;
        cloned.segmented = e.segmented;
        cloned.segments = e.segments;
        cloned.maxLines = e.maxLines;
        cloned.listScroll = e.listScroll;
        cloned.inventoryDisplayMode = e.inventoryDisplayMode;
        cloned.inventoryShowCount = e.inventoryShowCount;
        cloned.inventorySlotStyle = e.inventorySlotStyle;
        cloned.iconKind = e.iconKind;
        cloned.iconId = e.iconId;
        cloned.iconShowCount = e.iconShowCount;
        cloned.iconShowDurability = e.iconShowDurability;
        cloned.iconShowCooldown = e.iconShowCooldown;
        cloned.modelZoom = e.modelZoom;
        cloned.modelYaw = e.modelYaw;
        cloned.modelPitch = e.modelPitch;
        cloned.modelOffsetX = e.modelOffsetX;
        cloned.modelOffsetY = e.modelOffsetY;
        cloned.modelAutoFit = e.modelAutoFit;
        cloned.modelFollowLook = e.modelFollowLook;
        cloned.shapeType = e.shapeType;
        cloned.shapeFilled = e.shapeFilled;
        cloned.shapeRadius = e.shapeRadius;
        cloned.shapeThickness = e.shapeThickness;
        cloned.shapeRotation = e.shapeRotation;
        cloned.shapePoints = e.shapePoints;
        cloned.shapeGradient = e.shapeGradient;
        cloned.shapeFillEnd = e.shapeFillEnd;
        cloned.stateOnText = e.stateOnText;
        cloned.stateOffText = e.stateOffText;
        cloned.stateTrueValues = e.stateTrueValues;
        cloned.stateFalseValues = e.stateFalseValues;
        cloned.stateShowValue = e.stateShowValue;
        cloned.timelineWindowTicks = e.timelineWindowTicks;
        cloned.timelineShowLabels = e.timelineShowLabels;
        cloned.statusKind = e.statusKind;
        cloned.statusTextMode = e.statusTextMode;
        cloned.statusHorizontal = e.statusHorizontal;
        cloned.statusWarnPercent = e.statusWarnPercent;
        cloned.gaugeStart = e.gaugeStart;
        cloned.gaugeSweep = e.gaugeSweep;
        cloned.trackColor = e.trackColor;
        cloned.graphSamples = e.graphSamples;
        cloned.graphIntervalTicks = e.graphIntervalTicks;
        cloned.graphAutoScale = e.graphAutoScale;
        cloned.graphFilled = e.graphFilled;
        cloned.graphShowValue = e.graphShowValue;
        cloned.crosshairStyle = e.crosshairStyle;
        cloned.crosshairGap = e.crosshairGap;
        cloned.crosshairColor = e.crosshairColor;
        cloned.crosshairTargetColor = e.crosshairTargetColor;
        cloned.crosshairOutline = e.crosshairOutline;
        cloned.crosshairBlockStyle = e.crosshairBlockStyle;
        cloned.crosshairMatchStyle = e.crosshairMatchStyle;
        cloned.crosshairEntityStyle = e.crosshairEntityStyle;
        cloned.crosshairHostileStyle = e.crosshairHostileStyle;
        cloned.crosshairPlayerStyle = e.crosshairPlayerStyle;
        cloned.crosshairBlockList = e.crosshairBlockList;
        cloned.crosshairBlockColor = e.crosshairBlockColor;
        cloned.crosshairPreview = e.crosshairPreview;
        cloned.visibilityScreenMatch = e.visibilityScreenMatch;
        cloned.groupKind = e.groupKind;
        cloned.groupHeaderColor = e.groupHeaderColor;
        return cloned;
    }

    private static HudConfig defaults() {
        HudConfig cfg = new HudConfig();
        cfg.enabled = true;
        cfg.activePresetId = "default";
        cfg.presetElements = new LinkedHashMap<>();
        cfg.elements = new ArrayList<>();


        HudElement button = createElement(ElementType.BUTTON);
        button.label = "Press 'K' to open editor";
        button.macroId = "";
        button.x = 10;
        button.y = 26;
        cfg.elements.add(button);
        cfg.presetElements.put("default", deepCopyElements(cfg.elements));

        return cfg;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String safe(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return raw.trim();
    }
}

