package me.m0dii.modules.map;

import me.m0dii.modules.macros.gui.inspector.ElementInspectorModel.Tab;
import me.m0dii.modules.macros.gui.inspector.InspectorRow;
import me.m0dii.modules.macros.gui.inspector.SidePanel;
import me.m0dii.modules.state.ModuleStateStore;
import me.m0dii.modules.waypoints.WaypointHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The settings of the world map overlays, at the side of the map. */
final class OverlayPanel extends SidePanel {
    private final WorldMapOverlays overlays;

    OverlayPanel(WorldMapOverlays overlays, Runnable close) {
        super(close);
        this.overlays = overlays;
    }

    void open(int screenWidth, int topBar) {
        reset();
        setTopInset(topBar);
        dock(true, screenWidth);
    }

    @Override
    protected String title() {
        return "Map overlays";
    }

    @Override
    protected String subtitle() {
        return "What the world map shows";
    }

    @Override
    protected List<Tab> tabs() {
        return List.of(new Tab("Map", mapRows()), new Tab("Waypoints", waypointRows()), new Tab("Mobs", mobRows()),
                new Tab("Structures", structureRows()), new Tab("Seed", seedRows()));
    }

    private static void changed() {
        ModuleStateStore.onSettingsChanged(WorldMapModule.INSTANCE);
    }

    private static InspectorRow toggle(String id, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return new InspectorRow.Toggle(id, label, get, value -> {
            set.accept(value);
            changed();
        });
    }

    private List<InspectorRow> mapRows() {
        WorldMapModule map = WorldMapModule.INSTANCE;
        List<InspectorRow> rows = new ArrayList<>();
        rows.add(new InspectorRow.Heading("Markers"));
        rows.add(toggle("waypoints", "Waypoints", map::isShowWaypoints, map::setShowWaypoints));
        rows.add(toggle("worldSpawn", "World spawn", map::isWorldSpawn, map::setWorldSpawn));
        rows.add(toggle("worldBorder", "World border", map::isWorldBorder, map::setWorldBorder));
        rows.add(toggle("spawnRanges", "Mob spawn ranges", map::isSpawnRanges, map::setSpawnRanges));
        rows.add(new InspectorRow.Hint("Circles 24, 32 and 128 blocks around you."));
        rows.add(new InspectorRow.Heading("Grid and chunks"));
        rows.add(toggle("grid", "Chunk and region grid", map::isGrid, map::setGrid));
        rows.add(toggle("slime", "Slime chunks (seed)", map::isSlimeChunks, map::setSlimeChunks));
        rows.add(new InspectorRow.Heading("Biomes (seed)"));
        WorldMapModule.Biomes[] values = WorldMapModule.Biomes.values();
        rows.add(new InspectorRow.Choice("biomes", "Show biomes", List.of("Off", "Unexplored", "Everywhere"),
                () -> map.getBiomes().ordinal(), index -> {
            map.setBiomes(values[index]);
            changed();
        }));
        rows.add(new InspectorRow.Hint("Biomes, slime chunks and structures come from the world seed, so they "
                + "also show where you have never been."));
        return rows;
    }

    private static final int[] EXPIRY_MINUTES = {0, 10, 30, 60, 360, 1440};

    private List<InspectorRow> waypointRows() {
        WorldMapModule map = WorldMapModule.INSTANCE;
        List<InspectorRow> rows = new ArrayList<>();
        rows.add(new InspectorRow.Heading("Categories"));
        rows.add(new InspectorRow.Hint("Right-click a waypoint to change its category, or use /waypoint category."));
        for (String category : WaypointHandler.categories()) {
            rows.add(toggle("cat:" + category, category, () -> !WaypointHandler.HIDDEN_CATEGORIES.contains(category),
                    shown -> WaypointHandler.setCategoryShown(category, shown)));
        }
        rows.add(new InspectorRow.Heading("Death points"));
        rows.add(toggle("death", "Mark where I die", map::isDeathWaypoints, map::setDeathWaypoints));
        rows.add(new InspectorRow.Choice("expiry", "Remove after", List.of("Never", "10 min", "30 min", "1 h", "6 h", "1 day"),
                () -> {
                    for (int i = 0; i < EXPIRY_MINUTES.length; i++) {
                        if (EXPIRY_MINUTES[i] == map.getDeathExpiryMinutes()) {
                            return i;
                        }
                    }
                    return 0;
                }, index -> {
            map.setDeathExpiryMinutes(EXPIRY_MINUTES[index]);
            changed();
        }));
        rows.add(new InspectorRow.Hint("A death point also goes when you get back to it."));
        return rows;
    }

    private List<InspectorRow> mobRows() {
        WorldMapModule map = WorldMapModule.INSTANCE;
        List<InspectorRow> rows = new ArrayList<>();
        if (!MapPermissions.entities()) {
            rows.add(new InspectorRow.Hint("This server has not opted in to entity radar, so no players or mobs "
                    + "are shown."));
        }
        rows.add(toggle("players", "Players", map::isPlayers, map::setPlayers));
        rows.add(toggle("hostiles", "Hostile mobs", map::isHostiles, map::setHostiles));
        rows.add(toggle("passives", "Other mobs", map::isPassives, map::setPassives));
        rows.add(toggle("items", "Dropped items", map::isItems, map::setItems));
        rows.add(new InspectorRow.Choice("icons", "Icons", List.of("Dots", "Heads"),
                () -> map.isMobHeads() ? 1 : 0, index -> {
            map.setMobHeads(index == 1);
            changed();
        }));
        rows.add(new InspectorRow.Hint("Only mobs the game has loaded around you can be shown."));
        return rows;
    }

    private List<InspectorRow> structureRows() {
        WorldMapModule map = WorldMapModule.INSTANCE;
        List<InspectorRow> rows = new ArrayList<>();
        rows.add(toggle("structures", "Show structures", map::isStructures, map::setStructures));
        SeedWorld world = overlays.world();
        if (world == null) {
            rows.add(new InspectorRow.Hint(SeedWorlds.singleplayer() || hasSeed()
                    ? "Preparing world generation..." : "Needs the world seed: see the Seed tab."));
            return rows;
        }
        List<Holder<StructureSet>> sets = world.structureSets();
        if (sets.isEmpty()) {
            rows.add(new InspectorRow.Hint("This world generates no structures here."));
            return rows;
        }
        rows.add(new InspectorRow.Action("all", "Show all", () -> {
            map.getHiddenStructures().clear();
            changed();
        }));
        rows.add(new InspectorRow.Action("none", "Hide all", () -> {
            sets.forEach(set -> map.getHiddenStructures().add(SeedWorld.id(set)));
            changed();
        }));
        rows.add(new InspectorRow.Heading("Kinds"));
        for (Holder<StructureSet> set : sets) {
            String id = SeedWorld.id(set);
            rows.add(toggle("set:" + id, WorldMapOverlays.pretty(id), () -> !map.getHiddenStructures().contains(id),
                    shown -> {
                        if (shown) {
                            map.getHiddenStructures().remove(id);
                        } else {
                            map.getHiddenStructures().add(id);
                        }
                    }));
        }
        return rows;
    }

    private static boolean hasSeed() {
        String world = WaypointHandler.currentWorldKey();
        return world != null && SeedWorlds.entered(world).value().isPresent();
    }

    private List<InspectorRow> seedRows() {
        List<InspectorRow> rows = new ArrayList<>();
        if (SeedWorlds.singleplayer()) {
            SeedWorld world = overlays.world();
            if (world != null) {
                rows.add(new InspectorRow.Heading("Seed of this world"));
                rows.add(new InspectorRow.Hint(Long.toString(world.seed())));
                rows.add(new InspectorRow.Action("copy", "Copy seed", () ->
                        Minecraft.getInstance().keyboardHandler.setClipboard(Long.toString(world.seed()))));
            }
            rows.add(new InspectorRow.Hint("Biomes, slime chunks and structures are exact: they come from the "
                    + "game's own world generator."));
            return rows;
        }
        String key = WaypointHandler.currentWorldKey();
        if (key == null) {
            return rows;
        }
        rows.add(new InspectorRow.Text("seed", "World seed of this server",
                () -> SeedWorlds.entered(key).seed(),
                value -> SeedWorlds.enter(key, new SeedWorlds.Entered(value, SeedWorlds.entered(key).type())),
                1, false, null));
        SeedWorlds.WorldType[] types = SeedWorlds.WorldType.values();
        rows.add(new InspectorRow.Choice("type", "World type", List.of("Default", "Large biomes", "Amplified"),
                () -> SeedWorlds.entered(key).type().ordinal(),
                index -> SeedWorlds.enter(key, new SeedWorlds.Entered(SeedWorlds.entered(key).seed(), types[index]))));
        rows.add(new InspectorRow.Hint("Remembered per server. Results are estimates for vanilla world generation: "
                + "a structure may be missing, and servers with data packs or changed generation differ."));
        return rows;
    }
}
