package me.m0dii.modules.macros.gui;

import me.m0dii.gui.theme.Notices;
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
    private static boolean GRID_ENABLED_PREF = false;
    /** Whether the left sidebar is folded down to its icon rail; kept while the game runs. */
    static boolean SIDEBAR_COLLAPSED_PREF = false;
    private static int GRID_ROWS_PREF = 12;
    private static int GRID_COLS_PREF = 16;
    private static boolean CENTER_LINES_ENABLED_PREF = false;
    final MacroWorkbenchCanvasEditing editing = new MacroWorkbenchCanvasEditing(this);
    final MacroWorkbenchCanvasProxies proxies = new MacroWorkbenchCanvasProxies(this);
    final MacroWorkbenchCanvasRenderer canvasRenderer = new MacroWorkbenchCanvasRenderer(this);
    final MacroWorkbenchKeyboardTab keyboardPane = new MacroWorkbenchKeyboardTab(this);
    private final Screen parent;
    private Tab tab;
    CanvasMode canvasMode = CanvasMode.CUSTOM;
    VanillaPreviewMode vanillaPreviewMode = VanillaPreviewMode.VIRTUAL;

    MacroHudDataHandler.HudConfig working;
    MacroHudDataHandler.HudElement selected;
    boolean dragging = false;
    boolean resizing = false;
    final LinkedHashSet<String> selectedElementIds = new LinkedHashSet<>();
    final List<MacroHudDataHandler.HudElement> vanillaCanvasElements = new ArrayList<>();
    final EnumMap<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> vanillaCanvasConfigs =
            new EnumMap<>(HudTweaksSettings.ElementType.class);
    EditBox quickField;
    EditBox macroField;
    EditBox actionField;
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
    EditBox presetNameField;

    private final List<AbstractWidget> topBarWidgets = new ArrayList<>();
    private final List<AbstractWidget> navWidgets = new ArrayList<>();
    private Button headerSaveButton;
    private Button canvasAddButton;
    private Button headerDoneButton;
    private Button canvasMenuButton;
    private boolean canvasNavOpen = false;
    /** Left button state; MouseHandler#isLeftPressed only updates while no screen is open (26.x). */
    boolean leftMouseDown = false;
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

    record GameBindHit(int x, int y, int w, int h, me.m0dii.utils.KeybindCommands.Bind bind) {
    }

    private KeybindActionPicker bindPicker;
    Button kbBindButton;
    EditBox kbSearchField;
    record LegendHit(int x, int y, int w, int h, String filter) {
    }

    private static final int[] CATEGORY_PALETTE = {0xFF4C7BD9, 0xFFE0912F, 0xFFA371F7, 0xFF2EA8A0, 0xFFD9667A, 0xFFC7B23A,
            0xFF7AB648, 0xFF8A94A6};

    static int categoryColor(String label) {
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

    static String categoryLabelOf(me.m0dii.utils.KeybindCommands.Bind bind) {
        return bind.mapping().getCategory().label().getString();
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
    int selectedKey = -1;
    /** The key editor floats over the keyboard, only while a key is open. */
    boolean kbPanelOpen = false;
    final List<AbstractWidget> kbPanelWidgets = new ArrayList<>();
    Button kbCloseButton;

    String selectedMacroId;
    boolean showGameKeybinds = false;

    EditBox kbNameField;
    EditBox kbCommandsField;
    EditBox kbDelayField;
    Button keyboardGameToggleButton;
    private Button kbSaveButton;
    private Button kbDeleteMacroButton;
    private Button kbEditCommandsButton;
    private Button kbNewButton;
    private Button kbOpenManagerButton;

    /** The settings panel of the selected canvas element; {@code null} while closed. */
    private InspectorPanel inspector;
    private boolean chromeVisibleBeforeInspector = true;
    ModalDragSelectionField activeDragSelectionField = ModalDragSelectionField.NONE;
    int modalDragStartMouseX = Integer.MIN_VALUE;
    int modalDragStartMouseY = Integer.MIN_VALUE;
    boolean modalDragSelectionStarted = false;
    int snapGuideX = Integer.MIN_VALUE;
    int snapGuideY = Integer.MIN_VALUE;

    private int placeholderScroll = 0;
    private String placeholderSearchQuery = "";
    private List<String> filteredPlaceholderDocs = List.of();
    private EditBox placeholderSearchField;
    private Button placeholderSearchButton;
    boolean gridEnabled = GRID_ENABLED_PREF;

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
    int gridRows = GRID_ROWS_PREF;
    int gridCols = GRID_COLS_PREF;
    private boolean centerLinesEnabled = CENTER_LINES_ENABLED_PREF;
    private int gridOverlayTicks = 0;
    private boolean canvasChromeVisible = true;

    boolean kbCommandsModalOpen = false;
    CommandBuilder commandBuilder;
    boolean kbCommandsFocused = false;
    String kbCommandsText = "";
    int kbCommandsCursor = 0;
    int kbCommandsSelectionAnchor = -1;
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
        proxies.syncExternalCanvasElementsFromSources();
        proxies.syncVanillaCanvasElementsFromSettings();

        keyboardPane.rebuildBindingMaps();
        keyboardPane.rebuildKeyboardGrid();

        int headerButtonW = 56;
        int doneX = this.width - Theme.GAP_L - headerButtonW;
        int saveX = doneX - Theme.GAP_S - headerButtonW;
        int headerButtonY = (HEADER_H - Theme.CONTROL_H) / 2;
        Button saveButton = Button.builder(Component.literal("Save"), b -> {
            saveAll();
            Notices.show("Saved");
        })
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
            if (!proxies.isVanillaCanvasMode()) {
                addElementModalOpen = true;
            }
        }).bounds(canvasControlSlots.get(1).x(), canvasControlSlots.get(1).y(), canvasControlSlots.get(1).width(), canvasControlSlots.get(1).height()).build());
        this.canvasAddButton = addElement;

        this.deleteButton = Button.builder(Component.literal("Delete"), b -> {
            if (proxies.isVanillaCanvasMode()) {
                if (selected != null && proxies.isVanillaHudProxy(selected)) {
                    proxies.resetVanillaProxy(selected);
                } else {
                    proxies.resetAllVanillaProxies();
                }
                syncCanvasFields();
                return;
            }
            if (!proxies.isVanillaCanvasMode() && selected != null) {
                Set<String> ids = selectedElementIds.isEmpty() ? Set.of(selected.id) : new HashSet<>(selectedElementIds);
                proxies.removeCanvasElements(ids);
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
            proxies.syncExternalCanvasElementsFromSources();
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
            if (proxies.isVanillaCanvasMode()) {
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
            if (proxies.isVanillaCanvasMode()) {
                if (selected != null && proxies.isVanillaHudProxy(selected)) {
                    proxies.toggleVanillaProxyDisplay(selected);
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
                    if (!proxies.isVanillaCanvasMode()) {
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

        KbLayout kb = keyboardPane.keyboardLayout();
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

        this.bindPicker = new KeybindActionPicker(this, keyboardPane::rebuildBindingMaps);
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

        Button kbEditCommands = Button.builder(Component.literal("Build..."), b -> keyboardPane.openKeyboardCommandsModal())
                .bounds(kb.edit().x(), kb.edit().y(), kb.edit().width(), kb.edit().height()).build();
        Button kbSave = ThemedWidgets.primary(Button.builder(Component.literal("Save"), b -> {
            keyboardPane.saveKeyboardMacro();
            Notices.show("Key saved");
        })
                .bounds(kb.save().x(), kb.save().y(), kb.save().width(), kb.save().height()).build());
        Button kbNew = Button.builder(Component.literal("+ New"), b -> keyboardPane.createKeyboardMacro())
                .bounds(kb.add().x(), kb.add().y(), kb.add().width(), kb.add().height()).build();
        Button kbDelete = ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> keyboardPane.deleteKeyboardMacro())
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
        keyboardPane.syncKeyboardFields();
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
            proxies.persistVanillaCanvasElements();
        }
        if (this.tab == Tab.KEYBOARD && next != Tab.KEYBOARD) {
            keyboardPane.saveKeyboardMacro();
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
            if (proxies.isVanillaCanvasMode()) {
                proxies.syncVanillaCanvasElementsFromSettings();
            }
            refreshCanvasChromeVisibility();
            syncCanvasFields();
        } else if (keyboard) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            keyboardPane.rebuildBindingMaps();
            keyboardPane.rebuildKeyboardGrid();
            keyboardPane.syncKeyboardFields();
        } else if (macros) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.macrosTabController != null) {
                this.macrosTabController.reloadFromStore(this.selectedMacroId);
            }
        } else if (automation) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.automationTabController != null) {
                this.automationTabController.reloadFromEngine(null);
            }
        } else if (placeholders) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            syncPlaceholderSearchButton();
        } else if (next == Tab.ENTITY_RADAR) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            entityRadarScroll = 0;
        } else if (next == Tab.COMMAND_HISTORY) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            refreshHistoryLists();
        } else if (next == Tab.MESSAGE_HISTORY) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            refreshHistoryLists();
        } else if (next == Tab.CONFIGURATION) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            syncConfigurationControls();
        } else if (next == Tab.SCRIPTS) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.scriptsTabController != null) {
                this.scriptsTabController.reload();
            }
        } else if (next == Tab.XRAY) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.xrayTabController != null) {
                this.xrayTabController.refresh();
            }
        } else if (next == Tab.AUTOPILOT) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.autopilotTabController != null) {
                this.autopilotTabController.refresh();
            }
        } else if (next == Tab.PROFILER) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.profilerTabController != null) {
                this.profilerTabController.refresh();
            }
        } else if (next == Tab.REGISTRIES) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.registryTabController != null) {
                this.registryTabController.refresh();
            }
        } else if (next == Tab.PACKETS) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
        } else if (next == Tab.WAYPOINTS) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.waypointsTabController != null) {
                this.waypointsTabController.refresh();
            }
        } else if (next == Tab.SCHEMATICS) {
            applyQuickEdit();
            closeInspector();
            keyboardPane.closeKeyboardCommandsModal();
            dragging = false;
            if (this.schematicsTabController != null) {
                this.schematicsTabController.reload();
            }
        }
        // The canvas keeps the real GUI scale, the other pages need room: follow the page.
        me.m0dii.gui.theme.MinGuiSize.refresh();
    }

    void refreshTabWidgetVisibility() {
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
        setWidgetState(kbPanelWidgets, keyboardTab && keyboardPane.keyboardPanelVisible());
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
            keyboardPane.renderKeyboardTab(context, mouseX, mouseY);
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
            ThemeDraw.rise(context, this, "add element", () -> renderAddElementModal(context, mouseX, mouseY));
        }
    }

    // ---- element settings panel -----------------------------------------------------------------------------------

    private void openAdvancedModal() {
        if (selected == null || proxies.isVanillaHudProxy(selected)) {
            return;
        }
        applyQuickEdit();
        if (inspector == null) {
            chromeVisibleBeforeInspector = canvasChromeVisible;
            inspector = new InspectorPanel(new InspectorHost(), this::closeInspector, this::deleteInspected);
        }
        inspector.open(selected, editing.resolveElementX(selected) + selected.width / 2, this.width);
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
            proxies.removeCanvasElements(Set.of(target.id));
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
        if (this.tab != Tab.CANVAS || selected == null || proxies.isVanillaCanvasMode() || proxies.isVanillaHudProxy(selected)) {
            closeInspector();
        } else if (inspector.element() != selected) {
            inspector.retarget(selected);
        }
    }

    final class InspectorHost implements ElementInspectorModel.Host {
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
            int screenX = editing.resolveElementX(element);
            int screenY = editing.resolveElementY(element);
            element.anchor = anchor;
            editing.setElementScreenPosition(element, screenX, screenY);
            proxies.clampElementToCanvas(element);
        }

        @Override
        public void keepOnScreen(MacroHudDataHandler.HudElement element) {
            proxies.clampElementToCanvas(element);
        }

        @Override
        public List<MacroHudDataHandler.HudElement> groupsFor(MacroHudDataHandler.HudElement element) {
            List<MacroHudDataHandler.HudElement> groups = new ArrayList<>();
            for (MacroHudDataHandler.HudElement candidate : proxies.activeCanvasElements()) {
                if (candidate != null && candidate != element
                        && candidate.type == MacroHudDataHandler.ElementType.GROUP_BOX
                        && !editing.hasAncestorIn(candidate, Set.of(element.id))) {
                    groups.add(candidate);
                }
            }
            return groups;
        }

        @Override
        public void setParent(MacroHudDataHandler.HudElement element, String parentId) {
            int screenX = editing.resolveElementX(element);
            int screenY = editing.resolveElementY(element);
            element.parentId = parentId == null ? "" : parentId;
            if (!element.parentId.isEmpty()) {
                element.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
            }
            editing.setElementScreenPosition(element, screenX, screenY);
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
            return proxies.getExternalProxyRenderState(element) == ExternalProxyRenderState.ACTIVE;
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
        editing.updateDragging(mouseX, mouseY);

        if (gridEnabled || gridOverlayTicks > 0) {
            canvasRenderer.drawGridOverlay(context);
            if (gridOverlayTicks > 0) {
                gridOverlayTicks--;
            }
        }
        if (centerLinesEnabled) {
            canvasRenderer.drawCenterLinesOverlay(context);
        }

        for (MacroHudDataHandler.HudElement element : HudElementUtils.sortedByLayer(proxies.activeCanvasElements())) {
            if (element.visible) {
                canvasRenderer.drawCanvasElement(context, element);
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
        if (selected == null && !proxies.isVanillaCanvasMode()) {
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
                summary = proxies.isVanillaHudProxy(selected)
                        ? proxies.vanillaSelectionSummary(selected)
                        : selected.type + "  \u00b7  " + selected.x + ", " + selected.y + "  \u00b7  " + selected.width + " \u00d7 " + selected.height;
            } else if (proxies.isVanillaCanvasMode()) {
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
            Notices.copy(items.get(scroll + row));
        }
        return true;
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
            return keyboardPane.onKeyboardCommandsModalClick(click);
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
            boolean hit = editing.onCanvasClick(click.x(), click.y());
            if (hit && doubled && selected != null && !proxies.isVanillaCanvasMode()) {
                openAdvancedModal();
                return true;
            }
            return hit;
        }
        if (this.tab == Tab.KEYBOARD) {
            return keyboardPane.onKeyboardClick(click.x(), click.y());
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
                int sx = editing.resolveElementX(selected);
                int sy = editing.resolveElementY(selected);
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
                keyboardPane.insertAtKeyboardCommandsCursor(new String(Character.toChars(codepoint)));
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
                && selected != null && !proxies.isVanillaCanvasMode()) {
            Set<String> ids = selectedElementIds.isEmpty() ? Set.of(selected.id) : new HashSet<>(selectedElementIds);
            proxies.removeCanvasElements(ids);
            selectedElementIds.clear();
            this.selected = null;
            syncCanvasFields();
            return true;
        }

        if (this.tab == Tab.CANVAS && !kbCommandsModalOpen && !editing.isAnyCanvasTextFieldFocused() && isCtrlDown()) {
            if (keyCode == InputConstants.KEY_Z) {
                editing.undoLastMove();
                return true;
            }
            if (proxies.isVanillaCanvasMode()) {
                return false;
            }
            if (keyCode == InputConstants.KEY_C) {
                if (isShiftDown()) {
                    editing.copySelectedDimensions();
                } else {
                    editing.copySelectedElements();
                }
                return true;
            }
            if (keyCode == InputConstants.KEY_V) {
                if (isShiftDown()) {
                    editing.pasteDimensionsToSelection();
                } else {
                    editing.pasteElementsFromClipboard();
                }
                return true;
            }
        }

        if (kbCommandsModalOpen) {
            if (kbCommandsFocused) {
                keyboardPane.handleKeyboardCommandsKey(keyCode);
            } else if (keyCode == InputConstants.KEY_ESCAPE) {
                keyboardPane.closeKeyboardCommandsModal();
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

    /** The element being drawn; its text options (shadow, outline, capitals) apply in the preview. */
    MacroHudDataHandler.HudElement previewTextOptions;

    void syncCanvasFields() {
        if (quickField == null || macroField == null || actionField == null) {
            return;
        }
        if (deleteButton != null) {
            deleteButton.active = proxies.isVanillaCanvasMode()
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

        if (proxies.isVanillaHudProxy(selected)) {
            quickField.setEditable(false);
            quickField.setValue(proxies.vanillaQuickFieldText(selected));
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

        if (proxies.isExternalCanvasProxy(selected)) {
            ExternalProxyRenderState externalState = proxies.getExternalProxyRenderState(selected);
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
        if (proxies.isExternalCanvasProxy(selected) || proxies.isVanillaHudProxy(selected)) {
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
            if (proxies.isVanillaCanvasMode()) {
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
                editButton.active = !proxies.isVanillaCanvasMode();
            }
            backgroundToggle.setMessage(Component.literal("BG: OFF"));
            borderToggle.setMessage(Component.literal("Border: OFF"));
            return;
        }

        if (proxies.isVanillaHudProxy(selected)) {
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
        if (proxies.isVanillaCanvasMode()) {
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
                    proxies.isVanillaCanvasMode() ? "Vanilla HUD" : "Custom HUD"
            ));
        }
        if (this.deleteButton != null) {
            this.deleteButton.setMessage(Component.literal(
                    proxies.isVanillaCanvasMode()
                            ? (selected != null && proxies.isVanillaHudProxy(selected) ? "Reset Selected" : "Reset All")
                            : "Delete"
            ));
        }
    }

    private void cyclePreset(boolean forward) {
        if (proxies.isVanillaCanvasMode()) {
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
        proxies.syncExternalCanvasElementsFromSources();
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
        if (proxies.isVanillaCanvasMode()) {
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
        proxies.syncExternalCanvasElementsFromSources();
        this.selected = null;
        syncCanvasFields();
        syncPresetControls();
    }

    private void renamePresetFromField() {
        if (proxies.isVanillaCanvasMode()) {
            return;
        }
        String target = StringUtils.safe(presetNameField == null ? null : presetNameField.getValue());
        if (target.isBlank()) {
            return;
        }
        String current = MacroHudDataHandler.getActivePresetId();
        MacroHudDataHandler.renamePreset(current, target);
        this.working = MacroHudDataHandler.getConfigCopy();
        proxies.syncExternalCanvasElementsFromSources();
        this.selected = null;
        syncCanvasFields();
        syncPresetControls();
    }

    private void toggleCanvasMode() {
        applyQuickEdit();
        if (proxies.isVanillaCanvasMode()) {
            proxies.persistVanillaCanvasElements();
            this.canvasMode = CanvasMode.CUSTOM;
        } else {
            this.canvasMode = CanvasMode.VANILLA;
            proxies.syncVanillaCanvasElementsFromSettings();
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
        if (!proxies.isVanillaCanvasMode()) {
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
                    proxies.addExternalElement(picked.external());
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
        editing.setElementScreenPosition(e, centerX, centerY);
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
        proxies.clampElementToCanvas(e);
        syncCanvasFields();
    }

    int nextAvailableZIndex() {
        return this.working.elements.stream()
                .filter(Objects::nonNull)
                .mapToInt(element -> element.zIndex)
                .max()
                .orElse(-1) + 1;
    }

    private static final int KEY_MACRO_BG = 0xFF1B3326;
    private static final int KEY_GAME_BG = 0xFF1A2742;
    private static final int KEY_GAME_BORDER = 0xFF4C7BD9;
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
                if (!proxies.isExternalCanvasProxy(element)) {
                    current.add(element);
                    continue;
                }
                // Unified elements (secondary chat, inspector, ...): compare what a save would write with what is stored.
                HudCanvasDataHandler.HudCanvasElement stored = proxies.getMutableExternalCanvasElement(element);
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
        proxies.persistVanillaCanvasElements();
        if (this.tab == Tab.KEYBOARD) {
            keyboardPane.saveKeyboardMacro();
        }
        if (this.tab == Tab.MACROS && this.macrosTabController != null) {
            this.macrosTabController.commitAll();
        }
        if (this.tab == Tab.AUTOMATION && this.automationTabController != null) {
            this.automationTabController.commitAll();
        }

        proxies.persistExternalCanvasElements();

        MacroHudDataHandler.HudConfig next = MacroHudDataHandler.getConfigCopy();
        next.enabled = this.working.enabled;
        next.activePresetId = StringUtils.safe(this.working.activePresetId).isBlank() ? MacroHudDataHandler.getActivePresetId() : StringUtils.safe(this.working.activePresetId);
        if (next.presetElements == null) {
            next.presetElements = new LinkedHashMap<>();
        }

        List<MacroHudDataHandler.HudElement> filtered = new ArrayList<>();
        for (MacroHudDataHandler.HudElement element : this.working.elements) {
            if (!proxies.isExternalCanvasProxy(element)) {
                filtered.add(element);
            }
        }
        next.presetElements.put(next.activePresetId, new ArrayList<>(filtered));
        next.elements = new ArrayList<>(filtered);
        MacroHudDataHandler.setConfig(next);
        this.working = MacroHudDataHandler.getConfigCopy();
        proxies.syncExternalCanvasElementsFromSources();
        proxies.syncVanillaCanvasElementsFromSettings();
        syncCanvasFields();
        syncPresetControls();
        canvasDirty = false;
        canvasLeftUnsaved = false;
    }

    boolean isShiftDown() {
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

    boolean isCtrlDown() {
        if (this.minecraft == null) {
            return false;
        }
        var window = this.minecraft.getWindow();
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    int canvasTopBound() {
        return CANVAS_CONTENT_TOP;
    }

    int canvasBottomBound() {
        return this.height;
    }

    int canvasHeightBound() {
        return Math.max(1, canvasBottomBound() - canvasTopBound());
    }

    static boolean hasSelection(int anchor, int cursor) {
        return TextSelectionUtils.hasSelection(anchor, cursor);
    }

    static int selectionStart(int anchor, int cursor) {
        return TextSelectionUtils.selectionStart(anchor, cursor);
    }

    static int selectionEnd(int anchor, int cursor) {
        return TextSelectionUtils.selectionEnd(anchor, cursor);
    }

    static String selectedText(String text, int anchor, int cursor) {
        return TextSelectionUtils.selectedText(text, anchor, cursor);
    }

    static int updateSelectionAnchor(int currentAnchor, int oldCursor, int newCursor, boolean shiftDown) {
        return TextSelectionUtils.updateSelectionAnchor(currentAnchor, oldCursor, newCursor, shiftDown);
    }

    void beginModalSelectionDrag(ModalDragSelectionField field) {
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

    void drawMultilineSelection(GuiGraphicsExtractor context, int textX, int textY, int maxY, String text, int anchor, int cursor, int lineHeight) {
        GuiTextEditingUtils.drawMultilineSelection(context, this.font, textX, textY, maxY, text, anchor, cursor, lineHeight);
    }

    static boolean containsBox(double x, double y, int boxX, int boxY, int boxW, int boxH) {
        return GuiSystem.contains(x, y, boxX, boxY, boxW, boxH);
    }

    private static boolean containsBox(double x, double y, UiRect rect) {
        return GuiSystem.contains(x, y, rect);
    }

    private static String firstLine(String raw) {
        return StringUtils.firstLine(raw);
    }

    static List<String> splitLinesRaw(String raw) {
        return StringUtils.splitLinesRaw(raw);
    }

    static List<String> splitLines(String raw) {
        return splitLinesRaw(raw);
    }

    int styledLineWidth(String raw) {
        int width = 0;
        for (MacroWorkbenchTextStyling.TextRun run : MacroWorkbenchTextStyling.parseColorRuns(raw, 0xFFFFFFFF)) {
            String shown = previewTextOptions != null && previewTextOptions.textUppercase
                    ? run.text().toUpperCase(Locale.ROOT) : run.text();
            width += this.font.width(shown);
        }
        return width;
    }

    void drawStyledTextLine(GuiGraphicsExtractor context, String raw, int x, int y, int defaultColor, float scale) {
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

    int cursorIndexFromPoint(String text, int localX, int localY, int lineHeight) {
        return GuiTextEditingUtils.cursorIndexFromPoint(this.font, text, localX, localY, lineHeight);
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
        keyboardPane.syncKeyboardFields();
    }

    void onMacrosChanged() {
        keyboardPane.rebuildBindingMaps();
        if (this.selectedMacroId != null && MacroDataHandler.getMacro(this.selectedMacroId) == null) {
            this.selectedMacroId = null;
        }
        keyboardPane.syncKeyboardFields();
    }

    List<String> buildMacroKeybindPreviewLines(MacroHudDataHandler.HudElement element) {
        List<String> lines = me.m0dii.modules.macros.hud.MacroKeybindLines.build(element, true);
        lines.replaceAll(editing::expandForCanvas);
        return lines;
    }

    Double resolveCanvasNumericToken(String token) {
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
            ThemeDraw.rise(context, this.commandBuilder, "popup",
                    () -> this.commandBuilder.render(context, this.width, this.height, mouseX, mouseY));
        }
        if (kbCommandsModalOpen) {
            ThemeDraw.rise(context, this, "key commands",
                    () -> keyboardPane.renderKeyboardCommandsModal(context, mouseX, mouseY));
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

    int modalWidth() {
        int maxWidth = Math.max(1, this.width - 24);
        int minWidth = Math.min(420, maxWidth);
        return Math.clamp(Math.round(MODAL_W * modalScale()), minWidth, maxWidth);
    }

    int modalHeight() {
        int maxHeight = Math.max(1, this.height - 24);
        int minHeight = Math.min(300, maxHeight);
        return Math.clamp(Math.round(MODAL_H * modalScale()), minHeight, maxHeight);
    }

    void drawModalButton(GuiGraphicsExtractor context, int x, int y, int w, int h, String label, boolean hovered) {
        GuiSystem.drawButton(context, this.font, x, y, w, h, label, hovered, true);
    }

    private void drawModalButton(GuiGraphicsExtractor context, int x, int y, int w, int h, String label, int mouseX, int mouseY) {
        drawModalButton(context, x, y, w, h, label, containsBox(mouseX, mouseY, x, y, w, h));
    }

    static int lineStart(String text, int index) {
        return StringUtils.lineStart(text, index);
    }

    static int lineEnd(String text, int index) {
        return StringUtils.lineEnd(text, index);
    }

    static int moveCursorVertical(String text, int index, int dir) {
        return StringUtils.moveCursorVertical(text, index, dir);
    }

    @Override
    public void onClose() {
        closeInspector();
        persistGridPrefs();
        // Macros already save themselves when another tab is opened, so closing saves them too.
        if (this.tab == Tab.KEYBOARD) {
            keyboardPane.saveKeyboardMacro();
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

