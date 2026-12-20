package me.m0dii.modules.macros.gui;

import me.m0dii.utils.ModConfig;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.GuiSystem;
import me.m0dii.gui.local.FormPanels;
import me.m0dii.gui.local.GuiTextEditingUtils;
import me.m0dii.gui.local.UiFlexLayout;
import me.m0dii.gui.local.UiRect;
import me.m0dii.gui.theme.*;
import me.m0dii.mixin.InGameHudAccessor;
import me.m0dii.mixin.PlayerListHudAccessor;
import me.m0dii.modules.chat.SecondaryChatSettings;
import me.m0dii.modules.commandhistory.CommandHistoryManager;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.modules.hudtweaks.HudTweaksSettings;
import me.m0dii.modules.hungertweaks.HungerTweaksTextureHelper;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.gui.MacroWorkbenchModels.*;
import me.m0dii.modules.macros.hud.HudEntityModelRenderer;
import me.m0dii.modules.macros.hud.HudElementUtils;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudRuntime;
import me.m0dii.modules.macros.hud.MacroInventoryWidgetSupport;
import me.m0dii.modules.messagehistory.MessageHistoryManager;
import me.m0dii.modules.nbthud.NBTInfoHudModule;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.macros.gui.inspector.ElementInspectorModel;
import me.m0dii.modules.macros.gui.inspector.InspectorPanel;
import me.m0dii.modules.map.MapTracker;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.map.MinimapRenderer;
import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import me.m0dii.utils.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.*;
import java.util.function.Consumer;

import static me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies.*;
import static me.m0dii.modules.macros.gui.MacroWorkbenchVanillaHud.*;
import me.m0dii.utils.NumberText;

public class MacroWorkbenchScreen extends Screen implements ThemedScreen, me.m0dii.gui.theme.MinGuiSize {

    public enum Tab {
        CANVAS("canvas", "Canvas", "Canvas", "Arrange HUD elements on screen"),
        KEYBOARD("keyboard", "Keyboard", "Keyboard", "Click a key to bind or edit its macro"),
        MACROS("bolt", "Macros", "Macros", "Command macros and their key bindings"),
        AUTOMATION("gear", "Automation", "Automation", "Rules that react to game events"),
        SCRIPTS("prompt", "Scripts", "Scripts", "Groovy, Kotlin and JavaScript scripts: preview, run, bind a key, edit"),
        SCHEMATICS("cube", "Schematics", "Schematics", "Save, preview and paste .litematic files"),
        WAYPOINTS("pin", "Waypoints", "Waypoints", "Search, track, teleport and sort waypoints into categories"),
        PLACEHOLDERS("braces", "Placeholders", "Placeholders", "Every {token} you can use; click one to copy it"),
        ENTITY_RADAR("radar", "Radar", "Entity Radar", "Entities currently tracked nearby"),
        XRAY("eye", "X-Ray", "X-Ray", "Blocks and caves that show through walls, their colours and range"),
        AUTOPILOT("route", "Autopilot", "Autopilot", "Baritone pathing and the action recorder"),
        PROFILER("gauge", "Profiler", "Profiler", "Start, stop and read the tick profiler"),
        REGISTRIES("book", "Registries", "Registries", "Browse registries and tags, and the tags each entry is in"),
        PACKETS("packets", "Packets", "Packet Inspector", "Record, filter, edit, drop and resend network packets"),
        COMMAND_HISTORY("slash", "Commands", "Command History", "Recently sent commands; click to reuse"),
        MESSAGE_HISTORY("chat", "Messages", "Message History", "Recently received chat messages"),
        CONFIGURATION("sliders", "Settings", "Settings", "Modules, overlays and tweaks");

        final String icon;
        /** Short name shown in the sidebar. */
        final String navLabel;
        /** Page title shown in the header. */
        final String label;
        final String subtitle;

        Tab(String icon, String navLabel, String label, String subtitle) {
            this.icon = icon;
            this.navLabel = navLabel;
            this.label = label;
            this.subtitle = subtitle;
        }

        public String icon() {
            return icon;
        }

        public String navLabel() {
            return navLabel;
        }

        public String label() {
            return label;
        }

        public String subtitle() {
            return subtitle;
        }
    }

    /** Height of the page header (title, subtitle and Save/Done) on non-canvas tabs. */
    static final int HEADER_H = 34;

    private static final int CANVAS_CONTENT_TOP = 0;
    private static final int PRESET_NAME_W = 84;
    private static final int PRESET_NAME_MIN_W = 56;
    private static final int MODAL_W = 620;
    private static final int MODAL_H = 420;
    private static final Identifier HUD_HOTBAR_TEXTURE = Identifier.withDefaultNamespace("hud/hotbar");
    private static final Identifier HUD_HOTBAR_SELECTION_TEXTURE = Identifier.withDefaultNamespace("hud/hotbar_selection");
    private static final Identifier HUD_CROSSHAIR_TEXTURE = Identifier.withDefaultNamespace("hud/crosshair");
    private static final Identifier HUD_ARMOR_EMPTY_TEXTURE = Identifier.withDefaultNamespace("hud/armor_empty");
    private static final Identifier HUD_ARMOR_HALF_TEXTURE = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier HUD_ARMOR_FULL_TEXTURE = Identifier.withDefaultNamespace("hud/armor_full");
    private static final Identifier HUD_EXPERIENCE_BAR_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("hud/experience_bar_background");
    private static final Identifier HUD_EXPERIENCE_BAR_PROGRESS_TEXTURE = Identifier.withDefaultNamespace("hud/experience_bar_progress");
    private static final Identifier HUD_EFFECT_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("hud/effect_background");
    private static final Identifier HUD_EFFECT_BACKGROUND_AMBIENT_TEXTURE = Identifier.withDefaultNamespace("hud/effect_background_ambient");
    private static final Identifier TOAST_SYSTEM_TEXTURE = Identifier.withDefaultNamespace("toast/system");
    private static final Identifier BOSS_BAR_PINK_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("boss_bar/pink_background");
    private static final Identifier BOSS_BAR_PINK_PROGRESS_TEXTURE = Identifier.withDefaultNamespace("boss_bar/pink_progress");
    private static boolean GRID_ENABLED_PREF = false;
    /** Whether the left sidebar is folded down to its icon rail; kept while the game runs. */
    static boolean SIDEBAR_COLLAPSED_PREF = false;
    private static int GRID_ROWS_PREF = 12;
    private static int GRID_COLS_PREF = 16;
    private static boolean CENTER_LINES_ENABLED_PREF = false;
    private final Screen parent;
    private Tab tab;
    private CanvasMode canvasMode = CanvasMode.CUSTOM;
    private VanillaPreviewMode vanillaPreviewMode = VanillaPreviewMode.VIRTUAL;

    private MacroHudDataHandler.HudConfig working;
    private MacroHudDataHandler.HudElement selected;
    private boolean dragging = false;
    private boolean resizing = false;
    private int dragOffsetX = 0;
    private int dragOffsetY = 0;
    private int resizeStartMouseX = 0;
    private int resizeStartMouseY = 0;
    private int resizeStartWidth = 0;
    private int resizeStartHeight = 0;
    private String dragPrimaryElementId;
    private final Map<String, int[]> dragStartScreenPositions = new LinkedHashMap<>();
    private List<ElementSnapshot> activeMoveSnapshot;
    private final Deque<List<ElementSnapshot>> moveUndoStack = new ArrayDeque<>();
    private final LinkedHashSet<String> selectedElementIds = new LinkedHashSet<>();
    private final List<MacroHudDataHandler.HudElement> elementClipboard = new ArrayList<>();
    private final List<MacroHudDataHandler.HudElement> vanillaCanvasElements = new ArrayList<>();
    private final EnumMap<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> vanillaCanvasConfigs =
            new EnumMap<>(HudTweaksSettings.ElementType.class);
    private int clipboardWidth = -1;
    private int clipboardHeight = -1;

    private EditBox quickField;
    private EditBox macroField;
    private EditBox actionField;
    private Button backgroundToggle;
    private Button borderToggle;
    private Button editButton;
    private Button deleteButton;
    private Button gridToggleButton;
    private Button gridRowsMinusButton;
    private Button gridRowsPlusButton;
    private Button gridColsMinusButton;
    private Button gridColsPlusButton;
    private Button centerLinesToggleButton;
    private Button canvasModeToggleButton;
    private Button presetPrevButton;
    private Button presetNextButton;
    private Button presetNewButton;
    private Button presetRenameButton;
    private Button presetDeleteButton;
    private EditBox presetNameField;

    private final List<AbstractWidget> topBarWidgets = new ArrayList<>();
    private final List<AbstractWidget> navWidgets = new ArrayList<>();
    private Button headerSaveButton;
    private Button canvasAddButton;
    private Button headerDoneButton;
    private Button canvasMenuButton;
    private boolean canvasNavOpen = false;
    /** Left button state; MouseHandler#isLeftPressed only updates while no screen is open (26.x). */
    private boolean leftMouseDown = false;
    /** Stepper value labels ("16 cols") positioned by the canvas toolbar layout. */
    private final List<ToolbarLabel> toolbarLabels = new ArrayList<>();
    private final List<UiRect> canvasBarRects = new ArrayList<>();
    private final List<AbstractWidget> canvasWidgets = new ArrayList<>();
    private final List<AbstractWidget> keyboardWidgets = new ArrayList<>();
    private final List<AbstractWidget> macroManagerWidgets = new ArrayList<>();
    private final List<AbstractWidget> automationWidgets = new ArrayList<>();
    private final List<AbstractWidget> placeholderWidgets = new ArrayList<>();
    private final List<AbstractWidget> entityRadarWidgets = new ArrayList<>();
    private final List<AbstractWidget> cmdHistoryWidgets = new ArrayList<>();
    private final List<AbstractWidget> msgHistoryWidgets = new ArrayList<>();
    private final List<AbstractWidget> configWidgets = new ArrayList<>();
    private final List<AbstractWidget> scriptsWidgets = new ArrayList<>();
    private MacroWorkbenchScriptsTab scriptsTabController;
    private final List<AbstractWidget> schematicsWidgets = new ArrayList<>();
    private MacroWorkbenchSchematicsTab schematicsTabController;
    private final List<AbstractWidget> waypointsWidgets = new ArrayList<>();
    private MacroWorkbenchWaypointsTab waypointsTabController;
    private final List<AbstractWidget> xrayWidgets = new ArrayList<>();
    private MacroWorkbenchXrayTab xrayTabController;
    private MacroWorkbenchAutopilotTab autopilotTabController;
    private MacroWorkbenchProfilerTab profilerTabController;
    private final List<AbstractWidget> profilerWidgets = new ArrayList<>();
    private MacroWorkbenchRegistryTab registryTabController;
    private final List<AbstractWidget> registryWidgets = new ArrayList<>();
    private MacroWorkbenchPacketsTab packetsTabController;
    private final List<AbstractWidget> packetsWidgets = new ArrayList<>();
    private final List<AbstractWidget> autopilotWidgets = new ArrayList<>();
    private MacroWorkbenchMacrosTab macrosTabController;
    private MacroWorkbenchAutomationTab automationTabController;
    private MacroWorkbenchConfigurationTab configurationTabController;

    private final List<KeyCell> cells = new ArrayList<>();
    private final Map<Integer, List<String>> macroBindingNames = new HashMap<>();
    private final Map<Integer, List<String>> macroBindingIds = new HashMap<>();
    private final Map<Integer, List<String>> gameBindingNames = new HashMap<>();
    private final Map<Integer, List<me.m0dii.utils.KeybindCommands.Bind>> gameBindList = new HashMap<>();
    private record GameBindHit(int x, int y, int w, int h, me.m0dii.utils.KeybindCommands.Bind bind) {
    }

    private final List<GameBindHit> gameBindHits = new ArrayList<>();
    private KeybindActionPicker bindPicker;
    private Button kbBindButton;
    private EditBox kbSearchField;
    /** What the legend filters the keyboard to: null, "macro", "conflict" or "cat:<category label>". */
    private String kbFilter;
    private final List<LegendHit> legendHits = new ArrayList<>();
    private final Map<String, Integer> kbCategoryColors = new LinkedHashMap<>();

    private record LegendHit(int x, int y, int w, int h, String filter) {
    }

    private static final int[] CATEGORY_PALETTE = {0xFF4C7BD9, 0xFFE0912F, 0xFFA371F7, 0xFF2EA8A0, 0xFFD9667A, 0xFFC7B23A,
            0xFF7AB648, 0xFF8A94A6};

    private static int categoryColor(String label) {
        String key = label.toLowerCase(Locale.ROOT);
        if (key.contains("movement")) {
            return CATEGORY_PALETTE[0];
        }
        if (key.contains("gameplay")) {
            return CATEGORY_PALETTE[1];
        }
        if (key.contains("inventory")) {
            return CATEGORY_PALETTE[2];
        }
        if (key.contains("multiplayer")) {
            return CATEGORY_PALETTE[3];
        }
        if (key.contains("creative")) {
            return CATEGORY_PALETTE[4];
        }
        if (key.contains("interface") || key.equals("ui")) {
            return CATEGORY_PALETTE[5];
        }
        return CATEGORY_PALETTE[Math.floorMod(key.hashCode(), CATEGORY_PALETTE.length)];
    }

    private static String categoryLabelOf(me.m0dii.utils.KeybindCommands.Bind bind) {
        return bind.mapping().getCategory().label().getString();
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
    private int selectedKey = -1;
    /** The key editor floats over the keyboard, only while a key is open. */
    private boolean kbPanelOpen = false;
    private boolean kbCardLeft = false;
    private final List<AbstractWidget> kbPanelWidgets = new ArrayList<>();
    private Button kbCloseButton;

    private String selectedMacroId;
    private boolean showGameKeybinds = false;

    private EditBox kbNameField;
    private EditBox kbCommandsField;
    private EditBox kbDelayField;
    private Button keyboardGameToggleButton;
    private Button kbSaveButton;
    private Button kbDeleteMacroButton;
    private Button kbEditCommandsButton;
    private Button kbNewButton;
    private Button kbOpenManagerButton;

    /** The settings panel of the selected canvas element; {@code null} while closed. */
    private InspectorPanel inspector;
    private boolean chromeVisibleBeforeInspector = true;
    private ModalDragSelectionField activeDragSelectionField = ModalDragSelectionField.NONE;
    private int modalDragStartMouseX = Integer.MIN_VALUE;
    private int modalDragStartMouseY = Integer.MIN_VALUE;
    private boolean modalDragSelectionStarted = false;
    private int snapGuideX = Integer.MIN_VALUE;
    private int snapGuideY = Integer.MIN_VALUE;

    private int placeholderScroll = 0;
    private String placeholderSearchQuery = "";
    private List<String> filteredPlaceholderDocs = List.of();
    private EditBox placeholderSearchField;
    private Button placeholderSearchButton;
    private boolean gridEnabled = GRID_ENABLED_PREF;

    private List<String> cmdHistoryItems = new ArrayList<>();
    private int cmdHistoryScroll = 0;
    private List<String> msgHistoryItems = new ArrayList<>();
    private int msgHistoryScroll = 0;
    private List<Entity> entityRadarItems = new ArrayList<>();
    private int entityRadarScroll = 0;
    private EditBox radarSearchField;
    private EditBox cmdSearchField;
    private EditBox msgSearchField;
    private Button radarFilterButton;
    private String radarQuery = "";
    private String cmdQuery = "";
    private String msgQuery = "";
    /** Radar category filter; null shows everything. */
    private EntityRadarModule.Category radarFilter = null;
    private static final int HISTORY_LINE_HEIGHT = 20;
    private int gridRows = GRID_ROWS_PREF;
    private int gridCols = GRID_COLS_PREF;
    private boolean centerLinesEnabled = CENTER_LINES_ENABLED_PREF;
    private int gridOverlayTicks = 0;
    private boolean canvasChromeVisible = true;

    private boolean kbCommandsModalOpen = false;
    private CommandBuilder commandBuilder;
    private boolean kbCommandsFocused = false;
    private String kbCommandsText = "";
    private int kbCommandsCursor = 0;
    private int kbCommandsSelectionAnchor = -1;
    private Consumer<List<String>> commandListApplyConsumer;

    private boolean addElementModalOpen = false;

    public MacroWorkbenchScreen(Screen parent, Tab initialTab) {
        super(Component.literal("Macro Workbench"));
        this.parent = parent;
        this.tab = initialTab == null ? Tab.CANVAS : initialTab;
    }

    public boolean isCanvasOpen() {
        return this.tab == Tab.CANVAS;
    }

    public static Screen create(Screen parent, Tab tab) {
        return new MacroWorkbenchScreen(parent, tab);
    }

    /** Like {@link #create}, but reopening from a workbench keeps that workbench's own parent. */
    public static Screen createFrom(Screen current, Tab tab) {
        return new MacroWorkbenchScreen(current instanceof MacroWorkbenchScreen w ? w.parent : current, tab);
    }

    @Override
    protected void init() {
        super.init();

        if (this.working == null) {
            this.working = MacroHudDataHandler.getConfigCopy();
        }
        syncExternalCanvasElementsFromSources();
        syncVanillaCanvasElementsFromSettings();

        rebuildBindingMaps();
        rebuildKeyboardGrid();

        int headerButtonW = 56;
        int doneX = this.width - Theme.GAP_L - headerButtonW;
        int saveX = doneX - Theme.GAP_S - headerButtonW;
        int headerButtonY = (HEADER_H - Theme.CONTROL_H) / 2;
        Button saveButton = Button.builder(Component.literal("Save"), b -> saveAll())
                .bounds(saveX, headerButtonY, headerButtonW, Theme.CONTROL_H)
                .build();
        ThemedWidgets.icon(saveButton, "save");
        ThemedWidgets.iconTint(saveButton, () -> hasUnsavedCanvasChanges() ? Theme.WARNING : 0);
        this.headerSaveButton = saveButton;
        Button doneButton = ThemedWidgets.primary(Button.builder(Component.literal("Done"), b -> {
            saveAll();
            onClose();
        }).bounds(doneX, headerButtonY, headerButtonW, Theme.CONTROL_H).build());
        ThemedWidgets.icon(doneButton, "exit");
        this.headerDoneButton = doneButton;

        int navX = railOnly() ? Theme.GAP_XS : Theme.GAP_M;
        int navW = sidebarWidth() - navX * 2;
        int navH = navItemHeight();
        int navY = SIDEBAR_NAV_TOP;
        // With too little height for every tab the list scrolls (wheel or the bar), in whole items, above the
        // collapse button, so nothing is ever covered.
        if (navScrollable()) {
            navW -= NAV_BAR_W + 2;
        }
        this.navItems.clear();
        for (Tab tabDef : Tab.values()) {
            SidebarNavButton navButton = new SidebarNavButton(navX, navY, navW, navH, tabDef.icon, tabDef.navLabel,
                    () -> this.tab == tabDef, () -> setTab(tabDef));
            this.navWidgets.add(navButton);
            this.navItems.add(navButton);
            addRenderableWidget(navButton);
            navY += navH + 1;
        }
        revealNavTab();
        Button collapseButton = Button.builder(Component.literal(railOnly() ? "»" : "«"), b -> {
            SIDEBAR_COLLAPSED_PREF = !SIDEBAR_COLLAPSED_PREF;
            this.rebuildWidgets();
        }).bounds(navX, this.height - Theme.CONTROL_H - Theme.GAP_S, navW, Theme.CONTROL_H).build();
        collapseButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.literal(SIDEBAR_COLLAPSED_PREF ? "Expand sidebar" : "Collapse sidebar")));
        this.navWidgets.add(collapseButton);
        addRenderableWidget(collapseButton);
        this.topBarWidgets.add(saveButton);
        this.topBarWidgets.add(doneButton);
        addRenderableWidget(saveButton);
        addRenderableWidget(doneButton);

        int canvasControlY = 30;
        int canvasControlH = 20;
        UiRect canvasControlRow = FormPanels.panel(8, canvasControlY, Math.max(320, this.width - 16), canvasControlH);
        List<UiRect> canvasControlSlots = FormPanels.row(canvasControlRow, 4, UiFlexLayout.Align.START,
                UiFlexLayout.Item.flex(112, 1), // Canvas Mode
                UiFlexLayout.Item.flex(90, 1),  // Add Element
                UiFlexLayout.Item.flex(62, 1),  // Grid
                UiFlexLayout.Item.flex(24, 1),  // R-
                UiFlexLayout.Item.flex(24, 1),  // R+
                UiFlexLayout.Item.flex(24, 1),  // C-
                UiFlexLayout.Item.flex(24, 1),  // C+
                UiFlexLayout.Item.flex(78, 1),  // Center
                UiFlexLayout.Item.flex(20, 1),  // <
                UiFlexLayout.Item.flex(20, 1),  // >
                UiFlexLayout.Item.flex(104, 1), // Preset Name
                UiFlexLayout.Item.flex(38, 1),  // New
                UiFlexLayout.Item.flex(54, 1),  // Rename
                UiFlexLayout.Item.flex(52, 1)   // Delete
        );
        this.canvasMenuButton = Button.builder(Component.literal("\u2630"), b -> this.canvasNavOpen = !this.canvasNavOpen)
                .bounds(0, 0, Theme.CONTROL_H, Theme.CONTROL_H).build();
        this.canvasModeToggleButton = Button.builder(Component.literal("Custom HUD"), b -> toggleCanvasMode())
                .bounds(canvasControlSlots.get(0).x(), canvasControlSlots.get(0).y(), canvasControlSlots.get(0).width(), canvasControlSlots.get(0).height()).build();
        Button addElement = ThemedWidgets.primary(Button.builder(Component.literal("+ Add"), b -> {
            if (!isVanillaCanvasMode()) {
                addElementModalOpen = true;
            }
        }).bounds(canvasControlSlots.get(1).x(), canvasControlSlots.get(1).y(), canvasControlSlots.get(1).width(), canvasControlSlots.get(1).height()).build());
        this.canvasAddButton = addElement;

        this.deleteButton = Button.builder(Component.literal("Delete"), b -> {
            if (isVanillaCanvasMode()) {
                if (selected != null && isVanillaHudProxy(selected)) {
                    resetVanillaProxy(selected);
                } else {
                    resetAllVanillaProxies();
                }
                syncCanvasFields();
                return;
            }
            if (!isVanillaCanvasMode() && selected != null) {
                Set<String> ids = selectedElementIds.isEmpty() ? Set.of(selected.id) : new HashSet<>(selectedElementIds);
                removeCanvasElements(ids);
                selectedElementIds.clear();
                this.selected = null;
                syncCanvasFields();
            }
        }).bounds(this.width - 160, this.height - 38, 76, 18).build();

        this.gridToggleButton = Button.builder(Component.literal("Grid: OFF"), b -> {
            gridEnabled = !gridEnabled;
            gridOverlayTicks = 120;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(2).x(), canvasControlSlots.get(2).y(), canvasControlSlots.get(2).width(), canvasControlSlots.get(2).height()).build();

        this.gridRowsMinusButton = Button.builder(Component.literal("R-"), b -> {
            int step = isShiftDown() ? 5 : 1;
            gridRows = Math.max(2, gridRows - step);
            gridOverlayTicks = 120;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(3).x(), canvasControlSlots.get(3).y(), canvasControlSlots.get(3).width(), canvasControlSlots.get(3).height()).build();
        this.gridRowsPlusButton = Button.builder(Component.literal("R+"), b -> {
            int step = isShiftDown() ? 5 : 1;
            gridRows = Math.min(80, gridRows + step);
            gridOverlayTicks = 120;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(4).x(), canvasControlSlots.get(4).y(), canvasControlSlots.get(4).width(), canvasControlSlots.get(4).height()).build();
        this.gridColsMinusButton = Button.builder(Component.literal("C-"), b -> {
            int step = isShiftDown() ? 5 : 1;
            gridCols = Math.max(2, gridCols - step);
            gridOverlayTicks = 120;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(5).x(), canvasControlSlots.get(5).y(), canvasControlSlots.get(5).width(), canvasControlSlots.get(5).height()).build();
        this.gridColsPlusButton = Button.builder(Component.literal("C+"), b -> {
            int step = isShiftDown() ? 5 : 1;
            gridCols = Math.min(80, gridCols + step);
            gridOverlayTicks = 120;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(6).x(), canvasControlSlots.get(6).y(), canvasControlSlots.get(6).width(), canvasControlSlots.get(6).height()).build();

        this.centerLinesToggleButton = Button.builder(Component.literal("Center: OFF"), b -> {
            centerLinesEnabled = !centerLinesEnabled;
            persistGridPrefs();
            syncGridButtons();
        }).bounds(canvasControlSlots.get(7).x(), canvasControlSlots.get(7).y(), canvasControlSlots.get(7).width(), canvasControlSlots.get(7).height()).build();

        this.presetPrevButton = Button.builder(Component.literal("Previous preset"), b -> cyclePreset(false)).bounds(canvasControlSlots.get(8).x(), canvasControlSlots.get(8).y(), canvasControlSlots.get(8).width(), canvasControlSlots.get(8).height()).build();
        this.presetNextButton = Button.builder(Component.literal("Next preset"), b -> cyclePreset(true)).bounds(canvasControlSlots.get(9).x(), canvasControlSlots.get(9).y(), canvasControlSlots.get(9).width(), canvasControlSlots.get(9).height()).build();
        this.presetNameField = new EditBox(this.font, canvasControlSlots.get(10).x(), canvasControlSlots.get(10).y(), canvasControlSlots.get(10).width(), canvasControlSlots.get(10).height(), Component.literal("Preset"));
        this.presetNameField.setMaxLength(40);
        this.presetNewButton = Button.builder(Component.literal("New preset"), b -> createPresetFromField()).bounds(canvasControlSlots.get(11).x(), canvasControlSlots.get(11).y(), canvasControlSlots.get(11).width(), canvasControlSlots.get(11).height()).build();
        this.presetRenameButton = Button.builder(Component.literal("Rename preset"), b -> renamePresetFromField()).bounds(canvasControlSlots.get(12).x(), canvasControlSlots.get(12).y(), canvasControlSlots.get(12).width(), canvasControlSlots.get(12).height()).build();
        this.presetDeleteButton = Button.builder(Component.literal("Delete preset"), b -> {
            MacroHudDataHandler.deletePreset(MacroHudDataHandler.getActivePresetId());
            this.working = MacroHudDataHandler.getConfigCopy();
            syncExternalCanvasElementsFromSources();
            syncCanvasFields();
            syncGridButtons();
            syncPresetControls();
        }).bounds(canvasControlSlots.get(13).x(), canvasControlSlots.get(13).y(), canvasControlSlots.get(13).width(), canvasControlSlots.get(13).height()).build();

        ThemedWidgets.icon(this.canvasMenuButton, "menu");
        this.canvasMenuButton.setMessage(Component.literal("Menu"));
        ThemedWidgets.icon(this.gridColsMinusButton, "minus");
        this.gridColsMinusButton.setMessage(Component.literal("Fewer columns"));
        ThemedWidgets.icon(this.gridColsPlusButton, "plus");
        this.gridColsPlusButton.setMessage(Component.literal("More columns"));
        ThemedWidgets.icon(this.gridRowsMinusButton, "minus");
        this.gridRowsMinusButton.setMessage(Component.literal("Fewer rows"));
        ThemedWidgets.icon(this.gridRowsPlusButton, "plus");
        this.gridRowsPlusButton.setMessage(Component.literal("More rows"));
        ThemedWidgets.icon(this.presetPrevButton, "chevron_left");
        ThemedWidgets.icon(this.presetNextButton, "chevron_right");
        ThemedWidgets.icon(this.presetNewButton, "plus");
        ThemedWidgets.icon(this.presetRenameButton, "pencil");
        ThemedWidgets.icon(ThemedWidgets.danger(this.presetDeleteButton), "trash");

        this.quickField = new EditBox(this.font, 8, this.height - 38, 280, 18, Component.literal("Quick Edit"));
        this.quickField.setHint(Component.literal("Text (first line)"));
        this.quickField.setMaxLength(300);
        this.macroField = new EditBox(this.font, 292, this.height - 38, 120, 18, Component.literal("Macro Id"));
        this.macroField.setHint(Component.literal("Macro id"));
        this.macroField.setMaxLength(120);
        this.actionField = new EditBox(this.font, 416, this.height - 38, 180, 18, Component.literal("Action"));
        this.actionField.setHint(Component.literal("Action / script"));
        this.actionField.setMaxLength(32767);

        this.backgroundToggle = Button.builder(Component.literal("BG: OFF"), b -> {
            if (isVanillaCanvasMode()) {
                toggleVanillaPreviewMode();
                return;
            }
            if (selected != null) {
                selected.drawBackground = !selected.drawBackground;
                ensureVisibleBackground(selected);
                syncStyleButtons();
            }
        }).bounds(this.width - 316, this.height - 38, 74, 18).build();

        this.borderToggle = Button.builder(Component.literal("Border: OFF"), b -> {
            if (isVanillaCanvasMode()) {
                if (selected != null && isVanillaHudProxy(selected)) {
                    toggleVanillaProxyDisplay(selected);
                    syncCanvasFields();
                }
                return;
            }
            if (selected != null) {
                cycleBorderSetting(selected, true);
                syncStyleButtons();
            }
        }).bounds(this.width - 238, this.height - 38, 78, 18).build();

        this.editButton = Button.builder(Component.literal("Edit"), b -> {
                    if (!isVanillaCanvasMode()) {
                        openAdvancedModal();
                    }
                })
                .bounds(this.width - 80, this.height - 38, 72, 18).build();

        this.canvasWidgets.add(canvasMenuButton);
        this.canvasWidgets.add(canvasModeToggleButton);
        this.canvasWidgets.add(addElement);
        this.canvasWidgets.add(deleteButton);
        this.canvasWidgets.add(gridToggleButton);
        this.canvasWidgets.add(gridRowsMinusButton);
        this.canvasWidgets.add(gridRowsPlusButton);
        this.canvasWidgets.add(gridColsMinusButton);
        this.canvasWidgets.add(gridColsPlusButton);
        this.canvasWidgets.add(centerLinesToggleButton);
        this.canvasWidgets.add(presetPrevButton);
        this.canvasWidgets.add(presetNextButton);
        this.canvasWidgets.add(presetNameField);
        this.canvasWidgets.add(presetNewButton);
        this.canvasWidgets.add(presetRenameButton);
        this.canvasWidgets.add(presetDeleteButton);
        this.canvasWidgets.add(quickField);
        this.canvasWidgets.add(macroField);
        this.canvasWidgets.add(actionField);
        this.canvasWidgets.add(backgroundToggle);
        this.canvasWidgets.add(borderToggle);
        this.canvasWidgets.add(editButton);
        addRenderableWidget(canvasMenuButton);
        addRenderableWidget(addElement);
        addRenderableWidget(canvasModeToggleButton);
        addRenderableWidget(deleteButton);
        addRenderableWidget(gridToggleButton);
        addRenderableWidget(gridRowsMinusButton);
        addRenderableWidget(gridRowsPlusButton);
        addRenderableWidget(gridColsMinusButton);
        addRenderableWidget(gridColsPlusButton);
        addRenderableWidget(centerLinesToggleButton);
        addRenderableWidget(presetPrevButton);
        addRenderableWidget(presetNextButton);
        addRenderableWidget(presetNameField);
        addRenderableWidget(presetNewButton);
        addRenderableWidget(presetRenameButton);
        addRenderableWidget(presetDeleteButton);
        addRenderableWidget(quickField);
        addRenderableWidget(macroField);
        addRenderableWidget(actionField);
        addRenderableWidget(backgroundToggle);
        addRenderableWidget(borderToggle);
        addRenderableWidget(editButton);

        KbLayout kb = keyboardLayout();
        Button gameToggle = Button.builder(Component.literal("Game: " + (showGameKeybinds ? "ON" : "OFF")), b -> {
            showGameKeybinds = !showGameKeybinds;
            b.setMessage(Component.literal("Game: " + (showGameKeybinds ? "ON" : "OFF")));
        }).bounds(kb.game().x(), kb.game().y(), kb.game().width(), kb.game().height()).build();

        this.kbNameField = new EditBox(this.font, kb.name().x(), kb.name().y(), kb.name().width(), kb.name().height(), Component.literal("Macro Name"));
        this.kbNameField.setHint(Component.literal("Name"));
        this.kbCommandsField = new EditBox(this.font, kb.commands().x(), kb.commands().y(), kb.commands().width(), kb.commands().height(), Component.literal("Commands (; separated)"));
        this.kbCommandsField.setHint(Component.literal("Use Build... to add commands"));
        this.kbCommandsField.setEditable(false);
        this.kbDelayField = new EditBox(this.font, kb.delay().x(), kb.delay().y(), kb.delay().width(), kb.delay().height(), Component.literal("Delay Ticks"));
        this.kbDelayField.setHint(Component.literal("Delay"));
        this.kbNameField.setMaxLength(80);
        this.kbCommandsField.setMaxLength(500);
        this.kbDelayField.setMaxLength(6);

        this.bindPicker = new KeybindActionPicker(this, this::rebuildBindingMaps);
        addRenderableWidget(this.bindPicker.createSearch(this.font));
        this.kbBindButton = Button.builder(Component.literal("Bind\u2026"), b -> {
            if (selectedKey >= 0) {
                this.bindPicker.open(selectedKey);
            }
        }).bounds(kb.game().x() - Theme.GAP_S - 54, kb.game().y(), 54, kb.game().height()).build();
        this.kbBindButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Pick a game action to also trigger from the selected key")));
        this.kbSearchField = new EditBox(this.font, kb.kbX() + kb.kbW() - 130, kb.kbY(), 130, Theme.CONTROL_H,
                Component.literal("Find keys"));
        this.kbSearchField.setHint(Component.literal("Find action\u2026"));
        this.kbSearchField.setMaxLength(40);
        this.keyboardWidgets.add(kbSearchField);
        addRenderableWidget(kbBindButton);
        addRenderableWidget(kbSearchField);

        Button kbEditCommands = Button.builder(Component.literal("Build..."), b -> openKeyboardCommandsModal())
                .bounds(kb.edit().x(), kb.edit().y(), kb.edit().width(), kb.edit().height()).build();
        Button kbSave = ThemedWidgets.primary(Button.builder(Component.literal("Save"), b -> saveKeyboardMacro())
                .bounds(kb.save().x(), kb.save().y(), kb.save().width(), kb.save().height()).build());
        Button kbNew = Button.builder(Component.literal("+ New"), b -> createKeyboardMacro())
                .bounds(kb.add().x(), kb.add().y(), kb.add().width(), kb.add().height()).build();
        Button kbDelete = ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> deleteKeyboardMacro())
                .bounds(kb.delete().x(), kb.delete().y(), kb.delete().width(), kb.delete().height()).build());

        this.keyboardGameToggleButton = gameToggle;
        this.keyboardWidgets.add(gameToggle);
        this.kbCloseButton = Button.builder(Component.literal("×"), b -> {
            this.kbPanelOpen = false;
            refreshTabWidgetVisibility();
        }).bounds(kb.cardX() + kb.cardW() - Theme.GAP_M - 14, kb.cardY() + Theme.GAP_M, 14, Theme.CONTROL_H).build();
        this.kbCloseButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Close editor")));
        this.kbPanelWidgets.clear();
        this.kbPanelWidgets.addAll(List.of(kbBindButton, kbNameField, kbCommandsField, kbDelayField, kbSave, kbDelete,
                kbEditCommands, kbNew, kbCloseButton));
        addRenderableWidget(kbCloseButton);
        addRenderableWidget(gameToggle);
        addRenderableWidget(kbNameField);
        addRenderableWidget(kbCommandsField);
        addRenderableWidget(kbDelayField);
        addRenderableWidget(kbSave);
        addRenderableWidget(kbDelete);
        addRenderableWidget(kbEditCommands);
        addRenderableWidget(kbNew);

        initPlaceholderWidgets();

        Button clearCmdHistoryButton = Button.builder(
                        Component.literal("Clear History"),
                        b -> {
                            CommandHistoryManager.clearHistory();
                            refreshHistoryLists();
                        })
                .bounds(contentRight() - 88, contentTop(), 88, Theme.CONTROL_H).build();
        Button clearMsgHistoryButton = Button.builder(
                        Component.literal("Clear History"),
                        b -> {
                            MessageHistoryManager.clearHistory();
                            refreshHistoryLists();
                        })
                .bounds(contentRight() - 88, contentTop(), 88, Theme.CONTROL_H).build();
        initListToolbarWidgets();
        ThemedWidgets.danger(clearCmdHistoryButton);
        ThemedWidgets.danger(this.deleteButton);
        ThemedWidgets.danger(this.presetDeleteButton);
        ThemedWidgets.danger(clearMsgHistoryButton);
        this.cmdHistoryWidgets.add(clearCmdHistoryButton);
        this.msgHistoryWidgets.add(clearMsgHistoryButton);
        addRenderableWidget(clearCmdHistoryButton);
        addRenderableWidget(clearMsgHistoryButton);

        initMacrosWidgets();
        initAutomationWidgets();
        initScriptsWidgets();
        initSchematicsWidgets();
        initConfigurationWidgets();

        syncCanvasFields();
        syncGridButtons();
        syncPresetControls();
        syncKeyboardFields();
        setTab(this.tab);
    }

    private static final int SIDEBAR_NAV_TOP = 30;
    private static final int RAIL_W = 30;
    private static final int MIN_PAGE_WIDTH = 320;
    private static final int MIN_PAGE_HEIGHT = 240;
    private static final int RAIL_BELOW_WIDTH = 400;

    /** Width of the left navigation sidebar (hidden on the full-screen canvas). */
    int sidebarWidth() {
        return sidebarWidthFor(this.width);
    }

    /** Sidebar width for a screen of {@code screenWidth}: just wide enough for the longest label plus padding. */
    static int sidebarWidthFor(int screenWidth) {
        // On narrow screens (automatic GUI scale on a small window) the labels give way to icons.
        if (SIDEBAR_COLLAPSED_PREF || screenWidth < RAIL_BELOW_WIDTH) {
            return RAIL_W;
        }
        if (labelWidth < 0) {
            net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
            int longest = 0;
            for (Tab t : Tab.values()) {
                longest = Math.max(longest, font.width(t.navLabel));
            }
            labelWidth = longest;
        }
        // button inset + icon + gap + longest label + right padding, inside a gutter on each side
        return Theme.GAP_M * 2 + 8 + me.m0dii.gui.theme.NavIcons.SIZE + 5 + labelWidth + Theme.GAP_M;
    }

    private static int labelWidth = -1;

    /** Brings the workbench back on {@code next}; used by the sidebar of screens that sit beside it. */
    void openTab(Tab next) {
        this.tab = next;
        net.minecraft.client.Minecraft.getInstance().gui.setScreen(this);
    }

    Screen parentScreen() {
        return this.parent;
    }

    /** Whether the sidebar shows icons only, which leaves the pages room to breathe. */
    /** The canvas edits the real HUD, so it keeps the player's GUI scale; the pages need the baseline room. */
    @Override
    public int minGuiWidth() {
        return this.tab == Tab.CANVAS ? 1 : this.tab == Tab.KEYBOARD ? 400 : MIN_PAGE_WIDTH;
    }

    @Override
    public int minGuiHeight() {
        return this.tab == Tab.CANVAS ? 1 : MIN_PAGE_HEIGHT;
    }

    boolean railOnly() {
        return SIDEBAR_COLLAPSED_PREF || this.width < RAIL_BELOW_WIDTH;
    }

    private static final int NAV_BAR_W = 3;
    static int navScroll;
    private final List<SidebarNavButton> navItems = new ArrayList<>();

    private int navPitch() {
        return navItemHeight() + 1;
    }

    /** How many tabs fit between the top of the list and the collapse button. */
    private int navVisibleCount() {
        int area = this.height - SIDEBAR_NAV_TOP - Theme.CONTROL_H - Theme.GAP_S * 2;
        return Math.clamp(area / navPitch(), 1, Tab.values().length);
    }

    private boolean navScrollable() {
        return navVisibleCount() < Tab.values().length;
    }

    private void revealNavTab() {
        int index = this.tab.ordinal();
        int visible = navVisibleCount();
        if (index < navScroll) {
            navScroll = index;
        } else if (index >= navScroll + visible) {
            navScroll = index - visible + 1;
        }
    }

    /** Places the tab buttons for the current scroll position and hides the ones scrolled out. */
    private void layoutNav(boolean show) {
        int visible = navVisibleCount();
        navScroll = Math.clamp(navScroll, 0, Tab.values().length - visible);
        for (int i = 0; i < this.navItems.size(); i++) {
            SidebarNavButton button = this.navItems.get(i);
            boolean in = show && i >= navScroll && i < navScroll + visible;
            button.setY(SIDEBAR_NAV_TOP + (i - navScroll) * navPitch());
            button.visible = in;
            button.active = in;
        }
    }

    private int navBarX() {
        return sidebarWidth() - NAV_BAR_W - 2;
    }

    private void renderNavBar(GuiGraphicsExtractor context) {
        if (!navScrollable()) {
            return;
        }
        int total = Tab.values().length;
        int visible = navVisibleCount();
        int trackH = visible * navPitch();
        int thumbH = Math.max(10, trackH * visible / total);
        if (this.navDrag.active()) {
            int next = this.navDrag.drag(SIDEBAR_NAV_TOP, trackH, thumbH, total - visible, navScroll);
            if (next != navScroll) {
                navScroll = next;
                layoutNav(true);
            }
        }
        int thumbY = SIDEBAR_NAV_TOP + (trackH - thumbH) * navScroll / Math.max(1, total - visible);
        context.fill(navBarX(), SIDEBAR_NAV_TOP, navBarX() + NAV_BAR_W, SIDEBAR_NAV_TOP + trackH, Theme.DIVIDER);
        context.fill(navBarX(), thumbY, navBarX() + NAV_BAR_W, thumbY + thumbH,
                me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.navDrag.active(), navBarX(), thumbY, NAV_BAR_W, thumbH));
    }

    /** Wheel over the sidebar, or a click on its bar, moves the list; true when it was handled. */
    private boolean scrollNav(double mouseX, double verticalAmount) {
        if (this.tab == Tab.CANVAS || !navScrollable() || mouseX >= sidebarWidth()) {
            return false;
        }
        navScroll -= verticalAmount > 0 ? 1 : -1;
        layoutNav(true);
        return true;
    }

    private boolean clickNavBar(double mouseX, double mouseY) {
        if (this.tab == Tab.CANVAS || !navScrollable() || mouseX < navBarX() - 2 || mouseX >= sidebarWidth()
                || mouseY < SIDEBAR_NAV_TOP || mouseY >= SIDEBAR_NAV_TOP + navVisibleCount() * navPitch()) {
            return false;
        }
        int total = Tab.values().length;
        int visible = navVisibleCount();
        int trackH = visible * navPitch();
        int thumbH = Math.max(10, trackH * visible / total);
        int thumbY = SIDEBAR_NAV_TOP + (trackH - thumbH) * navScroll / Math.max(1, total - visible);
        navScroll = this.navDrag.pressAndScroll(mouseY, SIDEBAR_NAV_TOP, trackH, thumbH, thumbY, total - visible);
        layoutNav(true);
        return true;
    }

    private final me.m0dii.gui.local.ScrollbarDrag navDrag = new me.m0dii.gui.local.ScrollbarDrag();

    private int navItemHeight() {
        int available = this.height - SIDEBAR_NAV_TOP - Theme.CONTROL_H - Theme.GAP_S * 2;
        return Math.clamp(available / Tab.values().length - 1, 14, 20);
    }

    /** Content area of non-canvas tabs, right of the sidebar and below the page header. */
    int contentLeft() {
        return sidebarWidth() + Theme.GAP_L;
    }

    int contentTop() {
        return HEADER_H + Theme.GAP_M;
    }

    int contentRight() {
        return this.width - Theme.GAP_L;
    }

    int contentBottom() {
        return this.height - Theme.GAP_M;
    }

    int contentWidth() {
        return contentRight() - contentLeft();
    }

    int contentHeight() {
        return contentBottom() - contentTop();
    }

    private void placeHeaderButtons() {
        int headerButtonW = 56;
        int doneX = this.width - Theme.GAP_L - headerButtonW;
        int saveX = doneX - Theme.GAP_S - headerButtonW;
        int y = (HEADER_H - Theme.CONTROL_H) / 2;
        this.headerSaveButton.setX(saveX);
        this.headerSaveButton.setY(y);
        this.headerSaveButton.setWidth(headerButtonW);
        this.headerDoneButton.setX(doneX);
        this.headerDoneButton.setY(y);
        this.headerDoneButton.setWidth(headerButtonW);
    }

    private void renderShell(GuiGraphicsExtractor context) {
        if (this.tab == Tab.CANVAS) {
            return;
        }
        placeHeaderButtons();
        int sidebarW = sidebarWidth();
        context.fill(0, 0, sidebarW, this.height, Theme.SIDEBAR);
        ThemeDraw.vDivider(context, sidebarW, 0, this.height);
        renderNavBar(context);
        if (railOnly()) {
            context.text(this.font, "M0", (sidebarW - this.font.width("M0")) / 2, 11, Theme.ACCENT, false);
        } else {
            context.text(this.font, "M0", Theme.GAP_M + 8, 11, Theme.ACCENT, false);
            context.text(this.font, "DevTools", Theme.GAP_M + 8 + this.font.width("M0 "), 11, Theme.TEXT, false);
        }

        int left = contentLeft();
        int titleRight = this.width - Theme.GAP_L - 56 * 2 - Theme.GAP_S - Theme.GAP_M;
        context.text(this.font, ThemeDraw.fit(this.font, this.tab.label, titleRight - left), left, 7, Theme.TEXT, false);
        context.text(this.font, ThemeDraw.fit(this.font, this.tab.subtitle, titleRight - left), left, 19, Theme.TEXT_MUTED, false);
        ThemeDraw.hDivider(context, sidebarW + 1, HEADER_H, this.width - sidebarW - 1);
    }

    private void setTab(Tab next) {
        if (next == Tab.AUTOMATION) {
            // The rule editor is its own screen now; Esc / Save bring the user back here.
            net.minecraft.client.Minecraft.getInstance().gui.setScreen(new AutomationEditorScreen(this));
            return;
        }
        if (this.tab == Tab.CANVAS && next != Tab.CANVAS) {
            canvasDirtyCheckedAt = 0;
            canvasLeftUnsaved = hasUnsavedCanvasChanges();
            persistVanillaCanvasElements();
        }
        if (this.tab == Tab.KEYBOARD && next != Tab.KEYBOARD) {
            saveKeyboardMacro();
        }
        if (this.tab == Tab.MACROS && next != Tab.MACROS && this.macrosTabController != null) {
            this.macrosTabController.commitAll();
        }
        if (this.tab == Tab.AUTOMATION && next != Tab.AUTOMATION && this.automationTabController != null) {
            this.automationTabController.commitAll();
        }

        this.tab = next;
        this.canvasNavOpen = false;
        boolean canvas = next == Tab.CANVAS;
        boolean keyboard = next == Tab.KEYBOARD;
        boolean macros = next == Tab.MACROS;
        boolean automation = next == Tab.AUTOMATION;
        boolean placeholders = next == Tab.PLACEHOLDERS;

        refreshTabWidgetVisibility();

        if (canvas) {
            if (isVanillaCanvasMode()) {
                syncVanillaCanvasElementsFromSettings();
            }
            refreshCanvasChromeVisibility();
            syncCanvasFields();
        } else if (keyboard) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            rebuildBindingMaps();
            rebuildKeyboardGrid();
            syncKeyboardFields();
        } else if (macros) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.macrosTabController != null) {
                this.macrosTabController.reloadFromStore(this.selectedMacroId);
            }
        } else if (automation) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.automationTabController != null) {
                this.automationTabController.reloadFromEngine(null);
            }
        } else if (placeholders) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            syncPlaceholderSearchButton();
        } else if (next == Tab.ENTITY_RADAR) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            entityRadarScroll = 0;
        } else if (next == Tab.COMMAND_HISTORY) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            refreshHistoryLists();
        } else if (next == Tab.MESSAGE_HISTORY) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            refreshHistoryLists();
        } else if (next == Tab.CONFIGURATION) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            syncConfigurationControls();
        } else if (next == Tab.SCRIPTS) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.scriptsTabController != null) {
                this.scriptsTabController.reload();
            }
        } else if (next == Tab.XRAY) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.xrayTabController != null) {
                this.xrayTabController.refresh();
            }
        } else if (next == Tab.AUTOPILOT) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.autopilotTabController != null) {
                this.autopilotTabController.refresh();
            }
        } else if (next == Tab.PROFILER) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.profilerTabController != null) {
                this.profilerTabController.refresh();
            }
        } else if (next == Tab.REGISTRIES) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.registryTabController != null) {
                this.registryTabController.refresh();
            }
        } else if (next == Tab.PACKETS) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
        } else if (next == Tab.WAYPOINTS) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.waypointsTabController != null) {
                this.waypointsTabController.refresh();
            }
        } else if (next == Tab.SCHEMATICS) {
            applyQuickEdit();
            closeInspector();
            closeKeyboardCommandsModal();
            dragging = false;
            if (this.schematicsTabController != null) {
                this.schematicsTabController.reload();
            }
        }
        // The canvas keeps the real GUI scale, the other pages need room: follow the page.
        me.m0dii.gui.theme.MinGuiSize.refresh();
    }

    private void refreshTabWidgetVisibility() {
        boolean canvasTab = this.tab == Tab.CANVAS;
        boolean keyboardTab = this.tab == Tab.KEYBOARD;
        boolean macrosTab = this.tab == Tab.MACROS;
        boolean automationTab = this.tab == Tab.AUTOMATION;
        boolean placeholdersTab = this.tab == Tab.PLACEHOLDERS;
        boolean entityRadarTab = this.tab == Tab.ENTITY_RADAR;
        boolean cmdHistoryTab = this.tab == Tab.COMMAND_HISTORY;
        boolean msgHistoryTab = this.tab == Tab.MESSAGE_HISTORY;
        boolean configTab = this.tab == Tab.CONFIGURATION;
        // In canvas, F1 controls visibility; in other tabs controls are always visible.
        boolean showChrome = !canvasTab || canvasChromeVisible;

        setWidgetState(topBarWidgets, showChrome);
        setWidgetState(navWidgets, !canvasTab);
        layoutNav(!canvasTab);
        setWidgetState(canvasWidgets, canvasTab && showChrome);
        setWidgetState(keyboardWidgets, keyboardTab);
        setWidgetState(kbPanelWidgets, keyboardTab && keyboardPanelVisible());
        setWidgetState(macroManagerWidgets, macrosTab);
        setWidgetState(automationWidgets, automationTab);
        setWidgetState(placeholderWidgets, placeholdersTab);
        setWidgetState(entityRadarWidgets, entityRadarTab);
        setWidgetState(cmdHistoryWidgets, cmdHistoryTab);
        setWidgetState(msgHistoryWidgets, msgHistoryTab);
        setWidgetState(configWidgets, configTab);
        setWidgetState(scriptsWidgets, this.tab == Tab.SCRIPTS);
        setWidgetState(schematicsWidgets, this.tab == Tab.SCHEMATICS);
        setWidgetState(waypointsWidgets, this.tab == Tab.WAYPOINTS);
        setWidgetState(xrayWidgets, this.tab == Tab.XRAY);
        setWidgetState(autopilotWidgets, this.tab == Tab.AUTOPILOT);
        setWidgetState(profilerWidgets, this.tab == Tab.PROFILER);
        setWidgetState(registryWidgets, this.tab == Tab.REGISTRIES);
        setWidgetState(packetsWidgets, this.tab == Tab.PACKETS);
    }

    private static void setWidgetState(List<AbstractWidget> widgets, boolean visible) {
        for (AbstractWidget widget : widgets) {
            widget.visible = visible;
            widget.active = visible;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        boolean automationOverlayOpen = this.tab == Tab.AUTOMATION
                && this.automationTabController != null
                && this.automationTabController.hasOverlayOpen();
        int effectiveMouseX = automationOverlayOpen ? -10_000 : mouseX;
        int effectiveMouseY = automationOverlayOpen ? -10_000 : mouseY;
        context.fill(0, 0, this.width, this.height, this.tab == Tab.CANVAS ? 0xB00B0D11 : Theme.SCRIM);
        renderShell(context);

        if (this.tab == Tab.CANVAS) {
            renderCanvasTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.KEYBOARD) {
            renderKeyboardTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.MACROS) {
            renderMacrosTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.AUTOMATION) {
            renderAutomationTab(context, effectiveMouseX, effectiveMouseY);
        } else if (this.tab == Tab.ENTITY_RADAR) {
            renderEntityRadarTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.COMMAND_HISTORY) {
            renderCommandHistoryTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.MESSAGE_HISTORY) {
            renderMessageHistoryTab(context, mouseX, mouseY);
        } else if (this.tab == Tab.CONFIGURATION) {
            renderConfigurationTab(context);
        } else if (this.tab == Tab.SCRIPTS) {
            if (this.scriptsTabController != null) {
                this.scriptsTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.XRAY) {
            if (this.xrayTabController != null) {
                this.xrayTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.AUTOPILOT) {
            if (this.autopilotTabController != null) {
                this.autopilotTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.PROFILER) {
            if (this.profilerTabController != null) {
                this.profilerTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.REGISTRIES) {
            if (this.registryTabController != null) {
                this.registryTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.PACKETS) {
            if (this.packetsTabController != null) {
                this.packetsTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.WAYPOINTS) {
            if (this.waypointsTabController != null) {
                this.waypointsTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else if (this.tab == Tab.SCHEMATICS) {
            if (this.schematicsTabController != null) {
                this.schematicsTabController.extractRenderState(context, mouseX, mouseY);
            }
        } else {
            renderPlaceholdersTab(context, mouseX, mouseY);
        }

        // Draw normal widgets first.
        super.extractRenderState(context, effectiveMouseX, effectiveMouseY, delta);

        if (this.tab == Tab.AUTOMATION && this.automationTabController != null) {
            this.automationTabController.renderOverlay(context, mouseX, mouseY);
        }

        float modalScale = modalSpaceScale();
        int modalMouseX = Math.round(mouseX / modalScale);
        int modalMouseY = Math.round(mouseY / modalScale);
        if (modalScale < 1f) {
            context.pose().pushMatrix();
            context.pose().scale(modalScale, modalScale);
        }
        inModalSpace(() -> {
            renderModals(context, modalMouseX, modalMouseY);
            return null;
        });
        if (modalScale < 1f) {
            context.pose().popMatrix();
        }
        if (this.bindPicker != null && this.bindPicker.isOpen()) {
            context.nextStratum();
            this.bindPicker.render(context, this.font, mouseX, mouseY);
        }
        if (this.tab == Tab.CANVAS && this.canvasNavOpen && canvasChromeVisible) {
            // Drawn after the widgets so the menu sits above the toolbar.
            renderCanvasNavMenu(context, mouseX, mouseY);
        }
        followSelectionWithInspector();
        if (inspector != null && !kbCommandsModalOpen) {
            context.nextStratum();
            inspector.render(context, this.font, mouseX, mouseY, this.width, this.height, this.leftMouseDown);
        }
        if (this.tab == Tab.CANVAS && addElementModalOpen && !kbCommandsModalOpen) {
            context.nextStratum();
            renderAddElementModal(context, mouseX, mouseY);
        }
    }

    // ---- element settings panel -----------------------------------------------------------------------------------

    private void openAdvancedModal() {
        if (selected == null || isVanillaHudProxy(selected)) {
            return;
        }
        applyQuickEdit();
        if (inspector == null) {
            chromeVisibleBeforeInspector = canvasChromeVisible;
            inspector = new InspectorPanel(new InspectorHost(), this::closeInspector, this::deleteInspected);
        }
        inspector.open(selected, resolveElementX(selected) + selected.width / 2, this.width);
        this.addElementModalOpen = false;
        this.canvasNavOpen = false;
        // The toolbars make way for the panel, so that the whole canvas previews the changes.
        this.canvasChromeVisible = false;
        refreshCanvasChromeVisibility();
        setFocused(null);
    }

    private void closeInspector() {
        if (inspector == null) {
            return;
        }
        inspector.unfocus();
        inspector = null;
        canvasChromeVisible = chromeVisibleBeforeInspector;
        refreshCanvasChromeVisibility();
        syncCanvasFields();
    }

    private void deleteInspected() {
        MacroHudDataHandler.HudElement target = inspector == null ? null : inspector.element();
        closeInspector();
        if (target != null) {
            removeCanvasElements(Set.of(target.id));
            selectedElementIds.clear();
            this.selected = null;
            syncCanvasFields();
        }
    }

    /** The panel follows the selection, and closes when nothing it can edit is selected. */
    private void followSelectionWithInspector() {
        if (inspector == null) {
            return;
        }
        if (this.tab != Tab.CANVAS || selected == null || isVanillaCanvasMode() || isVanillaHudProxy(selected)) {
            closeInspector();
        } else if (inspector.element() != selected) {
            inspector.retarget(selected);
        }
    }

    private final class InspectorHost implements ElementInspectorModel.Host {
        @Override
        public ElementInspectorModel.External external(MacroHudDataHandler.HudElement element) {
            if (isSecondaryChatProxy(element)) {
                return ElementInspectorModel.External.SECONDARY_CHAT;
            }
            if (isNbtInspectorProxy(element)) {
                return ElementInspectorModel.External.NBT_INSPECTOR;
            }
            if (isPickupNotifierProxy(element)) {
                return ElementInspectorModel.External.PICKUP_NOTIFIER;
            }
            return isMinimapProxy(element)
                    ? ElementInspectorModel.External.MINIMAP : ElementInspectorModel.External.NONE;
        }

        @Override
        public void reanchor(MacroHudDataHandler.HudElement element, MacroHudDataHandler.Anchor anchor) {
            int screenX = resolveElementX(element);
            int screenY = resolveElementY(element);
            element.anchor = anchor;
            setElementScreenPosition(element, screenX, screenY);
            clampElementToCanvas(element);
        }

        @Override
        public void keepOnScreen(MacroHudDataHandler.HudElement element) {
            clampElementToCanvas(element);
        }

        @Override
        public List<MacroHudDataHandler.HudElement> groupsFor(MacroHudDataHandler.HudElement element) {
            List<MacroHudDataHandler.HudElement> groups = new ArrayList<>();
            for (MacroHudDataHandler.HudElement candidate : activeCanvasElements()) {
                if (candidate != null && candidate != element
                        && candidate.type == MacroHudDataHandler.ElementType.GROUP_BOX
                        && !hasAncestorIn(candidate, Set.of(element.id))) {
                    groups.add(candidate);
                }
            }
            return groups;
        }

        @Override
        public void setParent(MacroHudDataHandler.HudElement element, String parentId) {
            int screenX = resolveElementX(element);
            int screenY = resolveElementY(element);
            element.parentId = parentId == null ? "" : parentId;
            if (!element.parentId.isEmpty()) {
                element.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
            }
            setElementScreenPosition(element, screenX, screenY);
        }

        @Override
        public Map<String, MacroHudDataHandler.HudElement> templates() {
            if (working.templates == null) {
                working.templates = new LinkedHashMap<>();
            }
            return working.templates;
        }

        @Override
        public boolean moduleActive(MacroHudDataHandler.HudElement element) {
            return getExternalProxyRenderState(element) == ExternalProxyRenderState.ACTIVE;
        }

        @Override
        public void enableModule(MacroHudDataHandler.HudElement element) {
            enableModuleOf(external(element));
        }

        void enableModuleOf(ElementInspectorModel.External kind) {
            switch (kind) {
                case SECONDARY_CHAT -> SecondaryChatSettings.updateAndSave(() -> {
                    SecondaryChatSettings.get().enabled = true;
                    SecondaryChatSettings.get().showOverlay = true;
                });
                case NBT_INSPECTOR -> NBTInfoHudModule.INSTANCE.setEnabled(true);
                case PICKUP_NOTIFIER -> ItemPickupNotifierModule.INSTANCE.setEnabled(true);
                case MINIMAP -> MinimapModule.INSTANCE.setEnabled(true);
                case NONE -> {
                    // elements of the canvas itself are always active
                }
            }
        }
    }

    private void renderCanvasTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        applyQuickEdit();
        updateDragging(mouseX, mouseY);

        if (gridEnabled || gridOverlayTicks > 0) {
            drawGridOverlay(context);
            if (gridOverlayTicks > 0) {
                gridOverlayTicks--;
            }
        }
        if (centerLinesEnabled) {
            drawCenterLinesOverlay(context);
        }

        for (MacroHudDataHandler.HudElement element : HudElementUtils.sortedByLayer(activeCanvasElements())) {
            if (element.visible) {
                drawCanvasElement(context, element);
            }
        }
        drawSnapGuides(context);

        renderCanvasChrome(context, mouseX, mouseY);
    }

    private static final int CANVAS_MARGIN = 6;
    private static final int CANVAS_BAR_PAD = 4;

    private int preferredWidth(AbstractWidget widget) {
        if (ThemedWidgets.iconOf(widget) != null) {
            return Theme.CONTROL_H;
        }
        String message = widget.getMessage().getString();
        if (message.matches(".*:\\s*(ON|OFF)$")) {
            return this.font.width(message.replaceAll(":\\s*(ON|OFF)$", "")) + 34;
        }
        return Math.max(Theme.CONTROL_H, this.font.width(message) + 14);
    }

    /**
     * Lays out the floating canvas toolbar (top) and inspector bar (bottom) for the current window size and widget
     * labels. Groups wrap onto extra toolbar rows when they do not fit.
     */
    private void layoutCanvasChrome() {
        this.toolbarLabels.clear();
        this.canvasBarRects.clear();
        if (!canvasChromeVisible) {
            return;
        }
        int gap = Theme.GAP_S;
        int h = Theme.CONTROL_H;
        int barX = CANVAS_MARGIN;
        int barW = this.width - CANVAS_MARGIN * 2;
        int innerX = barX + CANVAS_BAR_PAD;
        int innerW = barW - CANVAS_BAR_PAD * 2;

        List<List<ToolbarItem>> groups = new ArrayList<>();
        groups.add(List.of(ToolbarItem.of(canvasMenuButton, h), ToolbarItem.of(canvasModeToggleButton, preferredWidth(canvasModeToggleButton)),
                ToolbarItem.of(canvasAddButton, preferredWidth(canvasAddButton))));
        List<ToolbarItem> gridGroup = new ArrayList<>();
        gridGroup.add(ToolbarItem.of(gridToggleButton, preferredWidth(gridToggleButton)));
        if (gridEnabled) {
            gridGroup.add(ToolbarItem.of(gridColsMinusButton, Theme.CONTROL_H));
            gridGroup.add(ToolbarItem.text(gridCols + " cols", this.font.width("88 cols") + 4));
            gridGroup.add(ToolbarItem.of(gridColsPlusButton, Theme.CONTROL_H));
            gridGroup.add(ToolbarItem.of(gridRowsMinusButton, Theme.CONTROL_H));
            gridGroup.add(ToolbarItem.text(gridRows + " rows", this.font.width("88 rows") + 4));
            gridGroup.add(ToolbarItem.of(gridRowsPlusButton, Theme.CONTROL_H));
        }
        gridGroup.add(ToolbarItem.of(centerLinesToggleButton, preferredWidth(centerLinesToggleButton)));
        for (Button stepper : List.of(gridColsMinusButton, gridColsPlusButton, gridRowsMinusButton, gridRowsPlusButton)) {
            stepper.visible = gridEnabled;
        }
        groups.add(gridGroup);
        groups.add(List.of(ToolbarItem.of(presetPrevButton, Theme.CONTROL_H),
                ToolbarItem.of(presetNameField, PRESET_NAME_W), ToolbarItem.of(presetNextButton, Theme.CONTROL_H),
                ToolbarItem.of(presetNewButton, preferredWidth(presetNewButton)), ToolbarItem.of(presetRenameButton, preferredWidth(presetRenameButton)),
                ToolbarItem.of(presetDeleteButton, preferredWidth(presetDeleteButton))));
        List<ToolbarItem> right = List.of(ToolbarItem.of(headerSaveButton, Theme.CONTROL_H), ToolbarItem.of(headerDoneButton, Theme.CONTROL_H));
        int rightW = groupWidth(right, gap);

        // Before wrapping, try to keep one row by tightening the group spacing and narrowing the preset name.
        int groupGap = Theme.GAP_L;
        int groupsW = groups.stream().mapToInt(group -> groupWidth(group, gap)).sum();
        int overflow = groupsW + (groups.size() - 1) * groupGap + Theme.GAP_L + rightW - innerW;
        if (overflow > 0) {
            int shrink = Math.max(0, overflow - (groups.size() - 1) * (groupGap - gap));
            if (shrink <= PRESET_NAME_W - PRESET_NAME_MIN_W) {
                groupGap = gap;
                List<ToolbarItem> presets = new ArrayList<>(groups.getLast());
                presets.set(1, ToolbarItem.of(presetNameField, PRESET_NAME_W - shrink));
                groups.set(groups.size() - 1, presets);
            }
        }

        int rowY = CANVAS_MARGIN + CANVAS_BAR_PAD;
        int cursor = innerX;
        int rowLimit = innerX + innerW - rightW - Theme.GAP_L;
        int rows = 1;
        placeGroup(right, innerX + innerW - rightW, rowY, gap);
        for (List<ToolbarItem> group : groups) {
            int groupW = groupWidth(group, gap);
            int start = cursor == innerX ? cursor : cursor + groupGap;
            if (start + groupW > rowLimit && cursor != innerX) {
                rows++;
                rowY += h + gap;
                start = innerX;
                rowLimit = innerX + innerW;
            }
            cursor = placeGroup(group, start, rowY, gap);
        }
        int toolbarH = rows * h + (rows - 1) * gap + CANVAS_BAR_PAD * 2;
        this.canvasBarRects.add(new UiRect(barX, CANVAS_MARGIN, barW, toolbarH));

        // Bottom inspector bar: flexible text fields followed by fixed-width buttons. Without a selection there is
        // nothing to edit, so it is hidden (the vanilla preview mode keeps it for its toggle).
        if (selected == null && !isVanillaCanvasMode()) {
            for (EditBox field : List.of(quickField, macroField, actionField)) {
                field.visible = false;
                field.setFocused(false);
            }
            for (Button button : List.of(backgroundToggle, borderToggle, deleteButton, editButton)) {
                button.visible = false;
            }
            return;
        }
        // The macro and action fields are shown by the selection; the rest of the bar is always shown here.
        quickField.visible = true;
        for (Button button : List.of(backgroundToggle, borderToggle, deleteButton, editButton)) {
            button.visible = true;
        }
        List<EditBox> fields = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        if (quickField.visible) {
            fields.add(quickField);
            weights.add(3);
        }
        if (macroField.visible) {
            fields.add(macroField);
            weights.add(2);
        }
        if (actionField.visible) {
            fields.add(actionField);
            weights.add(3);
        }
        List<ToolbarItem> buttons = new ArrayList<>();
        for (Button button : List.of(backgroundToggle, borderToggle, deleteButton, editButton)) {
            if (button.visible) {
                buttons.add(ToolbarItem.of(button, preferredWidth(button)));
            }
        }
        int buttonsW = groupWidth(buttons, gap);
        int minFieldsW = fields.size() * 56 + Math.max(0, fields.size() - 1) * gap;
        boolean oneRow = minFieldsW + buttonsW + gap <= innerW;
        int bottomRows = oneRow || fields.isEmpty() || buttons.isEmpty() ? 1 : 2;
        int bottomH = bottomRows * h + (bottomRows - 1) * gap + CANVAS_BAR_PAD * 2;
        int bottomY = this.height - CANVAS_MARGIN - bottomH;
        int fieldsRowY = bottomY + CANVAS_BAR_PAD;
        int buttonsRowY = bottomRows == 2 ? fieldsRowY + h + gap : fieldsRowY;
        int fieldsW = oneRow ? innerW - buttonsW - (buttons.isEmpty() ? 0 : gap) : innerW;
        int totalWeight = weights.stream().mapToInt(Integer::intValue).sum();
        int fx = innerX;
        int available = fieldsW - Math.max(0, fields.size() - 1) * gap;
        for (int i = 0; i < fields.size(); i++) {
            int w = i == fields.size() - 1 ? innerX + fieldsW - fx : available * weights.get(i) / Math.max(1, totalWeight);
            resizeChromeWidget(fields.get(i), fx, fieldsRowY, Math.max(20, w));
            fx += w + gap;
        }
        placeGroup(buttons, innerX + innerW - buttonsW, buttonsRowY, gap);
        this.canvasBarRects.add(new UiRect(barX, bottomY, barW, bottomH));
    }

    private static void resizeChromeWidget(AbstractWidget widget, int x, int y, int width) {
        boolean resized = widget.getWidth() != width;
        widget.setX(x);
        widget.setY(y);
        widget.setWidth(width);
        // Every control in the bars has the same height, whatever it was created with.
        widget.setHeight(Theme.CONTROL_H);
        // A text field first created narrower keeps a stale scroll offset (showing nothing); reset it.
        if (resized && widget instanceof EditBox field && !field.isFocused()) {
            field.moveCursorToStart(false);
        }
    }

    private static int groupWidth(List<ToolbarItem> group, int gap) {
        int width = 0;
        for (ToolbarItem item : group) {
            width += item.width();
        }
        return width + Math.max(0, group.size() - 1) * gap;
    }

    /** @return the x just past the group's last item. */
    private int placeGroup(List<ToolbarItem> group, int x, int y, int gap) {
        int cursor = x;
        for (ToolbarItem item : group) {
            if (item.widget() != null) {
                resizeChromeWidget(item.widget(), cursor, y, item.width());
            } else {
                this.toolbarLabels.add(new ToolbarLabel(item.label(), cursor, y, item.width()));
            }
            cursor += item.width() + gap;
        }
        return cursor - gap;
    }

    private void renderCanvasChrome(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        layoutCanvasChrome();
        if (!canvasChromeVisible) {
            return;
        }
        for (UiRect bar : this.canvasBarRects) {
            ThemeDraw.box(context, bar.x(), bar.y(), bar.width(), bar.height(), 0xF0171B22);
            ThemeDraw.outline(context, bar.x(), bar.y(), bar.width(), bar.height(), Theme.BORDER);
        }
        for (ToolbarLabel label : this.toolbarLabels) {
            ThemeDraw.textCentered(context, this.font, label.text(), label.x(), label.y(), label.width(), Theme.CONTROL_H, Theme.TEXT_MUTED);
        }

        {
            UiRect top = this.canvasBarRects.get(0);
            UiRect bottom = this.canvasBarRects.size() >= 2 ? this.canvasBarRects.get(1) : null;
            String summary;
            if (selected != null) {
                summary = isVanillaHudProxy(selected)
                        ? vanillaSelectionSummary(selected)
                        : selected.type + "  \u00b7  " + selected.x + ", " + selected.y + "  \u00b7  " + selected.width + " \u00d7 " + selected.height;
            } else if (isVanillaCanvasMode()) {
                summary = "Drag a vanilla HUD element to move it; drag its corner to scale.  F1 hides the toolbar.";
            } else {
                summary = "Click an element to select it  \u00b7  Ctrl+click multi-select  \u00b7  Ctrl+C/V copy  \u00b7  Ctrl+Z undo  \u00b7  F1 hides the toolbar";
            }
            String shown = ThemeDraw.fit(this.font, summary, top.width() - Theme.GAP_M * 2);
            int textW = this.font.width(shown);
            int chipY = bottom != null ? bottom.y() - 14 : this.height - CANVAS_MARGIN - 12;
            ThemeDraw.box(context, top.x(), chipY, textW + Theme.GAP_M * 2, 12, 0xE0171B22);
            context.text(this.font, shown, top.x() + Theme.GAP_M, chipY + 2, selected != null ? Theme.TEXT : Theme.TEXT_MUTED, false);
        }

    }

    private static final int NAV_MENU_ROW_H = 16;
    private static final int NAV_MENU_MIN_ROW_H = 11;

    /** Row height that lets the whole menu fit under the button; shrinks at large GUI scales instead of running off screen. */
    private int navMenuRowH() {
        int room = this.height - canvasNavMenuY() - Theme.GAP_S * 3;
        int fit = room / Math.max(1, Tab.values().length);
        return Math.max(NAV_MENU_MIN_ROW_H, Math.min(NAV_MENU_ROW_H, fit));
    }

    private int navMenuW() {
        int widest = 0;
        for (Tab t : Tab.values()) {
            widest = Math.max(widest, this.font.width(t.label));
        }
        return Math.max(128, widest + 22 + Theme.GAP_M);
    }

    private int canvasNavMenuY() {
        return this.canvasMenuButton.getY() + this.canvasMenuButton.getHeight() + Theme.GAP_S;
    }

    private void renderCanvasNavMenu(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int rowH = navMenuRowH();
        int menuW = navMenuW();
        int x = this.canvasMenuButton.getX();
        int y = canvasNavMenuY();
        int h = Tab.values().length * rowH + Theme.GAP_S * 2;
        ThemeDraw.box(context, x, y, menuW, h, Theme.SIDEBAR);
        ThemeDraw.outline(context, x, y, menuW, h, Theme.BORDER_STRONG);
        int rowY = y + Theme.GAP_S;
        for (Tab tabDef : Tab.values()) {
            boolean current = tabDef == this.tab;
            boolean hovered = containsBox(mouseX, mouseY, x + 2, rowY, menuW - 4, rowH);
            if (current) {
                ThemeDraw.box(context, x + 2, rowY, menuW - 4, rowH, Theme.ACCENT_SOFT);
            } else if (hovered) {
                ThemeDraw.box(context, x + 2, rowY, menuW - 4, rowH, Theme.SURFACE_HOVER);
            }
            int textY = rowY + (rowH - 8) / 2;
            me.m0dii.gui.theme.NavIcons.draw(context, tabDef.icon, x + 6, rowY + (rowH - me.m0dii.gui.theme.NavIcons.SIZE) / 2,
                    current ? Theme.ACCENT_TEXT : Theme.TEXT_DIM);
            context.text(this.font, tabDef.label, x + 22, textY, current || hovered ? Theme.TEXT : Theme.TEXT_MUTED, false);
            rowY += rowH;
        }
    }

    /** @return true when the click was consumed by the open navigation menu. */
    private boolean onCanvasNavMenuClick(double mouseX, double mouseY) {
        int rowH = navMenuRowH();
        int menuW = navMenuW();
        int x = this.canvasMenuButton.getX();
        int rowY = canvasNavMenuY() + Theme.GAP_S;
        this.canvasNavOpen = false;
        for (Tab tabDef : Tab.values()) {
            if (mouseX >= x && mouseX <= x + menuW && mouseY >= rowY && mouseY < rowY + rowH) {
                setTab(tabDef);
                return true;
            }
            rowY += rowH;
        }
        // Clicking the menu button itself just closes the menu.
        return containsBox(mouseX, mouseY, x, this.canvasMenuButton.getY(), this.canvasMenuButton.getWidth(), this.canvasMenuButton.getHeight());
    }

    private void renderPlaceholdersTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        List<String> docs = placeholderDocs();
        this.filteredPlaceholderDocs = docs;
        UiRect list = listRect();
        int visible = listVisibleRows();
        placeholderScroll = Math.clamp(placeholderScroll, 0, Math.max(0, docs.size() - visible));
        drawListCard(context, list, docs.size(), placeholderScroll);
        if (docs.isEmpty()) {
            drawListEmpty(context, list, "No placeholders match \"" + StringUtils.safe(this.placeholderSearchQuery).trim() + "\"");
            return;
        }
        for (int row = 0; row < visible && placeholderScroll + row < docs.size(); row++) {
            String line = docs.get(placeholderScroll + row);
            int y = listRowY(row);
            if (line.startsWith("[")) {
                context.text(this.font, ThemeDraw.fit(this.font, line.replace("[", "").replace("]", "").toUpperCase(Locale.ROOT), list.width() - 16),
                        list.x() + 8, y + (LIST_ROW_H - 8) / 2 + 1, Theme.ACCENT_TEXT, false);
                continue;
            }
            boolean hovered = listRowHovered(mouseX, mouseY, row);
            String live = hovered ? null : placeholderLiveValue(line);
            String shown = live == null ? null
                    : ThemeDraw.fit(this.font, live.isEmpty() ? "(empty)" : live, Math.max(40, list.width() / 3));
            drawListRow(context, list, row, hovered, line, Theme.TEXT, hovered ? "Copy" : null,
                    shown == null ? 0 : this.font.width(shown) + Theme.GAP_M);
            if (shown != null) {
                context.text(this.font, shown, list.x() + list.width() - 10 - this.font.width(shown),
                        y + (LIST_ROW_H - 8) / 2 + 1, live.isEmpty() ? Theme.TEXT_DIM : Theme.SUCCESS, false);
            }
        }
    }

    private final Map<String, String> placeholderLive = new HashMap<>();
    private long placeholderLiveAt;

    /** The value a row's first {token} has right now, refreshed twice a second; null when the row is not a plain token. */
    private String placeholderLiveValue(String line) {
        long now = System.currentTimeMillis();
        if (now - this.placeholderLiveAt > 500L) {
            this.placeholderLive.clear();
            this.placeholderLiveAt = now;
        }
        if (this.minecraft == null || this.minecraft.player == null) {
            return null;
        }
        return this.placeholderLive.computeIfAbsent(line, l -> {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\{([^{}<>]+)}(\\s.*)?$").matcher(l.trim());
            if (!m.matches()) {
                return null;
            }
            String token = "{" + m.group(1) + "}";
            try {
                String value = MacroPlaceholders.expand(this.minecraft, token);
                return value == null || value.equals(token) ? null : value.replace('\n', ' ');
            } catch (RuntimeException e) {
                return null;
            }
        });
    }

    private EditBox listSearchBox(String hint, String value, int width, Consumer<String> onChange, List<AbstractWidget> owner) {
        EditBox box = new EditBox(this.font, contentLeft(), contentTop(), width, Theme.CONTROL_H, Component.literal(hint));
        box.setHint(Component.literal(hint));
        box.setMaxLength(96);
        box.setValue(value);
        box.setResponder(v -> onChange.accept(v == null ? "" : v));
        owner.add(box);
        addRenderableWidget(box);
        return box;
    }

    private void initListToolbarWidgets() {
        int clearW = 88 + Theme.GAP_M;
        this.cmdSearchField = listSearchBox("Search commands\u2026", cmdQuery, contentWidth() - clearW, v -> {
            cmdQuery = v;
            refreshHistoryLists();
        }, cmdHistoryWidgets);
        this.msgSearchField = listSearchBox("Search messages\u2026", msgQuery, contentWidth() - clearW, v -> {
            msgQuery = v;
            refreshHistoryLists();
        }, msgHistoryWidgets);
        int filterW = 110;
        this.radarSearchField = listSearchBox("Search by name\u2026", radarQuery,
                contentWidth() - filterW - Theme.GAP_M, v -> {
                    radarQuery = v;
                    entityRadarScroll = 0;
                }, entityRadarWidgets);
        this.radarFilterButton = Button.builder(Component.literal(radarFilterLabel()), b -> {
            EntityRadarModule.Category[] all = EntityRadarModule.Category.values();
            int next = radarFilter == null ? 0 : radarFilter.ordinal() + 1;
            radarFilter = next >= all.length ? null : all[next];
            entityRadarScroll = 0;
            b.setMessage(Component.literal(radarFilterLabel()));
        }).bounds(contentRight() - filterW, contentTop(), filterW, Theme.CONTROL_H).build();
        entityRadarWidgets.add(radarFilterButton);
        addRenderableWidget(radarFilterButton);
    }

    private String radarFilterLabel() {
        return radarFilter == null ? "All" : radarFilter.label;
    }

    private static boolean matches(String text, String query) {
        return query.isBlank() || text.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
    }

    private void refreshHistoryLists() {
        cmdHistoryItems = new ArrayList<>(CommandHistoryManager.getHistory().stream().filter(t -> matches(t, cmdQuery)).toList());
        msgHistoryItems = new ArrayList<>(MessageHistoryManager.getHistory().stream().filter(t -> matches(t, msgQuery)).toList());
        cmdHistoryScroll = 0;
        msgHistoryScroll = 0;
    }

    private void initPlaceholderWidgets() {
        int customW = 100;
        this.placeholderSearchField = new EditBox(this.font, contentLeft(), contentTop(), contentWidth() - customW - Theme.GAP_M, Theme.CONTROL_H, Component.literal("Search placeholders"));
        this.placeholderSearchField.setHint(Component.literal("Search placeholders\u2026"));
        this.placeholderSearchField.setMaxLength(96);
        this.placeholderSearchField.setValue(this.placeholderSearchQuery);
        this.placeholderSearchField.setResponder(value -> {
            this.placeholderSearchQuery = value == null ? "" : value;
            this.placeholderScroll = 0;
        });
        this.placeholderWidgets.add(this.placeholderSearchField);
        addRenderableWidget(this.placeholderSearchField);
        Button customButton = Button.builder(Component.literal("Custom..."), b -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new CustomPlaceholdersScreen(this)))
                .bounds(contentRight() - customW, contentTop(), customW, Theme.CONTROL_H).build();
        customButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.literal("See, edit and delete your own placeholders and saved variables")));
        this.placeholderWidgets.add(customButton);
        addRenderableWidget(customButton);
    }

    private void applyPlaceholderSearch() {
        this.placeholderSearchQuery = this.placeholderSearchField == null ? "" : StringUtils.safe(this.placeholderSearchField.getValue());
        this.placeholderScroll = 0;
        syncPlaceholderSearchButton();
    }

    private void syncPlaceholderSearchButton() {
        if (this.placeholderSearchButton == null) {
            return;
        }
        String query = StringUtils.safe(this.placeholderSearchQuery).trim();
        this.placeholderSearchButton.setMessage(Component.literal("Search"));
    }

    private List<String> placeholderDocs() {
        String query = StringUtils.safe(this.placeholderSearchQuery).trim().toLowerCase(Locale.ROOT);
        List<String> docs = MacroPlaceholders.getPlaceholderDocs();
        if (query.isEmpty()) {
            return docs;
        }
        List<String> filtered = new ArrayList<>();
        for (String line : docs) {
            if (line != null && line.toLowerCase(Locale.ROOT).contains(query)) {
                filtered.add(line);
            }
        }
        return filtered;
    }

    private void initMacrosWidgets() {
        // A resize builds the tab again; keep what was typed.
        if (this.macrosTabController != null) {
            this.macrosTabController.commitAll();
        }
        this.macrosTabController = new MacroWorkbenchMacrosTab(this, this.macroManagerWidgets);
        this.macrosTabController.initWidgets();
    }

    private void initAutomationWidgets() {
        this.automationTabController = new MacroWorkbenchAutomationTab(this, this.automationWidgets);
        this.automationTabController.initWidgets();
    }

    private void initSchematicsWidgets() {
        this.xrayWidgets.clear();
        this.xrayTabController = new MacroWorkbenchXrayTab(this, this.xrayWidgets);
        this.xrayTabController.initWidgets();
        this.autopilotWidgets.clear();
        this.autopilotTabController = new MacroWorkbenchAutopilotTab(this, this.autopilotWidgets);
        this.autopilotTabController.initWidgets();
        this.profilerWidgets.clear();
        this.profilerTabController = new MacroWorkbenchProfilerTab(this, this.profilerWidgets);
        this.profilerTabController.initWidgets();
        this.registryWidgets.clear();
        this.registryTabController = new MacroWorkbenchRegistryTab(this, this.registryWidgets);
        this.registryTabController.initWidgets();
        this.packetsWidgets.clear();
        this.packetsTabController = new MacroWorkbenchPacketsTab(this, this.packetsWidgets);
        this.packetsTabController.initWidgets();
        this.waypointsWidgets.clear();
        this.waypointsTabController = new MacroWorkbenchWaypointsTab(this, this.waypointsWidgets);
        this.waypointsTabController.initWidgets();
        this.schematicsWidgets.clear();
        this.schematicsTabController = new MacroWorkbenchSchematicsTab(this, this.schematicsWidgets);
        this.schematicsTabController.initWidgets();
    }

    private void initScriptsWidgets() {
        this.scriptsWidgets.clear();
        this.scriptsTabController = new MacroWorkbenchScriptsTab(this, this.scriptsWidgets);
        this.scriptsTabController.initWidgets();
    }

    private void initConfigurationWidgets() {
        this.configurationTabController = new MacroWorkbenchConfigurationTab(this, this.configWidgets, this::isShiftDown);
        this.configurationTabController.initWidgets();
    }

    private void syncConfigurationControls() {
        if (this.configurationTabController != null) {
            this.configurationTabController.syncControls();
        }
    }

    private void renderConfigurationTab(GuiGraphicsExtractor context) {
        if (this.configurationTabController != null) {
            this.configurationTabController.extractRenderState(context);
        }
    }

    private void renderMacrosTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (this.macrosTabController != null) {
            this.macrosTabController.extractRenderState(context, mouseX, mouseY);
        }
    }

    private void renderAutomationTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (this.automationTabController != null) {
            this.automationTabController.extractRenderState(context, mouseX, mouseY);
        }
    }

    private int getHistoryVisibleLines() {
        return listVisibleRows();
    }

    private static final int LIST_ROW_H = 14;

    /** List card shared by the placeholder, history and radar tabs (below a one-row toolbar). */
    private UiRect listRect() {
        int y = contentTop() + Theme.CONTROL_H + Theme.GAP_M;
        return new UiRect(contentLeft(), y, contentWidth(), Math.max(LIST_ROW_H + 8, contentBottom() - y));
    }

    private int listVisibleRows() {
        return Math.max(1, (listRect().height() - 8) / LIST_ROW_H);
    }

    private int listRowY(int row) {
        return listRect().y() + 4 + row * LIST_ROW_H;
    }

    /** @return the visible row under the mouse, or -1. */
    private int listRowAt(double mouseX, double mouseY) {
        UiRect list = listRect();
        if (mouseX < list.x() || mouseX > list.right() - 6 || mouseY < list.y() + 4) {
            return -1;
        }
        int row = (int) ((mouseY - list.y() - 4) / LIST_ROW_H);
        return row < listVisibleRows() ? row : -1;
    }

    private boolean listRowHovered(int mouseX, int mouseY, int row) {
        return listRowAt(mouseX, mouseY) == row;
    }

    private final me.m0dii.gui.local.ScrollbarDrag listDrag = new me.m0dii.gui.local.ScrollbarDrag();
    private UiRect cardRect;
    private int cardTotal;

    private void setListScroll(int value) {
        switch (this.tab) {
            case PLACEHOLDERS -> placeholderScroll = value;
            case COMMAND_HISTORY -> cmdHistoryScroll = value;
            case MESSAGE_HISTORY -> msgHistoryScroll = value;
            case ENTITY_RADAR -> entityRadarScroll = value;
            default -> {
            }
        }
    }

    private void drawListCard(GuiGraphicsExtractor context, UiRect list, int total, int scroll) {
        ThemeDraw.card(context, list.x(), list.y(), list.width(), list.height());
        this.cardRect = list;
        this.cardTotal = total;
        int visible = listVisibleRows();
        if (total > visible) {
            int trackX = list.right() - 4;
            int trackY = list.y() + 4;
            int trackH = list.height() - 8;
            int thumbH = Math.max(10, trackH * visible / total);
            if (this.listDrag.active()) {
                int next = this.listDrag.drag(trackY, trackH, thumbH, total - visible, scroll);
                if (next != scroll) {
                    scroll = next;
                    setListScroll(next);
                }
            }
            int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, total - visible);
            context.fill(trackX, trackY, trackX + 2, trackY + trackH, Theme.DIVIDER);
            context.fill(trackX, thumbY, trackX + 2, thumbY + thumbH,
                    me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.listDrag.active(), trackX, thumbY, 2, thumbH));
        }
    }

    /** A click on the card's scrollbar starts a drag instead of picking a row; true when it was on the bar. */
    private boolean pressListBar(double mouseX, double mouseY, int scroll) {
        UiRect list = this.cardRect;
        int visible = listVisibleRows();
        if (list == null || this.cardTotal <= visible || mouseX < list.right() - 10 || mouseX >= list.right()
                || mouseY < list.y() || mouseY >= list.y() + list.height()) {
            return false;
        }
        int trackY = list.y() + 4;
        int trackH = list.height() - 8;
        int thumbH = Math.max(10, trackH * visible / this.cardTotal);
        int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, this.cardTotal - visible);
        setListScroll(this.listDrag.pressAndScroll(mouseY, trackY, trackH, thumbH, thumbY, this.cardTotal - visible));
        return true;
    }

    private void drawListEmpty(GuiGraphicsExtractor context, UiRect list, String message) {
        ThemeDraw.textCentered(context, this.font, message, list.x(), list.y(), list.width(), Math.min(list.height(), 48), Theme.TEXT_DIM);
    }

    private void drawListRow(GuiGraphicsExtractor context, UiRect list, int row, boolean hovered, String text, int color, String hint) {
        drawListRow(context, list, row, hovered, text, color, hint, 0);
    }

    /** {@code reserveRight} keeps the text clear of something else drawn at the right edge, such as a live value. */
    private void drawListRow(GuiGraphicsExtractor context, UiRect list, int row, boolean hovered, String text, int color,
                             String hint, int reserveRight) {
        int y = listRowY(row);
        int rowX = list.x() + 4;
        int rowW = list.width() - 12;
        if (hovered) {
            ThemeDraw.box(context, rowX, y, rowW, LIST_ROW_H - 1, Theme.SURFACE_HOVER);
        }
        int hintW = hint == null ? 0 : this.font.width(hint) + Theme.GAP_M;
        context.text(this.font, ThemeDraw.fit(this.font, text, rowW - 8 - hintW - reserveRight), rowX + 4, y + (LIST_ROW_H - 8) / 2, hovered ? Theme.TEXT : color, false);
        if (hint != null) {
            context.text(this.font, hint, rowX + rowW - 4 - this.font.width(hint), y + (LIST_ROW_H - 8) / 2, Theme.ACCENT_TEXT, false);
        }
    }

    private void drawListToolbarText(GuiGraphicsExtractor context, String text, int reservedRight) {
        context.text(this.font, ThemeDraw.fit(this.font, text, contentWidth() - reservedRight), contentLeft(),
                contentTop() + (Theme.CONTROL_H - 8) / 2, Theme.TEXT_MUTED, false);
    }

    private void renderCommandHistoryTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        renderHistoryList(context, mouseX, mouseY, cmdHistoryItems, cmdHistoryScroll, "command", "No commands sent yet.");
    }

    private void renderMessageHistoryTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        renderHistoryList(context, mouseX, mouseY, msgHistoryItems, msgHistoryScroll, "message", "No messages received yet.");
    }

    private void renderHistoryList(GuiGraphicsExtractor context, int mouseX, int mouseY, List<String> items, int scroll,
                                   String noun, String emptyText) {
        UiRect list = listRect();
        drawListCard(context, list, items.size(), scroll);
        if (items.isEmpty()) {
            drawListEmpty(context, list, emptyText);
            return;
        }
        int visible = listVisibleRows();
        for (int row = 0; row < visible && scroll + row < items.size(); row++) {
            boolean hovered = listRowHovered(mouseX, mouseY, row);
            drawListRow(context, list, row, hovered, items.get(scroll + row), Theme.TEXT_MUTED, hovered ? "Copy" : null);
        }
    }

    private void renderEntityRadarTab(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        List<Entity> all = List.of();
        if (this.minecraft != null && this.minecraft.level != null && this.minecraft.player != null) {
            all = EntityRadarModule.INSTANCE.getEntities();
        }
        entityRadarItems = new ArrayList<>(all.stream()
                .filter(e -> radarFilter == null || EntityRadarModule.categoryOf(e) == radarFilter)
                .filter(e -> matches(e.getName().getString(), radarQuery))
                .toList());
        entityRadarScroll = Math.clamp(entityRadarScroll, 0, Math.max(0, entityRadarItems.size() - listVisibleRows()));

        UiRect list = listRect();
        drawListCard(context, list, entityRadarItems.size(), entityRadarScroll);
        if (entityRadarItems.isEmpty()) {
            drawListEmpty(context, list, all.isEmpty() ? "No entities nearby." : "No entities match the filter.");
            return;
        }
        int visible = listVisibleRows();
        for (int row = 0; row < visible && entityRadarScroll + row < entityRadarItems.size(); row++) {
            Entity entity = entityRadarItems.get(entityRadarScroll + row);
            int color = radarColor(EntityRadarModule.categoryOf(entity));
            double distance = this.minecraft == null || this.minecraft.player == null ? 0.0 : entity.distanceTo(this.minecraft.player);
            boolean hovered = listRowHovered(mouseX, mouseY, row);
            int rowY = listRowY(row);
            if (hovered) {
                ThemeDraw.box(context, list.x() + 4, rowY, list.width() - 12, LIST_ROW_H - 1, Theme.SURFACE_HOVER);
            }
            int y = rowY + (LIST_ROW_H - 8) / 2;
            int rowX = list.x() + 8;
            ThemeDraw.box(context, rowX, y + 1, 6, 6, color);
            String dist = String.format(Locale.ROOT, "%.1f m", distance);
            int distX = list.right() - 12 - this.font.width(dist);
            String hint = hovered ? "Teleport" : null;
            int hintW = hint == null ? 0 : this.font.width(hint) + Theme.GAP_M * 2;
            context.text(this.font, ThemeDraw.fit(this.font, entity.getName().getString(), distX - rowX - 18 - hintW), rowX + 12, y, Theme.TEXT, false);
            if (hint != null) {
                context.text(this.font, hint, distX - hintW + Theme.GAP_M, y, Theme.ACCENT_TEXT, false);
            }
            context.text(this.font, dist, distX, y, Theme.TEXT_MUTED, false);
        }
    }

    private static int radarColor(EntityRadarModule.Category category) {
        return switch (category) {
            case HOSTILE -> RADAR_HOSTILE;
            case PASSIVE -> RADAR_PASSIVE;
            case NEUTRAL -> 0xFFE3B341;
            case PLAYER -> 0xFF58A6FF;
            case OTHER -> RADAR_NEUTRAL;
        };
    }

    private boolean onRadarClick(double mouseX, double mouseY) {
        if (pressListBar(mouseX, mouseY, entityRadarScroll)) {
            return true;
        }
        int row = listRowAt(mouseX, mouseY);
        if (row < 0 || entityRadarScroll + row >= entityRadarItems.size()) {
            return false;
        }
        EntityRadarModule.teleportTo(entityRadarItems.get(entityRadarScroll + row));
        if (!me.m0dii.modules.freecam.FreecamModule.INSTANCE.isEnabled()) {
            onClose();
        }
        return true;
    }

    private static final int RADAR_HOSTILE = 0xFFE5534B;
    private static final int RADAR_PASSIVE = 0xFF3FB950;
    private static final int RADAR_NEUTRAL = 0xFF98A1B3;

    private boolean onCommandHistoryClick(double mouseX, double mouseY) {
        if (pressListBar(mouseX, mouseY, cmdHistoryScroll)) {
            return true;
        }
        return copyListRow(mouseX, mouseY, cmdHistoryItems, cmdHistoryScroll);
    }

    private boolean onMessageHistoryClick(double mouseX, double mouseY) {
        if (pressListBar(mouseX, mouseY, msgHistoryScroll)) {
            return true;
        }
        return copyListRow(mouseX, mouseY, msgHistoryItems, msgHistoryScroll);
    }

    private boolean onPlaceholderClick(double mouseX, double mouseY) {
        if (pressListBar(mouseX, mouseY, placeholderScroll)) {
            return true;
        }
        List<String> docs = placeholderDocs();
        int row = listRowAt(mouseX, mouseY);
        if (row < 0 || placeholderScroll + row >= docs.size() || docs.get(placeholderScroll + row).startsWith("[")) {
            return false;
        }
        return copyListRow(mouseX, mouseY, docs, placeholderScroll);
    }

    private boolean copyListRow(double mouseX, double mouseY, List<String> items, int scroll) {
        int row = listRowAt(mouseX, mouseY);
        if (row < 0 || scroll + row >= items.size()) {
            return false;
        }
        if (this.minecraft != null) {
            this.minecraft.keyboardHandler.setClipboard(items.get(scroll + row));
        }
        return true;
    }

    private void renderKeyboardTab(GuiGraphicsExtractor context, int rawMouseX, int rawMouseY) {
        gameBindHits.clear();
        KbLayout kb = keyboardLayout();
        // The floating key editor sits above the keys: they must not react to the mouse through it.
        boolean underPanel = kb.wide() && this.kbPanelOpen
                && containsBox(rawMouseX, rawMouseY, kb.cardX(), kb.cardY(), kb.cardW(), kb.cardH());
        int mouseX = underPanel ? Integer.MIN_VALUE / 2 : rawMouseX;
        int mouseY = underPanel ? Integer.MIN_VALUE / 2 : rawMouseY;

        // Legend chips filter the keyboard; the search box on the right finds keys by action name.
        legendHits.clear();
        placeKeyboardPanelWidgets();
        this.kbBindButton.active = selectedKey >= 0;
        int legendY = kb.kbY() + (KB_LEGEND_H - 8) / 2;
        int legendX = kb.kbX();
        int legendMax = Math.min(this.kbSearchField.getX(), kb.wide() ? kb.game().x() : Integer.MAX_VALUE) - Theme.GAP_M;
        legendX = drawFilterChip(context, legendX, legendY, legendMax, KEY_MACRO_BORDER, "Macro", "macro", mouseX, mouseY);
        if (showGameKeybinds) {
            int hidden = 0;
            for (Map.Entry<String, Integer> category : kbCategoryColors.entrySet()) {
                int next = drawFilterChip(context, legendX, legendY, legendMax, category.getValue(), category.getKey(),
                        "cat:" + category.getKey(), mouseX, mouseY);
                if (next < 0) {
                    hidden++;
                } else {
                    legendX = next;
                }
            }
            if (hidden > 0 && legendX + 20 < legendMax) {
                context.text(this.font, "+" + hidden, legendX, legendY, Theme.TEXT_DIM, false);
                legendX += this.font.width("+" + hidden) + Theme.GAP_M;
            }
        }
        int conflictX = drawFilterChip(context, legendX, legendY, legendMax, KEY_CONFLICT, "Conflict", "conflict", mouseX, mouseY);
        if (conflictX >= 0) {
            legendX = conflictX;
        }

        String query = this.kbSearchField.getValue().strip().toLowerCase(Locale.ROOT);
        for (KeyCell cell : cells) {
            List<me.m0dii.utils.KeybindCommands.Bind> binds = showGameKeybinds
                    ? gameBindList.getOrDefault(cell.keyCode(), List.of()) : List.of();
            List<String> macroNames = macroBindingNames.getOrDefault(cell.keyCode(), List.of());
            boolean macroBound = macroBindingIds.containsKey(cell.keyCode());
            boolean gameBound = !binds.isEmpty();
            boolean selectedCell = cell.keyCode() == selectedKey;
            boolean hovered = containsBox(mouseX, mouseY, cell.x(), cell.y(), cell.w(), cell.h());
            List<Integer> categoryColors = new ArrayList<>();
            for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
                int color = categoryColor(categoryLabelOf(bind));
                if (!categoryColors.contains(color)) {
                    categoryColors.add(color);
                }
            }

            int bg = Theme.SURFACE_RAISED;
            int border = Theme.BORDER;
            int text = Theme.TEXT_MUTED;
            if (gameBound) {
                bg = mix(Theme.SURFACE_RAISED, categoryColors.get(0), 0.55f);
                border = mix(Theme.BORDER, categoryColors.get(0), 0.9f);
                text = Theme.TEXT;
            }
            if (macroBound) {
                bg = gameBound ? mix(bg, KEY_MACRO_BORDER, 0.30f) : mix(Theme.SURFACE_RAISED, KEY_MACRO_BORDER, 0.45f);
                border = KEY_MACRO_BORDER;
                text = Theme.TEXT;
            }
            if (hovered) {
                bg = mix(bg, 0xFFFFFFFF, 0.10f);
            }
            if (selectedCell) {
                bg = Theme.ACCENT_SOFT;
                border = Theme.ACCENT;
                text = Theme.TEXT;
            }
            roundedKey(context, cell.x(), cell.y(), cell.w(), cell.h(), bg, border);
            // The lower edge is darker, so a key reads as a raised cap.
            context.fill(cell.x() + 2, cell.y() + cell.h() - 3, cell.x() + cell.w() - 2, cell.y() + cell.h() - 1, mix(bg, 0xFF000000, 0.40f));
            if (!categoryColors.isEmpty() && cell.w() > 12) {
                int segmentW = (cell.w() - 4) / categoryColors.size();
                for (int i = 0; i < categoryColors.size(); i++) {
                    context.fill(cell.x() + 2 + i * segmentW, cell.y() + 1,
                            cell.x() + 2 + (i + 1) * segmentW, cell.y() + 3, categoryColors.get(i));
                }
            }
            ThemeDraw.textCenteredScaled(context, this.font, cell.label(), cell.x(), cell.y(), cell.w(), cell.h(), text);

            // One pip per binding: its category colour for a game action, green for a macro.
            int pips = Math.min(4, binds.size() + macroNames.size());
            if (pips > 0 && cell.h() >= 16) {
                int pipX = cell.x() + (cell.w() - (pips * 3 + (pips - 1) * 2)) / 2;
                int pipY = cell.y() + cell.h() - 6;
                for (int i = 0; i < pips; i++) {
                    int color = i < binds.size() ? categoryColor(categoryLabelOf(binds.get(i))) : KEY_MACRO_BORDER;
                    context.fill(pipX, pipY, pipX + 3, pipY + 3, color);
                    pipX += 5;
                }
            }
            if (keyConflicts(cell.keyCode())) {
                int cx = cell.x() + cell.w() - 4;
                context.fill(cx, cell.y() + 1, cx + 3, cell.y() + 4, KEY_CONFLICT);
            }

            boolean filtered = kbFilter != null || !query.isEmpty();
            if (filtered) {
                boolean matches = keyMatchesView(cell, binds, macroNames, macroBound, query);
                if (matches) {
                    ThemeDraw.outline(context, cell.x() - 1, cell.y() - 1, cell.w() + 2, cell.h() + 2, Theme.ACCENT_TEXT);
                } else {
                    context.fill(cell.x(), cell.y(), cell.x() + cell.w(), cell.y() + cell.h(), 0xB30F1318);
                }
            }
        }
        for (KeyCell cell : cells) {
            if (containsBox(mouseX, mouseY, cell.x(), cell.y(), cell.w(), cell.h())) {
                keyTooltip(context, cell, mouseX, mouseY);
                break;
            }
        }

        if (kb.wide() && !this.kbPanelOpen) {
            return;
        }
        if (kb.wide()) {
            // Floating editor: a soft shadow lifts it off the keys underneath.
            for (int i = 4; i >= 1; i--) {
                context.fill(kb.cardX() - i, kb.cardY() - i, kb.cardX() + kb.cardW() + i, kb.cardY() + kb.cardH() + i,
                        (0x14 * (5 - i)) << 24);
            }
        }
        ThemeDraw.card(context, kb.cardX(), kb.cardY(), kb.cardW(), kb.cardH());
        int pad = Theme.GAP_M;
        int textX = kb.cardX() + pad;
        List<String> ids = macroBindingIds.getOrDefault(selectedKey, List.of());
        List<String> names = macroBindingNames.getOrDefault(selectedKey, List.of());
        String keyName = selectedKey < 0 ? "No key selected" : "Key " + MacroWorkbenchCanvasUtils.keyLabel(selectedKey);
        if (selectedKey >= 0 && keyConflicts(selectedKey)) {
            keyName += "  ·  conflict: hover the key";
        }
        int titleW = (kb.wide() ? this.kbBindButton.getX() : kb.game().x() - 54) - Theme.GAP_S * 2 - textX;

        if (!kb.wide()) {
            String macroName = "";
            if (selectedMacroId != null) {
                int index = ids.indexOf(selectedMacroId);
                String name = index >= 0 && index < names.size() ? names.get(index) : selectedMacroId;
                macroName = "  \u00b7  " + name + (ids.size() > 1 ? "  (" + (index + 1) + "/" + ids.size() + ", click key for next)" : "");
            } else if (selectedKey >= 0) {
                macroName = ids.isEmpty() ? "  \u00b7  no macro, + New to add one" : "";
            }
            int titleY = kb.game().y() + (kb.game().height() - 8) / 2;
            context.text(this.font, ThemeDraw.fit(this.font, keyName + macroName, titleW), textX, titleY, Theme.TEXT, false);
            return;
        }

        int y = kb.cardY() + pad;
        context.text(this.font, ThemeDraw.fit(this.font, keyName, titleW), textX, y + 4, Theme.TEXT, false);
        y = kb.listTop();
        ThemeDraw.sectionLabel(context, this.font, "Macros on this key", textX, y - 11, kb.cardW() - pad * 2);
        int rowW = kb.cardW() - pad * 2;
        if (ids.isEmpty()) {
            context.text(this.font, ThemeDraw.fit(this.font, selectedKey < 0 ? "Click a key to see its bindings." : "None yet \u2014 + New binds one.", rowW), textX, y + 2, Theme.TEXT_DIM, false);
        } else {
            for (int i = 0; i < ids.size() && y + KB_ROW_H <= kb.listBottom(); i++) {
                String id = ids.get(i);
                String name = i < names.size() ? names.get(i) : id;
                boolean isSelected = id.equals(selectedMacroId);
                boolean hovered = containsBox(rawMouseX, rawMouseY, textX, y, rowW, KB_ROW_H - 1);
                if (isSelected) {
                    ThemeDraw.box(context, textX, y, rowW, KB_ROW_H - 1, Theme.ACCENT_SOFT);
                    context.fill(textX, y + 2, textX + 2, y + KB_ROW_H - 3, Theme.ACCENT);
                } else if (hovered) {
                    ThemeDraw.box(context, textX, y, rowW, KB_ROW_H - 1, Theme.SURFACE_HOVER);
                }
                context.text(this.font, ThemeDraw.fit(this.font, name, rowW - 12), textX + 6, y + (KB_ROW_H - 9) / 2, isSelected ? Theme.TEXT : Theme.TEXT_MUTED, false);
                y += KB_ROW_H;
            }
        }

        if (showGameKeybinds) {
            List<String> binds = gameBindingNames.getOrDefault(selectedKey, List.of());
            List<me.m0dii.utils.KeybindCommands.Bind> bindList = gameBindList.getOrDefault(selectedKey, List.of());
            int gameY = Math.max(y + Theme.GAP_M, kb.listTop());
            gameBindHits.clear();
            if (!binds.isEmpty() && gameY + 20 <= kb.listBottom()) {
                ThemeDraw.sectionLabel(context, this.font, keyConflicts(selectedKey) ? "Game binds (conflict)" : "Game binds",
                        textX, gameY, rowW);
                gameY += 11;
                for (int i = 0; i < binds.size(); i++) {
                    if (gameY + 9 > kb.listBottom()) {
                        break;
                    }
                    boolean removable = i < bindList.size();
                    int labelW = removable ? rowW - 12 : rowW;
                    context.text(this.font, ThemeDraw.fit(this.font, binds.get(i), labelW), textX, gameY, KEY_GAME_TEXT, false);
                    if (removable) {
                        int hx = textX + rowW - 9;
                        boolean over = containsBox(rawMouseX, rawMouseY, hx - 2, gameY - 1, 11, 10);
                        context.text(this.font, "x", hx, gameY, over ? 0xFFFF8080 : KEY_CONFLICT, false);
                        gameBindHits.add(new GameBindHit(hx - 2, gameY - 1, 11, 10, bindList.get(i)));
                        if (over) {
                            context.setTooltipForNextFrame(this.font, Component.literal(bindList.get(i).extra()
                                    ? "Remove this extra key" : "Unbind this action (frees the key)"), rawMouseX, rawMouseY);
                        }
                    }
                    gameY += 10;
                }
            }
        }

        ThemeDraw.hDivider(context, kb.cardX() + 1, kb.listBottom() + Theme.GAP_S, kb.cardW() - 2);
        ThemeDraw.sectionLabel(context, this.font, "Name", textX, kb.name().y() - 10, rowW);
        ThemeDraw.sectionLabel(context, this.font, "Commands", textX, kb.commands().y() - 10, rowW);
        ThemeDraw.sectionLabel(context, this.font, "Delay (ticks)", textX, kb.delay().y() - 10, kb.delay().width());
    }
    /** A key cap: edged flat rectangle. */
    /** A key cap with its four corner pixels cut, so it reads as rounded. */
    private static void roundedKey(GuiGraphicsExtractor context, int x, int y, int w, int h, int bg, int border) {
        me.m0dii.gui.theme.ThemeDraw.frame(context, x, y, w, h, bg, border);
    }

    /** A legend chip that filters the keyboard when clicked; returns the next x, or -1 when it does not fit. */
    private int drawFilterChip(GuiGraphicsExtractor context, int x, int y, int maxX, int color, String label,
                               String filter, int mouseX, int mouseY) {
        int w = 10 + this.font.width(label);
        if (x + w > maxX) {
            return -1;
        }
        boolean active = filter.equals(kbFilter);
        boolean hovered = containsBox(mouseX, mouseY, x - 2, y - 2, w + 4, 12);
        if (active) {
            ThemeDraw.box(context, x - 3, y - 3, w + 6, 13, Theme.ACCENT_SOFT);
        } else if (hovered) {
            ThemeDraw.box(context, x - 3, y - 3, w + 6, 13, Theme.SURFACE_HOVER);
        }
        ThemeDraw.box(context, x, y + 1, 7, 7, color);
        context.text(this.font, label, x + 10, y, active || hovered ? Theme.TEXT : Theme.TEXT_MUTED, false);
        legendHits.add(new LegendHit(x - 3, y - 3, w + 6, 13, filter));
        return x + w + Theme.GAP_L;
    }

    private boolean keyMatchesView(KeyCell cell, List<me.m0dii.utils.KeybindCommands.Bind> binds, List<String> macroNames,
                                   boolean macroBound, String query) {
        boolean filterOk = true;
        if (kbFilter != null) {
            if (kbFilter.equals("macro")) {
                filterOk = macroBound;
            } else if (kbFilter.equals("conflict")) {
                filterOk = keyConflicts(cell.keyCode());
            } else if (kbFilter.startsWith("cat:")) {
                String wanted = kbFilter.substring(4);
                filterOk = binds.stream().anyMatch(b -> categoryLabelOf(b).equals(wanted));
            }
        }
        if (!filterOk) {
            return false;
        }
        if (query.isEmpty()) {
            return true;
        }
        if (cell.label().toLowerCase(Locale.ROOT).equals(query)) {
            return true;
        }
        for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
            if (Component.translatable(bind.mapping().getName()).getString().toLowerCase(Locale.ROOT).contains(query)
                    || categoryLabelOf(bind).toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        for (String name : macroNames) {
            if (name.toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        return false;
    }

    private int drawLegendChip(GuiGraphicsExtractor context, int x, int y, int color, String label) {
        ThemeDraw.box(context, x, y + 1, 7, 7, color);
        context.text(this.font, label, x + 10, y, Theme.TEXT_MUTED, false);
        return x + 10 + this.font.width(label) + Theme.GAP_L;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.tab == Tab.SCRIPTS && this.scriptsTabController != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                && this.scriptsTabController.handleMouseReleased(event.x(), event.y())) {
            this.leftMouseDown = false;
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.leftMouseDown = false;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.leftMouseDown = true;
        }
        float scale = modalSpaceScale();
        if (scale < 1f) {
            MouseButtonEvent scaled = new MouseButtonEvent(click.x() / scale, click.y() / scale, click.buttonInfo());
            return inModalSpace(() -> handleMouseClicked(scaled, doubled));
        }
        return handleMouseClicked(click, doubled);
    }

    /** The script editor while it fills the Scripts tab, else null. */
    private me.m0dii.modules.scripting.gui.ScriptEditorScreen activeScriptEditor() {
        return this.tab == Tab.SCRIPTS && this.scriptsTabController != null ? this.scriptsTabController.activeEditor() : null;
    }

    /** Opens the Workbench on the Scripts tab with the editor showing {@code scriptName} (null for the open files). */
    public static void openScriptEditor(String scriptName) {
        net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
        client.gui.setScreen(scriptEditorScreen(client.gui.screen(), scriptName));
    }

    /** A Workbench on the Scripts tab with the editor showing {@code scriptName}. */
    public static Screen scriptEditorScreen(Screen parent, String scriptName) {
        MacroWorkbenchScriptsTab.pendingEditor = true;
        MacroWorkbenchScriptsTab.pendingOpen = scriptName;
        return createFrom(parent, Tab.SCRIPTS);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        var ed = activeScriptEditor();
        if (ed != null && ed.mouseDragged(click, deltaX, deltaY)) {
            return true;
        }
        if (this.tab == Tab.SCRIPTS && this.scriptsTabController != null && ed == null
                && this.scriptsTabController.handleMouseDragged(click.x(), click.y())) {
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    private boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        var scriptEditor = activeScriptEditor();
        if (scriptEditor != null && click.x() >= contentLeft() && click.y() >= contentTop()
                && scriptEditor.mouseClicked(click, doubled)) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && this.commandBuilder == null
                && clickNavBar(click.x(), click.y())) {
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.activeDragSelectionField = ModalDragSelectionField.NONE;
            this.modalDragStartMouseX = Integer.MIN_VALUE;
            this.modalDragStartMouseY = Integer.MIN_VALUE;
            this.modalDragSelectionStarted = false;
        }
        if (this.tab == Tab.CANVAS && this.canvasNavOpen) {
            if (onCanvasNavMenuClick(click.x(), click.y())) {
                return true;
            }
        }
        if (this.commandBuilder != null) {
            return this.commandBuilder.mouseClicked(click, doubled);
        }
        if (kbCommandsModalOpen) {
            return onKeyboardCommandsModalClick(click);
        }
        if (this.bindPicker != null && this.bindPicker.isOpen()) {
            return this.bindPicker.click(click.x(), click.y(), click.button());
        }
        if (inspector != null && inspector.covers(this.font, click.x(), click.y())) {
            inspector.click(this.font, click.x(), click.y(), click.button(), click.hasShiftDown());
            return true;
        }
        if (this.tab == Tab.CANVAS && addElementModalOpen) {
            return onAddElementModalClick(click);
        }

        if (this.tab == Tab.AUTOMATION && this.automationTabController != null && this.automationTabController.hasOverlayOpen()) {
            return this.automationTabController.handleMouseClick(click.x(), click.y(), click.button());
        }

        if (this.tab == Tab.CONFIGURATION
                && this.configurationTabController != null
                && this.configurationTabController.handleMouseClickBeforeWidgets(click.x(), click.y(), click.button())) {
            return true;
        }

        if (this.tab == Tab.CONFIGURATION && this.configurationTabController != null
                && click.button() == InputConstants.MOUSE_BUTTON_LEFT && isCtrlDown()
                && this.configurationTabController.handleMouseClick(click.x(), click.y(), click.button())) {
            return true;
        }

        // Configuration tab has right-click decrement controls.
        if (this.tab == Tab.CONFIGURATION && this.configurationTabController != null && click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return this.configurationTabController.handleMouseClick(click.x(), click.y(), click.button());
        }

        if (super.mouseClicked(click, doubled)) {
            return true;
        }

        if (this.tab == Tab.CONFIGURATION && this.configurationTabController != null) {
            return this.configurationTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.MACROS && this.macrosTabController != null) {
            return this.macrosTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.AUTOMATION && this.automationTabController != null) {
            return this.automationTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.SCRIPTS && this.scriptsTabController != null) {
            return this.scriptsTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.XRAY && this.xrayTabController != null) {
            return this.xrayTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.PROFILER && this.profilerTabController != null) {
            return this.profilerTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.REGISTRIES && this.registryTabController != null) {
            return this.registryTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.PACKETS && this.packetsTabController != null) {
            return this.packetsTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.AUTOPILOT && this.autopilotTabController != null) {
            return this.autopilotTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.WAYPOINTS && this.waypointsTabController != null) {
            return this.waypointsTabController.handleMouseClick(click.x(), click.y(), click.button());
        }
        if (this.tab == Tab.SCHEMATICS && this.schematicsTabController != null) {
            return this.schematicsTabController.handleMouseClick(click.x(), click.y(), click.button());
        }

        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }

        if (this.tab == Tab.CANVAS) {
            for (UiRect bar : this.canvasBarRects) {
                if (containsBox(click.x(), click.y(), bar.x(), bar.y(), bar.width(), bar.height())) {
                    // Clicks on toolbar padding must not select or deselect HUD elements underneath.
                    return true;
                }
            }
            boolean hit = onCanvasClick(click.x(), click.y());
            if (hit && doubled && selected != null && !isVanillaCanvasMode()) {
                openAdvancedModal();
                return true;
            }
            return hit;
        }
        if (this.tab == Tab.KEYBOARD) {
            return onKeyboardClick(click.x(), click.y());
        }
        if (this.tab == Tab.PLACEHOLDERS) {
            return onPlaceholderClick(click.x(), click.y());
        }
        if (this.tab == Tab.MACROS) {
            return false;
        }
        if (this.tab == Tab.AUTOMATION) {
            return false;
        }
        if (this.tab == Tab.ENTITY_RADAR) {
            return onRadarClick(click.x(), click.y());
        }
        if (this.tab == Tab.COMMAND_HISTORY) {
            return onCommandHistoryClick(click.x(), click.y());
        }
        if (this.tab == Tab.MESSAGE_HISTORY) {
            return onMessageHistoryClick(click.x(), click.y());
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        float scale = modalSpaceScale();
        if (scale < 1f) {
            return inModalSpace(() -> handleMouseScrolled(mouseX / scale, mouseY / scale, horizontalAmount, verticalAmount));
        }
        return handleMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private boolean handleMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        var scriptEditor = activeScriptEditor();
        if (scriptEditor != null && mouseX >= contentLeft()
                && scriptEditor.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)) {
            return true;
        }
        if (this.commandBuilder == null && scrollNav(mouseX, verticalAmount)) {
            return true;
        }
        if (this.commandBuilder != null) {
            return this.commandBuilder.mouseScrolled(verticalAmount);
        }
        if (inspector != null && inspector.scroll(this.font, mouseX, mouseY, verticalAmount)) {
            return true;
        }

        if (this.tab == Tab.PLACEHOLDERS) {
            placeholderScroll -= verticalAmount > 0 ? 3 : -3;
            return true;
        }

        if (this.tab == Tab.MACROS && this.macrosTabController != null) {
            if (this.macrosTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
                return true;
            }
        }

        if (this.tab == Tab.AUTOMATION && this.automationTabController != null && this.automationTabController.hasOverlayOpen()) {
            if (this.automationTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
                return true;
            }
        }

        if (this.tab == Tab.AUTOMATION && this.automationTabController != null) {
            if (this.automationTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
                return true;
            }
        }

        if (this.bindPicker != null && this.bindPicker.scroll(verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.XRAY && this.xrayTabController != null
                && this.xrayTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.REGISTRIES && this.registryTabController != null
                && this.registryTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.PACKETS && this.packetsTabController != null
                && this.packetsTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.AUTOPILOT && this.autopilotTabController != null
                && this.autopilotTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.WAYPOINTS && this.waypointsTabController != null
                && this.waypointsTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.SCHEMATICS && this.schematicsTabController != null
                && this.schematicsTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (this.tab == Tab.SCRIPTS && this.scriptsTabController != null
                && this.scriptsTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }

        if (this.tab == Tab.COMMAND_HISTORY) {
            int maxScroll = Math.max(0, cmdHistoryItems.size() - getHistoryVisibleLines());
            cmdHistoryScroll = Math.clamp(cmdHistoryScroll + (verticalAmount > 0 ? -1 : 1), 0, maxScroll);
            return true;
        }

        if (this.tab == Tab.ENTITY_RADAR) {
            int maxScroll = Math.max(0, entityRadarItems.size() - getHistoryVisibleLines());
            entityRadarScroll = Math.clamp(entityRadarScroll + (verticalAmount > 0 ? -1 : 1), 0, maxScroll);
            return true;
        }

        if (this.tab == Tab.MESSAGE_HISTORY) {
            int maxScroll = Math.max(0, msgHistoryItems.size() - getHistoryVisibleLines());
            msgHistoryScroll = Math.clamp(msgHistoryScroll + (verticalAmount > 0 ? -1 : 1), 0, maxScroll);
            return true;
        }

        if (this.tab == Tab.CONFIGURATION && this.configurationTabController != null) {
            if (this.configurationTabController.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
                return true;
            }
        }

        if (this.tab == Tab.CANVAS && selected != null) {
            if (selected.type == MacroHudDataHandler.ElementType.LIST) {
                int sx = resolveElementX(selected);
                int sy = resolveElementY(selected);
                if (containsBox(mouseX, mouseY, sx, sy, selected.width, selected.height)) {
                    int delta = verticalAmount > 0 ? -1 : 1;
                    var window = this.minecraft == null ? null : this.minecraft.getWindow();
                    boolean shiftDown = window != null && (
                            InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                                    || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)
                    );
                    int step = shiftDown ? 5 : 1;
                    selected.listScroll = Math.max(0, selected.listScroll + (delta * step));
                    return true;
                }
            }
            return false;
        }

        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        return inModalSpace(() -> handleCharTyped(input));
    }

    private boolean handleCharTyped(CharacterEvent input) {
        var scriptEditor = activeScriptEditor();
        if (scriptEditor != null && scriptEditor.charTyped(input)) {
            return true;
        }
        if (this.commandBuilder != null) {
            return this.commandBuilder.charTyped(input);
        }
        if (kbCommandsModalOpen) {
            int codepoint = input.codepoint();
            if (kbCommandsFocused && codepoint >= 32 && codepoint != 127) {
                insertAtKeyboardCommandsCursor(new String(Character.toChars(codepoint)));
            }
            return true;
        }
        if (inspector != null) {
            inspector.type(this.font, input);
            return true;
        }
        if (this.tab == Tab.AUTOMATION
                && this.automationTabController != null
                && this.automationTabController.hasOverlayOpen()
                && this.automationTabController.handleCharTyped(input)) {
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        return inModalSpace(() -> handleKeyPressed(input));
    }

    private boolean handleKeyPressed(KeyEvent input) {
        var scriptEditor = activeScriptEditor();
        if (scriptEditor != null && scriptEditor.keyPressed(input)) {
            return true;
        }
        if (this.commandBuilder != null) {
            return this.commandBuilder.keyPressed(input);
        }
        int keyCode = input.input();
        if (this.bindPicker != null && this.bindPicker.isOpen()) {
            return this.bindPicker.key(keyCode) || super.keyPressed(input);
        }
        if (this.tab == Tab.CONFIGURATION && this.configurationTabController != null
                && this.configurationTabController.handleKeyPressed(keyCode)) {
            return true;
        }

        if (inspector != null && !kbCommandsModalOpen) {
            inspector.key(this.font, input);
            return true;
        }
        if (this.tab == Tab.CANVAS && !kbCommandsModalOpen && keyCode == InputConstants.KEY_F1) {
            canvasChromeVisible = !canvasChromeVisible;
            refreshCanvasChromeVisibility();
            return true;
        }

        if (this.tab == Tab.CANVAS && !kbCommandsModalOpen && keyCode == InputConstants.KEY_DELETE
                && selected != null && !isVanillaCanvasMode()) {
            Set<String> ids = selectedElementIds.isEmpty() ? Set.of(selected.id) : new HashSet<>(selectedElementIds);
            removeCanvasElements(ids);
            selectedElementIds.clear();
            this.selected = null;
            syncCanvasFields();
            return true;
        }

        if (this.tab == Tab.CANVAS && !kbCommandsModalOpen && !isAnyCanvasTextFieldFocused() && isCtrlDown()) {
            if (keyCode == InputConstants.KEY_Z) {
                undoLastMove();
                return true;
            }
            if (isVanillaCanvasMode()) {
                return false;
            }
            if (keyCode == InputConstants.KEY_C) {
                if (isShiftDown()) {
                    copySelectedDimensions();
                } else {
                    copySelectedElements();
                }
                return true;
            }
            if (keyCode == InputConstants.KEY_V) {
                if (isShiftDown()) {
                    pasteDimensionsToSelection();
                } else {
                    pasteElementsFromClipboard();
                }
                return true;
            }
        }

        if (kbCommandsModalOpen) {
            if (kbCommandsFocused) {
                handleKeyboardCommandsKey(keyCode);
            } else if (keyCode == InputConstants.KEY_ESCAPE) {
                closeKeyboardCommandsModal();
            }
            return true;
        }
        if (this.tab == Tab.PLACEHOLDERS
                && this.placeholderSearchField != null
                && this.placeholderSearchField.isFocused()
                && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            applyPlaceholderSearch();
            return true;
        }
        if (this.tab == Tab.AUTOMATION
                && this.automationTabController != null
                && this.automationTabController.hasOverlayOpen()
                && this.automationTabController.handleKeyPressed(input)) {
            return true;
        }
        if (this.tab == Tab.MACROS && this.macrosTabController != null && this.macrosTabController.handleKeyPressed(keyCode)) {
            return true;
        }
        if (this.tab == Tab.SCRIPTS && this.scriptsTabController != null && this.scriptsTabController.handleKeyPressed(keyCode)) {
            return true;
        }
        return super.keyPressed(input);
    }

    private boolean onCanvasClick(double mouseX, double mouseY) {
        if (mouseY < canvasTopBound()) {
            dragging = false;
            resizing = false;
            return false;
        }

        boolean ctrl = isCtrlDown();

        List<MacroHudDataHandler.HudElement> layeredElements = HudElementUtils.sortedByLayer(activeCanvasElements());
        for (int i = layeredElements.size() - 1; i >= 0; i--) {
            MacroHudDataHandler.HudElement e = layeredElements.get(i);
            int ex = resolveElementX(e);
            int ey = resolveElementY(e);
            if (contains(ex, ey, e, mouseX, mouseY)) {
                if (ctrl) {
                    this.selected = e;
                    if (!selectedElementIds.add(e.id)) {
                        selectedElementIds.remove(e.id);
                    }
                    dragging = false;
                    resizing = false;
                    syncCanvasFields();
                    return true;
                }

                this.selected = e;
                if (!selectedElementIds.contains(e.id)) {
                    selectedElementIds.clear();
                    selectedElementIds.add(e.id);
                }

                if (canResize(e, mouseX, mouseY)) {
                    this.resizing = true;
                    this.dragging = false;
                    this.resizeStartMouseX = (int) mouseX;
                    this.resizeStartMouseY = (int) mouseY;
                    this.resizeStartWidth = e.width;
                    this.resizeStartHeight = e.height;
                    this.activeMoveSnapshot = captureSnapshots(List.of(e));
                } else {
                    this.activeMoveSnapshot = captureSnapshots(getSelectedElements());
                    this.dragStartScreenPositions.clear();
                    for (MacroHudDataHandler.HudElement selectedElement : getSelectedElements()) {
                        this.dragStartScreenPositions.put(selectedElement.id, new int[]{resolveElementX(selectedElement), resolveElementY(selectedElement)});
                    }
                    this.dragPrimaryElementId = e.id;
                    this.dragOffsetX = (int) mouseX - ex;
                    this.dragOffsetY = (int) mouseY - ey;
                    this.dragging = true;
                    this.resizing = false;
                }
                syncCanvasFields();
                return true;
            }
        }

        this.selected = null;
        selectedElementIds.clear();
        this.resizing = false;
        this.dragging = false;
        syncCanvasFields();
        return false;
    }

    private boolean onKeyboardClick(double x, double y) {
        for (LegendHit hit : legendHits) {
            if (x >= hit.x() && x <= hit.x() + hit.w() && y >= hit.y() && y <= hit.y() + hit.h()) {
                kbFilter = hit.filter().equals(kbFilter) ? null : hit.filter();
                return true;
            }
        }
        for (GameBindHit hit : gameBindHits) {
            if (x >= hit.x() && x <= hit.x() + hit.w() && y >= hit.y() && y <= hit.y() + hit.h()) {
                if (hit.bind().extra()) {
                    for (var extraKey : me.m0dii.utils.KeybindExtras.keysOf(hit.bind().mapping())) {
                        if (cellCodeOf(extraKey) == selectedKey) {
                            me.m0dii.utils.KeybindExtras.remove(hit.bind().mapping(), extraKey);
                        }
                    }
                } else {
                    me.m0dii.utils.KeybindExtras.unbind(hit.bind().mapping());
                }
                rebuildBindingMaps();
                return true;
            }
        }
        KbLayout floating = keyboardLayout();
        boolean overPanel = floating.wide() && this.kbPanelOpen
                && containsBox(x, y, floating.cardX(), floating.cardY(), floating.cardW(), floating.cardH());
        if (overPanel) {
            return onKeyboardPanelClick(x, y);
        }
        for (KeyCell cell : cells) {
            if (x >= cell.x() && x <= cell.x() + cell.w() && y >= cell.y() && y <= cell.y() + cell.h()) {
                List<String> ids = macroBindingIds.getOrDefault(cell.keyCode(), List.of());
                this.kbPanelOpen = true;
                this.kbCardLeft = cell.x() + cell.w() / 2 > floating.kbX() + floating.kbW() / 2;
                refreshTabWidgetVisibility();
                if (cell.keyCode() == selectedKey && !ids.isEmpty()) {
                    // Clicking the selected key again cycles through its macros.
                    int next = (ids.indexOf(selectedMacroId) + 1) % ids.size();
                    selectedMacroId = ids.get(next);
                } else {
                    selectedKey = cell.keyCode();
                    selectedMacroId = ids.isEmpty() ? null : ids.get(0);
                }
                syncKeyboardFields();
                return true;
            }
        }

        return false;
    }

    private boolean onKeyboardPanelClick(double x, double y) {
        KbLayout kb = keyboardLayout();
        int rowX = kb.cardX() + Theme.GAP_M;
        int rowW = kb.cardW() - Theme.GAP_M * 2;
        int lineY = kb.listTop();
        for (String id : macroBindingIds.getOrDefault(selectedKey, List.of())) {
            if (lineY + KB_ROW_H > kb.listBottom()) {
                break;
            }
            if (x >= rowX && x <= rowX + rowW && y >= lineY && y < lineY + KB_ROW_H) {
                selectedMacroId = id;
                syncKeyboardFields();
                return true;
            }
            lineY += KB_ROW_H;
        }
        return true;
    }

    private void updateDragging(int mouseX, int mouseY) {
        if ((!dragging && !resizing) || selected == null || this.minecraft == null) {
            return;
        }

        long window = this.minecraft.getWindow().handle();
        if (!this.leftMouseDown) {
            if (activeMoveSnapshot != null && hasSnapshotChanges(activeMoveSnapshot)) {
                moveUndoStack.push(activeMoveSnapshot);
                while (moveUndoStack.size() > 25) {
                    moveUndoStack.removeLast();
                }
            }
            activeMoveSnapshot = null;
            dragStartScreenPositions.clear();
            dragPrimaryElementId = null;
            dragging = false;
            resizing = false;
            snapGuideX = Integer.MIN_VALUE;
            snapGuideY = Integer.MIN_VALUE;
            return;
        }

        if (resizing) {
            int nextWidth = Math.clamp(resizeStartWidth + (mouseX - resizeStartMouseX), 1, 2000);
            int nextHeight = Math.clamp(resizeStartHeight + (mouseY - resizeStartMouseY), 1, 1200);
            int baseX = resolveElementX(selected);
            int baseY = resolveElementY(selected);
            if (isVanillaHudProxy(selected)) {
                snapGuideX = Integer.MIN_VALUE;
                snapGuideY = Integer.MIN_VALUE;
                applyVanillaProxyResize(selected, nextWidth, nextHeight);
                clampElementToCanvas(selected);
                return;
            }
            if (isShiftDown()) {
                int[] snapped = snapResizeToNeighbors(selected, baseX, baseY, nextWidth, nextHeight);
                nextWidth = snapped[0];
                nextHeight = snapped[1];
                snapGuideX = snapped[2];
                snapGuideY = snapped[3];
            } else {
                snapGuideX = Integer.MIN_VALUE;
                snapGuideY = Integer.MIN_VALUE;
            }
            selected.width = nextWidth;
            selected.height = nextHeight;

            int clampedX = Math.clamp(resolveElementX(selected), 0, Math.max(0, this.width - selected.width));
            int clampedY = Math.clamp(resolveElementY(selected), canvasTopBound(),
                    Math.max(canvasTopBound(), canvasBottomBound() - selected.height));
            setElementScreenPosition(selected, clampedX, clampedY);
            return;
        }

        int maxX = this.width - selected.width;
        int maxY = canvasBottomBound() - selected.height;
        int screenX = Math.clamp(mouseX - dragOffsetX, 0, Math.max(0, maxX));
        int screenY = Math.clamp(mouseY - dragOffsetY, canvasTopBound(), Math.max(canvasTopBound(), maxY));

        if (gridEnabled) {
            int[] snapped = snapToGrid(screenX, screenY);
            screenX = snapped[0];
            screenY = snapped[1];
            if (selectedElementIds.size() <= 1) {
                selected.width = snapped[2];
                selected.height = snapped[3];
            }
        }

        if (isShiftDown()) {
            MacroHudDataHandler.HudElement snapTarget = dragPrimaryElementId == null ? selected : findElementById(dragPrimaryElementId);
            if (snapTarget == null) {
                snapTarget = selected;
            }
            Set<String> excludedIds = selectedElementIds.size() > 1 ? new HashSet<>(selectedElementIds) : Set.of();
            int[] snappedToElements = snapElementToNeighbors(snapTarget, screenX, screenY, excludedIds);
            screenX = snappedToElements[0];
            screenY = snappedToElements[1];
        } else {
            snapGuideX = Integer.MIN_VALUE;
            snapGuideY = Integer.MIN_VALUE;
        }

        if (selectedElementIds.size() <= 1 || dragPrimaryElementId == null || !dragStartScreenPositions.containsKey(dragPrimaryElementId)) {
            setElementScreenPosition(selected, screenX, screenY);
            syncVanillaProxyConfigFromProxy(selected);
            refreshVanillaProxyPreview(selected);
            return;
        }

        int[] primaryStart = dragStartScreenPositions.get(dragPrimaryElementId);
        int dx = screenX - primaryStart[0];
        int dy = screenY - primaryStart[1];

        int boundedDx = dx;
        int boundedDy = dy;
        int canvasBottom = canvasBottomBound();
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            int[] start = dragStartScreenPositions.get(e.id);
            if (start == null) {
                continue;
            }
            int minDx = -start[0];
            int maxDx = this.width - e.width - start[0];
            int minDy = canvasTopBound() - start[1];
            int maxDy = canvasBottom - e.height - start[1];
            boundedDx = Math.clamp(boundedDx, minDx, maxDx);
            boundedDy = Math.clamp(boundedDy, minDy, maxDy);
        }

        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            int[] start = dragStartScreenPositions.get(e.id);
            if (start == null || hasAncestorIn(e, selectedElementIds)) {
                // Members of a selected group move with the group.
                continue;
            }
            setElementScreenPosition(e, start[0] + boundedDx, start[1] + boundedDy);
            syncVanillaProxyConfigFromProxy(e);
            refreshVanillaProxyPreview(e);
        }
    }

    private int[] snapToGrid(int x, int y) {
        int canvasW = this.width;
        int canvasH = canvasHeightBound();
        int cols = Math.max(1, gridCols);
        int rows = Math.max(1, gridRows);
        double cellW = canvasW / (double) cols;
        double cellH = canvasH / (double) rows;

        int col = Math.clamp((int) Math.round(x / cellW), 0, cols - 1);
        int row = Math.clamp((int) Math.round(y / cellH), 0, rows - 1);

        int snappedX = Math.clamp((int) Math.round(col * cellW), 0, Math.max(0, canvasW - 1));
        int snappedY = Math.clamp((int) Math.round(row * cellH), 0, Math.max(0, canvasH - 1));
        int snappedW = Math.clamp((int) Math.round(cellW), 1, 2000);
        int snappedH = Math.clamp((int) Math.round(cellH), 1, 1200);

        snappedX = Math.clamp(snappedX, 0, Math.max(0, canvasW - snappedW));
        snappedY = Math.clamp(snappedY, 0, Math.max(0, canvasH - snappedH));
        return new int[]{snappedX, snappedY + canvasTopBound(), snappedW, snappedH};
    }

    private int[] snapElementToNeighbors(MacroHudDataHandler.HudElement moving, int screenX, int screenY, Set<String> excludedIds) {
        int[] snapped = MacroWorkbenchSnapHelper.snapElementToNeighbors(
                moving,
                screenX,
                screenY,
                excludedIds,
                activeCanvasElements(),
                this::resolveElementX,
                this::resolveElementY,
                this.width,
                canvasTopBound(),
                canvasBottomBound()
        );
        snapGuideX = snapped[2];
        snapGuideY = snapped[3];
        return new int[]{snapped[0], snapped[1]};
    }

    private int[] snapResizeToNeighbors(MacroHudDataHandler.HudElement resizingElement, int baseX, int baseY, int width, int height) {
        return MacroWorkbenchSnapHelper.snapResizeToNeighbors(
                resizingElement,
                baseX,
                baseY,
                width,
                height,
                activeCanvasElements(),
                this::resolveElementX,
                this::resolveElementY,
                this.width,
                canvasBottomBound()
        );
    }

    private void drawSnapGuides(GuiGraphicsExtractor context) {
        if (!(dragging && isShiftDown()) && !(resizing && isShiftDown())) {
            return;
        }
        int canvasBottom = Math.max(canvasTopBound() + 1, canvasBottomBound());
        if (snapGuideX != Integer.MIN_VALUE) {
            context.fill(snapGuideX, canvasTopBound(), snapGuideX + 1, canvasBottom, 0x90FFD75A);
        }
        if (snapGuideY != Integer.MIN_VALUE) {
            context.fill(0, snapGuideY, this.width, snapGuideY + 1, 0x90FFD75A);
        }
    }

    private void drawGridOverlay(GuiGraphicsExtractor context) {
        int canvasTop = canvasTopBound();
        int canvasBottom = Math.max(canvasTop + 1, canvasBottomBound());
        int canvasRight = this.width;

        for (int c = 1; c < Math.max(1, gridCols); c++) {
            int x = (int) Math.round((c * canvasRight) / (double) Math.max(1, gridCols));
            context.fill(x, canvasTop, x + 1, canvasBottom, 0x45FFFFFF);
        }
        for (int r = 1; r < Math.max(1, gridRows); r++) {
            int y = canvasTop + (int) Math.round((r * (canvasBottom - canvasTop)) / (double) Math.max(1, gridRows));
            context.fill(0, y, canvasRight, y + 1, 0x35FFFFFF);
        }
    }

    private void drawCenterLinesOverlay(GuiGraphicsExtractor context) {
        int canvasTop = canvasTopBound();
        int canvasBottom = Math.max(canvasTop + 1, canvasBottomBound());
        int centerX = this.width / 2;
        int centerY = canvasTop + (canvasBottom - canvasTop) / 2;
        context.fill(centerX, canvasTop, centerX + 1, canvasBottom, 0x80FFCC66);
        context.fill(0, centerY, this.width, centerY + 1, 0x80FFCC66);
    }

    private void drawCanvasElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element) {
        int margin = Math.min(element.margin, Math.max(0, Math.min(element.width, element.height) / 2 - 2));
        if (margin > 0 && !isVanillaHudProxy(element) && !isExternalCanvasProxy(element)) {
            // Draw a smaller copy, then the selection outline around the full box.
            int fx = resolveElementX(element);
            int fy = resolveElementY(element);
            MacroHudDataHandler.HudElement inset = MacroHudDataHandler.cloneElement(element);
            inset.id = "";
            inset.margin = 0;
            inset.parentId = "";
            inset.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
            inset.x = fx + margin;
            inset.y = fy + margin;
            inset.width = element.width - margin * 2;
            inset.height = element.height - margin * 2;
            previewTextOptions = element;
            try {
                drawCanvasElementBox(context, inset);
            } finally {
                previewTextOptions = null;
            }
            drawSelectedOutline(context, fx, fy, fx + element.width, fy + element.height,
                    selectedElementIds.contains(element.id));
            return;
        }
        previewTextOptions = element;
        try {
            drawCanvasElementBox(context, element);
        } finally {
            previewTextOptions = null;
        }
    }

    /** The element being drawn; its text options (shadow, outline, capitals) apply in the preview. */
    private MacroHudDataHandler.HudElement previewTextOptions;

    private void drawCanvasElementBox(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element) {
        if (isVanillaHudProxy(element)) {
            refreshVanillaProxyPreview(element);
        }

        int x1 = resolveElementX(element);
        int y1 = resolveElementY(element);
        int x2 = x1 + element.width;
        int y2 = y1 + element.height;

        if (isVanillaHudProxy(element) && vanillaPreviewMode == VanillaPreviewMode.ACTUAL) {
            drawVanillaHudActualPreview(context, element, x1, y1, x2, y2);
            drawSelectedOutline(context, x1, y1, x2, y2, selectedElementIds.contains(element.id));
            return;
        }

        boolean customWidget = element.type == MacroHudDataHandler.ElementType.ICON
                || element.type == MacroHudDataHandler.ElementType.BAR
                || element.type == MacroHudDataHandler.ElementType.VALUE
                || element.type == MacroHudDataHandler.ElementType.LIST
                || element.type == MacroHudDataHandler.ElementType.INVENTORY
                || element.type == MacroHudDataHandler.ElementType.SHAPE
                || element.type == MacroHudDataHandler.ElementType.STATE_BADGE
                || element.type == MacroHudDataHandler.ElementType.REDSTONE_TIMELINE
                || element.type == MacroHudDataHandler.ElementType.STATUS
                || element.type == MacroHudDataHandler.ElementType.RADIAL_GAUGE
                || element.type == MacroHudDataHandler.ElementType.SPARKLINE
                || element.type == MacroHudDataHandler.ElementType.CROSSHAIR
                || element.type == MacroHudDataHandler.ElementType.COMPASS
                || element.type == MacroHudDataHandler.ElementType.GROUP_BOX
                || element.type == MacroHudDataHandler.ElementType.IMAGE;

        if (customWidget) {
            drawCanvasSpecialWidget(context, element, x1, y1, x2, y2);
            drawSelectedOutline(context, x1, y1, x2, y2, selectedElementIds.contains(element.id));
            return;
        }

        if (isMinimapProxy(element) && MinimapModule.INSTANCE.isEnabled() && MapTracker.currentKey() != null) {
            // The real minimap, so that size and style can be judged while editing.
            HudCanvasDataHandler.HudCanvasElement preview = new HudCanvasDataHandler.HudCanvasElement();
            applyProxyToExternalCanvas(element, preview);
            preview.padding = getMutableExternalCanvasElement(element).padding;
            MinimapRenderer.render(context, x1, y1, element.width, element.height, preview, 1.0f);
            drawSelectedOutline(context, x1, y1, x2, y2, selectedElementIds.contains(element.id));
            return;
        }

        List<String> lines;
        if (isSecondaryChatProxy(element)) {
            lines = buildExternalProxyPreviewLines(element, "Secondary Chat");
        } else if (isPickupNotifierProxy(element)) {
            lines = buildExternalProxyPreviewLines(element, "Pick-up Notifier");
        } else if (isNbtInspectorProxy(element)) {
            lines = buildExternalProxyPreviewLines(element, "NBT Inspector");
        } else if (isMinimapProxy(element)) {
            lines = buildExternalProxyPreviewLines(element, "Minimap");
        } else if (element.type == MacroHudDataHandler.ElementType.MACRO_KEYBINDS) {
            lines = buildMacroKeybindPreviewLines(element);
        } else {
            lines = splitLines(expandForCanvas(element.type == MacroHudDataHandler.ElementType.TEXT ? element.text : element.label));
        }

        if (!MacroHudRuntime.drawStyleFrame(context, element, x1, y1, x2 - x1, y2 - y1, false)) {
            if (element.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(element));
            }
            if (element.drawBorder) {
                drawCanvasElementBorder(context, element, x1, y1, x2, y2);
            }
        }

        float scale = Math.clamp(element.fontScale, 0.5f, 4.0f);
        int lineHeight = Math.max(6, Math.round(Math.max(6, element.lineHeight) * scale));
        int totalHeight = Math.max(8, lines.size() * lineHeight);
        int startY = alignedStartY(element, totalHeight, element.drawBackground);

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int textWidth = Math.max(1, Math.round(styledLineWidth(line) * scale));
            int x = alignedStartX(x1, element, textWidth, element.drawBackground);
            int y = startY + i * lineHeight;
            drawStyledTextLine(context, line, x, y, element.textColor, scale);
        }

        drawSelectedOutline(context, x1, y1, x2, y2, selectedElementIds.contains(element.id));
    }

    private void drawCanvasSpecialWidget(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        switch (e.type) {
            case ICON -> drawCanvasIconPreview(context, e, x1, y1, x2, y2);
            case BAR -> drawCanvasBarPreview(context, e, x1, y1, x2, y2);
            case VALUE -> drawCanvasValuePreview(context, e, x1, y1, x2, y2);
            case LIST -> drawCanvasListPreview(context, e, x1, y1, x2, y2);
            case INVENTORY -> drawCanvasInventoryPreview(context, e, x1, y1, x2, y2);
            case SHAPE -> drawCanvasShapePreview(context, e, x1, y1, x2, y2);
            case STATE_BADGE -> drawCanvasStateBadgePreview(context, e, x1, y1, x2, y2);
            case REDSTONE_TIMELINE -> drawCanvasRedstoneTimelinePreview(context, e, x1, y1, x2, y2);
            case STATUS -> drawCanvasStatusPreview(context, e, x1, y1, x2, y2);
            case IMAGE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.image(context, this.font, e, x1, y1, x2 - x1, y2 - y1, true);
            }
            case RADIAL_GAUGE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                double min = e.minValue;
                double max = e.maxValue;
                Double maxToken = resolveCanvasNumericToken(e.sourceTokenMax);
                if (maxToken != null) {
                    max = maxToken;
                }
                Double valueToken = resolveCanvasNumericToken(e.sourceToken);
                double value = valueToken == null ? (min + max) * 0.65 : valueToken;
                me.m0dii.modules.macros.hud.HudWidgets.radialGauge(context, this.font, e, x1, y1, x2 - x1, y2 - y1, value, min, max,
                        StringUtils.preserve(e.prefix) + NumberText.formatValue(value) + StringUtils.preserve(e.suffix));
            }
            case SPARKLINE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.sparkline(context, this.font, e, x1, y1, x2 - x1, y2 - y1,
                        resolveCanvasNumericToken(e.sourceToken), true);
            }
            case CROSSHAIR -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.crosshair(context, e, x1, y1, x2 - x1, y2 - y1,
                        me.m0dii.modules.macros.hud.HudWidgets.CrosshairTarget.parse(e.crosshairPreview));
            }
            case COMPASS -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                float heading = this.minecraft != null && this.minecraft.player != null
                        ? this.minecraft.player.getYRot() + 180f : 35f;
                me.m0dii.modules.macros.hud.HudWidgets.compass(context, this.font, e, x1, y1, x2 - x1, y2 - y1, heading);
            }
            case GROUP_BOX -> {
                if (me.m0dii.modules.macros.hud.HudWidgets.groupUsesFrame(e)) {
                    drawCanvasFrame(context, e, x1, y1, x2, y2);
                }
                me.m0dii.modules.macros.hud.HudWidgets.groupBox(context, this.font, e, x1, y1, x2 - x1, y2 - y1,
                        expandForCanvas(e.label));
            }
            default -> {
                // no-op
            }
        }
    }

    private void drawCanvasIconPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        if ("entity_model".equalsIgnoreCase(StringUtils.safe(e.iconKind))) {
            HudEntityModelRenderer.draw(context, this.minecraft, e, x1, y1, e.width, e.height);
        } else {
            ItemStack stack = MacroHudRuntime.resolveIconStack(e.iconKind, e.iconId);
            int ix = x1 + Math.max(0, (e.width - 16) / 2);
            int iy = y1 + Math.max(0, (e.height - 16) / 2);
            context.item(stack, ix, iy);
        }
        String label = StringUtils.safe(e.label);
        if (!label.isBlank()) {
            float scale = Math.max(0.5f, e.fontScale);
            int textW = Math.max(1, Math.round(styledLineWidth(label) * scale));
            int tx = alignedStartX(x1, e, textW, true);
            int ty = y1 + Math.max(1, e.height - Math.max(9, Math.round(9 * scale)));
            drawStyledTextLine(context, label, tx, ty, e.textColor, scale);
        }
    }

    private void drawCanvasBarPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        double min = e.minValue;
        double max = e.maxValue;
        Double maxToken = resolveCanvasNumericToken(e.sourceTokenMax);
        if (maxToken != null) {
            max = maxToken;
        }
        Double valueToken = resolveCanvasNumericToken(e.sourceToken);
        double value = valueToken == null ? min : valueToken;
        if (max <= min) {
            max = min + 1.0;
        }
        float progress = (float) Math.clamp((value - min) / (max - min), 0.0, 1.0);
        int innerX = x1 + 1;
        int innerY = y1 + 1;
        int innerW = Math.max(1, e.width - 2);
        int innerH = Math.max(1, e.height - 2);
        int fillW = Math.round(innerW * progress);
        for (int px = 0; px < fillW; px++) {
            float t = innerW == 1 ? progress : (px / (float) (innerW - 1));
            int c = me.m0dii.modules.macros.hud.HudWidgets.fillColor(e, t, progress);
            context.fill(innerX + px, innerY, innerX + px + 1, innerY + innerH, c);
        }
    }

    private void drawCanvasValuePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        Double valueToken = resolveCanvasNumericToken(e.sourceToken);
        double value = valueToken == null ? 0.0 : valueToken;
        String prefix = StringUtils.preserve(e.prefix);
        if (prefix.isBlank()) {
            String label = StringUtils.safe(e.label);
            if (!label.isBlank() && !"Value".equalsIgnoreCase(label)) {
                prefix = label + ": ";
            }
        }
        String text = prefix + NumberText.formatValue(value) + StringUtils.preserve(e.suffix);
        float scale = Math.max(0.5f, e.fontScale);
        int tw = Math.max(1, Math.round(styledLineWidth(text) * scale));
        int tx = alignedStartX(x1, e, tw, true);
        int ty = alignedStartY(e, Math.max(9, Math.round(9 * scale)), true);
        drawStyledTextLine(context, text, tx, ty, e.textColor, scale);
    }

    private void drawCanvasListPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        String src = MacroPlaceholders.expandForCanvas(this.minecraft, "{" + StringUtils.safe(e.sourceToken) + "}");
        List<String> lines = MacroWorkbenchCanvasUtils.splitListSource(src);
        if (lines.isEmpty()) {
            lines = List.of("(none)");
        }
        int maxLines = Math.max(1, e.maxLines);
        int scroll = Math.clamp(e.listScroll, 0, Math.max(0, lines.size() - 1));
        int end = Math.min(lines.size(), scroll + maxLines);
        List<String> visible = lines.subList(scroll, end);
        int startY = y1 + 3;
        int lineHeight = Math.max(8, Math.round(Math.max(6, e.lineHeight) * Math.max(0.5f, e.fontScale)));
        for (int i = 0; i < visible.size(); i++) {
            int yy = startY + i * lineHeight;
            if (yy > y2 - 10) {
                break;
            }
            drawStyledTextLine(context, visible.get(i), x1 + 4, yy, e.textColor, Math.max(0.5f, e.fontScale));
        }
    }

    private void drawCanvasInventoryPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        if (this.minecraft == null || this.minecraft.player == null) {
            return;
        }
        MacroInventoryWidgetSupport.extractRenderState(
                context,
                this.font,
                e,
                this.minecraft.player,
                x1,
                y1,
                e.width,
                e.height
        );
    }

    private void drawCanvasShapePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        me.m0dii.modules.macros.hud.HudShapes.render(context, e, x1, y1, Math.max(1, x2 - x1), Math.max(1, y2 - y1),
                canvasBackgroundColor(e), e.borderColor);
    }

    private void drawCanvasFrame(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
    }

    private void drawCanvasStatusPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        me.m0dii.modules.macros.hud.StatusHudWidget.render(context, this.font, x1, y1, x2 - x1, y2 - y1, e, true);
    }

    private void drawCanvasRedstoneTimelinePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        me.m0dii.modules.redstonetimeline.RedstoneTimelineWidget.render(context, this.font, x1, y1, x2 - x1, y2 - y1,
                StringUtils.safe(e.label).isBlank() ? "Redstone" : e.label, Math.max(1, e.maxLines),
                e.timelineWindowTicks, e.timelineShowLabels, e.colorStart, e.textColor, true);
    }

    private void drawCanvasStateBadgePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        boolean on = true;
        int bg = on ? e.colorStart : e.colorEnd;
        context.fill(x1, y1, x2, y2, bg);
        if (e.drawBorder) {
            drawCanvasElementBorder(context, e, x1, y1, x2, y2);
        }
        String baseLabel = StringUtils.safe(e.label).isBlank() ? "State" : e.label;
        String label = e.stateShowValue ? (baseLabel + ": " + (on ? StringUtils.safe(e.stateOnText) : StringUtils.safe(e.stateOffText))) : baseLabel;
        float scale = Math.clamp(e.fontScale, 0.5f, 4.0f);
        int textWidth = Math.max(1, Math.round(styledLineWidth(label) * scale));
        int tx = alignedStartX(x1, e, textWidth, true);
        int ty = alignedStartY(e, Math.max(9, Math.round(Math.max(6, e.lineHeight) * scale)), true);
        drawStyledTextLine(context, label, tx, ty, e.textColor, scale);
    }

    private void drawVanillaHudActualPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x1, int y1, int x2, int y2) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(element);
        if (type == null) {
            return;
        }
        float scale = vanillaScaleForProxy(type, element);
        HudTweaksSettings.ElementConfig config = currentVanillaHudConfig(type, scale, element);
        int baseWidth = vanillaBaseWidth(type);
        int baseHeight = vanillaBaseHeight(type);
        VanillaHudDescriptor descriptor = vanillaHudDescriptor(type);
        float sx = Math.max(0.01f, element.width / (float) Math.max(1, baseWidth));
        float sy = Math.max(0.01f, element.height / (float) Math.max(1, baseHeight));

        context.pose().pushMatrix();
        context.pose().translate(x1, y1);
        context.pose().scale(sx, sy);
        switch (type) {
            case ACTION_BAR -> drawActualActionBarPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
            case BOSS_BAR -> drawActualBossBarPreview(context);
            case CROSSHAIR -> drawActualCrosshairPreview(context);
            case DEBUG_SCREEN -> drawActualDebugScreenPreview(context);
            case HOTBAR_GROUP -> drawActualHotbarGroupPreview(context);
            case PLAYER_LIST -> drawActualPlayerListPreview(context, baseWidth, baseHeight);
            case SCOREBOARD -> drawActualScoreboardPreview(context, baseWidth, baseHeight);
            case SCREEN_TITLE -> drawActualScreenTitlePreview(context, descriptor.baseWidth());
            case STATUS_EFFECT -> drawActualStatusEffectPreview(context, descriptor.baseWidth());
            case SUBTITLES -> drawActualSubtitlesPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
            case TOAST -> drawActualToastPreview(context);
            case TOOLTIP -> drawActualTooltipPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
        }
        context.pose().popMatrix();

        drawVanillaPreviewOverlay(context, type, config, x1, y1, x2, y2);
    }

    private void drawActualActionBarPreview(GuiGraphicsExtractor context, int width, int height) {
        String text = "Sample Action Bar";
        int tw = this.font.width(text);
        int tx = Math.max(0, (width - tw) / 2);
        int ty = Math.max(0, (height - 9) / 2);
        context.textWithBackdrop(this.font, Component.literal(text), tx, ty, tw, 0xFFFFFFFF);
    }

    private void drawActualBossBarPreview(GuiGraphicsExtractor context) {
        String title = "Boss Name";
        int tw = this.font.width(title);
        context.text(this.font, title, Math.max(0, (182 - tw) / 2), 0, 0xFFFFFFFF);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, BOSS_BAR_PINK_BACKGROUND_TEXTURE, 182, 5, 0, 0, 0, 12, 182, 5);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, BOSS_BAR_PINK_PROGRESS_TEXTURE, 182, 5, 0, 0, 0, 12, 118, 5);
    }

    private void drawActualCrosshairPreview(GuiGraphicsExtractor context) {
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_CROSSHAIR_TEXTURE, 0, 0, 15, 15);
    }

    private void drawActualDebugScreenPreview(GuiGraphicsExtractor context) {
        String[] lines = {
                "Minecraft 1.21.11/Fabric",
                "XYZ: 123.45 / 64.00 / -78.90",
                "Block: 123 64 -79",
                "Facing: north",
                "Biome: minecraft:plains",
                "FPS: 144"
        };
        for (int i = 0; i < lines.length; i++) {
            context.text(this.font, lines[i], 2, 2 + i * 10, 0xFFE0E0E0);
        }
    }

    private void drawActualHotbarGroupPreview(GuiGraphicsExtractor context) {
        Player player = this.minecraft == null ? null : this.minecraft.player;
        int health = player == null ? 18 : Math.clamp(Math.round(player.getHealth()), 1, 20);
        int food = player == null ? 18 : Math.clamp(player.getFoodData().getFoodLevel(), 0, 20);
        int selectedSlot = player == null ? 0 : Math.clamp(player.getInventory().getSelectedSlot(), 0, 8);
        int experience = player == null ? 12 : Math.max(1, player.experienceLevel);

        for (int i = 0; i < 10; i++) {
            int heartX = i * 8;
            int foodX = 182 - 9 - i * 8;
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.CONTAINER),
                    heartX, 0, 9, 9);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.EMPTY),
                    foodX, 0, 9, 9);

            int heartValue = i * 2 + 2;
            if (health >= heartValue) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.FULL),
                        heartX, 0, 9, 9);
            } else if (health == heartValue - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.HALF),
                        heartX, 0, 9, 9);
            }

            int foodValue = i * 2 + 2;
            if (food >= foodValue) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.FULL),
                        foodX, 0, 9, 9);
            } else if (food == foodValue - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.HALF),
                        foodX, 0, 9, 9);
            }
        }

        for (int i = 0; i < 10; i++) {
            int armorValue = player == null ? 14 : Math.clamp(player.getArmorValue(), 0, 20);
            int armorX = i * 8;
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_EMPTY_TEXTURE, armorX, 8, 9, 9);
            int armorTarget = i * 2 + 2;
            if (armorValue >= armorTarget) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_FULL_TEXTURE, armorX, 8, 9, 9);
            } else if (armorValue == armorTarget - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_HALF_TEXTURE, armorX, 8, 9, 9);
            }
        }

        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_EXPERIENCE_BAR_BACKGROUND_TEXTURE, 182, 5, 0, 0, 0, 12, 182, 5);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_EXPERIENCE_BAR_PROGRESS_TEXTURE, 182, 5, 0, 0, 0, 12, 124, 5);
        String level = Integer.toString(experience);
        context.text(this.font, level, Math.max(0, (182 - this.font.width(level)) / 2), 8, 0xFF80FF20);

        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_HOTBAR_TEXTURE, 182, 22, 0, 0, 0, 17, 182, 22);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_HOTBAR_SELECTION_TEXTURE, selectedSlot * 20 - 1, 16, 24, 24);
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = previewHotbarStack(player, slot);
            if (!stack.isEmpty()) {
                context.item(stack, 3 + slot * 20, 20);
                context.itemDecorations(this.font, stack, 3 + slot * 20, 20);
            }
        }
    }

    private void drawActualPlayerListPreview(GuiGraphicsExtractor context, int width, int height) {
        if (this.minecraft != null && this.minecraft.level != null && this.minecraft.gui != null) {
            Scoreboard scoreboard = this.minecraft.level.getScoreboard();
            Objective objective = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.LIST);
            if (scoreboard != null) {
                VanillaPlayerListMetrics metrics = currentPlayerListMetrics();
                context.pose().pushMatrix();
                context.pose().translate(-metrics.left(), -metrics.top());
                this.minecraft.gui.hud.getTabList().extractRenderState(context, metrics.renderWidth(), scoreboard, objective);
                context.pose().popMatrix();
                return;
            }
        }
        int panelColor = 0xA0202020;
        context.fill(20, 0, width - 20, height, panelColor);
        String[] rows = {
                playerPreviewName(),
                "Alex",
                "Builder42",
                "Spectator",
                "NetherRunner"
        };
        int y = 8;
        for (int i = 0; i < rows.length; i++) {
            context.fill(24, y - 2, width - 24, y + 9, (i & 1) == 0 ? 0x402F2F2F : 0x30202020);
            context.text(this.font, rows[i], 30, y, 0xFFFFFFFF);
            context.text(this.font, "||||", width - 48, y, 0xFF7CFF7C);
            y += 12;
        }
    }

    private void drawActualScoreboardPreview(GuiGraphicsExtractor context, int width, int height) {
        if (this.minecraft != null && this.minecraft.gui != null) {
            Objective objective = effectiveSidebarObjective();
            if (objective != null) {
                VanillaSidebarMetrics metrics = currentSidebarMetrics();
                context.pose().pushMatrix();
                context.pose().translate(-metrics.left(), -metrics.top());
                ((InGameHudAccessor) this.minecraft.gui.hud).m0dev$renderScoreboardSidebar(context, objective);
                context.pose().popMatrix();
                return;
            }
        }
        context.fill(0, 0, width, height, 0x70101010);
    }

    private void drawActualScreenTitlePreview(GuiGraphicsExtractor context, int width) {
        String title = "Title";
        String subtitle = "Subtitle text";
        int titleWidth = this.font.width(title);
        context.pose().pushMatrix();
        context.pose().translate(Math.max(0, (width - titleWidth * 2) / 2), 6);
        context.pose().scale(2.0f, 2.0f);
        context.text(this.font, title, 0, 0, 0xFFFFFFFF);
        context.pose().popMatrix();
        int subtitleWidth = this.font.width(subtitle);
        context.text(this.font, subtitle, Math.max(0, (width - subtitleWidth) / 2), 44, 0xFFE0E0E0);
    }

    private void drawActualStatusEffectPreview(GuiGraphicsExtractor context, int width) {
        ItemStack[] icons = {
                new ItemStack(Items.POTION),
                new ItemStack(Items.GOLDEN_APPLE),
                new ItemStack(Items.FEATHER),
                new ItemStack(Items.TURTLE_HELMET)
        };
        for (int i = 0; i < icons.length; i++) {
            int row = i / 2;
            int col = i % 2;
            int x = width - 25 - col * 25;
            int y = 1 + row * 25;
            context.blitSprite(RenderPipelines.GUI_TEXTURED,
                    i == 0 ? HUD_EFFECT_BACKGROUND_AMBIENT_TEXTURE : HUD_EFFECT_BACKGROUND_TEXTURE,
                    x, y, 24, 24);
            context.item(icons[i], x + 4, y + 4);
        }
    }

    private void drawActualSubtitlesPreview(GuiGraphicsExtractor context, int width, int height) {
        String[] lines = {"< Footsteps", "> Zombie groans"};
        for (int i = 0; i < lines.length; i++) {
            int yy = height - 20 - i * 10;
            int lineWidth = this.font.width(lines[i]);
            int x = Math.max(0, width - lineWidth - 8);
            context.fill(x - 2, yy - 1, width, yy + 9, 0x80000000);
            context.text(this.font, lines[i], x, yy, 0xFFFFFFFF);
        }
    }

    private void drawActualToastPreview(GuiGraphicsExtractor context) {
        context.blitSprite(RenderPipelines.GUI_TEXTURED, TOAST_SYSTEM_TEXTURE, 160, 32, 0, 0, 0, 0, 160, 32);
        context.item(new ItemStack(Items.DIAMOND), 8, 8);
        context.text(this.font, "Advancement Made!", 30, 7, 0xFFFFFF00);
        context.text(this.font, "Shiny Preview", 30, 18, 0xFFFFFFFF);
    }

    private void drawActualTooltipPreview(GuiGraphicsExtractor context, int width, int height) {
        context.fill(0, 0, width, height, 0xF0100010);
        context.fill(0, 0, width, 1, 0x50A0A0FF);
        context.fill(0, height - 1, width, height, 0x505050AA);
        context.fill(0, 0, 1, height, 0x50A0A0FF);
        context.fill(width - 1, 0, width, height, 0x505050AA);
        context.text(this.font, "Diamond Sword", 4, 4, 0xFF55FFFF);
        context.text(this.font, "+7 Attack Damage", 4, 16, 0xFFAAAAFF);
    }

    private void drawVanillaPreviewOverlay(GuiGraphicsExtractor context,
                                           HudTweaksSettings.ElementType type,
                                           HudTweaksSettings.ElementConfig config,
                                           int x1,
                                           int y1,
                                           int x2,
                                           int y2) {
        float opacity = Math.clamp(config.opacity, 0.0f, 1.0f);
        if (opacity < 0.99f) {
            int alpha = Math.clamp(Math.round((1.0f - opacity) * 180.0f), 0, 220);
            context.fill(x1, y1, x2, y2, alpha << 24);
        }
        if (!config.display) {
            context.fill(x1, y1, x2, y2, 0x88000000);
            String hidden = vanillaPreviewLabel(type) + " [Hidden]";
            context.text(this.font, hidden, x1 + 4, y1 + 4, 0xFFFFA0A0);
        }
    }

    private ItemStack previewHotbarStack(Player player, int slot) {
        if (player != null && slot >= 0 && slot < 9) {
            return player.getInventory().getItem(slot);
        }
        return switch (slot) {
            case 0 -> new ItemStack(Items.DIAMOND_SWORD);
            case 1 -> new ItemStack(Items.BOW);
            case 2 -> new ItemStack(Items.COOKED_BEEF, 16);
            case 3 -> new ItemStack(Items.COBBLESTONE, 64);
            case 4 -> new ItemStack(Items.TORCH, 32);
            case 5 -> new ItemStack(Items.WATER_BUCKET);
            case 6 -> new ItemStack(Items.GOLDEN_APPLE, 3);
            case 7 -> new ItemStack(Items.ENDER_PEARL, 8);
            case 8 -> new ItemStack(Items.CLOCK);
            default -> ItemStack.EMPTY;
        };
    }

    private String playerPreviewName() {
        if (this.minecraft != null && this.minecraft.player != null) {
            return this.minecraft.player.getName().getString();
        }
        return "Player";
    }

    private VanillaPlayerListMetrics currentPlayerListMetrics() {
        return currentPlayerListMetrics(1.0f);
    }

    private VanillaPlayerListMetrics currentPlayerListMetrics(float scale) {
        float clampedScale = Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        int renderWidth = Math.max(1, Math.round(this.width / clampedScale));
        int top = 9;
        if (this.minecraft == null || this.minecraft.gui == null || this.minecraft.player == null || this.minecraft.player.connection == null) {
            int fallbackWidth = 240;
            return new VanillaPlayerListMetrics(
                    Math.round(((renderWidth - fallbackWidth) / 2.0f) * clampedScale),
                    Math.round(top * clampedScale),
                    Math.round(fallbackWidth * clampedScale),
                    Math.round(140 * clampedScale),
                    renderWidth
            );
        }

        var playerListHud = this.minecraft.gui.hud.getTabList();
        List<PlayerInfo> entries = this.minecraft.player.connection.getListedOnlinePlayers().stream().limit(80).toList();
        int nameWidth = 0;
        int scoreWidth = 0;
        Scoreboard scoreboard = this.minecraft.level == null ? null : this.minecraft.level.getScoreboard();
        Objective objective = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.LIST);
        boolean scoreHearts = objective != null && objective.getRenderType() == net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.HEARTS;
        int colonWidth = this.font.width(":");

        for (PlayerInfo entry : entries) {
            nameWidth = Math.max(nameWidth, this.font.width(playerListHud.getNameForDisplay(entry)));
            if (objective != null && scoreboard != null && !scoreHearts) {
                ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(entry.getProfile()), objective);
                if (score != null) {
                    scoreWidth = Math.max(scoreWidth, colonWidth + this.font.width(score.formatValue(objective.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.PLAYER_LIST_DEFAULT))));
                }
            }
        }

        int size = entries.size();
        int rows = size;
        int columns = 1;
        while (rows > 20) {
            columns++;
            rows = (size + columns - 1) / columns;
        }

        boolean showSkins = true;
        int scoreAreaWidth = objective == null ? 0 : (scoreHearts ? 90 : scoreWidth);
        int columnWidth = columns == 0 ? 0 : Math.min(columns * ((showSkins ? 9 : 0) + nameWidth + scoreAreaWidth + 13), renderWidth - 50) / Math.max(1, columns);
        int tableWidth = columnWidth * Math.max(1, columns) + Math.max(0, columns - 1) * 5;
        int fullWidth = tableWidth;

        Component header = ((PlayerListHudAccessor) playerListHud).m0dev$getHeader();
        Component footer = ((PlayerListHudAccessor) playerListHud).m0dev$getFooter();
        int currentY = 10;
        if (header != null) {
            List<?> wrappedHeader = this.font.split(header, renderWidth - 50);
            for (Object line : wrappedHeader) {
                fullWidth = Math.max(fullWidth, this.font.width((net.minecraft.util.FormattedCharSequence) line));
            }
            currentY += wrappedHeader.size() * 9 + 1;
        }
        currentY += rows * 9;
        if (footer != null) {
            currentY += 1;
            List<?> wrappedFooter = this.font.split(footer, renderWidth - 50);
            for (Object line : wrappedFooter) {
                fullWidth = Math.max(fullWidth, this.font.width((net.minecraft.util.FormattedCharSequence) line));
            }
            currentY += wrappedFooter.size() * 9;
        }

        int left = renderWidth / 2 - fullWidth / 2 - 1;
        int height = Math.max(20, currentY - top);
        int width = Math.max(20, fullWidth + 2);
        return new VanillaPlayerListMetrics(
                Math.round(left * clampedScale),
                Math.round(top * clampedScale),
                Math.round(width * clampedScale),
                Math.round(height * clampedScale),
                renderWidth
        );
    }

    private VanillaSidebarMetrics currentSidebarMetrics() {
        return currentSidebarMetrics(1.0f);
    }

    private VanillaSidebarMetrics currentSidebarMetrics(float scale) {
        float clampedScale = Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        Objective objective = effectiveSidebarObjective();
        if (objective == null) {
            int fallbackWidth = 144;
            int fallbackHeight = 100;
            int logicalHeight = Math.max(1, Math.round(this.height / clampedScale));
            int logicalTop = Math.max(0, logicalHeight / 2 - (fallbackHeight * 2 / 3));
            int logicalLeft = Math.max(0, Math.round(this.width / clampedScale) - fallbackWidth - 5);
            return new VanillaSidebarMetrics(
                    Math.round(logicalLeft * clampedScale),
                    Math.round(logicalTop * clampedScale),
                    Math.round(fallbackWidth * clampedScale),
                    Math.round(fallbackHeight * clampedScale)
            );
        }

        Scoreboard scoreboard = objective.getScoreboard();
        int width = this.font.width(objective.getDisplayName());
        int colonWidth = this.font.width(":");
        List<VanillaSidebarEntryMetrics> entries = scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner))
                .limit(15)
                .map(entry -> measureSidebarEntry(scoreboard, objective, entry))
                .toList();
        for (VanillaSidebarEntryMetrics entry : entries) {
            width = Math.max(width, this.font.width(entry.name()) + (entry.scoreWidth() > 0 ? colonWidth + entry.scoreWidth() : 0));
        }

        int listHeight = entries.size() * 9;
        int logicalHeight = Math.max(1, Math.round(this.height / clampedScale));
        int logicalWidth = Math.max(1, Math.round(this.width / clampedScale));
        int bottom = logicalHeight / 2 + listHeight / 3;
        int top = bottom - listHeight - 10;
        int scaledWidth = Math.round((width + 4) * clampedScale);
        int scaledHeight = Math.round((listHeight + 10) * clampedScale);
        int scaledRight = Math.round((logicalWidth - 1) * clampedScale);
        int scaledBottom = Math.round(bottom * clampedScale);
        return new VanillaSidebarMetrics(
                scaledRight - scaledWidth,
                scaledBottom - scaledHeight,
                scaledWidth,
                scaledHeight
        );
    }

    private VanillaSidebarEntryMetrics measureSidebarEntry(Scoreboard scoreboard,
                                                           Objective objective,
                                                           PlayerScoreEntry entry) {
        PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
        Component decoratedName = PlayerTeam.formatNameForTeam(team, entry.ownerName());
        Component scoreText = entry.formatValue(objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT));
        return new VanillaSidebarEntryMetrics(decoratedName, this.font.width(scoreText));
    }

    private Objective effectiveSidebarObjective() {
        Scoreboard scoreboard = this.minecraft == null || this.minecraft.level == null ? null : this.minecraft.level.getScoreboard();
        Objective live = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (live != null) {
            return live;
        }
        return previewSidebarObjective();
    }

    private Objective previewSidebarObjective() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = scoreboard.addObjective(
                "m0dev_preview_sidebar",
                ObjectiveCriteria.DUMMY,
                Component.literal("Objectives"),
                ObjectiveCriteria.RenderType.INTEGER,
                false,
                StyledFormat.SIDEBAR_DEFAULT
        );
        addPreviewSidebarScore(scoreboard, objective, "Kills", 12);
        addPreviewSidebarScore(scoreboard, objective, "Beds", 3);
        addPreviewSidebarScore(scoreboard, objective, "Ping", 42);
        addPreviewSidebarScore(scoreboard, objective, "Coins", 256);
        return objective;
    }

    private void addPreviewSidebarScore(Scoreboard scoreboard, Objective objective, String name, int value) {
        scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(name), objective).set(value);
    }

    private void drawSelectedOutline(GuiGraphicsExtractor context, int x1, int y1, int x2, int y2, boolean isSelected) {
        if (!isSelected) {
            return;
        }
        context.fill(x1, y1, x2, y1 + 1, 0xFFFFFF00);
        context.fill(x1, y2 - 1, x2, y2, 0xFFFFFF00);
        context.fill(x1, y1, x1 + 1, y2, 0xFFFFFF00);
        context.fill(x2 - 1, y1, x2, y2, 0xFFFFFF00);
        int handleSize = 6;
        int hx = x2 - handleSize;
        int hy = y2 - handleSize;
        int handleColor = resizing ? 0xFFFFC36B : 0xFFC0C0C0;
        context.fill(hx, hy, x2, y2, handleColor);
    }

    private void syncCanvasFields() {
        if (quickField == null || macroField == null || actionField == null) {
            return;
        }
        if (deleteButton != null) {
            deleteButton.active = isVanillaCanvasMode()
                    ? !this.vanillaCanvasElements.isEmpty()
                    : selected != null;
        }

        if (selected == null) {
            selectedElementIds.clear();
            quickField.setEditable(false);
            quickField.setValue("");
            macroField.setEditable(false);
            macroField.setValue("");
            macroField.visible = false;
            macroField.active = false;
            actionField.setEditable(false);
            actionField.setValue("");
            actionField.visible = false;
            actionField.active = false;
            syncStyleButtons();
            syncCanvasModeControls();
            return;
        }

        if (isVanillaHudProxy(selected)) {
            quickField.setEditable(false);
            quickField.setValue(vanillaQuickFieldText(selected));
            macroField.setEditable(false);
            macroField.setValue("");
            macroField.visible = false;
            macroField.active = false;
            actionField.setEditable(false);
            actionField.setValue("");
            actionField.visible = false;
            actionField.active = false;
            syncStyleButtons();
            syncCanvasModeControls();
            return;
        }

        if (isExternalCanvasProxy(selected)) {
            ExternalProxyRenderState externalState = getExternalProxyRenderState(selected);
            quickField.setEditable(false);
            String proxyName = isSecondaryChatProxy(selected)
                    ? "Secondary Chat"
                    : (isPickupNotifierProxy(selected) ? "Pick-up Notifier"
                       : (isMinimapProxy(selected) ? "Minimap" : "NBT Inspector"));
            quickField.setValue(proxyName + " (edit style/pos/size)" + (externalState == ExternalProxyRenderState.MODULE_DISABLED ? " [DISABLED]" : ""));
            macroField.setEditable(false);
            macroField.setValue("");
            macroField.visible = false;
            macroField.active = false;
            actionField.setEditable(false);
            actionField.setValue("");
            actionField.visible = false;
            actionField.active = false;
            syncStyleButtons();
            syncCanvasModeControls();
            return;
        }

        quickField.setEditable(true);
        String raw = selected.type == MacroHudDataHandler.ElementType.TEXT ? selected.text : selected.label;
        quickField.setValue(firstLine(raw));

        boolean button = selected.type == MacroHudDataHandler.ElementType.BUTTON;
        macroField.setEditable(button);
        macroField.visible = button;
        macroField.active = button;
        macroField.setValue(selected.macroId == null ? "" : selected.macroId);
        actionField.setEditable(button);
        actionField.visible = button;
        actionField.active = button;
        actionField.setValue(selected.buttonAction == null ? "" : selected.buttonAction);

        syncStyleButtons();
        syncCanvasModeControls();
    }

    private void applyQuickEdit() {
        // The panel edits the element directly; the quick fields would overwrite that with their old text.
        if (inspector != null || selected == null || quickField == null || macroField == null || actionField == null) {
            return;
        }
        if (isExternalCanvasProxy(selected) || isVanillaHudProxy(selected)) {
            return;
        }

        String raw = selected.type == MacroHudDataHandler.ElementType.TEXT ? selected.text : selected.label;
        List<String> lines = new ArrayList<>(splitLinesRaw(raw));
        if (lines.isEmpty()) {
            lines = new ArrayList<>(List.of(""));
        }
        lines.set(0, quickField.getValue() == null ? "" : quickField.getValue());
        String merged = String.join("\n", lines);

        if (selected.type == MacroHudDataHandler.ElementType.BUTTON) {
            selected.label = merged;
            selected.macroId = macroField.getValue() == null ? "" : macroField.getValue().trim();
            String compactAction = actionField.getValue() == null ? "" : actionField.getValue();
            String currentAction = selected.buttonAction == null ? "" : selected.buttonAction;
            boolean multilineAction = currentAction.indexOf('\n') >= 0 || currentAction.indexOf('\r') >= 0;
            // Do not clobber multiline script bodies from the single-line quick action field.
            if (!multilineAction || actionField.isFocused()) {
                selected.buttonAction = compactAction;
            }
        } else if (selected.type == MacroHudDataHandler.ElementType.TEXT) {
            selected.text = merged;
        } else {
            selected.label = merged;
        }
    }

    private void syncStyleButtons() {
        if (backgroundToggle == null || borderToggle == null) {
            return;
        }

        if (selected == null) {
            if (isVanillaCanvasMode()) {
                backgroundToggle.active = true;
                borderToggle.active = false;
                if (editButton != null) {
                    editButton.active = false;
                }
                backgroundToggle.setMessage(Component.literal(vanillaPreviewMode == VanillaPreviewMode.ACTUAL ? "Preview: Actual" : "Preview: Virtual"));
                borderToggle.setMessage(Component.literal("Visible"));
                return;
            }
            backgroundToggle.active = false;
            borderToggle.active = false;
            if (editButton != null) {
                editButton.active = !isVanillaCanvasMode();
            }
            backgroundToggle.setMessage(Component.literal("BG: OFF"));
            borderToggle.setMessage(Component.literal("Border: OFF"));
            return;
        }

        if (isVanillaHudProxy(selected)) {
            backgroundToggle.active = true;
            borderToggle.active = true;
            if (editButton != null) {
                editButton.active = false;
            }
            backgroundToggle.setMessage(Component.literal(vanillaPreviewMode == VanillaPreviewMode.ACTUAL ? "Preview: Actual" : "Preview: Virtual"));
            HudTweaksSettings.ElementType type = vanillaHudElementType(selected);
            HudTweaksSettings.ElementConfig config = type == null ? null : this.vanillaCanvasConfigs.get(type);
            borderToggle.setMessage(Component.literal("Visible: " + ((config == null || config.display) ? "ON" : "OFF")));
            return;
        }

        backgroundToggle.active = true;
        borderToggle.active = true;
        if (editButton != null) {
            editButton.active = true;
        }
        backgroundToggle.setMessage(Component.literal(backgroundLabel(selected)));
        borderToggle.setMessage(Component.literal(borderModeLabel(selected)));
    }

    private void syncGridButtons() {
        if (gridToggleButton == null || gridRowsMinusButton == null || gridRowsPlusButton == null
                || gridColsMinusButton == null || gridColsPlusButton == null || centerLinesToggleButton == null) {
            return;
        }
        gridToggleButton.setMessage(Component.literal(gridEnabled ? "Grid: ON" : "Grid: OFF"));
        gridRowsMinusButton.setMessage(Component.literal("\u2212"));
        gridRowsPlusButton.setMessage(Component.literal("+"));
        gridColsMinusButton.setMessage(Component.literal("\u2212"));
        gridColsPlusButton.setMessage(Component.literal("+"));
        centerLinesToggleButton.setMessage(Component.literal(centerLinesEnabled ? "Center: ON" : "Center: OFF"));
    }

    private void syncPresetControls() {
        if (presetNameField == null || presetDeleteButton == null || presetPrevButton == null || presetNextButton == null) {
            return;
        }
        if (isVanillaCanvasMode()) {
            presetNameField.setValue("vanilla");
            presetNameField.setEditable(false);
            presetPrevButton.active = false;
            presetNextButton.active = false;
            presetDeleteButton.active = false;
            if (presetNewButton != null) {
                presetNewButton.active = false;
            }
            if (presetRenameButton != null) {
                presetRenameButton.active = false;
            }
            return;
        }
        String active = this.working == null ? "default" : StringUtils.safe(this.working.activePresetId);
        presetNameField.setValue(active);
        presetNameField.setEditable(true);
        List<String> ids = MacroHudDataHandler.listPresetIds();
        int idx = activePresetIndex(ids, active);
        presetDeleteButton.active = ids.size() > 1;
        presetPrevButton.active = idx > 0;
        presetNextButton.active = idx >= 0 && idx < ids.size() - 1;
        if (presetNewButton != null) {
            presetNewButton.active = true;
        }
        if (presetRenameButton != null) {
            presetRenameButton.active = true;
        }
    }

    private void syncCanvasModeControls() {
        if (this.canvasModeToggleButton != null) {
            this.canvasModeToggleButton.setMessage(Component.literal(
                    isVanillaCanvasMode() ? "Vanilla HUD" : "Custom HUD"
            ));
        }
        if (this.deleteButton != null) {
            this.deleteButton.setMessage(Component.literal(
                    isVanillaCanvasMode()
                            ? (selected != null && isVanillaHudProxy(selected) ? "Reset Selected" : "Reset All")
                            : "Delete"
            ));
        }
    }

    private void cyclePreset(boolean forward) {
        if (isVanillaCanvasMode()) {
            return;
        }
        if (this.working == null) {
            return;
        }
        saveAll();
        List<String> ids = MacroHudDataHandler.listPresetIds();
        if (ids.isEmpty()) {
            return;
        }
        String active = MacroHudDataHandler.getActivePresetId();
        int idx = activePresetIndex(ids, active);
        if (idx < 0) {
            return;
        }
        int next = forward ? idx + 1 : idx - 1;
        if (next < 0 || next >= ids.size()) {
            syncPresetControls();
            return;
        }
        MacroHudDataHandler.setActivePresetId(ids.get(next));
        this.working = MacroHudDataHandler.getConfigCopy();
        syncExternalCanvasElementsFromSources();
        this.selected = null;
        syncCanvasFields();
        syncPresetControls();
    }

    private int activePresetIndex(List<String> ids, String active) {
        if (ids.isEmpty()) {
            return -1;
        }
        int idx = ids.indexOf(active);
        return Math.max(idx, 0);
    }

    private void createPresetFromField() {
        if (isVanillaCanvasMode()) {
            return;
        }
        String name = StringUtils.safe(presetNameField == null ? null : presetNameField.getValue());
        if (name.isBlank()) {
            name = "preset_" + (MacroHudDataHandler.listPresetIds().size() + 1);
        }
        name = uniquePresetName(name);
        saveAll();
        MacroHudDataHandler.createPreset(name, true);
        this.working = MacroHudDataHandler.getConfigCopy();
        syncExternalCanvasElementsFromSources();
        this.selected = null;
        syncCanvasFields();
        syncPresetControls();
    }

    private void renamePresetFromField() {
        if (isVanillaCanvasMode()) {
            return;
        }
        String target = StringUtils.safe(presetNameField == null ? null : presetNameField.getValue());
        if (target.isBlank()) {
            return;
        }
        String current = MacroHudDataHandler.getActivePresetId();
        MacroHudDataHandler.renamePreset(current, target);
        this.working = MacroHudDataHandler.getConfigCopy();
        syncExternalCanvasElementsFromSources();
        this.selected = null;
        syncCanvasFields();
        syncPresetControls();
    }

    private void toggleCanvasMode() {
        applyQuickEdit();
        if (isVanillaCanvasMode()) {
            persistVanillaCanvasElements();
            this.canvasMode = CanvasMode.CUSTOM;
        } else {
            this.canvasMode = CanvasMode.VANILLA;
            syncVanillaCanvasElementsFromSettings();
        }
        this.selected = null;
        this.selectedElementIds.clear();
        this.dragging = false;
        this.resizing = false;
        closeInspector();
        syncCanvasFields();
        syncPresetControls();
    }

    private void toggleVanillaPreviewMode() {
        if (!isVanillaCanvasMode()) {
            return;
        }
        this.vanillaPreviewMode = this.vanillaPreviewMode == VanillaPreviewMode.ACTUAL
                ? VanillaPreviewMode.VIRTUAL
                : VanillaPreviewMode.ACTUAL;
        syncCanvasFields();
    }

    private String uniquePresetName(String base) {
        String candidate = base;
        Set<String> existing = new HashSet<>(MacroHudDataHandler.listPresetIds());
        int i = 2;
        while (existing.contains(candidate)) {
            candidate = base + "_" + i;
            i++;
        }
        return candidate;
    }

    private void refreshCanvasChromeVisibility() {
        refreshTabWidgetVisibility();
        syncCanvasModeControls();
    }

    private void persistGridPrefs() {
        GRID_ENABLED_PREF = gridEnabled;
        GRID_ROWS_PREF = Math.max(2, gridRows);
        GRID_COLS_PREF = Math.max(2, gridCols);
        CENTER_LINES_ENABLED_PREF = centerLinesEnabled;
    }

    private static void cycleBorderSetting(MacroHudDataHandler.HudElement element, boolean forward) {
        MacroWorkbenchUiOps.cycleBorderSetting(element, forward);
    }

    private static String borderModeLabel(MacroHudDataHandler.HudElement element) {
        return MacroWorkbenchUiOps.borderModeLabel(element);
    }

    private static String backgroundLabel(MacroHudDataHandler.HudElement element) {
        return MacroWorkbenchUiOps.backgroundLabel(element);
    }

    private static String cyclePreset(String current, String[] presets, boolean forward) {
        return MacroWorkbenchUiOps.cyclePreset(current, presets, forward);
    }

    private void openKeyboardCommandsModal() {
        if (selectedMacroId == null) {
            return;
        }
        MacroDataHandler.MacroEntry macro = MacroDataHandler.getMacro(selectedMacroId);
        if (macro == null) {
            return;
        }
        openCommandListEditor(macro.commands, commands -> {
            if (selectedMacroId == null) {
                return;
            }
            MacroDataHandler.MacroEntry existing = MacroDataHandler.getMacro(selectedMacroId);
            if (existing == null) {
                return;
            }

            MacroDataHandler.updateMacro(
                    selectedMacroId,
                    StringUtils.safe(kbNameField.getValue()),
                    commands,
                    existing.keyCode,
                    existing.modifierKey,
                    parseDelayOrDefault(existing.delayTicks),
                    existing.showInOverlay
            );

            kbCommandsField.setValue(String.join(";", commands));
            CommandMacros.refreshKeybindings();
            rebuildBindingMaps();
        });
    }

    private void closeKeyboardCommandsModal() {
        this.kbCommandsModalOpen = false;
        this.kbCommandsFocused = false;
        this.commandListApplyConsumer = null;
        this.activeDragSelectionField = ModalDragSelectionField.NONE;
        this.modalDragStartMouseX = Integer.MIN_VALUE;
        this.modalDragStartMouseY = Integer.MIN_VALUE;
        this.modalDragSelectionStarted = false;
    }

    void openCommandListEditor(List<String> initialCommands, Consumer<List<String>> applyConsumer) {
        this.commandBuilder = new CommandBuilder(this.font, initialCommands, applyConsumer, () -> this.commandBuilder = null);
        if (this.commandBuilder != null) {
            return;
        }
        this.kbCommandsModalOpen = true;
        this.kbCommandsFocused = true;
        this.commandListApplyConsumer = applyConsumer;
        this.kbCommandsText = initialCommands == null ? "" : String.join("\n", initialCommands);
        this.kbCommandsCursor = this.kbCommandsText.length();
        this.kbCommandsSelectionAnchor = -1;
    }

    private void renderKeyboardCommandsModal(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int modalW = modalWidth();
        int modalH = modalHeight();
        int boxX = this.width / 2 - (modalW / 2);
        int boxY = this.height / 2 - (modalH / 2);
        int textX = boxX + 12;
        int textY = boxY + 34;
        int textW = modalW - 24;
        int textH = Math.max(96, modalH - 68);

        context.fill(0, 0, this.width, this.height, 0x88000000);
        GuiSystem.drawPanel(context, boxX, boxY, modalW, modalH);

        context.text(this.font, "Edit Commands", boxX + 12, boxY + 12, 0xFFFFFFFF);
        context.text(this.font, "One command per line", boxX + 12, boxY + 22, 0xFFB0B0B0);

        context.fill(textX, textY, textX + textW, textY + textH, kbCommandsFocused ? 0xFF0F0F0F : 0xFF141414);
        context.fill(textX, textY, textX + textW, textY + 1, 0x60FFFFFF);
        drawMultilineSelection(context, textX + 4, textY + 4, textY + textH - 12, kbCommandsText, kbCommandsSelectionAnchor, kbCommandsCursor, 9);

        List<String> lines = splitLinesRaw(kbCommandsText);
        int yy = textY + 4;
        for (String line : lines) {
            if (yy > textY + textH - 12) {
                break;
            }
            context.text(this.font, line, textX + 4, yy, 0xFFEAEAEA);
            yy += 9;
        }

        if (kbCommandsFocused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            int[] cursor = cursorPixel(textX + 4, textY + 4, kbCommandsText, kbCommandsCursor);
            context.fill(cursor[0], cursor[1], cursor[0] + 1, cursor[1] + 9, 0xFFFFFFFF);
        }

        drawModalButton(context, boxX + modalW - 122, boxY + modalH - 22, 54, 18, "Apply", containsBox(mouseX, mouseY, boxX + modalW - 122, boxY + modalH - 22, 54, 18));
        drawModalButton(context, boxX + modalW - 64, boxY + modalH - 22, 54, 18, "Cancel", containsBox(mouseX, mouseY, boxX + modalW - 64, boxY + modalH - 22, 54, 18));
    }

    private boolean onKeyboardCommandsModalClick(MouseButtonEvent click) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }

        this.activeDragSelectionField = ModalDragSelectionField.NONE;

        int modalW = modalWidth();
        int modalH = modalHeight();
        int boxX = this.width / 2 - (modalW / 2);
        int boxY = this.height / 2 - (modalH / 2);
        int textX = boxX + 12;
        int textY = boxY + 34;
        int textW = modalW - 24;
        int textH = Math.max(96, modalH - 68);

        if (containsBox(click.x(), click.y(), boxX + modalW - 122, boxY + modalH - 22, 54, 18)) {
            applyKeyboardCommandsModal();
            return true;
        }
        if (containsBox(click.x(), click.y(), boxX + modalW - 64, boxY + modalH - 22, 54, 18)) {
            closeKeyboardCommandsModal();
            return true;
        }

        kbCommandsFocused = containsBox(click.x(), click.y(), textX, textY, textW, textH);
        if (kbCommandsFocused) {
            kbCommandsCursor = cursorIndexFromPoint(kbCommandsText, (int) (click.x() - (textX + 4)), (int) (click.y() - (textY + 4)), 9);
            kbCommandsSelectionAnchor = -1;
            beginModalSelectionDrag(ModalDragSelectionField.KB_COMMANDS);
        }
        return true;
    }

    private record ElementChoice(MacroHudDataHandler.ElementType type, ElementInspectorModel.External external,
                                 String description) {
        ElementChoice(MacroHudDataHandler.ElementType type, String description) {
            this(type, null, description);
        }

        String name() {
            if (this.external == null) {
                return ElementInspectorModel.typeName(this.type);
            }
            return switch (this.external) {
                case SECONDARY_CHAT -> "Secondary Chat";
                case NBT_INSPECTOR -> "NBT Inspector";
                case PICKUP_NOTIFIER -> "Pick-up Notifier";
                case MINIMAP -> "Minimap";
                default -> "";
            };
        }

    }

    private static final List<ElementChoice> ELEMENT_CHOICES = List.of(
            new ElementChoice(MacroHudDataHandler.ElementType.BUTTON, "Runs commands or a script"),
            new ElementChoice(MacroHudDataHandler.ElementType.TEXT, "Text with live placeholders"),
            new ElementChoice(MacroHudDataHandler.ElementType.VALUE, "One value with warnings"),
            new ElementChoice(MacroHudDataHandler.ElementType.BAR, "A value as a filling bar"),
            new ElementChoice(MacroHudDataHandler.ElementType.STATE_BADGE, "On / off indicator"),
            new ElementChoice(MacroHudDataHandler.ElementType.LIST, "Entries, one per line"),
            new ElementChoice(MacroHudDataHandler.ElementType.ICON, "Item, block or entity"),
            new ElementChoice(MacroHudDataHandler.ElementType.INVENTORY, "Hotbar, inventory or armor"),
            new ElementChoice(MacroHudDataHandler.ElementType.STATUS, "Durability and effects"),
            new ElementChoice(MacroHudDataHandler.ElementType.MACRO_KEYBINDS, "Your macros and their keys"),
            new ElementChoice(MacroHudDataHandler.ElementType.REDSTONE_TIMELINE, "Recorded redstone signals"),
            new ElementChoice(MacroHudDataHandler.ElementType.SHAPE, "Boxes, circles and lines"),
            new ElementChoice(MacroHudDataHandler.ElementType.RADIAL_GAUGE, "A value as a filling ring"),
            new ElementChoice(MacroHudDataHandler.ElementType.SPARKLINE, "A value over time as a graph"),
            new ElementChoice(MacroHudDataHandler.ElementType.CROSSHAIR, "A custom crosshair"),
            new ElementChoice(MacroHudDataHandler.ElementType.COMPASS, "Heading strip with N, E, S, W"),
            new ElementChoice(MacroHudDataHandler.ElementType.GROUP_BOX, "Titled frame or divider"),
            new ElementChoice(MacroHudDataHandler.ElementType.IMAGE, "A texture or PNG picture"),
            new ElementChoice(MacroHudDataHandler.ElementType.TEXT, ElementInspectorModel.External.SECONDARY_CHAT,
                    "A second chat for filtered messages"),
            new ElementChoice(MacroHudDataHandler.ElementType.TEXT, ElementInspectorModel.External.NBT_INSPECTOR,
                    "Data of the block or mob you look at"),
            new ElementChoice(MacroHudDataHandler.ElementType.TEXT, ElementInspectorModel.External.PICKUP_NOTIFIER,
                    "Items you pick up"),
            new ElementChoice(MacroHudDataHandler.ElementType.TEXT, ElementInspectorModel.External.MINIMAP,
                    "A map of your surroundings"));

    private static final int CARD_H = 28;

    private UiRect addElementPanel() {
        int w = Math.min(540, this.width - 16);
        int h = Math.min(34 + ((ELEMENT_CHOICES.size() + 2) / 3) * (CARD_H + 3) + 28, this.height - 8);
        return new UiRect((this.width - w) / 2, (this.height - h) / 2, w, h);
    }

    private UiRect addElementCard(int index) {
        UiRect panel = addElementPanel();
        int rows = (ELEMENT_CHOICES.size() + 2) / 3;
        int cardH = Math.min(CARD_H, (panel.height() - 34 - 28) / rows - 3);
        int cardW = (panel.width() - 16 - 8) / 3;
        return new UiRect(panel.x() + 8 + (index % 3) * (cardW + 4),
                panel.y() + 34 + (index / 3) * (cardH + 3), cardW, cardH);
    }

    private UiRect addElementClose() {
        UiRect panel = addElementPanel();
        return new UiRect(panel.right() - 68, panel.bottom() - 24, 60, 18);
    }

    private void renderAddElementModal(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        UiRect panel = addElementPanel();
        context.fill(0, 0, this.width, this.height, 0x88000000);
        ThemeDraw.box(context, panel.x(), panel.y(), panel.width(), panel.height(), Theme.SURFACE);
        ThemeDraw.outline(context, panel.x(), panel.y(), panel.width(), panel.height(), Theme.BORDER_STRONG);
        context.text(this.font, "Add element", panel.x() + 8, panel.y() + 8, Theme.TEXT, false);
        context.text(this.font, "It appears in the middle of the screen with its settings open",
                panel.x() + 8, panel.y() + 20, Theme.TEXT_DIM, false);

        for (int i = 0; i < ELEMENT_CHOICES.size(); i++) {
            ElementChoice choice = ELEMENT_CHOICES.get(i);
            UiRect card = addElementCard(i);
            boolean hovered = card.contains(mouseX, mouseY);
            ThemeDraw.box(context, card.x(), card.y(), card.width(), card.height(),
                    hovered ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED);
            if (hovered) {
                ThemeDraw.outline(context, card.x(), card.y(), card.width(), card.height(), Theme.ACCENT);
            }
            boolean twoLines = card.height() >= 19;
            int top = card.y() + (twoLines ? (card.height() - 18) / 2 : (card.height() - 8) / 2);
            context.text(this.font, choice.name(), card.x() + 6, top, Theme.TEXT, false);
            if (twoLines) {
                context.text(this.font, ThemeDraw.fit(this.font, choice.description(), card.width() - 12),
                        card.x() + 6, top + 10, Theme.TEXT_MUTED, false);
            }
        }
        UiRect close = addElementClose();
        drawModalButton(context, close.x(), close.y(), close.width(), close.height(), "Cancel",
                close.contains(mouseX, mouseY));
    }

    private boolean onAddElementModalClick(MouseButtonEvent click) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        if (addElementClose().contains(click.x(), click.y())
                || !addElementPanel().contains(click.x(), click.y())) {
            addElementModalOpen = false;
            return true;
        }
        for (int i = 0; i < ELEMENT_CHOICES.size(); i++) {
            if (addElementCard(i).contains(click.x(), click.y())) {
                addElementModalOpen = false;
                ElementChoice picked = ELEMENT_CHOICES.get(i);
                if (picked.external() != null) {
                    addExternalElement(picked.external());
                } else {
                    createCanvasElement(picked.type());
                }
                openAdvancedModal();
                return true;
            }
        }
        return true;
    }

    private void createCanvasElement(MacroHudDataHandler.ElementType type) {
        MacroHudDataHandler.HudElement e = MacroHudDataHandler.createElement(type);
        e.zIndex = nextAvailableZIndex();
        int centerX = Math.max(0, (this.width - e.width) / 2);
        int centerY = canvasTopBound() + Math.max(0, (canvasHeightBound() - e.height) / 2);
        setElementScreenPosition(e, centerX, centerY);
        if (type == MacroHudDataHandler.ElementType.BUTTON) {
            e.label = "Macro";
        }
        if (type == MacroHudDataHandler.ElementType.TEXT) {
            e.text = "Text";
        }
        this.working.elements.add(e);
        this.selected = e;
        this.selectedElementIds.clear();
        this.selectedElementIds.add(e.id);
        clampElementToCanvas(e);
        syncCanvasFields();
    }

    private int nextAvailableZIndex() {
        return this.working.elements.stream()
                .filter(Objects::nonNull)
                .mapToInt(element -> element.zIndex)
                .max()
                .orElse(-1) + 1;
    }

    private boolean handleKeyboardCommandsKey(int keyCode) {
        if (isCtrlDown() && keyCode == InputConstants.KEY_A) {
            kbCommandsSelectionAnchor = 0;
            kbCommandsCursor = kbCommandsText.length();
            return true;
        }
        if (keyCode == InputConstants.KEY_BACKSPACE) {
            if (hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)) {
                int start = selectionStart(kbCommandsSelectionAnchor, kbCommandsCursor);
                int end = selectionEnd(kbCommandsSelectionAnchor, kbCommandsCursor);
                kbCommandsText = kbCommandsText.substring(0, start) + kbCommandsText.substring(end);
                kbCommandsCursor = start;
                kbCommandsSelectionAnchor = -1;
                return true;
            }
            if (kbCommandsCursor > 0) {
                kbCommandsText = kbCommandsText.substring(0, kbCommandsCursor - 1) + kbCommandsText.substring(kbCommandsCursor);
                kbCommandsCursor--;
            }
            kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_DELETE) {
            if (hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)) {
                int start = selectionStart(kbCommandsSelectionAnchor, kbCommandsCursor);
                int end = selectionEnd(kbCommandsSelectionAnchor, kbCommandsCursor);
                kbCommandsText = kbCommandsText.substring(0, start) + kbCommandsText.substring(end);
                kbCommandsCursor = start;
                kbCommandsSelectionAnchor = -1;
                return true;
            }
            if (kbCommandsCursor < kbCommandsText.length()) {
                kbCommandsText = kbCommandsText.substring(0, kbCommandsCursor) + kbCommandsText.substring(kbCommandsCursor + 1);
            }
            kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_LEFT) {
            int old = kbCommandsCursor;
            kbCommandsCursor = Math.max(0, kbCommandsCursor - 1);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_RIGHT) {
            int old = kbCommandsCursor;
            kbCommandsCursor = Math.min(kbCommandsText.length(), kbCommandsCursor + 1);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_UP) {
            int old = kbCommandsCursor;
            kbCommandsCursor = moveCursorVertical(kbCommandsText, kbCommandsCursor, -1);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_DOWN) {
            int old = kbCommandsCursor;
            kbCommandsCursor = moveCursorVertical(kbCommandsText, kbCommandsCursor, 1);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_HOME) {
            int old = kbCommandsCursor;
            kbCommandsCursor = lineStart(kbCommandsText, kbCommandsCursor);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_END) {
            int old = kbCommandsCursor;
            kbCommandsCursor = lineEnd(kbCommandsText, kbCommandsCursor);
            kbCommandsSelectionAnchor = updateSelectionAnchor(kbCommandsSelectionAnchor, old, kbCommandsCursor, isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            insertAtKeyboardCommandsCursor("\n");
            return true;
        }
        if (isCtrlDown() && keyCode == InputConstants.KEY_V && this.minecraft != null) {
            insertAtKeyboardCommandsCursor(this.minecraft.keyboardHandler.getClipboard());
            return true;
        }
        if (isCtrlDown() && keyCode == InputConstants.KEY_C && this.minecraft != null) {
            this.minecraft.keyboardHandler.setClipboard(hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)
                    ? selectedText(kbCommandsText, kbCommandsSelectionAnchor, kbCommandsCursor)
                    : kbCommandsText);
            return true;
        }
        if (isCtrlDown() && keyCode == InputConstants.KEY_X && this.minecraft != null) {
            this.minecraft.keyboardHandler.setClipboard(hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)
                    ? selectedText(kbCommandsText, kbCommandsSelectionAnchor, kbCommandsCursor)
                    : kbCommandsText);
            if (hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)) {
                int start = selectionStart(kbCommandsSelectionAnchor, kbCommandsCursor);
                int end = selectionEnd(kbCommandsSelectionAnchor, kbCommandsCursor);
                kbCommandsText = kbCommandsText.substring(0, start) + kbCommandsText.substring(end);
                kbCommandsCursor = start;
            } else {
                kbCommandsText = "";
                kbCommandsCursor = 0;
            }
            kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            closeKeyboardCommandsModal();
            return true;
        }
        return false;
    }

    private void insertAtKeyboardCommandsCursor(String s) {
        if (s == null || s.isEmpty()) {
            return;
        }
        if (hasSelection(kbCommandsSelectionAnchor, kbCommandsCursor)) {
            int start = selectionStart(kbCommandsSelectionAnchor, kbCommandsCursor);
            int end = selectionEnd(kbCommandsSelectionAnchor, kbCommandsCursor);
            kbCommandsText = kbCommandsText.substring(0, start) + kbCommandsText.substring(end);
            kbCommandsCursor = start;
        }
        kbCommandsText = kbCommandsText.substring(0, kbCommandsCursor) + s + kbCommandsText.substring(kbCommandsCursor);
        kbCommandsCursor += s.length();
        kbCommandsSelectionAnchor = -1;
    }

    private void applyKeyboardCommandsModal() {
        List<String> commands = new ArrayList<>();
        String raw = kbCommandsText == null ? "" : kbCommandsText.trim();
        if (!raw.isBlank()) {
            for (String part : raw.split("[;\\n]+")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    commands.add(t);
                }
            }
        }
        if (this.commandListApplyConsumer != null) {
            this.commandListApplyConsumer.accept(commands);
        }
        closeKeyboardCommandsModal();
    }

    private int parseDelayOrDefault(int fallback) {
        try {
            if (kbDelayField.getValue() != null && !kbDelayField.getValue().isBlank()) {
                return Math.max(0, Integer.parseInt(kbDelayField.getValue().trim()));
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private int[] cursorPixel(int x, int y, String text, int cursorIndex) {
        return GuiTextEditingUtils.cursorPixel(this.font, x, y, text, cursorIndex);
    }

    private void rebuildBindingMaps() {
        macroBindingNames.clear();
        macroBindingIds.clear();
        gameBindingNames.clear();
        gameBindList.clear();

        for (Map.Entry<String, MacroDataHandler.MacroEntry> entry : MacroDataHandler.getAllMacros().entrySet()) {
            String id = entry.getKey();
            MacroDataHandler.MacroEntry m = entry.getValue();
            if (m == null || m.keyCode < 0) {
                continue;
            }
            String name = m.name == null || m.name.isBlank() ? id : m.name;
            macroBindingIds.computeIfAbsent(m.keyCode, k -> new ArrayList<>()).add(id);
            macroBindingNames.computeIfAbsent(m.keyCode, k -> new ArrayList<>()).add(name);
        }

        if (this.minecraft != null && this.minecraft.options != null) {
            for (KeyMapping kb : this.minecraft.options.keyMappings) {
                if (kb == null) {
                    continue;
                }
                String translation = kb.saveString();
                var key = InputConstants.getKey(translation);
                if (key == null) {
                    continue;
                }
                int code = key.getValue();
                if (code < 0) {
                    continue;
                }
                if (key.getType() == InputConstants.Type.MOUSE) {
                    code = MacroWorkbenchCanvasUtils.mouseCell(code);
                }
                gameBindingNames.computeIfAbsent(code, k -> new ArrayList<>())
                        .add(ReflectionUtils.getGameKeybindDisplayName(kb, this.minecraft.options));
                gameBindList.computeIfAbsent(code, k -> new ArrayList<>())
                        .add(new me.m0dii.utils.KeybindCommands.Bind(kb, false));
            }
            me.m0dii.utils.KeybindExtras.all().forEach((mapping, keys) -> {
                for (var extraKey : keys) {
                    int code = cellCodeOf(extraKey);
                    if (code < 0) {
                        continue;
                    }
                    gameBindingNames.computeIfAbsent(code, k -> new ArrayList<>())
                            .add(ReflectionUtils.getGameKeybindDisplayName(mapping, this.minecraft.options) + " (extra key)");
                    gameBindList.computeIfAbsent(code, k -> new ArrayList<>())
                            .add(new me.m0dii.utils.KeybindCommands.Bind(mapping, true));
                }
            });
        }
        rebuildCategoryColors();
    }

    private void rebuildCategoryColors() {
        kbCategoryColors.clear();
        for (List<me.m0dii.utils.KeybindCommands.Bind> binds : gameBindList.values()) {
            for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
                String label = categoryLabelOf(bind);
                kbCategoryColors.putIfAbsent(label, categoryColor(label));
            }
        }
        if (kbFilter != null && kbFilter.startsWith("cat:") && !kbCategoryColors.containsKey(kbFilter.substring(4))) {
            kbFilter = null;
        }
    }

    /** The cell of the keyboard that shows this key, or -1. */
    private static int cellCodeOf(InputConstants.Key key) {
        int code = key.getValue();
        if (code < 0) {
            return -1;
        }
        return key.getType() == InputConstants.Type.MOUSE ? MacroWorkbenchCanvasUtils.mouseCell(code) : code;
    }

    /** Whether a key triggers several game actions, or a game action and a macro. */
    private boolean keyConflicts(int code) {
        int game = gameBindingNames.getOrDefault(code, List.of()).size();
        int macros = macroBindingIds.getOrDefault(code, List.of()).size();
        return game >= 2 || (game >= 1 && macros >= 1);
    }

    private void keyTooltip(GuiGraphicsExtractor context, KeyCell cell, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("Key " + cell.label()).withStyle(net.minecraft.ChatFormatting.WHITE, net.minecraft.ChatFormatting.BOLD));
        List<String> game = gameBindingNames.getOrDefault(cell.keyCode(), List.of());
        List<String> macros = macroBindingNames.getOrDefault(cell.keyCode(), List.of());
        List<me.m0dii.utils.KeybindCommands.Bind> gameBinds = gameBindList.getOrDefault(cell.keyCode(), List.of());
        for (int i = 0; i < game.size(); i++) {
            String category = i < gameBinds.size() ? "  (" + categoryLabelOf(gameBinds.get(i)) + ")" : "";
            lines.add(Component.literal("Game: " + game.get(i) + category).withStyle(net.minecraft.ChatFormatting.BLUE));
        }
        for (String name : macros) {
            lines.add(Component.literal("Macro: " + name).withStyle(net.minecraft.ChatFormatting.GREEN));
        }
        if (game.isEmpty() && macros.isEmpty()) {
            lines.add(Component.literal("Nothing bound").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (keyConflicts(cell.keyCode())) {
            lines.add(Component.literal("Conflict: " + (game.size() + macros.size()) + " things share this key")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            lines.add(Component.literal("Select the key to free one of them, or /keybind conflicts")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        context.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    private void rebuildKeyboardGrid() {
        cells.clear();
        buildKeyboardGrid();
        if (cells.isEmpty()) {
            return;
        }
        KbLayout kb = keyboardLayout();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (KeyCell cell : cells) {
            minX = Math.min(minX, cell.x());
            maxX = Math.max(maxX, cell.x() + cell.w());
            maxY = Math.max(maxY, cell.y() + cell.h());
        }
        int dx = Math.max(0, (kb.kbX() + kb.kbW() - maxX - (minX - kb.kbX())) / 2);
        int areaBottom = kb.kbY() + kb.kbH();
        int dy = Math.max(0, (areaBottom - maxY) / 2);
        List<KeyCell> centered = new ArrayList<>(cells.size());
        for (KeyCell cell : cells) {
            centered.add(new KeyCell(cell.keyCode(), cell.label(), cell.x() + dx, cell.y() + dy, cell.w(), cell.h()));
        }
        cells.clear();
        cells.addAll(centered);
    }

    private void buildKeyboardGrid() {

        KbLayout kb = keyboardLayout();
        int availableW = kb.kbW();
        int x0 = kb.kbX();
        int y0 = kb.kbY() + KB_LEGEND_H;
        int availableH = kb.kbH() - KB_LEGEND_H;
        int gap = Math.clamp(availableW / 180, 2, 5);

        int[] rowFn = {
                InputConstants.KEY_ESCAPE,
                InputConstants.KEY_F1, InputConstants.KEY_F2, InputConstants.KEY_F3, InputConstants.KEY_F4,
                InputConstants.KEY_F5, InputConstants.KEY_F6, InputConstants.KEY_F7, InputConstants.KEY_F8,
                InputConstants.KEY_F9, InputConstants.KEY_F10, InputConstants.KEY_F11, InputConstants.KEY_F12
        };
        int[] rowDigits = {
                InputConstants.KEY_GRAVE,
                InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4, InputConstants.KEY_5,
                InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9, InputConstants.KEY_0,
                InputConstants.KEY_MINUS, InputConstants.KEY_EQUALS, InputConstants.KEY_BACKSPACE
        };
        int[] rowTab = {
                InputConstants.KEY_TAB,
                InputConstants.KEY_Q, InputConstants.KEY_W, InputConstants.KEY_E, InputConstants.KEY_R, InputConstants.KEY_T,
                InputConstants.KEY_Y, InputConstants.KEY_U, InputConstants.KEY_I, InputConstants.KEY_O, InputConstants.KEY_P,
                InputConstants.KEY_LBRACKET, InputConstants.KEY_RBRACKET, InputConstants.KEY_BACKSLASH
        };
        int[] rowCaps = {
                InputConstants.KEY_CAPSLOCK,
                InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D, InputConstants.KEY_F, InputConstants.KEY_G,
                InputConstants.KEY_H, InputConstants.KEY_J, InputConstants.KEY_K, InputConstants.KEY_L,
                InputConstants.KEY_SEMICOLON, InputConstants.KEY_APOSTROPHE, InputConstants.KEY_RETURN
        };
        int[] rowShift = {
                InputConstants.KEY_LSHIFT,
                InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V, InputConstants.KEY_B,
                InputConstants.KEY_N, InputConstants.KEY_M, InputConstants.KEY_COMMA, InputConstants.KEY_PERIOD,
                InputConstants.KEY_SLASH, InputConstants.KEY_RSHIFT
        };

        int kw = 52;
        while (kw > 18 && keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift) > availableW) {
            kw--;
        }
        while (gap > 2 && keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift) > availableW) {
            gap--;
        }
        int kh = Math.clamp(Math.round(kw * 0.9f), 12, 30);
        int rowGap = Math.max(2, gap);
        // Seven rows must fit the available height.
        while (kh > 11 && (kh + rowGap) * 7 - rowGap > availableH) {
            kh--;
        }
        int rowStep = kh + rowGap;

        addRow(x0, y0, kw, kh, gap, rowFn);
        addRow(x0, y0 + rowStep, kw, kh, gap, rowDigits);
        addRow(x0, y0 + rowStep * 2, kw, kh, gap, rowTab);
        addRow(x0, y0 + rowStep * 3, kw, kh, gap, rowCaps);
        addRow(x0, y0 + rowStep * 4, kw, kh, gap, rowShift);
        addRow(x0, y0 + rowStep * 5, kw, kh, gap,
                InputConstants.KEY_LCONTROL, InputConstants.KEY_LALT, InputConstants.KEY_SPACE,
                InputConstants.KEY_RALT, InputConstants.KEY_RCONTROL,
                InputConstants.KEY_UP, InputConstants.KEY_LEFT, InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT);
        addRow(x0, y0 + rowStep * 6, kw, kh, gap,
                InputConstants.KEY_HOME, InputConstants.KEY_END, InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN,
                InputConstants.KEY_INSERT, InputConstants.KEY_DELETE);
        addRow(x0 + 7 * (kw + gap), y0 + rowStep * 6, kw, kh, gap,
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_LEFT),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_RIGHT),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_MIDDLE),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_4),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_5));

        int numpadWidth = rowPixelWidth(kw, gap, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8, InputConstants.KEY_NUMPAD9, InputConstants.KEY_ADD);
        int mainWidth = keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift);
        boolean placeNumpadRight = availableW >= mainWidth + (gap * 6) + numpadWidth;
        boolean placeNumpadBelow = !placeNumpadRight && rowStep * 12 + 8 <= availableH;
        if (!placeNumpadRight && !placeNumpadBelow) {
            return;
        }
        int numpadX = placeNumpadRight
                ? x0 + availableW - numpadWidth
                : x0 + Math.max(0, (mainWidth - numpadWidth) / 2);
        int numpadY = placeNumpadRight ? (y0 + rowStep * 2) : (y0 + rowStep * 7 + 8);
        addRow(numpadX, numpadY, kw, kh, gap, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_DIVIDE, InputConstants.KEY_MULTIPLY, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS);
        addRow(numpadX, numpadY + rowStep, kw, kh, gap, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8, InputConstants.KEY_NUMPAD9, InputConstants.KEY_ADD);
        addRow(numpadX, numpadY + rowStep * 2, kw, kh, gap, InputConstants.KEY_NUMPAD4, InputConstants.KEY_NUMPAD5, InputConstants.KEY_NUMPAD6);
        addRow(numpadX, numpadY + rowStep * 3, kw, kh, gap, InputConstants.KEY_NUMPAD1, InputConstants.KEY_NUMPAD2, InputConstants.KEY_NUMPAD3, InputConstants.KEY_NUMPADENTER);
        addRow(numpadX, numpadY + rowStep * 4, kw, kh, gap, InputConstants.KEY_NUMPAD0, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_PERIOD);
    }

    private static final int KB_LEGEND_H = Theme.CONTROL_H + 4;
    private static final int KB_ROW_H = 14;
    private static final int KEY_MACRO_BG = 0xFF1B3326;
    private static final int KEY_MACRO_BORDER = 0xFF3FB950;
    private static final int KEY_GAME_BG = 0xFF1A2742;
    private static final int KEY_GAME_BORDER = 0xFF4C7BD9;
    private static final int KEY_GAME_TEXT = 0xFF9CB8F0;
    private static final int KEY_CONFLICT = 0xFFFF5555;

    /** The editor floats only on wide layouts; the narrow layout keeps it docked below the keys. */
    private boolean keyboardPanelVisible() {
        return !keyboardLayout().wide() || this.kbPanelOpen;
    }

    private void placeKeyboardPanelWidgets() {
        if (this.kbNameField == null) {
            return;
        }
        KbLayout kb = keyboardLayout();
        int pad = Theme.GAP_M;
        move(this.kbNameField, kb.name());
        move(this.kbCommandsField, kb.commands());
        move(this.kbDelayField, kb.delay());
        for (AbstractWidget w : this.kbPanelWidgets) {
            if (w instanceof Button b && b != this.kbBindButton && b != this.kbCloseButton) {
                String m = b.getMessage().getString();
                UiRect r = m.startsWith("Build") ? kb.edit() : m.equals("Save") ? kb.save() : m.equals("Delete") ? kb.delete() : kb.add();
                move(b, r);
            }
        }
        if (kb.wide()) {
            this.kbCloseButton.setX(kb.cardX() + kb.cardW() - pad - 14);
            this.kbCloseButton.setY(kb.cardY() + pad);
            this.kbBindButton.setX(kb.cardX() + kb.cardW() - pad - 14 - Theme.GAP_S - 54);
            this.kbBindButton.setY(kb.cardY() + pad);
            this.kbCloseButton.visible = this.kbPanelOpen;
        } else {
            this.kbBindButton.setX(kb.game().x() - Theme.GAP_S - 54);
            this.kbBindButton.setY(kb.game().y());
            this.kbCloseButton.visible = false;
        }
        UiRect game = kb.game();
        if (this.keyboardGameToggleButton != null) {
            move(this.keyboardGameToggleButton, game);
        }
    }

    private static void move(AbstractWidget w, UiRect r) {
        w.setX(r.x());
        w.setY(r.y());
        w.setWidth(r.width());
        w.setHeight(r.height());
    }

    private KbLayout keyboardLayout() {
        int left = contentLeft();
        int top = contentTop();
        int right = contentRight();
        int bottom = contentBottom();
        int pad = Theme.GAP_M;
        int h = Theme.CONTROL_H;
        int gap = Theme.GAP_S;
        boolean wide = contentWidth() >= 480;

        if (wide) {
            int cardW = Math.clamp(Math.round(contentWidth() * 0.30f), 190, 270);
            int cardX = this.kbCardLeft ? left : right - cardW;
            int cardTop = top + KB_LEGEND_H + Theme.GAP_S;
            int innerX = cardX + pad;
            int innerW = cardW - pad * 2;
            int buttonsY = bottom - pad - h;
            int delayY = buttonsY - gap - h - 10;
            int commandsY = delayY - 10 - h - gap;
            int nameY = commandsY - 10 - h - gap;
            int third = (innerW - gap * 2) / 3;
            int delayW = Math.max(48, innerW / 3);
            int gameW = Math.min(96, innerW / 2);
            int searchX = right - 130;
            int toolbarGameW = 74;
            return new KbLayout(true, left, top, right - left, bottom - top,
                    cardX, cardTop, cardW, bottom - cardTop, cardTop + pad + 18 + 14, nameY - 10 - gap * 2,
                    new UiRect(searchX - Theme.GAP_S - toolbarGameW, top, toolbarGameW, h),
                    new UiRect(innerX, nameY, innerW, h),
                    new UiRect(innerX, commandsY, innerW, h),
                    new UiRect(innerX + delayW + gap, delayY, innerW - delayW - gap, h),
                    new UiRect(innerX, delayY, delayW, h),
                    new UiRect(innerX + (third + gap) * 2, buttonsY, innerW - (third + gap) * 2, h),
                    new UiRect(innerX, buttonsY, third, h),
                    new UiRect(innerX + third + gap, buttonsY, third, h));
        }

        int cardH = pad + h + gap + h + gap + h + pad - 2;
        int cardY = bottom - cardH;
        int innerX = left + pad;
        int innerW = contentWidth() - pad * 2;
        int row1 = cardY + pad - 1;
        int row2 = row1 + h + gap;
        int row3 = row2 + h + gap;
        int gameW = Math.min(90, innerW / 3);
        int nameW = Math.round(innerW * 0.34f);
        int editW = Math.min(44, innerW / 6);
        int delayW = Math.max(40, innerW / 6);
        int buttonW = (innerW - delayW - gap * 3) / 3;
        return new KbLayout(false, left, top, contentWidth(), cardY - Theme.GAP_M - top,
                left, cardY, contentWidth(), cardH, 0, 0,
                new UiRect(innerX + innerW - gameW, row1, gameW, h),
                new UiRect(innerX, row2, nameW, h),
                new UiRect(innerX + nameW + gap, row2, innerW - nameW - editW - gap * 2, h),
                new UiRect(innerX + innerW - editW, row2, editW, h),
                new UiRect(innerX, row3, delayW, h),
                new UiRect(innerX + delayW + gap + (buttonW + gap) * 2, row3, innerW - delayW - gap - (buttonW + gap) * 2, h),
                new UiRect(innerX + delayW + gap, row3, buttonW, h),
                new UiRect(innerX + delayW + gap + buttonW + gap, row3, buttonW, h));
    }

    private int keyboardMainWidth(int baseWidth, int gap, int[]... rows) {
        int max = 0;
        for (int[] row : rows) {
            max = Math.max(max, rowPixelWidth(baseWidth, gap, row));
        }
        return max;
    }

    private int rowPixelWidth(int baseWidth, int gap, int... keys) {
        int width = 0;
        for (int i = 0; i < keys.length; i++) {
            width += keyCellWidth(baseWidth, keys[i]);
            if (i < keys.length - 1) {
                width += gap;
            }
        }
        return width;
    }

    private int keyCellWidth(int baseWidth, int key) {
        if (key == InputConstants.KEY_SPACE) {
            return baseWidth * 4;
        }
        if (key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT || key == InputConstants.KEY_NUMPAD0) {
            return baseWidth * 2;
        }
        if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_TAB || key == InputConstants.KEY_CAPSLOCK || key == InputConstants.KEY_RETURN) {
            return baseWidth + 18;
        }
        return baseWidth;
    }

    private void addRow(int xStart, int y, int w, int h, int gap, int... keys) {
        int x = xStart;
        for (int key : keys) {
            int keyW = keyCellWidth(w, key);
            cells.add(new KeyCell(key, MacroWorkbenchCanvasUtils.keyLabel(key), x, y, keyW, h));
            x += keyW + gap;
        }
    }

    private void syncKeyboardFields() {
        if (kbNameField == null || kbCommandsField == null || kbDelayField == null) {
            return;
        }
        MacroDataHandler.MacroEntry macro = selectedMacroId == null ? null : MacroDataHandler.getMacro(selectedMacroId);
        boolean active = macro != null;
        kbNameField.setEditable(active);
        kbCommandsField.setEditable(active);
        kbDelayField.setEditable(active);
        if (!active) {
            kbNameField.setValue("");
            kbCommandsField.setValue("");
            kbDelayField.setValue("");
            return;
        }
        kbNameField.setValue(StringUtils.safe(macro.name));
        kbCommandsField.setValue(macro.commands == null ? "" : String.join(";", macro.commands));
        kbDelayField.setValue(Integer.toString(Math.max(0, macro.delayTicks)));
    }

    private void saveKeyboardMacro() {
        if (selectedMacroId == null) {
            return;
        }
        MacroDataHandler.MacroEntry existing = MacroDataHandler.getMacro(selectedMacroId);
        if (existing == null) {
            return;
        }

        int delay = existing.delayTicks;
        try {
            if (kbDelayField.getValue() != null && !kbDelayField.getValue().isBlank()) {
                delay = Math.max(0, Integer.parseInt(kbDelayField.getValue().trim()));
            }
        } catch (Exception ignored) {
            // keep previous
        }

        List<String> commands = new ArrayList<>();
        String raw = kbCommandsField.getValue() == null ? "" : kbCommandsField.getValue().trim();
        if (!raw.isBlank()) {
            for (String part : raw.split("[;\\n]+")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    commands.add(t);
                }
            }
        }

        MacroDataHandler.updateMacro(
                selectedMacroId,
                StringUtils.safe(kbNameField.getValue()),
                commands,
                existing.keyCode,
                existing.modifierKey,
                delay,
                existing.showInOverlay
        );
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
    }

    private void deleteKeyboardMacro() {
        if (selectedMacroId == null) {
            return;
        }
        MacroDataHandler.removeMacro(selectedMacroId);
        selectedMacroId = null;
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
        syncKeyboardFields();
    }

    private void createKeyboardMacro() {
        // Macros are keyboard-only; mouse cells only display game bindings.
        if (selectedKey < 0 || MacroWorkbenchCanvasUtils.isMouseCell(selectedKey)) {
            return;
        }
        String id = UUID.randomUUID().toString().substring(0, 8);
        MacroDataHandler.addMacro(id, "New Macro", List.of("/"), selectedKey, "", 0, false);
        selectedMacroId = id;
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
        syncKeyboardFields();
    }

    private boolean canvasDirty;
    /** Whether the canvas had unsaved edits when another tab was opened. */
    private boolean canvasLeftUnsaved;
    private long canvasDirtyCheckedAt;
    private static final com.google.gson.Gson DIRTY_GSON = new com.google.gson.Gson();

    /** Whether the canvas differs from what is saved; compared a few times a second, not every frame. */
    private boolean hasUnsavedCanvasChanges() {
        if (this.tab != Tab.CANVAS || this.working == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - canvasDirtyCheckedAt < 300) {
            return canvasDirty;
        }
        canvasDirtyCheckedAt = now;
        try {
            MacroHudDataHandler.HudConfig saved = MacroHudDataHandler.getConfigCopy();
            List<MacroHudDataHandler.HudElement> savedElements =
                    saved.presetElements.getOrDefault(saved.activePresetId, List.of());
            List<MacroHudDataHandler.HudElement> current = new ArrayList<>();
            StringBuilder externalSaved = new StringBuilder();
            StringBuilder externalWorking = new StringBuilder();
            for (MacroHudDataHandler.HudElement element : this.working.elements) {
                if (!isExternalCanvasProxy(element)) {
                    current.add(element);
                    continue;
                }
                // Unified elements (secondary chat, inspector, ...): compare what a save would write with what is stored.
                HudCanvasDataHandler.HudCanvasElement stored = getMutableExternalCanvasElement(element);
                HudCanvasDataHandler.HudCanvasElement pending = DIRTY_GSON.fromJson(DIRTY_GSON.toJson(stored),
                        HudCanvasDataHandler.HudCanvasElement.class);
                applyProxyToExternalCanvas(element, pending);
                externalSaved.append(DIRTY_GSON.toJson(stored));
                externalWorking.append(DIRTY_GSON.toJson(pending));
            }
            String a = DIRTY_GSON.toJson(savedElements) + DIRTY_GSON.toJson(saved.templates) + saved.enabled
                    + saved.activePresetId + externalSaved;
            String b = DIRTY_GSON.toJson(current) + DIRTY_GSON.toJson(this.working.templates) + this.working.enabled
                    + StringUtils.safe(this.working.activePresetId) + externalWorking;
            canvasDirty = !a.equals(b);
        } catch (RuntimeException e) {
            canvasDirty = false;
        }
        if (this.headerSaveButton != null) {
            this.headerSaveButton.setMessage(Component.literal(canvasDirty ? "Save (unsaved changes)" : "Save"));
        }
        return canvasDirty;
    }

    private void saveAll() {
        applyQuickEdit();
        closeInspector();
        persistVanillaCanvasElements();
        if (this.tab == Tab.KEYBOARD) {
            saveKeyboardMacro();
        }
        if (this.tab == Tab.MACROS && this.macrosTabController != null) {
            this.macrosTabController.commitAll();
        }
        if (this.tab == Tab.AUTOMATION && this.automationTabController != null) {
            this.automationTabController.commitAll();
        }

        persistExternalCanvasElements();

        MacroHudDataHandler.HudConfig next = MacroHudDataHandler.getConfigCopy();
        next.enabled = this.working.enabled;
        next.activePresetId = StringUtils.safe(this.working.activePresetId).isBlank() ? MacroHudDataHandler.getActivePresetId() : StringUtils.safe(this.working.activePresetId);
        if (next.presetElements == null) {
            next.presetElements = new LinkedHashMap<>();
        }

        List<MacroHudDataHandler.HudElement> filtered = new ArrayList<>();
        for (MacroHudDataHandler.HudElement element : this.working.elements) {
            if (!isExternalCanvasProxy(element)) {
                filtered.add(element);
            }
        }
        next.presetElements.put(next.activePresetId, new ArrayList<>(filtered));
        next.elements = new ArrayList<>(filtered);
        MacroHudDataHandler.setConfig(next);
        this.working = MacroHudDataHandler.getConfigCopy();
        syncExternalCanvasElementsFromSources();
        syncVanillaCanvasElementsFromSettings();
        syncCanvasFields();
        syncPresetControls();
        canvasDirty = false;
        canvasLeftUnsaved = false;
    }

    private void syncExternalCanvasElementsFromSources() {
        syncExternalProxy(
                EXTERNAL_SECONDARY_CHAT_ID,
                HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT,
                "Secondary Chat",
                MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas
        );
        syncExternalProxy(
                EXTERNAL_NBT_INSPECTOR_ID,
                HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR,
                "NBT Inspector",
                MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas
        );
        syncExternalProxy(
                EXTERNAL_PICKUP_NOTIFIER_ID,
                HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER,
                "Pick-up Notifier",
                MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas
        );
        syncExternalProxy(
                EXTERNAL_MINIMAP_ID,
                HudCanvasDataHandler.ELEMENT_MINIMAP,
                "Minimap",
                MacroWorkbenchExternalProxies::defaultMinimapCanvas
        );
    }

    private void syncVanillaCanvasElementsFromSettings() {
        HudTweaksSettings.ElementType selectedType = vanillaHudElementType(this.selected);
        this.vanillaCanvasElements.clear();
        this.vanillaCanvasConfigs.clear();
        for (HudTweaksSettings.ElementType type : HudTweaksSettings.ElementType.values()) {
            HudTweaksSettings.ElementConfig copy = copyHudTweaksConfig(HudTweaksSettings.getElement(type));
            this.vanillaCanvasConfigs.put(type, copy);
            this.vanillaCanvasElements.add(buildVanillaHudProxy(type, copy));
        }
        if (selectedType != null) {
            this.selected = findVanillaHudProxy(selectedType);
            this.selectedElementIds.clear();
            if (this.selected != null) {
                this.selectedElementIds.add(this.selected.id);
            }
        }
    }

    private void persistVanillaCanvasElements() {
        if (this.vanillaCanvasElements.isEmpty()) {
            return;
        }

        EnumMap<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> updated =
                new EnumMap<>(HudTweaksSettings.ElementType.class);
        for (HudTweaksSettings.ElementType type : HudTweaksSettings.ElementType.values()) {
            HudTweaksSettings.ElementConfig baseConfig = copyHudTweaksConfig(this.vanillaCanvasConfigs.get(type));
            MacroHudDataHandler.HudElement proxy = findVanillaHudProxy(type);
            if (proxy != null) {
                float scale = vanillaScaleForProxy(type, proxy);
                baseConfig.scale = scale;
                baseConfig.offsetX = Math.clamp(resolveElementX(proxy) - defaultVanillaElementX(type, scale), -500, 500);
                baseConfig.offsetY = Math.clamp(resolveElementY(proxy) - defaultVanillaElementY(type, scale), -500, 500);
            }
            updated.put(type, baseConfig);
        }

        HudTweaksSettings.updateAndSave(() -> {
            for (Map.Entry<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> entry : updated.entrySet()) {
                HudTweaksSettings.get().elements.put(entry.getKey(), copyHudTweaksConfig(entry.getValue()));
            }
        });

        this.vanillaCanvasConfigs.clear();
        this.vanillaCanvasConfigs.putAll(updated);
    }

    private List<MacroHudDataHandler.HudElement> activeCanvasElements() {
        return isVanillaCanvasMode() ? this.vanillaCanvasElements : this.working.elements;
    }

    private boolean isVanillaCanvasMode() {
        return this.canvasMode == CanvasMode.VANILLA;
    }

    private boolean isVanillaHudProxy(MacroHudDataHandler.HudElement element) {
        return vanillaHudElementType(element) != null;
    }

    private MacroHudDataHandler.HudElement findVanillaHudProxy(HudTweaksSettings.ElementType type) {
        String id = vanillaHudProxyId(type);
        for (MacroHudDataHandler.HudElement element : this.vanillaCanvasElements) {
            if (element != null && id.equals(element.id)) {
                return element;
            }
        }
        return null;
    }

    private MacroHudDataHandler.HudElement buildVanillaHudProxy(HudTweaksSettings.ElementType type,
                                                                HudTweaksSettings.ElementConfig config) {
        MacroHudDataHandler.HudElement proxy = MacroHudDataHandler.createElement(MacroHudDataHandler.ElementType.TEXT);
        proxy.id = vanillaHudProxyId(type);
        proxy.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
        proxy.horizontalAlign = MacroHudDataHandler.HorizontalAlign.LEFT;
        proxy.verticalAlign = MacroHudDataHandler.VerticalAlign.TOP;
        proxy.drawBackground = true;
        proxy.drawBorder = true;
        applyVanillaProxyStyle(proxy, config);
        proxy.fontScale = 0.9f;
        proxy.lineHeight = 9;
        proxy.zIndex = vanillaHudDescriptor(type).baseZ();
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);
        proxy.x = defaultVanillaElementX(type, config.scale) + config.offsetX;
        proxy.y = defaultVanillaElementY(type, config.scale) + config.offsetY;
        proxy.label = vanillaPreviewLabel(type);
        proxy.text = vanillaPreviewText(type, config);
        normalizeVanillaProxyForCanvas(type, proxy, config);
        return proxy;
    }

    private void normalizeVanillaProxyForCanvas(HudTweaksSettings.ElementType type,
                                                MacroHudDataHandler.HudElement proxy,
                                                HudTweaksSettings.ElementConfig config) {
        if (type == null || proxy == null || config == null) {
            return;
        }

        int canvasWidth = Math.max(40, this.width);
        int canvasHeight = Math.max(40, canvasHeightBound() - canvasTopBound());
        int maxWidth = Math.max(40, canvasWidth - 16);
        int maxHeight = Math.max(40, canvasHeight - 16);
        int baseWidth = Math.max(1, vanillaBaseWidth(type));
        int baseHeight = Math.max(1, vanillaBaseHeight(type));
        float fitScale = Math.clamp(
                Math.min(maxWidth / (float) baseWidth, maxHeight / (float) baseHeight),
                HudTweaksSettings.MIN_SCALE,
                HudTweaksSettings.MAX_SCALE
        );

        if (proxy.width > maxWidth || proxy.height > maxHeight) {
            float recoveredScale = Math.min(
                    Math.clamp(config.scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE),
                    fitScale
            );
            if (recoveredScale < config.scale) {
                config.scale = recoveredScale;
                proxy.width = vanillaScaledWidth(type, recoveredScale);
                proxy.height = vanillaScaledHeight(type, recoveredScale);
            }
        }

        int screenX = resolveElementX(proxy);
        int screenY = resolveElementY(proxy);
        int clampedX = Math.clamp(screenX, 0, Math.max(0, this.width - proxy.width));
        int clampedY = Math.clamp(screenY, canvasTopBound(), Math.max(canvasTopBound(), canvasBottomBound() - proxy.height));
        if (screenX != clampedX || screenY != clampedY) {
            setElementScreenPosition(proxy, clampedX, clampedY);
            config.offsetX = Math.clamp(resolveElementX(proxy) - defaultVanillaElementX(type, config.scale), -500, 500);
            config.offsetY = Math.clamp(resolveElementY(proxy) - defaultVanillaElementY(type, config.scale), -500, 500);
        }

        proxy.text = vanillaPreviewText(type, config);
    }

    private String vanillaPreviewLabel(HudTweaksSettings.ElementType type) {
        return vanillaHudDescriptor(type).label();
    }

    private String vanillaPreviewText(HudTweaksSettings.ElementType type, HudTweaksSettings.ElementConfig config) {
        return vanillaPreviewLabel(type)
                + "\nScale " + String.format(Locale.ROOT, "%.2f", Math.clamp(config.scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE))
                + "  Opacity " + String.format(Locale.ROOT, "%.2f", Math.clamp(config.opacity, 0.0f, 1.0f))
                + (config.display ? "" : "  Hidden");
    }

    private int vanillaBaseWidth(HudTweaksSettings.ElementType type) {
        return switch (type) {
            case PLAYER_LIST -> currentPlayerListMetrics().width();
            case SCOREBOARD -> currentSidebarMetrics().width();
            default -> vanillaHudDescriptor(type).baseWidth();
        };
    }

    private int vanillaBaseHeight(HudTweaksSettings.ElementType type) {
        return switch (type) {
            case PLAYER_LIST -> currentPlayerListMetrics().height();
            case SCOREBOARD -> currentSidebarMetrics().height();
            default -> vanillaHudDescriptor(type).baseHeight();
        };
    }

    private int vanillaScaledWidth(HudTweaksSettings.ElementType type, float scale) {
        return Math.max(12, Math.round(vanillaBaseWidth(type) * Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE)));
    }

    private int vanillaScaledHeight(HudTweaksSettings.ElementType type, float scale) {
        return Math.max(12, Math.round(vanillaBaseHeight(type) * Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE)));
    }

    /** The area the real HUD is drawn in: the game view when the client layout is on, otherwise the whole screen. */
    private me.m0dii.layout.ClientViewport.Rect vanillaHudArea() {
        me.m0dii.layout.ClientViewport.Rect view = me.m0dii.layout.ClientViewport.guiRect();
        return view != null ? view : new me.m0dii.layout.ClientViewport.Rect(0, 0, this.width, this.height);
    }

    private int defaultVanillaElementX(HudTweaksSettings.ElementType type, float scale) {
        int width = vanillaScaledWidth(type, scale);
        me.m0dii.layout.ClientViewport.Rect area = vanillaHudArea();
        return switch (type) {
            case ACTION_BAR, BOSS_BAR, CROSSHAIR, HOTBAR_GROUP, PLAYER_LIST, SCREEN_TITLE, TOOLTIP ->
                    type == HudTweaksSettings.ElementType.PLAYER_LIST
                            ? area.x() + currentPlayerListMetrics(scale).left() + (area.width() - this.width) / 2
                            : area.x() + Math.round((area.width() - width) / 2.0f);
            case DEBUG_SCREEN -> area.x() + vanillaScaledOffset(2, scale);
            case SCOREBOARD -> area.x() + area.width() - (this.width - currentSidebarMetrics(scale).left());
            case STATUS_EFFECT -> area.x() + area.width() - width - vanillaScaledOffset(1, scale);
            case SUBTITLES -> area.x() + area.width() - width - vanillaScaledOffset(8, scale);
            case TOAST -> area.x() + area.width() - width;
        };
    }

    private int defaultVanillaElementY(HudTweaksSettings.ElementType type, float scale) {
        int height = vanillaScaledHeight(type, scale);
        me.m0dii.layout.ClientViewport.Rect view = me.m0dii.layout.ClientViewport.guiRect();
        int canvasTop = view != null ? view.y() : canvasTopBound();
        int canvasHeight = view != null ? view.height() : canvasHeightBound();
        int canvasBottom = view != null ? view.y() + view.height() : canvasBottomBound();
        int canvasCenter = canvasTop + canvasHeight / 2;
        int originY = view != null ? view.y() : 0;
        return switch (type) {
            case ACTION_BAR -> canvasBottom - vanillaScaledOffset(72, scale);
            case BOSS_BAR -> originY + vanillaScaledOffset(3, scale);
            case CROSSHAIR -> canvasTop + Math.round((canvasHeight - height) / 2.0f);
            case DEBUG_SCREEN -> originY + vanillaScaledOffset(2, scale);
            case HOTBAR_GROUP -> canvasBottom - height;
            case PLAYER_LIST -> originY + currentPlayerListMetrics(scale).top();
            case SCOREBOARD -> originY + currentSidebarMetrics(scale).top();
            case SCREEN_TITLE -> canvasCenter - vanillaScaledOffset(40, scale);
            case STATUS_EFFECT -> originY + vanillaScaledOffset(1, scale);
            case SUBTITLES -> canvasBottom - height - vanillaScaledOffset(30, scale);
            case TOAST -> originY + vanillaScaledOffset(16, scale);
            case TOOLTIP -> canvasTop + Math.round((canvasHeight - height) / 2.0f) + vanillaScaledOffset(20, scale);
        };
    }

    private float vanillaScaleForProxy(HudTweaksSettings.ElementType type, MacroHudDataHandler.HudElement proxy) {
        float widthScale = Math.max(0.01f, proxy.width / (float) vanillaBaseWidth(type));
        float heightScale = Math.max(0.01f, proxy.height / (float) vanillaBaseHeight(type));
        return Math.clamp(Math.min(widthScale, heightScale), HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
    }

    private void applyVanillaProxyResize(MacroHudDataHandler.HudElement proxy, int nextWidth, int nextHeight) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        float widthScale = Math.max(0.01f, nextWidth / (float) vanillaBaseWidth(type));
        float heightScale = Math.max(0.01f, nextHeight / (float) vanillaBaseHeight(type));
        float scale = Math.clamp(Math.min(widthScale, heightScale), HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        proxy.width = vanillaScaledWidth(type, scale);
        proxy.height = vanillaScaledHeight(type, scale);
        syncVanillaProxyConfigFromProxy(proxy);
        refreshVanillaProxyPreview(proxy);
    }

    private HudTweaksSettings.ElementConfig currentVanillaHudConfig(HudTweaksSettings.ElementType type,
                                                                    float scale,
                                                                    MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(this.vanillaCanvasConfigs.get(type));
        config.scale = scale;
        config.offsetX = Math.clamp(resolveElementX(proxy) - defaultVanillaElementX(type, scale), -500, 500);
        config.offsetY = Math.clamp(resolveElementY(proxy) - defaultVanillaElementY(type, scale), -500, 500);
        return config;
    }

    private void syncVanillaProxyConfigFromProxy(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        float scale = vanillaScaleForProxy(type, proxy);
        this.vanillaCanvasConfigs.put(type, currentVanillaHudConfig(type, scale, proxy));
    }

    private void syncVanillaProxyLayoutFromConfig(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }

        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(this.vanillaCanvasConfigs.get(type));
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);

        int targetX = defaultVanillaElementX(type, config.scale) + config.offsetX;
        int targetY = defaultVanillaElementY(type, config.scale) + config.offsetY;
        int clampedX = Math.clamp(targetX, 0, Math.max(0, this.width - proxy.width));
        int clampedY = Math.clamp(targetY, canvasTopBound(), Math.max(canvasTopBound(), canvasBottomBound() - proxy.height));
        setElementScreenPosition(proxy, clampedX, clampedY);

        if (targetX != clampedX || targetY != clampedY) {
            config.offsetX = Math.clamp(clampedX - defaultVanillaElementX(type, config.scale), -500, 500);
            config.offsetY = Math.clamp(clampedY - defaultVanillaElementY(type, config.scale), -500, 500);
            this.vanillaCanvasConfigs.put(type, config);
        }

        proxy.text = vanillaPreviewText(type, config);
    }

    private String vanillaQuickFieldText(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return "";
        }
        HudTweaksSettings.ElementConfig config = currentVanillaHudConfig(type, vanillaScaleForProxy(type, proxy), proxy);
        return vanillaPreviewLabel(type) + "  scale " + String.format(Locale.ROOT, "%.2f", config.scale)
                + "  offset " + config.offsetX + "," + config.offsetY;
    }

    private String vanillaSelectionSummary(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return "Selected: Vanilla HUD";
        }
        HudTweaksSettings.ElementConfig config = currentVanillaHudConfig(type, vanillaScaleForProxy(type, proxy), proxy);
        return "Selected: " + vanillaPreviewLabel(type)
                + "  Scale: " + String.format(Locale.ROOT, "%.2f", config.scale)
                + "  Opacity: " + String.format(Locale.ROOT, "%.2f", config.opacity)
                + "  Offset: " + config.offsetX + "," + config.offsetY;
    }

    private void refreshVanillaProxyPreview(MacroHudDataHandler.HudElement proxy) {
        syncVanillaProxyLayoutFromConfig(proxy);
    }

    private void resetVanillaProxy(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(this.vanillaCanvasConfigs.get(type));
        config.scale = 1.0f;
        config.offsetX = 0;
        config.offsetY = 0;
        this.vanillaCanvasConfigs.put(type, config);
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);
        proxy.x = defaultVanillaElementX(type, config.scale);
        proxy.y = defaultVanillaElementY(type, config.scale);
        proxy.text = vanillaPreviewText(type, config);
        clampElementToCanvas(proxy);
    }

    private void resetAllVanillaProxies() {
        for (MacroHudDataHandler.HudElement proxy : this.vanillaCanvasElements) {
            resetVanillaProxy(proxy);
        }
    }

    private void toggleVanillaProxyDisplay(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(this.vanillaCanvasConfigs.get(type));
        config.display = !config.display;
        this.vanillaCanvasConfigs.put(type, config);
        applyVanillaProxyStyle(proxy, config);
        refreshVanillaProxyPreview(proxy);
    }

    /** Removes elements from the canvas; one that the game draws itself (chat, minimap, ...) is switched off. */
    private void removeCanvasElements(Set<String> ids) {
        boolean external = false;
        for (MacroHudDataHandler.HudElement element : this.working.elements) {
            if (element != null && ids.contains(element.id) && isExternalCanvasProxy(element)) {
                getMutableExternalCanvasElement(element).placed = false;
                external = true;
            }
        }
        if (external) {
            HudCanvasDataHandler.save();
        }
        this.working.elements.removeIf(e -> e != null && ids.contains(e.id));
    }

    /** Adds an element that the game draws itself (chat, minimap, ...) to the canvas and switches it on. */
    private void addExternalElement(ElementInspectorModel.External kind) {
        String proxyId;
        String canvasId;
        java.util.function.Supplier<HudCanvasDataHandler.HudCanvasElement> defaults;
        switch (kind) {
            case SECONDARY_CHAT -> {
                proxyId = EXTERNAL_SECONDARY_CHAT_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT;
                defaults = MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas;
            }
            case NBT_INSPECTOR -> {
                proxyId = EXTERNAL_NBT_INSPECTOR_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR;
                defaults = MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas;
            }
            case PICKUP_NOTIFIER -> {
                proxyId = EXTERNAL_PICKUP_NOTIFIER_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER;
                defaults = MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas;
            }
            case MINIMAP -> {
                proxyId = EXTERNAL_MINIMAP_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_MINIMAP;
                defaults = MacroWorkbenchExternalProxies::defaultMinimapCanvas;
            }
            default -> {
                return;
            }
        }
        HudCanvasDataHandler.HudCanvasElement canvas = HudCanvasDataHandler.getMutableElement(canvasId, defaults);
        canvas.placed = true;
        canvas.visible = true;
        HudCanvasDataHandler.save();
        MacroHudDataHandler.HudElement existing = this.working.elements.stream()
                .filter(e -> e != null && proxyId.equals(e.id)).findFirst().orElse(null);
        if (existing == null) {
            syncExternalCanvasElementsFromSources();
            existing = this.working.elements.stream().filter(e -> e != null && proxyId.equals(e.id)).findFirst().orElse(null);
        }
        if (existing != null) {
            existing.visible = true;
            this.selected = existing;
            this.selectedElementIds.clear();
            this.selectedElementIds.add(existing.id);
            clampProxyToCanvas(existing);
            syncCanvasFields();
        }
        new InspectorHost().enableModuleOf(kind);
    }

    private void persistExternalCanvasElements() {
        boolean changed = false;
        for (MacroHudDataHandler.HudElement element : this.working.elements) {
            if (!isExternalCanvasProxy(element)) {
                continue;
            }
            HudCanvasDataHandler.HudCanvasElement external = getMutableExternalCanvasElement(element);
            applyProxyToExternalCanvas(element, external);
            changed = true;
        }
        if (changed) {
            HudCanvasDataHandler.save();
        }
    }

    private boolean isExternalCanvasProxy(MacroHudDataHandler.HudElement element) {
        return isSecondaryChatProxy(element) || isNbtInspectorProxy(element)
                || isPickupNotifierProxy(element) || isMinimapProxy(element);
    }

    private void syncExternalProxy(String proxyId,
                                   String hudCanvasId,
                                   String title,
                                   java.util.function.Supplier<HudCanvasDataHandler.HudCanvasElement> defaults) {
        // Only what was added to the canvas is shown on it.
        if (!HudCanvasDataHandler.getMutableElement(hudCanvasId, defaults).placed) {
            this.working.elements.removeIf(e -> e != null && proxyId.equals(e.id));
            return;
        }
        MacroHudDataHandler.HudElement proxy = this.working.elements.stream()
                .filter(e -> e != null && proxyId.equals(e.id))
                .findFirst()
                .orElse(null);
        if (proxy == null) {
            proxy = MacroHudDataHandler.createElement(MacroHudDataHandler.ElementType.TEXT);
            proxy.id = proxyId;
            proxy.type = MacroHudDataHandler.ElementType.TEXT;
            proxy.zIndex = nextAvailableZIndex();
            this.working.elements.add(proxy);
        }

        HudCanvasDataHandler.HudCanvasElement external = HudCanvasDataHandler.getMutableElement(hudCanvasId, defaults);
        proxy.type = MacroHudDataHandler.ElementType.TEXT;
        proxy.text = title;
        proxy.label = title;
        proxy.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
        proxy.horizontalAlign = MacroHudDataHandler.HorizontalAlign.LEFT;
        proxy.verticalAlign = MacroHudDataHandler.VerticalAlign.TOP;
        proxy.visibilityMode = MacroHudDataHandler.VisibilityMode.ALWAYS;
        applyExternalCanvasToProxy(external, proxy);

        clampProxyToCanvas(proxy);
    }

    private HudCanvasDataHandler.HudCanvasElement getMutableExternalCanvasElement(MacroHudDataHandler.HudElement proxy) {
        if (isMinimapProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_MINIMAP, MacroWorkbenchExternalProxies::defaultMinimapCanvas);
        }
        if (isSecondaryChatProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT, MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas);
        }
        if (isPickupNotifierProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER, MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas);
        }
        return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR, MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas);
    }

    private List<String> buildExternalProxyPreviewLines(MacroHudDataHandler.HudElement element, String title) {
        ExternalProxyRenderState state = getExternalProxyRenderState(element);
        if (state == ExternalProxyRenderState.MODULE_DISABLED) {
            return List.of(title, "&cSwitched off: turn it on in the module list");
        }
        return List.of(title, "&7Drawn by the game here");
    }

    private ExternalProxyRenderState getExternalProxyRenderState(MacroHudDataHandler.HudElement element) {
        if (isSecondaryChatProxy(element)) {
            SecondaryChatSettings.Data settings = SecondaryChatSettings.get();
            boolean active = settings.enabled && settings.showOverlay;
            return active ? ExternalProxyRenderState.ACTIVE : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isNbtInspectorProxy(element)) {
            boolean active = NBTInfoHudModule.INSTANCE.isEnabled();
            return active ? ExternalProxyRenderState.ACTIVE : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isMinimapProxy(element)) {
            return MinimapModule.INSTANCE.isEnabled()
                    ? ExternalProxyRenderState.ACTIVE
                    : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isPickupNotifierProxy(element)) {
            return ItemPickupNotifierModule.INSTANCE.isEnabled()
                    ? ExternalProxyRenderState.ACTIVE
                    : ExternalProxyRenderState.MODULE_DISABLED;
        }
        return ExternalProxyRenderState.ACTIVE;
    }

    private void clampProxyToCanvas(MacroHudDataHandler.HudElement proxy) {
        if (proxy == null) {
            return;
        }
        proxy.width = Math.clamp(proxy.width, 40, Math.max(40, this.width));
        proxy.height = Math.clamp(proxy.height, 20, Math.max(20, canvasHeightBound()));
        proxy.x = Math.clamp(proxy.x, 0, Math.max(0, this.width - proxy.width));
        proxy.y = Math.clamp(proxy.y, canvasTopBound(), Math.max(canvasTopBound(), canvasBottomBound() - proxy.height));
    }

    private void clampElementToCanvas(MacroHudDataHandler.HudElement element) {
        if (element == null) {
            return;
        }
        if (isVanillaHudProxy(element)) {
            HudTweaksSettings.ElementType type = vanillaHudElementType(element);
            if (type == null) {
                return;
            }
            float scale = vanillaScaleForProxy(type, element);
            element.width = vanillaScaledWidth(type, scale);
            element.height = vanillaScaledHeight(type, scale);
            int screenX = Math.clamp(resolveElementX(element), 0, Math.max(0, this.width - element.width));
            int screenY = Math.clamp(resolveElementY(element), canvasTopBound(),
                    Math.max(canvasTopBound(), canvasBottomBound() - element.height));
            setElementScreenPosition(element, screenX, screenY);
            syncVanillaProxyConfigFromProxy(element);
            refreshVanillaProxyPreview(element);
            return;
        }
        element.width = Math.clamp(element.width, 1, Math.max(1, this.width));
        element.height = Math.clamp(element.height, 1, Math.max(1, canvasHeightBound()));
        int screenX = Math.clamp(resolveElementX(element), 0, Math.max(0, this.width - element.width));
        int screenY = Math.clamp(resolveElementY(element), canvasTopBound(),
                Math.max(canvasTopBound(), canvasBottomBound() - element.height));
        setElementScreenPosition(element, screenX, screenY);
    }

    private boolean isAnyCanvasTextFieldFocused() {
        return (quickField != null && quickField.isFocused())
                || (macroField != null && macroField.isFocused())
                || (actionField != null && actionField.isFocused())
                || (!isVanillaCanvasMode() && presetNameField != null && presetNameField.isFocused());
    }

    private List<MacroHudDataHandler.HudElement> getSelectedElements() {
        if (selectedElementIds.isEmpty() && selected != null) {
            selectedElementIds.add(selected.id);
        }
        List<MacroHudDataHandler.HudElement> out = new ArrayList<>();
        for (MacroHudDataHandler.HudElement e : activeCanvasElements()) {
            if (e != null && selectedElementIds.contains(e.id)) {
                out.add(e);
            }
        }
        return out;
    }

    private MacroHudDataHandler.HudElement findElementById(String id) {
        if (id == null || this.working == null) {
            return null;
        }
        for (MacroHudDataHandler.HudElement e : activeCanvasElements()) {
            if (e != null && id.equals(e.id)) {
                return e;
            }
        }
        return null;
    }

    private List<ElementSnapshot> captureSnapshots(List<MacroHudDataHandler.HudElement> elements) {
        List<ElementSnapshot> snapshots = new ArrayList<>();
        for (MacroHudDataHandler.HudElement e : elements) {
            snapshots.add(new ElementSnapshot(e.id, e.x, e.y, e.width, e.height));
        }
        return snapshots;
    }

    private boolean hasSnapshotChanges(List<ElementSnapshot> snapshots) {
        for (ElementSnapshot snapshot : snapshots) {
            MacroHudDataHandler.HudElement e = findElementById(snapshot.id());
            if (e == null) {
                continue;
            }
            if (e.x != snapshot.x() || e.y != snapshot.y() || e.width != snapshot.width() || e.height != snapshot.height()) {
                return true;
            }
        }
        return false;
    }

    private void undoLastMove() {
        if (moveUndoStack.isEmpty()) {
            return;
        }
        List<ElementSnapshot> snapshots = moveUndoStack.pop();
        for (ElementSnapshot snapshot : snapshots) {
            MacroHudDataHandler.HudElement e = findElementById(snapshot.id());
            if (e == null) {
                continue;
            }
            e.x = snapshot.x();
            e.y = snapshot.y();
            e.width = snapshot.width();
            e.height = snapshot.height();
            clampElementToCanvas(e);
            refreshVanillaProxyPreview(e);
        }
        syncCanvasFields();
    }

    private void copySelectedElements() {
        if (isVanillaCanvasMode()) {
            return;
        }
        elementClipboard.clear();
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            elementClipboard.add(HudElementUtils.cloneElement(e));
        }
    }

    private void pasteElementsFromClipboard() {
        if (isVanillaCanvasMode()) {
            return;
        }
        if (elementClipboard.isEmpty()) {
            return;
        }
        List<MacroHudDataHandler.HudElement> pasted = new ArrayList<>();
        for (int i = 0; i < elementClipboard.size(); i++) {
            MacroHudDataHandler.HudElement clone = HudElementUtils.cloneElement(elementClipboard.get(i));
            clone.id = UUID.randomUUID().toString().substring(0, 8);
            int offset = 12 + i * 4;
            clone.x += offset;
            clone.y += offset;
            clampElementToCanvas(clone);
            this.working.elements.add(clone);
            pasted.add(clone);
        }
        selectedElementIds.clear();
        for (MacroHudDataHandler.HudElement e : pasted) {
            selectedElementIds.add(e.id);
        }
        selected = pasted.getLast();
        syncCanvasFields();
    }

    private void copySelectedDimensions() {
        if (selected == null || isVanillaCanvasMode()) {
            return;
        }
        clipboardWidth = Math.max(1, selected.width);
        clipboardHeight = Math.max(1, selected.height);
    }

    private void pasteDimensionsToSelection() {
        if (clipboardWidth <= 0 || clipboardHeight <= 0 || isVanillaCanvasMode()) {
            return;
        }
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            e.width = clipboardWidth;
            e.height = clipboardHeight;
            clampElementToCanvas(e);
        }
        syncCanvasFields();
    }

    private boolean isShiftDown() {
        if (this.minecraft == null) {
            return false;
        }
        var window = this.minecraft.getWindow();
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    boolean isCtrlDownForInput() {
        return isCtrlDown();
    }

    private boolean isCtrlDown() {
        if (this.minecraft == null) {
            return false;
        }
        var window = this.minecraft.getWindow();
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    private int alignedStartX(int x, MacroHudDataHandler.HudElement e, int textWidth, boolean insideBox) {
        int pad = insideBox ? e.paddingX : 0;
        return switch (e.horizontalAlign) {
            case LEFT -> x + pad;
            case RIGHT -> x + Math.max(pad, e.width - textWidth - pad);
            case CENTER -> x + (e.width - textWidth) / 2;
        };
    }

    private int alignedStartY(MacroHudDataHandler.HudElement e, int totalTextHeight, boolean insideBox) {
        int pad = insideBox ? e.paddingY : 0;
        int y = resolveElementY(e);
        return switch (e.verticalAlign) {
            case TOP -> y + pad;
            case BOTTOM -> y + Math.max(pad, e.height - totalTextHeight - pad);
            case CENTER -> y + Math.max(0, (e.height - totalTextHeight) / 2);
        };
    }

    private String expandForCanvas(String raw) {
        try {
            String out = MacroPlaceholders.expandForCanvas(this.minecraft, raw);
            return out == null ? "" : out;
        } catch (Exception ignored) {
            return raw == null ? "" : raw;
        }
    }

    private static boolean contains(int x, int y, MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        return mouseX >= x && mouseX <= x + e.width && mouseY >= y && mouseY <= y + e.height;
    }

    private static boolean isResizeHandleHit(int x, int y, MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        int handleSize = 8;
        int hx = x + e.width - handleSize;
        int hy = y + e.height - handleSize;
        return containsBox(mouseX, mouseY, hx, hy, handleSize, handleSize);
    }

    private boolean canResize(MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        int ex = resolveElementX(e);
        int ey = resolveElementY(e);
        return isResizeHandleHit(ex, ey, e, mouseX, mouseY);
    }

    private MacroHudDataHandler.HudElement parentOf(MacroHudDataHandler.HudElement e) {
        if (e.parentId == null || e.parentId.isEmpty()) {
            return null;
        }
        MacroHudDataHandler.HudElement parent = findElementById(e.parentId);
        return parent == e ? null : parent;
    }

    /** True when {@code e} sits, at any depth, in a group whose id is in {@code ids}. */
    private boolean hasAncestorIn(MacroHudDataHandler.HudElement e, Set<String> ids) {
        MacroHudDataHandler.HudElement current = parentOf(e);
        for (int depth = 0; current != null && depth < 6; depth++) {
            if (ids.contains(current.id)) {
                return true;
            }
            current = parentOf(current);
        }
        return false;
    }

    private int resolveElementX(MacroHudDataHandler.HudElement e) {
        return resolveElementX(e, 0);
    }

    private int resolveElementY(MacroHudDataHandler.HudElement e) {
        return resolveElementY(e, 0);
    }

    private int resolveElementX(MacroHudDataHandler.HudElement e, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(e) : null;
        if (parent != null) {
            return resolveElementX(parent, depth + 1) + e.x;
        }
        return switch (e.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> e.x;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> this.width - e.width - e.x;
            case TOP_CENTER, BOTTOM_CENTER, MIDDLE_CENTER, CENTER -> (this.width - e.width) / 2 + e.x;
        };
    }

    private int resolveElementY(MacroHudDataHandler.HudElement e, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(e) : null;
        if (parent != null) {
            return resolveElementY(parent, depth + 1) + e.y;
        }
        int canvasBottom = canvasBottomBound();
        int canvasHeight = canvasHeightBound();
        return switch (e.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> e.y;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT, CENTER ->
                    canvasTopBound() + (canvasHeight - e.height) / 2 + e.y;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> canvasBottom - e.height - e.y;
        };
    }

    private void setElementScreenPosition(MacroHudDataHandler.HudElement e, int screenX, int screenY) {
        MacroHudDataHandler.HudElement parent = parentOf(e);
        if (parent != null) {
            e.x = screenX - resolveElementX(parent);
            e.y = screenY - resolveElementY(parent);
            return;
        }
        int canvasBottom = canvasBottomBound();
        int canvasHeight = canvasHeightBound();
        e.x = switch (e.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> screenX;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> this.width - e.width - screenX;
            case TOP_CENTER, BOTTOM_CENTER, MIDDLE_CENTER, CENTER -> screenX - (this.width - e.width) / 2;
        };
        e.y = switch (e.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> screenY;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT, CENTER ->
                    screenY - (canvasTopBound() + (canvasHeight - e.height) / 2);
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> canvasBottom - e.height - screenY;
        };
    }

    private int canvasTopBound() {
        return CANVAS_CONTENT_TOP;
    }

    private int canvasBottomBound() {
        return this.height;
    }

    private int canvasHeightBound() {
        return Math.max(1, canvasBottomBound() - canvasTopBound());
    }

    private static boolean hasSelection(int anchor, int cursor) {
        return TextSelectionUtils.hasSelection(anchor, cursor);
    }

    private static int selectionStart(int anchor, int cursor) {
        return TextSelectionUtils.selectionStart(anchor, cursor);
    }

    private static int selectionEnd(int anchor, int cursor) {
        return TextSelectionUtils.selectionEnd(anchor, cursor);
    }

    private static String selectedText(String text, int anchor, int cursor) {
        return TextSelectionUtils.selectedText(text, anchor, cursor);
    }

    private static int updateSelectionAnchor(int currentAnchor, int oldCursor, int newCursor, boolean shiftDown) {
        return TextSelectionUtils.updateSelectionAnchor(currentAnchor, oldCursor, newCursor, shiftDown);
    }

    private void beginModalSelectionDrag(ModalDragSelectionField field) {
        this.activeDragSelectionField = field == null ? ModalDragSelectionField.NONE : field;
        this.modalDragStartMouseX = Integer.MIN_VALUE;
        this.modalDragStartMouseY = Integer.MIN_VALUE;
        this.modalDragSelectionStarted = false;
    }

    private void updateModalDragSelection(int mouseX, int mouseY) {
        if (activeDragSelectionField != ModalDragSelectionField.KB_COMMANDS) {
            return;
        }
        if (!kbCommandsFocused || !this.leftMouseDown) {
            activeDragSelectionField = ModalDragSelectionField.NONE;
            modalDragStartMouseX = Integer.MIN_VALUE;
            modalDragStartMouseY = Integer.MIN_VALUE;
            modalDragSelectionStarted = false;
            return;
        }
        if (modalDragStartMouseX == Integer.MIN_VALUE || modalDragStartMouseY == Integer.MIN_VALUE) {
            modalDragStartMouseX = mouseX;
            modalDragStartMouseY = mouseY;
            return;
        }
        if (!modalDragSelectionStarted) {
            if (Math.abs(mouseX - modalDragStartMouseX) < 2 && Math.abs(mouseY - modalDragStartMouseY) < 2) {
                return;
            }
            modalDragSelectionStarted = true;
        }
        int boxX = this.width / 2 - (modalWidth() / 2);
        int boxY = this.height / 2 - (modalHeight() / 2);
        int cursor = cursorIndexFromPoint(kbCommandsText, mouseX - (boxX + 16), mouseY - (boxY + 38), 9);
        if (kbCommandsSelectionAnchor < 0) {
            kbCommandsSelectionAnchor = kbCommandsCursor;
        }
        kbCommandsCursor = cursor;
    }

    private void drawMultilineSelection(GuiGraphicsExtractor context, int textX, int textY, int maxY, String text, int anchor, int cursor, int lineHeight) {
        GuiTextEditingUtils.drawMultilineSelection(context, this.font, textX, textY, maxY, text, anchor, cursor, lineHeight);
    }

    private static boolean containsBox(double x, double y, int boxX, int boxY, int boxW, int boxH) {
        return GuiSystem.contains(x, y, boxX, boxY, boxW, boxH);
    }

    private static boolean containsBox(double x, double y, UiRect rect) {
        return GuiSystem.contains(x, y, rect);
    }

    private static String firstLine(String raw) {
        return StringUtils.firstLine(raw);
    }

    private static List<String> splitLinesRaw(String raw) {
        return StringUtils.splitLinesRaw(raw);
    }

    private static List<String> splitLines(String raw) {
        return splitLinesRaw(raw);
    }

    private int styledLineWidth(String raw) {
        int width = 0;
        for (MacroWorkbenchTextStyling.TextRun run : MacroWorkbenchTextStyling.parseColorRuns(raw, 0xFFFFFFFF)) {
            String shown = previewTextOptions != null && previewTextOptions.textUppercase
                    ? run.text().toUpperCase(Locale.ROOT) : run.text();
            width += this.font.width(shown);
        }
        return width;
    }

    private void drawStyledTextLine(GuiGraphicsExtractor context, String raw, int x, int y, int defaultColor, float scale) {
        List<MacroWorkbenchTextStyling.TextRun> runs = MacroWorkbenchTextStyling.parseColorRuns(raw, defaultColor);
        context.pose().pushMatrix();
        context.pose().scale(scale, scale);

        int logicalX = Math.round(x / scale);
        int logicalY = Math.round(y / scale);
        int cursor = logicalX;
        for (MacroWorkbenchTextStyling.TextRun run : runs) {
            if (run.text().isEmpty()) {
                continue;
            }
            MacroHudDataHandler.HudElement options = previewTextOptions;
            String shown = options != null && options.textUppercase ? run.text().toUpperCase(Locale.ROOT) : run.text();
            if (options != null && options.textOutline) {
                int outline = options.textOutlineColor;
                context.text(this.font, shown, cursor + 1, logicalY, outline, false);
                context.text(this.font, shown, cursor - 1, logicalY, outline, false);
                context.text(this.font, shown, cursor, logicalY + 1, outline, false);
                context.text(this.font, shown, cursor, logicalY - 1, outline, false);
            }
            context.text(this.font, shown, cursor, logicalY, run.color(), options == null || options.textShadow);
            cursor += this.font.width(shown);
        }

        context.pose().popMatrix();
    }

    private int cursorIndexFromPoint(String text, int localX, int localY, int lineHeight) {
        return GuiTextEditingUtils.cursorIndexFromPoint(this.font, text, localX, localY, lineHeight);
    }

    private static int canvasBackgroundColor(MacroHudDataHandler.HudElement element) {
        if (element == null) {
            return 0x00000000;
        }
        int alpha = Math.clamp(element.backgroundAlpha, 0, 255);
        int color = (alpha << 24) | (element.backgroundColor & 0x00FFFFFF);
        if (element.backgroundOpaque) {
            return 0xFF000000 | (color & 0x00FFFFFF);
        }
        return color;
    }

    private static void drawCanvasElementBorder(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element,
                                                int x1, int y1, int x2, int y2) {
        MacroHudDataHandler.BorderMode mode = element == null || element.borderMode == null
                ? MacroHudDataHandler.BorderMode.FULL
                : element.borderMode;
        int color = element == null ? 0xFFFFFFFF : element.borderColor;
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.TOP) {
            context.fill(x1, y1, x2, y1 + 1, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.BOTTOM) {
            context.fill(x1, y2 - 1, x2, y2, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.LEFT) {
            context.fill(x1, y1, x1 + 1, y2, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.RIGHT) {
            context.fill(x2 - 1, y1, x2, y2, color);
        }
    }

    Font workbenchTextRenderer() {
        return this.font;
    }

    void openWorkbenchTab(Tab next) {
        setTab(next);
    }

    String currentMacroSelectionId() {
        return this.selectedMacroId;
    }

    void updateKeyboardMacroSelection(String macroId, int keyCode) {
        this.selectedMacroId = macroId;
        this.selectedKey = keyCode;
        this.kbPanelOpen = true;
        syncKeyboardFields();
    }

    void onMacrosChanged() {
        rebuildBindingMaps();
        if (this.selectedMacroId != null && MacroDataHandler.getMacro(this.selectedMacroId) == null) {
            this.selectedMacroId = null;
        }
        syncKeyboardFields();
    }

    private List<String> buildMacroKeybindPreviewLines(MacroHudDataHandler.HudElement element) {
        List<String> lines = me.m0dii.modules.macros.hud.MacroKeybindLines.build(element, true);
        lines.replaceAll(this::expandForCanvas);
        return lines;
    }

    private Double resolveCanvasNumericToken(String token) {
        if (this.minecraft == null || token == null || token.isBlank()) {
            return null;
        }
        String expanded = MacroPlaceholders.expandForCanvas(this.minecraft, "{" + token + "}");
        return NumberText.parseFirstDouble(expanded);
    }

    private static int blendColor(int c1, int c2, float t) {
        return ColorUtils.blendColor(c1, c2, t);
    }

    private static void ensureVisibleBackground(MacroHudDataHandler.HudElement e) {
        MacroWorkbenchUiOps.ensureVisibleBackground(e);
    }

    /** Size the editor modals are designed for; smaller windows render them scaled down to this size. */
    private static final int MODAL_MIN_W = 440;
    private static final int MODAL_MIN_H = 316;

    /** Scale applied to the editor modals so they keep their designed layout on small windows. */
    private float modalSpaceScale() {
        if (!kbCommandsModalOpen) {
            return 1f;
        }
        float scale = Math.min((this.width - 16) / (float) MODAL_MIN_W, (this.height - 16) / (float) MODAL_MIN_H);
        return Math.clamp(scale, 0.5f, 1f);
    }

    /**
     * Runs {@code action} with this screen's width/height set to the scaled "modal space", so the modal layout
     * code (which reads width/height) computes the same geometry used for rendering and hit-testing.
     */
    private <T> T inModalSpace(java.util.function.Supplier<T> action) {
        float scale = modalSpaceScale();
        if (scale >= 1f) {
            return action.get();
        }
        int realWidth = this.width;
        int realHeight = this.height;
        this.width = Math.round(realWidth / scale);
        this.height = Math.round(realHeight / scale);
        try {
            return action.get();
        } finally {
            this.width = realWidth;
            this.height = realHeight;
        }
    }

    private void renderModals(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (this.commandBuilder != null) {
            context.nextStratum();
            this.commandBuilder.render(context, this.width, this.height, mouseX, mouseY);
        }
        if (kbCommandsModalOpen) {
            renderKeyboardCommandsModal(context, mouseX, mouseY);
            updateModalDragSelection(mouseX, mouseY);
        }
    }

    private float modalScale() {
        int maxWidth = Math.max(1, this.width - 24);
        int maxHeight = Math.max(1, this.height - 24);
        float widthScale = maxWidth / (float) MODAL_W;
        float heightScale = maxHeight / (float) MODAL_H;
        return Math.clamp(Math.min(1.0f, Math.min(widthScale, heightScale)), 0.65f, 1.0f);
    }

    private int modalWidth() {
        int maxWidth = Math.max(1, this.width - 24);
        int minWidth = Math.min(420, maxWidth);
        return Math.clamp(Math.round(MODAL_W * modalScale()), minWidth, maxWidth);
    }

    private int modalHeight() {
        int maxHeight = Math.max(1, this.height - 24);
        int minHeight = Math.min(300, maxHeight);
        return Math.clamp(Math.round(MODAL_H * modalScale()), minHeight, maxHeight);
    }

    private void drawModalButton(GuiGraphicsExtractor context, int x, int y, int w, int h, String label, boolean hovered) {
        GuiSystem.drawButton(context, this.font, x, y, w, h, label, hovered, true);
    }

    private void drawModalButton(GuiGraphicsExtractor context, int x, int y, int w, int h, String label, int mouseX, int mouseY) {
        drawModalButton(context, x, y, w, h, label, containsBox(mouseX, mouseY, x, y, w, h));
    }

    private static int lineStart(String text, int index) {
        return StringUtils.lineStart(text, index);
    }

    private static int lineEnd(String text, int index) {
        return StringUtils.lineEnd(text, index);
    }

    private static int moveCursorVertical(String text, int index, int dir) {
        return StringUtils.moveCursorVertical(text, index, dir);
    }

    @Override
    public void onClose() {
        closeInspector();
        persistGridPrefs();
        // Macros already save themselves when another tab is opened, so closing saves them too.
        if (this.tab == Tab.KEYBOARD) {
            saveKeyboardMacro();
        }
        if (this.tab == Tab.MACROS && this.macrosTabController != null) {
            this.macrosTabController.commitAll();
        }
        canvasDirtyCheckedAt = 0;
        if (this.minecraft != null && (this.tab == Tab.CANVAS ? hasUnsavedCanvasChanges() : canvasLeftUnsaved)) {
            this.minecraft.gui.setScreen(new me.m0dii.gui.UnsavedChangesScreen(this, () -> {
                saveAll();
                leave();
            }, this::leave));
            return;
        }
        leave();
    }

    private void leave() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

