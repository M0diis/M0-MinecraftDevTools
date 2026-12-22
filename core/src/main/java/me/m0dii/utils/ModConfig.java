package me.m0dii.utils;

import me.m0dii.platform.Platform;
import me.m0dii.modules.bridging.BridgingAdjacency;
import me.m0dii.modules.bridging.BridgingAxisMode;
import me.m0dii.modules.bridging.BridgingAxisModeOverride;
import me.m0dii.modules.bridging.BridgingPerspectiveLock;
import me.m0dii.modules.mousetweaks.MouseTweaksScrollItemScaling;
import me.m0dii.modules.mousetweaks.MouseTweaksWheelScrollDirection;
import me.m0dii.modules.mousetweaks.MouseTweaksWheelSearchOrder;

import java.nio.file.Path;

@SuppressWarnings({"CanBeFinal", "java:S1444"})
public final class ModConfig {
    private static final String FILE_NAME = "m0-dev-tools.json";

    private ModConfig() {
    }

    /** Reads the settings file, creating it when missing. Settings it lacks keep their current value. */
    public static void load() {
        ConfigFile.load(ModConfig.class, file());
    }

    public static void save() {
        ConfigFile.save(ModConfig.class, file());
    }

    public static void updateAndSave(Runnable change) {
        if (change == null) {
            return;
        }
        change.run();
        save();
    }

    private static Path file() {
        return Platform.configDir().resolve(FILE_NAME);
    }

    @Setting(name = "Accent Colour", min = 0, max = 5, step = 1)
    public static int accentColour = 0;

    @Setting(name = "UI Animations")
    public static boolean uiAnimations = true;

    @Setting(name = "Client Layout Enabled")
    public static boolean viewportEnabled = false;

    @Setting(name = "Client Layout Dock Collapsed")
    public static boolean dockCollapsed = false;

    @Setting(name = "Dock Page Modules Side (0 off, 1 right, 2 left)", min = 0, max = 2, step = 1)
    public static int dockSideModules = 1;

    @Setting(name = "Dock Page Nearby Side (0 off, 1 right, 2 left)", min = 0, max = 2, step = 1)
    public static int dockSideNearby = 1;

    @Setting(name = "Dock Page Commands Side (0 off, 1 right, 2 left)", min = 0, max = 2, step = 1)
    public static int dockSideCommands = 1;

    @Setting(name = "Dock Page Messages Side (0 off, 1 right, 2 left)", min = 0, max = 2, step = 1)
    public static int dockSideMessages = 1;

    @Setting(name = "Dock Page Waypoints Side (0 off, 1 right, 2 left)", min = 0, max = 2, step = 1)
    public static int dockSideWaypoints = 1;

    @Setting(name = "Dock Page Layout Side (1 right, 2 left)", min = 1, max = 2, step = 1)
    public static int dockSideLayout = 1;

    @Setting(name = "Client Layout Chat In Bottom Margin")
    public static boolean viewportChatDock = true;

    @Setting(name = "Client Layout Left Dock Collapsed")
    public static boolean dockCollapsedLeft = false;

    @Setting(name = "Dock Font Size %", min = 75, max = 200, step = 25)
    public static int dockFontPercent = 100;

    @Setting(name = "Viewport Margin Left", min = 0, max = 400, step = 10)
    public static int viewportMarginLeft = 0;

    @Setting(name = "Viewport Margin Top", min = 0, max = 200, step = 10)
    public static int viewportMarginTop = 0;

    @Setting(name = "Viewport Margin Right", min = 0, max = 400, step = 10)
    public static int viewportMarginRight = 160;

    @Setting(name = "Viewport Margin Bottom", min = 0, max = 200, step = 10)
    public static int viewportMarginBottom = 0;

    @Setting(name = "Fullbright Gamma", min = 0, max = 100, step = 5)
    public static double fullbrightGamma = 100;

    @Setting(name = "Command History Limit", min = 10, max = 10000, step = 50)
    public static int commandHistoryLimit = 500;

    @Setting(name = "Message Box History Limit", min = 10, max = 50000, step = 100)
    public static int messageBoxHistoryLimit = 500;

    @Setting(name = "Message History Limit", min = 10, max = 1000, step = 50)
    public static int messageHistoryLimit = 500;

    @Setting(name = "Dynamic FPS Enabled")
    public static boolean dynamicFpsEnabled = true;

    @Setting(name = "Dynamic FPS Unfocused Cap", min = 5, max = 260, step = 5)
    public static int dynamicFpsUnfocusedFps = 30;

    @Setting(name = "Tweaks Module Enabled")
    public static boolean tweaksModuleEnabled = true;

    @Setting(name = "Hide Own Effect Particles")
    public static boolean tweaksHideOwnEffectParticles = false;

    @Setting(name = "Hide Offhand Item")
    public static boolean tweaksHideOffhandItem = false;

    @Setting(name = "Disable Block Breaking Particles")
    public static boolean tweaksDisableBlockBreakingParticles = false;

    @Setting(name = "Disable Entity Rendering")
    public static boolean tweaksDisableEntityRendering = false;

    @Setting(name = "Disable Nether Fog")
    public static boolean tweaksDisableNetherFog = false;

    @Setting(name = "Disable Rain Effects")
    public static boolean tweaksDisableRainEffects = false;

    @Setting(name = "Disable Sounds")
    public static boolean tweaksDisableSounds = false;

    @Setting(name = "Disable Wall Unsprint")
    public static boolean tweaksDisableWallUnsprint = false;

    @Setting(name = "Fast Block Placement")
    public static boolean tweaksFastBlockPlacement = false;

    @Setting(name = "Fast Block Placement Enabled")
    public static boolean fastBlockPlacementEnabled = false;

    @Setting(name = "Angel Block")
    public static boolean tweaksAngelBlock = false;

    @Setting(name = "Permanent Sneak")
    public static boolean tweaksPermanentSneak = false;

    @Setting(name = "Permanent Sprint")
    public static boolean tweaksPermanentSprint = false;

    @Setting(name = "Disable Hurt Camera")
    public static boolean tweaksDisableHurtCamera = false;

    @Setting(name = "Disable View Bobbing")
    public static boolean tweaksDisableViewBobbing = false;

    @Setting(name = "Disable Render Distance Fog")
    public static boolean tweaksDisableRenderDistanceFog = false;

    @Setting(name = "Bridging Tweaks Module Enabled")
    public static boolean bridgingTweaksEnabled = true;

    @Setting(name = "Minimum Bridge Distance (%)", min = 0, max = 100)
    public static float bridgingMinBridgeDistance = 20.0f;

    @Setting(name = "Only Bridge When Crouched")
    public static boolean bridgingOnlyWhenCrouched = false;

    @Setting(name = "Supported Bridge Axes")
    public static BridgingAxisMode bridgingSupportedAxes = BridgingAxisMode.BOTH;

    @Setting(name = "Supported Bridge Axes When Crouched")
    public static BridgingAxisModeOverride bridgingSupportedAxesWhenCrouched = BridgingAxisModeOverride.FALLBACK;

    @Setting(name = "Delay Post Bridging", min = 0, max = 20)
    public static int bridgingDelayPostBridging = 4;

    @Setting(name = "Show Crosshair Indicator")
    public static boolean bridgingShowCrosshair = true;

    @Setting(name = "Show Bridging Outline")
    public static boolean bridgingShowOutline = false;

    @Setting(name = "Show Outline When Not Bridging")
    public static boolean bridgingShowOutlineWhenNotBridging = false;
    public static boolean bridgingShowPlacementPreview = false;

    @Setting(name = "Non-Bridge Outline Respects Crouch Rules")
    public static boolean bridgingNonBridgeRespectsCrouchRules = true;

    @Setting(name = "Outline Color (ARGB)")
    public static int bridgingOutlineColor = 0x66000000;

    @Setting(name = "Skip Torch Bridging")
    public static boolean bridgingSkipTorchBridging = true;

    @Setting(name = "Enable Slab Assist")
    public static boolean bridgingEnableSlabAssist = true;

    @Setting(name = "Enable Non-Solid Replace")
    public static boolean bridgingEnableNonSolidReplace = true;

    @Setting(name = "Bridging Snap Strength", min = 0, max = 1)
    public static float bridgingSnapStrength = 1.0f;

    @Setting(name = "Bridging Adjacency")
    public static BridgingAdjacency bridgingAdjacency = BridgingAdjacency.CORNERS;

    @Setting(name = "Perspective Lock")
    public static BridgingPerspectiveLock bridgingPerspectiveLock = BridgingPerspectiveLock.LET_BRIDGING_DECIDE;

    @Setting(name = "Show Debug Highlight")
    public static boolean bridgingShowDebugHighlight = true;

    @Setting(name = "Show Debug Non-Bridging Highlight")
    public static boolean bridgingShowDebugNonBridgingHighlight = false;

    @Setting(name = "Show Debug Trace")
    public static boolean bridgingShowDebugTrace = false;

    @Setting(name = "Mouse Tweaks Module Enabled")
    public static boolean mouseTweaksModuleEnabled = true;

    @Setting(name = "RMB Tweak")
    public static boolean mouseTweaksRmbTweak = true;

    @Setting(name = "LMB Tweak With Item")
    public static boolean mouseTweaksLmbTweakWithItem = true;

    @Setting(name = "LMB Tweak Without Item")
    public static boolean mouseTweaksLmbTweakWithoutItem = true;

    @Setting(name = "Wheel Tweak")
    public static boolean mouseTweaksWheelTweak = true;

    @Setting(name = "Wheel Search Order")
    public static MouseTweaksWheelSearchOrder mouseTweaksWheelSearchOrder = MouseTweaksWheelSearchOrder.LAST_TO_FIRST;

    @Setting(name = "Wheel Scroll Direction")
    public static MouseTweaksWheelScrollDirection mouseTweaksWheelScrollDirection = MouseTweaksWheelScrollDirection.NORMAL;

    @Setting(name = "Scroll Item Scaling")
    public static MouseTweaksScrollItemScaling mouseTweaksScrollItemScaling = MouseTweaksScrollItemScaling.PROPORTIONAL;

    @Setting(name = "Hunger Tweaks Module Enabled")
    public static boolean hungerTweaksModuleEnabled = true;

    @Setting(name = "Show Food Values In Tooltip")
    public static boolean hungerTweaksShowFoodValuesInTooltip = true;

    @Setting(name = "Always Show Food Values In Tooltip")
    public static boolean hungerTweaksShowFoodValuesInTooltipAlways = true;

    @Setting(name = "Show Saturation HUD Overlay")
    public static boolean hungerTweaksShowSaturationHudOverlay = true;

    @Setting(name = "Show Food Values HUD Overlay")
    public static boolean hungerTweaksShowFoodValuesHudOverlay = true;

    @Setting(name = "Show Food Values HUD Overlay When Offhand")
    public static boolean hungerTweaksShowFoodValuesHudOverlayWhenOffhand = true;

    @Setting(name = "Show Food Exhaustion HUD Underlay")
    public static boolean hungerTweaksShowFoodExhaustionHudUnderlay = true;

    @Setting(name = "Show Food Health HUD Overlay")
    public static boolean hungerTweaksShowFoodHealthHudOverlay = true;

    @Setting(name = "Show Food Debug Info")
    public static boolean hungerTweaksShowFoodDebugInfo = true;

    @Setting(name = "Show Vanilla Animations Overlay")
    public static boolean hungerTweaksShowVanillaAnimationsOverlay = true;

    @Setting(name = "Max HUD Overlay Flash Alpha", min = 0, max = 1)
    public static float hungerTweaksMaxHudOverlayFlashAlpha = 0.65f;

    @Setting(name = "Reach Module Enabled")
    public static boolean reachModuleEnabled = false;

    @Setting(name = "Block Reach Distance", min = 1, max = 16)
    public static double reachBlockDistance = 4.5;

    @Setting(name = "Entity Reach Distance", min = 1, max = 16)
    public static double reachEntityDistance = 3.0;

    @Setting(name = "Safe Multiplayer Clamp")
    public static boolean reachSafeMultiplayerClamp = true;

    @Setting(name = "Multiplayer Block Reach Extra", min = 0, max = 4)
    public static double reachMultiplayerBlockExtra = 1.0;

    @Setting(name = "Multiplayer Entity Reach Extra", min = 0, max = 4)
    public static double reachMultiplayerEntityExtra = 1.0;

    @Setting(name = "WorldEdit Module Enabled")
    public static boolean worldEditModuleEnabled = true;

    @Setting(name = "WorldEdit Always Show Gizmo")
    public static boolean worldEditAlwaysShowGizmo = true;

    @Setting(name = "WorldEdit Gizmo Snap Degrees", min = 1, max = 90, step = 1)
    public static int worldEditGizmoSnapDegrees = 5;

    @Setting(name = "Entity Radar Radius", min = 16, max = 256, step = 8)
    public static int entityRadarRadius = 64;

    // --- Inspector-specific HUD overlay settings ---
    public enum OverlayAnchor {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT
    }

    // --- Macro overlay-specific settings (for HUD overlays like keybinds/pending macros) ---
    @Setting(name = "Overlay Text Scale", min = 0.5, max = 2, step = 0.05)
    public static double macroOverlayTextScale = 0.85;

    @Setting(name = "Overlay Line Height", min = 6, max = 24)
    public static int macroOverlayLineHeight = 9;

    @Setting(name = "Overlay Padding", min = 0, max = 20)
    public static int macroOverlayPadding = 4;

    @Setting(name = "Overlay Margin X", min = 0, max = 200, step = 2)
    public static int macroOverlayMarginX = 6;

    @Setting(name = "Overlay Margin Y", min = 0, max = 200, step = 2)
    public static int macroOverlayMarginY = 6;

    @Setting(name = "Show Macro Keybind Overlay")
    public static boolean showMacroKeybindOverlay = true;

    @Setting(name = "Cave Finder: Range (chunks)", min = 2, max = 16)
    public static int caveFinderChunkRadius = 6;

    @Setting(name = "Cave Finder: Air Per Cell", min = 2, max = 64)
    public static int caveFinderSensitivity = 14;

    @Setting(name = "Cave Finder: Smallest Cave (cells)", min = 1, max = 500)
    public static int caveFinderMinCells = 6;

    @Setting(name = "Cave Finder: Below Surface", min = 0, max = 32)
    public static int caveFinderSurfaceMargin = 4;

    @Setting(name = "Cave Finder: Max Boxes", min = 200, max = 20000, step = 100)
    public static int caveFinderMaxBoxes = 3000;

    @Setting(name = "Cave Finder: Color (ARGB)")
    public static int caveFinderColor = 0xFF55E0FF;

    @Setting(name = "Cave Finder: Through Walls")
    public static boolean caveFinderThroughWalls = true;

    @Setting(name = "Cave Finder: Line To Nearest")
    public static boolean caveFinderTracer = true;

    @Setting(name = "Recorder: Loop Replay")
    public static boolean recorderLoop = false;

    @Setting(name = "Recorder: Walk To Start With Baritone")
    public static boolean recorderTravelToStart = true;

    @Setting(name = "Inspector: Block Info")
    public static boolean nbtInspectorBlockInfo = true;

    @Setting(name = "Inspector: Block States")
    public static boolean nbtInspectorStates = true;

    @Setting(name = "Inspector: Container Items")
    public static boolean nbtInspectorItems = true;

    @Setting(name = "Inspector: Raw NBT")
    public static boolean nbtInspectorNbt = true;

    @Setting(name = "Inspector: Entity Info")
    public static boolean nbtInspectorEntityInfo = true;

    @Setting(name = "Show Collision Mesh")
    public static boolean blockAttributesShowCollisionMesh = false;

    @Setting(name = "Show Light Blocks")
    public static boolean blockAttributesShowLightBlocks = false;

    @Setting(name = "Prevent Interactions")
    public static boolean blockAttributesPreventInteractions = false;

    @Setting(name = "Solid Fluid Hitboxes")
    public static boolean blockAttributesSolidFluidHitboxes = false;

    @Setting(name = "Show Barrier Blocks")
    public static boolean blockAttributesShowBarrierBlocks = false;


    // --- ClickGUI specific settings ---
    @Setting(name = "ClickGUI Text Scale", min = 0.5, max = 5, step = 0.05)
    public static double clickGuiTextScale = 0.85;

    @Setting(name = "ClickGUI WASD Navigation")
    public static boolean clickGuiWasdNavigation = false;

    @Setting(name = "Pause Menu Button")
    public static boolean pauseMenuButton = true;

    @Setting(name = "Schematics Module Enabled")
    public static boolean schematicsModuleEnabled = true;

    @Setting(name = "Ghost Blocks")
    public static boolean schematicShowGhost = true;

    @Setting(name = "Highlight Mistakes")
    public static boolean schematicShowErrors = true;

    @Setting(name = "Build Tracker")
    public static boolean schematicShowTracker = false;

    @Setting(name = "Ghost Opacity", min = 0.2, max = 1, step = 0.05)
    public static float schematicGhostOpacity = 0.6f;

    @Setting(name = "Render Distance", min = 8, max = 64, step = 4)
    public static int schematicRenderDistance = 32;

    @Setting(name = "Printer Blocks per Tick", min = 1, max = 8)
    public static int printerBlocksPerTick = 1;

    /** Extra ticks the printer waits after each round of placements; 0 places every tick. */
    @Setting(name = "Printer Delay (ticks)", min = 0, max = 40)
    public static int printerDelayTicks = 0;

    /** How long a position is left alone after an attempt, so the server has time to answer. */
    @Setting(name = "Printer Retry (ticks)", min = 5, max = 100, step = 5)
    public static int printerRetryTicks = 20;

    /** Caps how far the printer reaches; never beyond the player's own interaction range. */
    @Setting(name = "Printer Reach", min = 1, max = 6, step = 0.5)
    public static double printerReach = 6;

    @Setting(name = "Printer Order")
    public static PrinterOrder printerOrder = PrinterOrder.BOTTOM_UP;

    public enum PrinterOrder {
        BOTTOM_UP,
        TOP_DOWN,
        NEAREST
    }

    @Setting(name = "Disable Fire Overlay")
    public static boolean tweaksDisableFireOverlay = false;

    @Setting(name = "Disable Underwater Overlay")
    public static boolean tweaksDisableWaterOverlay = false;

    @Setting(name = "Disable Freeze Overlay")
    public static boolean tweaksDisableFreezeOverlay = false;

    @Setting(name = "Disable Nausea Effects")
    public static boolean tweaksDisableNausea = false;

    @Setting(name = "Keep Screens Open in Portals")
    public static boolean tweaksDisablePortalScreenClosing = false;

    @Setting(name = "Disable Nether Portal Sound")
    public static boolean tweaksDisablePortalSound = false;

    @Setting(name = "Disable All Particles")
    public static boolean tweaksDisableParticles = false;

    @Setting(name = "Disable Block Entity Rendering")
    public static boolean tweaksDisableBlockEntityRendering = false;

    @Setting(name = "Disable Beacon Beams")
    public static boolean tweaksDisableBeaconBeams = false;

    @Setting(name = "Hide Dead Mobs")
    public static boolean tweaksDisableDeadMobRendering = false;

    @Setting(name = "Hide Armor Stands")
    public static boolean tweaksDisableArmorStandRendering = false;

    @Setting(name = "Hide Falling Blocks")
    public static boolean tweaksDisableFallingBlockRendering = false;

    @Setting(name = "Creative No-Clip")
    public static boolean tweaksCreativeNoClip = false;

    @Setting(name = "Low Fire")
    public static boolean tweaksLowFire = false;

    @Setting(name = "Low Shield")
    public static boolean tweaksLowShield = false;

    @Setting(name = "Safe Walk")
    public static boolean tweaksSafeWalk = false;

    @Setting(name = "Instant Respawn")
    public static boolean tweaksInstantRespawn = false;
}
