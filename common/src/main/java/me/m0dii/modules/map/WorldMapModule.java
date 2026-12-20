package me.m0dii.modules.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import lombok.Setter;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Records the explored world to disk while enabled, and opens the full screen map. */
public class WorldMapModule extends Module implements PersistentSettings {
    // Before INSTANCE: its constructor reads this.
    private static final List<String> HIDDEN_AT_FIRST = List.of(
            "minecraft:mineshafts", "minecraft:buried_treasures", "minecraft:nether_fossils");
    public static final WorldMapModule INSTANCE = new WorldMapModule();

    /** Where the biome map from the seed is drawn. */
    public enum Biomes {
        OFF, UNEXPLORED, EVERYWHERE
    }

    @Getter
    @Setter
    private boolean deathWaypoints = true;
    /** Minutes after which a death marker goes by itself; 0 keeps it until you are back there. */
    @Getter
    @Setter
    private int deathExpiryMinutes = 0;
    /** Draw the world border of the dimension you are in. */
    @Getter
    @Setter
    private boolean worldBorder = true;
    /** Show blocks with their textures instead of the vanilla map colours. */
    @Getter
    @Setter
    private boolean textured = false;
    /** The 3D view: chunks shown around the camera, and how many of them the world's own generator makes. */
    @Getter
    @Setter
    private int view3dChunks = 16;
    @Getter
    @Setter
    private int view3dRealChunks = 10;
    // Overlays of the world map.
    @Getter
    @Setter
    private boolean showWaypoints = true;
    @Getter
    @Setter
    private boolean grid = false;
    @Getter
    @Setter
    private boolean slimeChunks = false;
    @Getter
    @Setter
    private boolean structures = false;
    /** Structure sets that are not marked, by id. */
    @Getter
    private final Set<String> hiddenStructures = new TreeSet<>(HIDDEN_AT_FIRST);
    @Getter
    @Setter
    private Biomes biomes = Biomes.OFF;
    @Getter
    @Setter
    private boolean spawnRanges = false;
    @Getter
    @Setter
    private boolean worldSpawn = false;
    @Getter
    @Setter
    private boolean players = true;
    @Getter
    @Setter
    private boolean hostiles = false;
    @Getter
    @Setter
    private boolean passives = false;
    @Getter
    @Setter
    private boolean items = false;
    @Getter
    @Setter
    private boolean mobHeads = true;

    private WorldMapModule() {
        super("world_map", "World Map", true);
    }

    @Override
    public void register() {
        MapTracker.register();
        registerPressedKeybind(KeybindCatalog.WORLD_MAP.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.WORLD_MAP.defaultKey(), client -> {
                    if (client.gui.screen() == null) {
                        open();
                    }
                });
    }

    public void open() {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.player != null) {
            client.gui.setScreen(new WorldMapScreen(client.gui.screen()));
        }
    }

    boolean shows(MapEntities.Kind kind) {
        return switch (kind) {
            case PLAYER -> players;
            case HOSTILE -> hostiles;
            case PASSIVE -> passives;
            case ITEM -> items;
        };
    }

    boolean wantsMobHeads() {
        return mobHeads && (hostiles || passives);
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Open world map (" + keyName(keyBinding) + ")");
        settings.add("Death waypoints: " + (deathWaypoints ? "ON" : "OFF"));
        settings.add("Textured view: " + (textured ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> open();
            case 1 -> deathWaypoints = !deathWaypoints;
            case 2 -> textured = !textured;
            default -> {
                // nothing
            }
        }
    }

    /** Gives the map the seed of a server's world (what the seed overlay's text box does). */
    public void useSeed(String world, long seed) {
        SeedWorlds.enter(world, new SeedWorlds.Entered(Long.toString(seed), SeedWorlds.entered(world).type()));
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("deathWaypoints", deathWaypoints);
        json.addProperty("textured", textured);
        json.addProperty("deathExpiryMinutes", deathExpiryMinutes);
        json.addProperty("worldBorder", worldBorder);
        JsonArray hiddenCategories = new JsonArray();
        synchronized (WaypointHandler.HIDDEN_CATEGORIES) {
            WaypointHandler.HIDDEN_CATEGORIES.forEach(hiddenCategories::add);
        }
        json.add("hiddenCategories", hiddenCategories);
        json.addProperty("view3dChunks", view3dChunks);
        json.addProperty("view3dRealChunks", view3dRealChunks);
        json.addProperty("waypoints", showWaypoints);
        json.addProperty("grid", grid);
        json.addProperty("slimeChunks", slimeChunks);
        json.addProperty("structures", structures);
        JsonArray hidden = new JsonArray();
        hiddenStructures.forEach(hidden::add);
        json.add("hiddenStructures", hidden);
        json.addProperty("biomes", biomes.name());
        json.addProperty("spawnRanges", spawnRanges);
        json.addProperty("worldSpawn", worldSpawn);
        json.addProperty("players", players);
        json.addProperty("hostiles", hostiles);
        json.addProperty("passives", passives);
        json.addProperty("items", items);
        json.addProperty("mobHeads", mobHeads);
        return json;
    }

    @Override
    public void loadSettings(JsonObject json) {
        deathWaypoints = PersistentSettings.readBoolean(json, "deathWaypoints", deathWaypoints);
        textured = PersistentSettings.readBoolean(json, "textured", textured);
        deathExpiryMinutes = PersistentSettings.readInt(json, "deathExpiryMinutes", deathExpiryMinutes, 0, 100_000);
        worldBorder = PersistentSettings.readBoolean(json, "worldBorder", worldBorder);
        if (json.has("hiddenCategories") && json.get("hiddenCategories").isJsonArray()) {
            WaypointHandler.HIDDEN_CATEGORIES.clear();
            json.getAsJsonArray("hiddenCategories").forEach(entry -> WaypointHandler.HIDDEN_CATEGORIES.add(entry.getAsString()));
        }
        view3dChunks = PersistentSettings.readInt(json, "view3dChunks", view3dChunks, 4, MapWorldView.MAX_VIEW_CHUNKS);
        view3dRealChunks = PersistentSettings.readInt(json, "view3dRealChunks", view3dRealChunks, 0, MapWorldView.MAX_VIEW_CHUNKS);
        showWaypoints = PersistentSettings.readBoolean(json, "waypoints", showWaypoints);
        grid = PersistentSettings.readBoolean(json, "grid", grid);
        slimeChunks = PersistentSettings.readBoolean(json, "slimeChunks", slimeChunks);
        structures = PersistentSettings.readBoolean(json, "structures", structures);
        if (json.has("hiddenStructures") && json.get("hiddenStructures").isJsonArray()) {
            hiddenStructures.clear();
            json.getAsJsonArray("hiddenStructures").forEach(entry -> hiddenStructures.add(entry.getAsString()));
        }
        try {
            biomes = Biomes.valueOf(PersistentSettings.readString(json, "biomes", biomes.name()));
        } catch (IllegalArgumentException ignored) {
            // keep the current choice
        }
        spawnRanges = PersistentSettings.readBoolean(json, "spawnRanges", spawnRanges);
        worldSpawn = PersistentSettings.readBoolean(json, "worldSpawn", worldSpawn);
        players = PersistentSettings.readBoolean(json, "players", players);
        hostiles = PersistentSettings.readBoolean(json, "hostiles", hostiles);
        passives = PersistentSettings.readBoolean(json, "passives", passives);
        items = PersistentSettings.readBoolean(json, "items", items);
        mobHeads = PersistentSettings.readBoolean(json, "mobHeads", mobHeads);
    }

    @Override
    public java.util.function.UnaryOperator<net.minecraft.client.gui.screens.Screen> screen() {
        return WorldMapScreen::new;
    }
}
