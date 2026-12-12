package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.modules.waypoints.WaypointMath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Full screen map of everything explored: drag to pan, scroll to zoom, right click for waypoints and teleporting,
 * with a searchable waypoint list sorted by distance and overlays such as structures and slime chunks.
 */
public class WorldMapScreen extends Screen implements ThemedScreen {
    private static final double MAX_ZOOM = 16.0;
    private static final double MIN_ZOOM = 1.0 / 32.0;
    /** Further out than this, or with more regions in view, the small overview textures are drawn. */
    private static final double OVERVIEW_ZOOM = 0.25;
    private static final int MAX_FULL_REGIONS = 140;
    /** Below this many screen pixels per block, textures would not be recognisable. */
    private static final double TEXTURE_THRESHOLD = 4.0;
    private static final int BOTTOM_BAR = 16;
    private static final int SIDE_WIDTH = 170;
    private static final int ROW_HEIGHT = 22;
    private static final int MENU_ROW = 14;
    private static final int BACKGROUND = 0xFF121218;
    private static final int PANEL = 0xFF181820;

    // The view is kept between openings of the screen.
    private static double zoom = 2.0;
    private static boolean listOpen;
    private static boolean overlaysOpen;

    private final Screen parent;
    private final MapTextures textures = new MapTextures();
    private final MapTiles tiles = new MapTiles();
    private final MapOverview overview = new MapOverview();
    private final WorldMapOverlays overlays = new WorldMapOverlays();
    private final OverlayPanel overlayPanel = new OverlayPanel(overlays, this::closeOverlays);
    private boolean leftDown;
    private @Nullable MapWorldView world3d;
    private @Nullable SeedWorld world3dSeed;
    private long lastFrameNanos;
    private boolean rightDown;
    private boolean rightMoved;
    private double rightPressX;
    private double rightPressY;
    private StructureFinder.@Nullable Found hovered3d;
    private static boolean view3d;
    private static boolean timelineOpen = true;
    private final GenerationPanel timeline = new GenerationPanel();
    private int @Nullable [] inspected;
    private int timelineBottom;
    private boolean leftMoved;
    private double leftPressX;
    private double leftPressY;
    private StructureFinder.@Nullable Found hoveredStructure;
    private @Nullable Entity hoveredEntity;
    /** Height of the button bar, which wraps onto more rows in narrow windows. */
    private int topBar = 28;
    private int buttonX;
    private int buttonY;
    private final Set<Long> savedDetails = new HashSet<>();

    private double centerX;
    private double centerZ;
    private boolean follow = true;
    private String dimension;
    private boolean cave;
    private final Set<Long> savedRegions = new HashSet<>();

    private EditBox search;
    private EditBox nameField;
    private @Nullable NameRequest nameRequest;
    private @Nullable Menu menu;
    private int listScroll;
    private boolean dragging;
    private String status = "";
    private long statusUntil;

    private record MenuEntry(String label, Runnable action) {
    }

    private record Menu(int x, int y, int width, List<MenuEntry> entries) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + entries.size() * MENU_ROW + 4;
        }
    }

    /** The name box that is open: for a new waypoint ({@code existing == null}) or a rename. */
    private record NameRequest(int x, int y, @Nullable WaypointHandler.Waypoint existing, @Nullable Vec3 position) {
    }

    public WorldMapScreen(Screen parent) {
        super(Component.literal("World Map"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        if (dimension == null) {
            MapStorage.Key current = MapTracker.currentKey();
            dimension = minecraft.level.dimension().identifier().toString();
            cave = current != null && current.cave();
            centerOnPlayer();
            MapTracker.STORAGE.saveAll();
            indexSavedRegions();
        }
        menu = null;
        nameRequest = null;

        buttonX = 4;
        buttonY = 4;
        addButton("Dimension: " + shortName(dimension), this::nextDimension);
        Button layer = addButton(cave ? "Layer: Cave" : "Layer: Surface", () -> {
            cave = !cave;
            changedLayer();
        });
        layer.active = cave || MapPermissions.caves();
        boolean textured = WorldMapModule.INSTANCE.isTextured();
        addButton(textured ? "View: Textured" : "View: Map", () -> {
            WorldMapModule.INSTANCE.setTextured(!textured);
            me.m0dii.modules.state.ModuleStateStore.onSettingsChanged(WorldMapModule.INSTANCE);
            tiles.close();
            overview.close();
            rebuildWidgets();
        });
        addButton(view3d ? "3D: ON" : "3D: OFF", this::toggle3d);
        if (view3d) {
            addButton("View: " + WorldMapModule.INSTANCE.getView3dChunks(), () -> {
                WorldMapModule module = WorldMapModule.INSTANCE;
                module.setView3dChunks(nextRadius(module.getView3dChunks(), false));
                module.setView3dRealChunks(Math.min(module.getView3dRealChunks(), module.getView3dChunks()));
                radiiChanged();
            });
            boolean realPossible = world3d == null ? minecraft.getSingleplayerServer() != null : world3d.exactAvailable();
            Button real = addButton("Real: " + (realPossible && WorldMapModule.INSTANCE.getView3dRealChunks() > 0
                    ? WorldMapModule.INSTANCE.getView3dRealChunks() : "off"), () -> {
                WorldMapModule module = WorldMapModule.INSTANCE;
                module.setView3dRealChunks(Math.min(nextRadius(module.getView3dRealChunks(), true), module.getView3dChunks()));
                radiiChanged();
            });
            real.active = realPossible;
            addButton(timelineOpen ? "Timeline: ON" : "Timeline: OFF", () -> {
                timelineOpen = !timelineOpen;
                rebuildWidgets();
            });
        }
        addButton("Overlays", () -> {
            if (overlaysOpen) {
                closeOverlays();
            } else {
                overlaysOpen = true;
                overlayPanel.open(width, topBar);
            }
        });
        addButton("Waypoints", () -> {
            listOpen = !listOpen;
            rebuildWidgets();
        });
        addButton("Center", this::centerOnPlayer);
        addButton("Export PNG", this::export);
        topBar = buttonY + 24;
        if (overlaysOpen) {
            overlayPanel.open(width, topBar);
        }

        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, width - SIDE_WIDTH + 6, topBar + 6, SIDE_WIDTH - 12, 16, Component.literal("Search"));
        search.setHint(Component.literal("Search waypoints"));
        search.setValue(query);
        search.setResponder(text -> listScroll = 0);
        if (listOpen) {
            addRenderableWidget(search);
        }
        nameField = new EditBox(font, 0, 0, 140, 16, Component.literal("Waypoint name"));
        nameField.setMaxLength(50);
        nameField.visible = false;
        addRenderableWidget(nameField);
    }

    private void toggle3d() {
        view3d = !view3d;
        if (!view3d) {
            if (world3d != null) {
                centerX = world3d.camera.x;
                centerZ = world3d.camera.z;
                follow = false;
            }
            stop3d();
        }
        dragging = false;
        rebuildWidgets();
    }

    private static final int[] RADII = {4, 6, 8, 12, 16, 20, 24, 32};

    /** The next radius in the list, wrapping around (to 0, which is off, when {@code allowOff}). */
    private static int nextRadius(int current, boolean allowOff) {
        for (int radius : RADII) {
            if (radius > current) {
                return radius;
            }
        }
        return allowOff ? 0 : RADII[0];
    }

    private void radiiChanged() {
        WorldMapModule module = WorldMapModule.INSTANCE;
        me.m0dii.modules.state.ModuleStateStore.onSettingsChanged(module);
        if (world3d != null) {
            world3d.setRadii(module.getView3dChunks(), module.getView3dRealChunks());
        }
        rebuildWidgets();
    }

    private void stop3d() {
        if (world3d != null) {
            world3d.stop();
        }
        world3d = null;
        world3dSeed = null;
        inspected = null;
        lastFrameNanos = 0;
    }

    private Button addButton(String label, Runnable action) {
        // "Label: ON" buttons are drawn with a switch, which needs room next to the text.
        int buttonWidth = font.width(label) + (label.endsWith(": ON") || label.endsWith(": OFF") ? 24 : 12);
        if (buttonX > 4 && buttonX + buttonWidth > width - 4) {
            buttonX = 4;
            buttonY += 22;
        }
        Button button = addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(buttonX, buttonY, buttonWidth, 20)
                .build());
        buttonX += buttonWidth + 3;
        return button;
    }

    // ---- view -------------------------------------------------------------------------------------------------

    private String playerDimension() {
        return minecraft.level.dimension().identifier().toString();
    }

    private MapStorage.Key key() {
        String world = WaypointHandler.currentWorldKey();
        return new MapStorage.Key(world == null ? "unknown" : world, dimension, cave);
    }

    private void centerOnPlayer() {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        // In another dimension, jump to the matching coordinates across the nether link when there are any.
        double scale = WaypointMath.scale(playerDimension(), dimension);
        centerX = player.getX() * (scale == 0.0 ? 1.0 : scale);
        centerZ = player.getZ() * (scale == 0.0 ? 1.0 : scale);
        follow = playerDimension().equals(dimension);
    }

    private void nextDimension() {
        Set<String> dimensions = new TreeSet<>(MapTracker.STORAGE.dimensions(key().world()));
        dimensions.add(playerDimension());
        List<String> list = new ArrayList<>(dimensions);
        dimension = list.get((list.indexOf(dimension) + 1) % list.size());
        // Dimensions with a ceiling are only mapped as caves.
        if (!dimension.equals(playerDimension())) {
            cave = dimension.equals(WaypointMath.NETHER) && MapPermissions.caves();
        } else {
            cave = MapTracker.currentKey() != null && MapTracker.currentKey().cave();
        }
        changedLayer();
        centerOnPlayer();
    }

    private void changedLayer() {
        textures.close();
        tiles.close();
        overview.close();
        MapTracker.STORAGE.saveAll();
        indexSavedRegions();
        rebuildWidgets();
    }

    private void indexSavedRegions() {
        savedRegions.clear();
        savedDetails.clear();
        try {
            for (int[] region : MapTracker.STORAGE.savedRegions(key())) {
                savedRegions.add(regionId(region[0], region[1]));
            }
            for (int[] region : MapTracker.STORAGE.savedDetails(key())) {
                savedDetails.add(regionId(region[0], region[1]));
            }
        } catch (IOException e) {
            setStatus("Could not read the map folder");
        }
    }

    private static long regionId(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Zooming out further than this would need more regions than there are overview textures. */
    private double minZoom() {
        // A margin below the texture limit covers the partly visible regions at the edges.
        double regions = MapOverview.MAX_TEXTURES * 0.85;
        return Math.max(MIN_ZOOM, Math.sqrt((double) width * height / (regions * MapRegion.SIZE * MapRegion.SIZE)));
    }

    private double worldX(double screenX) {
        return centerX + (screenX - width / 2.0) / zoom;
    }

    private double worldZ(double screenY) {
        return centerZ + (screenY - height / 2.0) / zoom;
    }

    private int screenX(double worldX) {
        return (int) Math.round(width / 2.0 + (worldX - centerX) * zoom);
    }

    private int screenY(double worldZ) {
        return (int) Math.round(height / 2.0 + (worldZ - centerZ) * zoom);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (follow && minecraft.player != null) {
            Vec3 position = minecraft.player.getPosition(delta);
            centerX = position.x;
            centerZ = position.z;
        }
        zoom = Math.clamp(zoom, minZoom(), MAX_ZOOM);
        WorldMapModule settings = WorldMapModule.INSTANCE;
        overlays.update(dimension);
        if (view3d && draw3d(context, delta, mouseX, mouseY)) {
            return;
        }
        context.fill(0, 0, width, height, BACKGROUND);
        WorldMapOverlays.View view = new WorldMapOverlays.View(width, height, zoom, centerX, centerZ);
        boolean overPanel = overlaysOpen && overlayPanel.covers(font, mouseX, mouseY);
        int pointerX = overPanel ? -100 : mouseX;
        int pointerY = overPanel ? -100 : mouseY;
        // Under the explored map, so that it shows where nothing was recorded.
        if (settings.getBiomes() != WorldMapModule.Biomes.OFF) {
            overlays.drawBiomes(context, view, false);
        }
        drawTiles(context);
        if (settings.getBiomes() == WorldMapModule.Biomes.EVERYWHERE) {
            overlays.drawBiomes(context, view, true);
        }
        if (settings.isSlimeChunks()) {
            overlays.drawSlimeChunks(context, view);
        }
        if (settings.isGrid()) {
            drawGrid(context);
        }
        boolean here = dimension.equals(playerDimension()) && minecraft.player != null;
        if (settings.isSpawnRanges() && here) {
            overlays.drawSpawnRanges(context, view, minecraft.player.getPosition(delta));
        }
        if (settings.isWorldBorder() && here) {
            overlays.drawWorldBorder(context, view);
        }
        hoveredStructure = settings.isStructures()
                ? overlays.drawStructures(context, view, settings.getHiddenStructures(), pointerX, pointerY) : null;
        if (settings.isWorldSpawn()) {
            overlays.drawWorldSpawn(context, view, dimension);
        }
        if (settings.isShowWaypoints()) {
            drawWaypoints(context, pointerX, pointerY);
        }
        hoveredEntity = here ? overlays.drawEntities(context, view, delta, pointerX, pointerY) : null;
        if (here) {
            Vec3 position = minecraft.player.getPosition(delta);
            MapMarkers.arrow(context, screenX(position.x), screenY(position.z),
                    minecraft.player.getViewYRot(delta) - 180.0);
        }
    }

    /**
     * The 3D view: the world behind this screen is drawn by the game from a camera that flies; this draws the markers
     * on top. {@code false} when that is not possible here and the map should show.
     */
    private boolean draw3d(GuiGraphicsExtractor context, float delta, int mouseX, int mouseY) {
        SeedWorld world = overlays.world();
        String note = null;
        if (!dimension.equals(playerDimension())) {
            note = "The 3D view shows the dimension you are in";
        } else if (world == null) {
            note = "The 3D view needs the seed: it is known in singleplayer, or enter it in the overlays";
        }
        if (note != null) {
            stop3d();
            context.fill(0, 0, width, height, BACKGROUND);
            label(context, note, width / 2, height / 2, 0xFFFFFF80);
            return false;
        }
        if (world3d == null || world3dSeed != world) {
            stop3d();
            world3dSeed = world;
            world3d = new MapWorldView(world, dimension, WorldMapModule.INSTANCE.getView3dChunks(),
                    WorldMapModule.INSTANCE.getView3dRealChunks());
            Vec3 player = minecraft.player.getPosition(1.0f);
            double startX = follow ? player.x : centerX;
            double startZ = follow ? player.z : centerZ;
            float facing = minecraft.player.getViewYRot(1.0f);
            world3d.start(startX, follow ? player.y + 40 : 150, startZ, facing, 28f);
        }
        long now = System.nanoTime();
        float seconds = lastFrameNanos == 0 ? 0f : (now - lastFrameNanos) / 1.0e9f;
        lastFrameNanos = now;
        world3d.setCapturing(timelineOpen);
        world3d.frame(seconds);

        boolean here = minecraft.player != null;
        if (WorldMapModule.INSTANCE.isStructures()) {
            drawStructures3d(context, mouseX, mouseY);
        }
        if (settingsShowWaypoints()) {
            for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
                Vec3 position = WaypointHandler.isCategoryShown(waypoint)
                        ? WaypointHandler.positionIn(waypoint, dimension) : null;
                int[] at = position == null ? null : world3d.project(position.x, position.y + 1, position.z, width, height);
                if (at != null && at[1] > topBar && at[1] < height - BOTTOM_BAR) {
                    MapMarkers.waypoint(context, waypoint, at[0], at[1], 4);
                    label(context, waypoint.name, at[0], at[1] + 7, MapMarkers.colorOf(waypoint));
                }
            }
        }
        if (here) {
            Vec3 position = minecraft.player.getPosition(delta);
            int[] at = world3d.project(position.x, position.y + 2.2, position.z, width, height);
            if (at != null && at[1] > topBar && at[1] < height - BOTTOM_BAR) {
                context.fill(at[0] - 3, at[1] - 3, at[0] + 3, at[1] + 3, 0xFFFFFFFF);
                label(context, "You", at[0], at[1] + 7, 0xFFFFFFFF);
            }
        }
        String position = String.format("X %.0f  Y %.0f  Z %.0f   %s", world3d.camera.x, world3d.camera.y,
                world3d.camera.z, world3d.stats());
        if (timelineOpen) {
            int barTop = timeline.renderStageBar(context, font, world3d, width, height - BOTTOM_BAR - 4, mouseX, mouseY);
            List<String> chunkLines = inspected == null ? List.of() : world3d.describe(inspected[0], inspected[1]);
            timelineBottom = timeline.render(context, font, world3d, 4, topBar + 4, Math.clamp(width * 2 / 5, 190, 270),
                    barTop - 18, chunkLines);
            label(context, position, width - 4 - font.width(position) / 2, topBar + 6, 0xFFFFFFFF);
        } else {
            label(context, position, width / 2, height - BOTTOM_BAR - 14, 0xFFFFFFFF);
        }
        if (menu == null && nameRequest == null && frameHint()) {
            label(context, "WASD fly, Space/Shift up and down, Ctrl fast, drag to look, right drag to pan, right click for menu",
                    width / 2, topBar + 6, 0xFFFFFF80);
        }
        return true;
    }

    /** What a right click on the 3D view means: a waypoint, a structure or the block under the pointer. */
    private void open3dMenu(int x, int y) {
        for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
            Vec3 position = WaypointHandler.isCategoryShown(waypoint) ? WaypointHandler.positionIn(waypoint, dimension) : null;
            int[] at = position == null ? null : world3d.project(position.x, position.y + 1, position.z, width, height);
            if (at != null && Math.abs(x - at[0]) <= 8 && Math.abs(y - at[1]) <= 8) {
                openWaypointMenu(x, y, waypoint);
                return;
            }
        }
        if (hovered3d != null) {
            openStructureMenu(x, y, hovered3d);
            return;
        }
        BlockPos hit = world3d.pick(x, y, width, height);
        if (hit == null) {
            return;
        }
        Vec3 position = new Vec3(hit.getX() + 0.5, hit.getY() + 1, hit.getZ() + 0.5);
        List<MenuEntry> entries = new ArrayList<>();
        entries.add(new MenuEntry("New waypoint here", () -> askName(x, y, null, position)));
        if (WaypointHandler.serverHasCommand(minecraft, "tp")) {
            entries.add(new MenuEntry("Teleport here", () -> teleport(hit.getX(), hit.getY() + 1, hit.getZ())));
        }
        entries.add(new MenuEntry("Copy coordinates", () -> {
            minecraft.keyboardHandler.setClipboard(hit.getX() + " " + (hit.getY() + 1) + " " + hit.getZ());
            setStatus("Coordinates copied");
        }));
        openMenu(x, y, entries);
    }

    private boolean frameHint() {
        return world3d != null && world3d.generated() < 60;
    }

    /** Structures as icons on a pole standing on the ground where they generate. */
    private void drawStructures3d(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        StructureFinder.Found hovered = null;
        int hoveredX = 0;
        int hoveredY = 0;
        for (StructureFinder.Found found : overlays.structuresAround(WorldMapModule.INSTANCE.getHiddenStructures(),
                world3d.camera.x, world3d.camera.z, 18)) {
            double ground = world3d.groundAt(found.x(), found.z());
            if (Double.isNaN(ground)) {
                continue;
            }
            int[] base = world3d.project(found.x(), ground, found.z(), width, height);
            int[] top = world3d.project(found.x(), ground + 28, found.z(), width, height);
            if (top == null || base == null || top[1] < topBar || top[1] > height - BOTTOM_BAR) {
                continue;
            }
            context.verticalLine(top[0], top[1], Math.min(base[1], height - BOTTOM_BAR), 0xB0FFFFFF);
            boolean under = Math.abs(mouseX - top[0]) <= 9 && Math.abs(mouseY - top[1]) <= 9;
            if (under) {
                hovered = found;
                hoveredX = top[0];
                hoveredY = top[1];
            }
            overlays.drawStructureIcon(context, found, top[0], top[1], under);
        }
        hovered3d = hovered;
        if (hovered != null) {
            String name = hovered.structure().substring(hovered.structure().indexOf(':') + 1).replace('_', ' ');
            label(context, name + "  " + hovered.x() + ", " + hovered.z(), hoveredX, hoveredY + 12, 0xFFFFFFFF);
        }
    }

    private boolean settingsShowWaypoints() {
        return WorldMapModule.INSTANCE.isShowWaypoints();
    }

    private void drawTiles(GuiGraphicsExtractor context) {
        MapStorage.Key key = key();
        textures.setTextureColors(WorldMapModule.INSTANCE.isTextured());
        textures.beginFrame();
        int baseX = (int) Math.floor(centerX);
        int baseZ = (int) Math.floor(centerZ);
        int fromX = (int) Math.floor(worldX(0)) >> MapRegion.SHIFT;
        int toX = (int) Math.floor(worldX(width)) >> MapRegion.SHIFT;
        int fromZ = (int) Math.floor(worldZ(0)) >> MapRegion.SHIFT;
        int toZ = (int) Math.floor(worldZ(height)) >> MapRegion.SHIFT;

        boolean farOut = zoom < OVERVIEW_ZOOM || (long) (toX - fromX + 1) * (toZ - fromZ + 1) > MAX_FULL_REGIONS;
        overview.beginFrame();

        // Relative to the centre block: absolute world coordinates would lose precision in the float matrix.
        context.pose().pushMatrix();
        context.pose().translate(width / 2.0f, height / 2.0f);
        context.pose().scale((float) zoom, (float) zoom);
        context.pose().translate((float) (baseX - centerX), (float) (baseZ - centerZ));
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                MapRegion region = MapTracker.STORAGE.loadedRegion(key, x, z);
                if (farOut) {
                    if (region != null || savedRegions.contains(regionId(x, z))) {
                        Identifier small = overview.get(MapTracker.STORAGE, key, x, z, region,
                                WorldMapModule.INSTANCE.isTextured());
                        if (small != null) {
                            context.blit(RenderPipelines.GUI_TEXTURED, small, (x << MapRegion.SHIFT) - baseX,
                                    (z << MapRegion.SHIFT) - baseZ, 0, 0, MapRegion.SIZE, MapRegion.SIZE,
                                    MapOverview.PIXELS, MapOverview.PIXELS, MapOverview.PIXELS, MapOverview.PIXELS);
                        }
                    }
                    continue;
                }
                if (region == null && savedRegions.contains(regionId(x, z))) {
                    region = MapTracker.STORAGE.region(key, x, z);
                }
                if (region == null || !region.isReady()) {
                    continue;
                }
                Identifier texture = textures.get(region);
                if (texture != null) {
                    context.blit(RenderPipelines.GUI_TEXTURED, texture, (x << MapRegion.SHIFT) - baseX,
                            (z << MapRegion.SHIFT) - baseZ, 0, 0, MapRegion.SIZE, MapRegion.SIZE,
                            MapRegion.SIZE, MapRegion.SIZE);
                }
            }
        }
        double pixelsPerBlock = zoom * minecraft.getWindow().getGuiScale();
        if (WorldMapModule.INSTANCE.isTextured() && pixelsPerBlock >= TEXTURE_THRESHOLD) {
            drawTextured(context, key, MapTiles.texelsPerBlock(pixelsPerBlock), baseX, baseZ);
        }
        context.pose().popMatrix();
    }

    /** Draws block textures over the plain colours, wherever block details exist. */
    private void drawTextured(GuiGraphicsExtractor context, MapStorage.Key key, int texels, int baseX, int baseZ) {
        int blocks = MapTiles.PIXELS / texels;
        int fromX = Math.floorDiv((int) Math.floor(worldX(0)), blocks);
        int toX = Math.floorDiv((int) Math.floor(worldX(width)), blocks);
        int fromZ = Math.floorDiv((int) Math.floor(worldZ(0)), blocks);
        int toZ = Math.floorDiv((int) Math.floor(worldZ(height)), blocks);
        tiles.beginFrame();
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                int regionX = (x * blocks) >> MapData.SHIFT;
                int regionZ = (z * blocks) >> MapData.SHIFT;
                MapRegion region = MapTracker.STORAGE.loadedRegion(key, regionX, regionZ);
                MapDetail detail = MapTracker.STORAGE.loadedDetail(key, regionX, regionZ);
                if (detail == null && savedDetails.contains(regionId(regionX, regionZ))) {
                    detail = MapTracker.STORAGE.detail(key, regionX, regionZ);
                }
                if (region == null || !region.isReady() || detail == null || !detail.isReady()) {
                    continue;
                }
                Identifier tile = tiles.get(MapTracker.STORAGE, key, region, detail, texels, x, z);
                if (tile != null) {
                    context.blit(RenderPipelines.GUI_TEXTURED, tile, x * blocks - baseX, z * blocks - baseZ, 0, 0,
                            blocks, blocks, MapTiles.PIXELS, MapTiles.PIXELS, MapTiles.PIXELS, MapTiles.PIXELS);
                }
            }
        }
    }

    /** Chunk lines when zoomed in, region lines otherwise. */
    private void drawGrid(GuiGraphicsExtractor context) {
        int spacing = zoom >= 1.0 ? 16 : zoom >= 0.125 ? MapRegion.SIZE : MapRegion.SIZE * 4;
        for (long x = Math.floorDiv((long) worldX(0), spacing) * spacing; x <= worldX(width); x += spacing) {
            context.verticalLine(screenX(x), -1, height, x % 512 == 0 ? 0x90FFFFFF : 0x38FFFFFF);
        }
        for (long z = Math.floorDiv((long) worldZ(0), spacing) * spacing; z <= worldZ(height); z += spacing) {
            context.horizontalLine(0, width, screenY(z), z % 512 == 0 ? 0x90FFFFFF : 0x38FFFFFF);
        }
    }

    private void drawWaypoints(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
            Vec3 position = WaypointHandler.isCategoryShown(waypoint) ? WaypointHandler.positionIn(waypoint, dimension) : null;
            if (position == null) {
                continue;
            }
            int x = screenX(position.x);
            int y = screenY(position.z);
            if (x < -20 || y < -20 || x > width + 20 || y > height + 20) {
                continue;
            }
            MapMarkers.waypoint(context, waypoint, x, y, 4);
            boolean hovered = Math.abs(mouseX - x) <= 6 && Math.abs(mouseY - y) <= 6;
            if (zoom >= 1.0 || hovered) {
                label(context, waypoint.name, x, y + 7, MapMarkers.colorOf(waypoint));
            }
        }
    }

    private void label(GuiGraphicsExtractor context, String text, int x, int y, int color) {
        WorldMapOverlays.label(context, font, text, x, y, color);
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Above the map's marker labels, which would otherwise show through the panels.
        context.nextStratum();
        context.fill(0, 0, width, topBar, PANEL);
        drawInfoBar(context, mouseX, mouseY);
        if (listOpen) {
            drawList(context, mouseX, mouseY);
        }
        super.extractRenderState(context, mouseX, mouseY, delta);

        String hint = status.isEmpty() || System.currentTimeMillis() >= statusUntil ? overlays.status() : status;
        if (!hint.isEmpty()) {
            label(context, hint, width / 2, topBar + 6, 0xFFFFFF80);
        }
        drawTooltip(context, mouseX, mouseY);
        if (overlaysOpen) {
            context.nextStratum();
            overlayPanel.render(context, font, mouseX, mouseY, width, height - BOTTOM_BAR, leftDown);
        }
        if (!WorldMapModule.INSTANCE.isEnabled() && !MinimapModule.INSTANCE.isEnabled()) {
            label(context, "Recording is off: enable the World Map module", width / 2, height - BOTTOM_BAR - 14, 0xFFFF8080);
        }
        if (menu != null) {
            context.nextStratum();
            drawMenu(context, menu, mouseX, mouseY);
        }
        if (nameRequest != null) {
            context.nextStratum();
            context.fill(nameRequest.x() - 3, nameRequest.y() - 14, nameRequest.x() + 143, nameRequest.y() + 19, PANEL);
            context.text(font, "Name, then Enter", nameRequest.x(), nameRequest.y() - 11, 0xFFAAAAAA);
            nameField.extractRenderState(context, mouseX, mouseY, delta);
        }
    }

    private void drawTooltip(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (menu != null || nameRequest != null) {
            return;
        }
        String text = null;
        if (hoveredStructure != null) {
            text = WorldMapOverlays.pretty(hoveredStructure.structure()) + "  " + hoveredStructure.x() + ", "
                    + hoveredStructure.z();
        } else if (hoveredEntity != null && hoveredEntity.isAlive()) {
            text = hoveredEntity.getName().getString() + "  " + hoveredEntity.getBlockX() + ", "
                    + hoveredEntity.getBlockY() + ", " + hoveredEntity.getBlockZ();
        }
        if (text != null) {
            context.nextStratum();
            int half = font.width(text) / 2;
            label(context, text, Math.clamp(mouseX, half + 4, Math.max(half + 4, width - half - 4)),
                    Math.max(topBar + 4, mouseY - 18), 0xFFFFFFFF);
        }
    }

    private void drawInfoBar(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int blockX = (int) Math.floor(worldX(mouseX));
        int blockZ = (int) Math.floor(worldZ(mouseY));
        StringBuilder text = new StringBuilder("X ").append(blockX).append("  Z ").append(blockZ);
        MapRegion region = region(blockX, blockZ);
        if (region == null || region.color(blockX, blockZ) == 0) {
            // Not explored: the seed may still know the biome.
            String biome = overlays.biomeAt(blockX, blockZ);
            if (biome != null) {
                text.append("  ·  ").append(Component.translatable(
                        Identifier.parse(biome).toLanguageKey("biome")).getString()).append(" (seed)");
            }
        }
        if (WorldMapModule.INSTANCE.isSlimeChunks() && overlays.isSlimeChunk(blockX >> 4, blockZ >> 4)) {
            text.append("  ·  Slime chunk");
        }
        if (region != null && region.color(blockX, blockZ) != 0) {
            int y = region.height(blockX, blockZ);
            text.append("  Y ").append(y);
            if (dimension.equals(playerDimension()) && minecraft.level.hasChunk(blockX >> 4, blockZ >> 4)) {
                minecraft.level.getBiome(new BlockPos(blockX, y, blockZ)).unwrapKey().ifPresent(biome -> text.append("  ·  ")
                        .append(Component.translatable(biome.identifier().toLanguageKey("biome")).getString()));
            }
        }
        if (WaypointMath.OVERWORLD.equals(dimension)) {
            text.append("  ·  Nether ").append(Math.floorDiv(blockX, 8)).append(", ").append(Math.floorDiv(blockZ, 8));
        } else if (WaypointMath.NETHER.equals(dimension)) {
            text.append("  ·  Overworld ").append(blockX * 8).append(", ").append(blockZ * 8);
        }
        text.append("  ·  ").append(String.format(Locale.ROOT, "%.2fx", zoom));
        context.fill(0, height - BOTTOM_BAR, width, height, PANEL);
        context.text(font, text.toString(), 6, height - BOTTOM_BAR + 4, 0xFFE0E0E0);
    }

    private @Nullable MapRegion region(int blockX, int blockZ) {
        MapRegion region = MapTracker.STORAGE.loadedRegion(key(), blockX >> MapRegion.SHIFT, blockZ >> MapRegion.SHIFT);
        return region != null && region.isReady() ? region : null;
    }

    /** Waypoints shown in this dimension that match the search, nearest to the player first. */
    private List<WaypointHandler.Waypoint> listed() {
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        return WaypointHandler.getWaypoints().stream()
                .filter(w -> WaypointHandler.positionIn(w, dimension) != null)
                .filter(w -> query.isEmpty() || w.name.toLowerCase(Locale.ROOT).contains(query))
                .sorted(Comparator.comparingDouble(this::distance))
                .toList();
    }

    private double distance(WaypointHandler.Waypoint waypoint) {
        Vec3 position = WaypointHandler.positionIn(waypoint, playerDimension());
        return position == null || minecraft.player == null ? Double.MAX_VALUE : position.distanceTo(minecraft.player.position());
    }

    private int listTop() {
        return topBar + 28;
    }

    private void drawList(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int left = width - SIDE_WIDTH;
        context.fill(left, topBar, width, height - BOTTOM_BAR, PANEL);
        List<WaypointHandler.Waypoint> waypoints = listed();
        int visible = Math.max(1, (height - BOTTOM_BAR - listTop()) / ROW_HEIGHT);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, waypoints.size() - visible));
        if (waypoints.isEmpty()) {
            context.text(font, "Right click the map to add one", left + 6, listTop() + 4, 0xFF909090);
        }
        for (int i = 0; i < Math.min(visible, waypoints.size() - listScroll); i++) {
            WaypointHandler.Waypoint waypoint = waypoints.get(listScroll + i);
            int y = listTop() + i * ROW_HEIGHT;
            if (mouseX >= left && mouseY >= y && mouseY < y + ROW_HEIGHT) {
                context.fill(left, y, width, y + ROW_HEIGHT, 0x30FFFFFF);
            }
            MapMarkers.waypoint(context, waypoint, left + 11, y + 10, 4);
            context.text(font, font.plainSubstrByWidth(waypoint.name, SIDE_WIDTH - 30), left + 22, y + 2, 0xFFFFFFFF);
            double distance = distance(waypoint);
            String detail = (int) waypoint.position.x + ", " + (int) waypoint.position.z
                    + (distance == Double.MAX_VALUE ? "" : "  ·  " + (int) distance + "m");
            context.text(font, detail, left + 22, y + 12, 0xFF909090);
        }
    }

    private void drawMenu(GuiGraphicsExtractor context, Menu open, int mouseX, int mouseY) {
        context.fill(open.x(), open.y(), open.x() + open.width(), open.y() + open.entries().size() * MENU_ROW + 4, 0xF0202028);
        context.outline(open.x(), open.y(), open.width(), open.entries().size() * MENU_ROW + 4, 0xFF606070);
        for (int i = 0; i < open.entries().size(); i++) {
            int y = open.y() + 2 + i * MENU_ROW;
            if (open.contains(mouseX, mouseY) && mouseY >= y && mouseY < y + MENU_ROW) {
                context.fill(open.x() + 1, y, open.x() + open.width() - 1, y + MENU_ROW, 0x40FFFFFF);
            }
            context.text(font, open.entries().get(i).label(), open.x() + 6, y + 3, 0xFFFFFFFF);
        }
    }

    // ---- actions ----------------------------------------------------------------------------------------------

    private void setStatus(String message) {
        status = message;
        statusUntil = System.currentTimeMillis() + 5000;
    }

    private void export() {
        setStatus("Exporting…");
        MapExporter.export(MapTracker.STORAGE, key(), WorldMapModule.INSTANCE.isTextured(),
                message -> minecraft.execute(() -> {
            setStatus(message);
            if (minecraft.player != null) {
                minecraft.player.sendSystemMessage(Component.literal(message));
            }
        }));
    }

    private void openMenu(int x, int y, List<MenuEntry> entries) {
        int menuWidth = entries.stream().mapToInt(e -> font.width(e.label())).max().orElse(60) + 14;
        menu = new Menu(Math.min(x, width - menuWidth - 2),
                Math.min(y, height - entries.size() * MENU_ROW - 6), menuWidth, entries);
    }

    private void openPlaceMenu(int x, int y) {
        int blockX = (int) Math.floor(worldX(x));
        int blockZ = (int) Math.floor(worldZ(y));
        MapRegion region = region(blockX, blockZ);
        Integer ground = region == null || region.color(blockX, blockZ) == 0 ? null : region.height(blockX, blockZ) + 1;
        double blockY = ground != null ? ground : minecraft.player.getY();
        Vec3 position = new Vec3(blockX + 0.5, blockY, blockZ + 0.5);

        List<MenuEntry> entries = new ArrayList<>();
        entries.add(new MenuEntry("New waypoint here", () -> askName(x, y, null, position)));
        if (WaypointHandler.serverHasCommand(minecraft, "tp")) {
            entries.add(new MenuEntry("Teleport here", () -> teleport(blockX, ground, blockZ)));
        }
        entries.add(new MenuEntry("Copy coordinates", () -> {
            minecraft.keyboardHandler.setClipboard(blockX + " " + (int) blockY + " " + blockZ);
            setStatus("Coordinates copied");
        }));
        openMenu(x, y, entries);
    }

    private void openStructureMenu(int x, int y, StructureFinder.Found structure) {
        String name = WorldMapOverlays.pretty(structure.structure());
        MapRegion region = region(structure.x(), structure.z());
        Integer ground = region == null || region.color(structure.x(), structure.z()) == 0
                ? null : region.height(structure.x(), structure.z()) + 1;
        double blockY = ground != null ? ground : minecraft.player.getY();
        List<MenuEntry> entries = new ArrayList<>();
        entries.add(new MenuEntry("Waypoint: " + name, () -> {
            WaypointHandler.addWaypointAt(name, new Vec3(structure.x() + 0.5, blockY, structure.z() + 0.5), dimension);
            setStatus("Waypoint added: " + name);
        }));
        if (WaypointHandler.serverHasCommand(minecraft, "tp")) {
            entries.add(new MenuEntry("Teleport there", () -> teleport(structure.x(), ground, structure.z())));
        }
        entries.add(new MenuEntry("Copy coordinates", () -> {
            minecraft.keyboardHandler.setClipboard(structure.x() + " " + (int) blockY + " " + structure.z());
            setStatus("Coordinates copied");
        }));
        openMenu(x, y, entries);
    }

    private void closeOverlays() {
        overlayPanel.unfocus();
        overlaysOpen = false;
    }

    private void openWaypointMenu(int x, int y, WaypointHandler.Waypoint waypoint) {
        boolean tracked = WaypointHandler.getTracked() == waypoint;
        openMenu(x, y, List.of(
                new MenuEntry(tracked ? "Stop tracking" : "Track", () -> WaypointHandler.track(tracked ? "off" : waypoint.id)),
                new MenuEntry("Teleport", () -> {
                    WaypointHandler.teleportToWaypoint(waypoint.id);
                    onClose();
                }),
                new MenuEntry("Rename", () -> askName(x, y, waypoint, null)),
                new MenuEntry("Category: " + WaypointHandler.categoryOf(waypoint) + " >", () -> {
                    setStatus(waypoint.death ? "Death points stay in Deaths"
                            : "Category: " + WaypointHandler.cycleCategory(waypoint));
                    openWaypointMenu(x, y, waypoint);
                }),
                new MenuEntry("Copy coordinates", () -> {
                    minecraft.keyboardHandler.setClipboard((int) waypoint.position.x + " "
                            + (int) waypoint.position.y + " " + (int) waypoint.position.z);
                    setStatus("Coordinates copied");
                }),
                new MenuEntry("Delete", () -> WaypointHandler.deleteWaypoint(waypoint.id))));
    }

    /** Uses the server's /tp. Without a recorded height the current one is kept. */
    private void teleport(int x, @Nullable Integer y, int z) {
        String command = "tp @s " + x + " " + (y == null ? "~" : y.toString()) + " " + z;
        if (!dimension.equals(playerDimension())) {
            command = "execute in " + dimension + " run " + command;
        }
        minecraft.player.connection.sendCommand(command);
        onClose();
    }

    private void askName(int x, int y, @Nullable WaypointHandler.Waypoint existing, @Nullable Vec3 position) {
        int boxX = Math.clamp(x, 4, Math.max(4, width - 146));
        int boxY = Math.clamp(y, topBar + 16, Math.max(topBar + 16, height - BOTTOM_BAR - 22));
        nameRequest = new NameRequest(boxX, boxY, existing, position);
        nameField.setPosition(boxX, boxY);
        nameField.visible = true;
        nameField.setValue(existing != null ? existing.name : "Waypoint " + (WaypointHandler.getWaypoints().size() + 1));
        setFocused(nameField);
    }

    private void finishName(boolean save) {
        NameRequest request = nameRequest;
        nameRequest = null;
        nameField.visible = false;
        setFocused(null);
        String name = nameField.getValue().strip();
        if (!save || request == null || name.isEmpty()) {
            return;
        }
        if (request.existing() != null) {
            request.existing().name = name;
            WaypointHandler.saveWaypoints();
        } else {
            WaypointHandler.addWaypointAt(name, request.position(), dimension);
        }
    }

    private @Nullable WaypointHandler.Waypoint waypointAt(double x, double y) {
        if (!WorldMapModule.INSTANCE.isShowWaypoints()) {
            return null;
        }
        for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
            Vec3 position = WaypointHandler.isCategoryShown(waypoint) ? WaypointHandler.positionIn(waypoint, dimension) : null;
            if (position != null && Math.abs(screenX(position.x) - x) <= 6 && Math.abs(screenY(position.z) - y) <= 6) {
                return waypoint;
            }
        }
        return null;
    }

    // ---- input ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean doubled) {
        double x = click.x();
        double y = click.y();
        if (click.input() == InputConstants.MOUSE_BUTTON_LEFT) {
            leftDown = true;
        }
        if (overlaysOpen && menu == null && overlayPanel.covers(font, x, y)) {
            dragging = false;
            setFocused(null);
            overlayPanel.click(font, x, y, click.input(), click.hasShiftDown());
            return true;
        }
        overlayPanel.unfocus();
        if (menu != null) {
            Menu open = menu;
            menu = null;
            if (open.contains(x, y) && click.input() == InputConstants.MOUSE_BUTTON_LEFT) {
                int index = (int) ((y - open.y() - 2) / MENU_ROW);
                if (index >= 0 && index < open.entries().size()) {
                    open.entries().get(index).action().run();
                }
                return true;
            }
        }
        if (nameRequest != null) {
            if (nameField.isMouseOver(x, y)) {
                return super.mouseClicked(click, doubled);
            }
            finishName(false);
        }
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        if (y < topBar || y >= height - BOTTOM_BAR) {
            return true;
        }
        setFocused(null);
        boolean right = click.input() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (listOpen && x >= width - SIDE_WIDTH) {
            List<WaypointHandler.Waypoint> waypoints = listed();
            int index = listScroll + (int) Math.floor((y - listTop()) / ROW_HEIGHT);
            if (y >= listTop() && index < waypoints.size()) {
                WaypointHandler.Waypoint waypoint = waypoints.get(index);
                if (right) {
                    openWaypointMenu((int) x, (int) y, waypoint);
                } else {
                    Vec3 position = WaypointHandler.positionIn(waypoint, dimension);
                    centerX = position.x;
                    centerZ = position.z;
                    follow = false;
                }
            }
            return true;
        }
        if (view3d) {
            if (timelineOpen && world3d != null && (timeline.click(world3d, x, y) || timeline.covers(x, y, timelineBottom))) {
                dragging = false;
                return true;
            }
            leftMoved = false;
            leftPressX = x;
            leftPressY = y;
            dragging = click.input() == InputConstants.MOUSE_BUTTON_LEFT;
            rightDown = right;
            rightMoved = false;
            rightPressX = x;
            rightPressY = y;
            return true;
        }
        if (right) {
            WaypointHandler.Waypoint waypoint = waypointAt(x, y);
            if (waypoint != null) {
                openWaypointMenu((int) x, (int) y, waypoint);
            } else if (hoveredStructure != null) {
                openStructureMenu((int) x, (int) y, hoveredStructure);
            } else {
                openPlaceMenu((int) x, (int) y);
            }
            return true;
        }
        if (click.input() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent click, double dx, double dy) {
        if (view3d && world3d != null && (dragging || rightDown)) {
            if (rightDown) {
                rightMoved |= Math.hypot(click.x() - rightPressX, click.y() - rightPressY) > 4;
                world3d.camera.pan(dx, dy);
            } else {
                leftMoved |= Math.hypot(click.x() - leftPressX, click.y() - leftPressY) > 4;
                world3d.camera.look(dx, dy);
            }
            return true;
        }
        if (dragging) {
            follow = false;
            centerX -= dx / zoom;
            centerZ -= dy / zoom;
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        if (dragging && !leftMoved && view3d && world3d != null && click.input() == InputConstants.MOUSE_BUTTON_LEFT) {
            // A click without dragging looks at the chunk under the pointer: where it came from, what made it.
            BlockPos hit = world3d.pick(click.x(), click.y(), width, height);
            inspected = hit == null ? null : new int[]{hit.getX() >> 4, hit.getZ() >> 4};
        }
        dragging = false;
        if (rightDown && !rightMoved && view3d && world3d != null && click.input() == InputConstants.MOUSE_BUTTON_RIGHT) {
            open3dMenu((int) click.x(), (int) click.y());
        }
        rightDown = false;
        if (click.input() == InputConstants.MOUSE_BUTTON_LEFT) {
            leftDown = false;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        menu = null;
        if (overlaysOpen && overlayPanel.scroll(font, mouseX, mouseY, scrollY)) {
            return true;
        }
        if (listOpen && mouseX >= width - SIDE_WIDTH) {
            listScroll -= (int) Math.signum(scrollY);
            return true;
        }
        if (view3d) {
            if (world3d != null) {
                world3d.camera.dolly(scrollY);
            }
            return true;
        }
        // Keep the block under the cursor where it is (unless the map follows the player).
        double beforeX = worldX(mouseX);
        double beforeZ = worldZ(mouseY);
        zoom = Math.clamp(zoom * Math.pow(1.25, scrollY), minZoom(), MAX_ZOOM);
        if (!follow) {
            centerX += beforeX - worldX(mouseX);
            centerZ += beforeZ - worldZ(mouseY);
        }
        return true;
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent event) {
        if (overlaysOpen && overlayPanel.isTyping()) {
            overlayPanel.type(font, event);
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (overlaysOpen && (overlayPanel.isTyping() || event.isEscape() && menu == null && nameRequest == null)) {
            overlayPanel.key(font, event);
            return true;
        }
        if (nameRequest != null) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                finishName(true);
                return true;
            }
            if (event.isEscape()) {
                finishName(false);
                return true;
            }
            return super.keyPressed(event);
        }
        if (menu != null && event.isEscape()) {
            menu = null;
            return true;
        }
        if (view3d && world3d != null && !search.isFocused() && FlyCamera.isFlightKey(event.key())) {
            world3d.camera.press(event.key());
            return true;
        }
        if (!search.isFocused()) {
            if (event.key() == InputConstants.KEY_SPACE) {
                centerOnPlayer();
                return true;
            }
            if (WorldMapModule.INSTANCE.getKeyBinding().matches(event)) {
                onClose();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(@NotNull KeyEvent event) {
        if (world3d != null) {
            world3d.camera.release(event.key());
        }
        return super.keyReleased(event);
    }

    @Override
    public void removed() {
        stop3d();
        textures.close();
        tiles.close();
        overview.close();
        overlays.close();
        MapTracker.STORAGE.saveAll();
        MapTracker.STORAGE.trim();
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static String shortName(String dimension) {
        return dimension.substring(dimension.indexOf(':') + 1);
    }
}
