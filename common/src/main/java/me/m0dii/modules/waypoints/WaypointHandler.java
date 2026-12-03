package me.m0dii.modules.waypoints;

import me.m0dii.utils.ModText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.m0dii.M0DevTools;
import me.m0dii.utils.ConfigFileSafety;
import me.m0dii.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.*;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class WaypointHandler {
    private static final Path CONFIG_FILE = Platform.configDir().resolve("m0-dev-tools-waypoints.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static class Waypoint {
        public String id;
        public String name;
        public Vec3 position;
        public String dimension;
        public long createdTime;
        /**
         * The world/server this waypoint belongs to ({@code mp:<address>} or {@code sp-save:<save URI>}).
         * {@code null} for waypoints saved by older versions; those are shown everywhere until claimed
         * with {@code /waypoint claim}.
         */
        public String world;
        /** Set for the marker made where you died; those are removed once you get back there. */
        public boolean death;
        /** A label such as "Farm" or "Portal" the map can filter by; null means General. */
        public String category;
        /** Chosen RGB colour; null means the one derived from the id. */
        public Integer color;

        public Waypoint(String id, String name, Vec3 position, String dimension) {
            this.id = id;
            this.name = name;
            this.position = position;
            this.dimension = dimension;
            this.createdTime = System.currentTimeMillis();
        }

        public boolean isUnassigned() {
            return world == null || world.isBlank();
        }
    }

    public static final String GENERAL = "General";
    public static final String DEATHS = "Deaths";
    /** Categories offered when there is nothing yet to pick from. */
    public static final List<String> PRESET_CATEGORIES = List.of(GENERAL, "Home", "Farm", "Mine", "Portal", "Shop", "Danger");
    /** Categories whose waypoints are left off the maps and out of the world. Saved with the world map settings. */
    public static final Set<String> HIDDEN_CATEGORIES = Collections.synchronizedSet(new TreeSet<>());

    /** Categories made by the player (they exist even with no waypoint in them). Saved in their own file. */
    public static final Set<String> CUSTOM_CATEGORIES = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));
    private static final Path CATEGORY_FILE = Platform.configDir().resolve("m0-dev-tools-waypoint-categories.json");
    public static final int MAX_CATEGORY_NAME = 24;

    private static List<Waypoint> waypoints = new ArrayList<>();

    private static void loadCategories() {
        CUSTOM_CATEGORIES.clear();
        if (!Files.exists(CATEGORY_FILE)) {
            return;
        }
        try {
            List<String> loaded = GSON.fromJson(Files.readString(CATEGORY_FILE), new TypeToken<List<String>>() {
            }.getType());
            if (loaded != null) {
                for (String name : loaded) {
                    if (name != null && !name.isBlank() && name.length() <= MAX_CATEGORY_NAME) {
                        CUSTOM_CATEGORIES.add(name.strip());
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            ConfigFileSafety.backupUnreadable(CATEGORY_FILE, e);
        }
    }

    private static void saveCategories() {
        try {
            ConfigFileSafety.writeAtomically(CATEGORY_FILE, GSON.toJson(new ArrayList<>(CUSTOM_CATEGORIES)));
        } catch (IOException e) {
            M0DevTools.LOGGER.error("Failed to save waypoint categories: {}", e.getMessage());
        }
    }

    private static boolean isBuiltIn(String name) {
        return PRESET_CATEGORIES.stream().anyMatch(name::equalsIgnoreCase) || DEATHS.equalsIgnoreCase(name);
    }

    /** True for categories that can be renamed or deleted: everything except General, the presets and Deaths. */
    public static boolean isEditableCategory(String name) {
        return name != null && !isBuiltIn(name);
    }

    /** Makes a new empty category. Returns an error message, or {@code null} when it was created. */
    public static String addCategory(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            return "Type a category name first.";
        }
        if (name.length() > MAX_CATEGORY_NAME) {
            return "Category names are at most " + MAX_CATEGORY_NAME + " characters.";
        }
        if (categories().stream().anyMatch(name::equalsIgnoreCase)) {
            return "That category already exists.";
        }
        CUSTOM_CATEGORIES.add(name);
        saveCategories();
        return null;
    }

    /** Renames a custom category and moves its waypoints. Returns an error message, or {@code null} on success. */
    public static String renameCategory(String old, String raw) {
        String name = raw == null ? "" : raw.strip();
        if (!isEditableCategory(old)) {
            return "General, the presets and Deaths can't be renamed.";
        }
        if (name.isEmpty() || name.length() > MAX_CATEGORY_NAME) {
            return "Type a new name (1-" + MAX_CATEGORY_NAME + " characters).";
        }
        if (!name.equalsIgnoreCase(old) && categories().stream().anyMatch(name::equalsIgnoreCase)) {
            return "That category already exists.";
        }
        for (Waypoint waypoint : waypoints) {
            if (old.equalsIgnoreCase(waypoint.category)) {
                waypoint.category = name;
            }
        }
        CUSTOM_CATEGORIES.removeIf(old::equalsIgnoreCase);
        CUSTOM_CATEGORIES.add(name);
        if (HIDDEN_CATEGORIES.remove(old)) {
            HIDDEN_CATEGORIES.add(name);
        }
        saveWaypoints();
        saveCategories();
        return null;
    }

    /** Deletes a custom category; its waypoints go back to General. Returns an error message, or {@code null}. */
    public static String deleteCategory(String name) {
        if (!isEditableCategory(name)) {
            return "General, the presets and Deaths can't be deleted.";
        }
        for (Waypoint waypoint : waypoints) {
            if (name.equalsIgnoreCase(waypoint.category)) {
                waypoint.category = null;
            }
        }
        CUSTOM_CATEGORIES.removeIf(name::equalsIgnoreCase);
        HIDDEN_CATEGORIES.remove(name);
        saveWaypoints();
        saveCategories();
        return null;
    }

    /** Puts one waypoint in a category (any waypoint of the current world). */
    public static boolean assignCategory(Waypoint waypoint, String category) {
        return waypoint != null && setCategory(waypoint.id, category);
    }

    /** The waypoint's opaque RGB colour: the chosen one, else a stable one from its id. */
    public static int colorOf(Waypoint waypoint) {
        return waypoint.color != null ? waypoint.color & 0xFFFFFF : WaypointMath.colorFor(waypoint.id) & 0xFFFFFF;
    }

    /** Sets (or with null resets) the colour of a waypoint. */
    public static boolean setColor(String id, Integer rgb) {
        for (Waypoint waypoint : getWaypoints()) {
            if (waypoint.id.equals(id)) {
                waypoint.color = rgb == null ? null : rgb & 0xFFFFFF;
                saveWaypoints();
                return true;
            }
        }
        return false;
    }

    public static String categoryOf(Waypoint waypoint) {
        if (waypoint.death) {
            return DEATHS;
        }
        return waypoint.category == null || waypoint.category.isBlank() ? GENERAL : waypoint.category;
    }

    /** False when the category of the waypoint is switched off. */
    public static boolean isCategoryShown(Waypoint waypoint) {
        return HIDDEN_CATEGORIES.isEmpty() || !HIDDEN_CATEGORIES.contains(categoryOf(waypoint));
    }

    /** Every category in use in this world plus the presets, in a stable order. */
    public static List<String> categories() {
        Set<String> all = new LinkedHashSet<>(PRESET_CATEGORIES);
        synchronized (CUSTOM_CATEGORIES) {
            all.addAll(CUSTOM_CATEGORIES);
        }
        List<String> used = new ArrayList<>();
        for (Waypoint waypoint : getWaypoints()) {
            String category = categoryOf(waypoint);
            if (!all.contains(category) && !used.contains(category)) {
                used.add(category);
            }
        }
        used.sort(String.CASE_INSENSITIVE_ORDER);
        all.addAll(used);
        all.add(DEATHS);
        return List.copyOf(all);
    }

    public static boolean setCategory(String id, String category) {
        Waypoint waypoint = findWaypointById(id);
        String clean = category == null ? "" : category.strip();
        if (waypoint == null || waypoint.death || clean.isEmpty() || clean.length() > 24) {
            return false;
        }
        waypoint.category = clean.equalsIgnoreCase(GENERAL) ? null : clean;
        saveWaypoints();
        return true;
    }

    /** Moves a waypoint to the next category in {@link #categories()}. */
    public static String cycleCategory(Waypoint waypoint) {
        if (waypoint.death) {
            return DEATHS;
        }
        List<String> all = new ArrayList<>(categories());
        all.remove(DEATHS);
        int next = (all.indexOf(categoryOf(waypoint)) + 1) % all.size();
        waypoint.category = GENERAL.equals(all.get(next)) ? null : all.get(next);
        saveWaypoints();
        return all.get(next);
    }

    public static void setCategoryShown(String category, boolean shown) {
        if (shown) {
            HIDDEN_CATEGORIES.remove(category);
        } else {
            HIDDEN_CATEGORIES.add(category);
        }
    }

    public static void register() {
        loadCategories();
        loadWaypoints();
    }

    /** Waypoints for the world you are in (plus unassigned legacy ones). Edits to the entries are saved by {@link #saveWaypoints()}. */
    public static List<Waypoint> getWaypoints() {
        String world = currentWorldKey();
        List<Waypoint> visible = new ArrayList<>();
        for (Waypoint waypoint : waypoints) {
            if (isVisibleIn(waypoint, world)) {
                visible.add(waypoint);
            }
        }
        return visible;
    }

    /** Every saved waypoint, across all worlds and servers. */
    public static List<Waypoint> getAllWaypoints() {
        return List.copyOf(waypoints);
    }

    static boolean isVisibleIn(Waypoint waypoint, String worldKey) {
        return waypoint != null && (waypoint.isUnassigned() || Objects.equals(waypoint.world, worldKey));
    }

    public static void loadWaypoints() {
        if (!Files.exists(CONFIG_FILE)) {
            saveWaypoints();
            return;
        }

        try {
            String json = Files.readString(CONFIG_FILE);
            TypeToken<List<Waypoint>> typeToken = new TypeToken<>() {
            };
            List<Waypoint> loadedWaypoints = GSON.fromJson(json, typeToken.getType());
            List<Waypoint> valid = new ArrayList<>();
            if (loadedWaypoints != null) {
                for (Waypoint waypoint : loadedWaypoints) {
                    if (waypoint != null && waypoint.id != null && waypoint.position != null) {
                        if (waypoint.name == null) {
                            waypoint.name = "Waypoint";
                        }
                        if (waypoint.dimension == null) {
                            waypoint.dimension = "minecraft:overworld";
                        }
                        valid.add(waypoint);
                    }
                }
            }
            waypoints = valid;
        } catch (IOException | RuntimeException e) {
            // RuntimeException covers malformed JSON. Keep a copy of the file before anything overwrites it.
            ConfigFileSafety.backupUnreadable(CONFIG_FILE, e);
            waypoints = new ArrayList<>();
        }
    }

    public static void saveWaypoints() {
        try {
            ConfigFileSafety.writeAtomically(CONFIG_FILE, GSON.toJson(waypoints));
        } catch (IOException e) {
            M0DevTools.LOGGER.error("Failed to save waypoints: {}", e.getMessage());
        }
    }

    /**
     * Identifies the current world: the server address in multiplayer, the save directory in singleplayer.
     * Returns {@code null} when not in a world.
     */
    public static String currentWorldKey() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return null;
        }
        // Called every frame by the renderer; the answer only changes when the level object changes.
        if (client.level == cachedKeyLevel && cachedKey != null) {
            return cachedKey;
        }
        cachedKey = computeWorldKey(client);
        cachedKeyLevel = client.level;
        return cachedKey;
    }

    private static Object cachedKeyLevel;
    private static String cachedKey;

    private static String computeWorldKey(Minecraft client) {
        if (client.getSingleplayerServer() != null) {
            return WorldKeys.singleplayer(client.getSingleplayerServer().getWorldPath(LevelResource.ROOT));
        }
        Object serverData = client.getCurrentServer();
        String address = serverData == null ? null : readStringField(serverData, "ip");
        if (address == null || address.isBlank()) {
            return "mp:unknown";
        }
        return "mp:" + address.trim().toLowerCase(Locale.ROOT);
    }

    private static String readStringField(Object target, String fieldName) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                Object value = field.get(target);
                return value == null ? null : value.toString();
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    public static void addWaypoint() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }

        Vec3 pos = new Vec3(client.player.getX(), client.player.getY(), client.player.getZ());
        String dimension = client.level.dimension().identifier().toString();
        String id = UUID.randomUUID().toString().substring(0, 8);
        String name = "Waypoint " + (getWaypoints().size() + 1);

        Waypoint waypoint = new Waypoint(id, name, pos, dimension);
        waypoint.world = currentWorldKey();
        waypoints.add(waypoint);
        saveWaypoints();

        client.player.sendSystemMessage(ModText.line("Waypoints", String.format(Locale.ROOT,
                "Added %s at %.0f %.0f %.0f", name, pos.x, pos.y, pos.z)));
    }

    /** Adds a waypoint at a chosen place in the current world (world map). Returns {@code null} outside a world. */
    public static Waypoint addWaypointAt(String name, Vec3 position, String dimension) {
        String world = currentWorldKey();
        if (world == null) {
            return null;
        }
        Waypoint waypoint = new Waypoint(UUID.randomUUID().toString().substring(0, 8), name, position, dimension);
        waypoint.world = world;
        waypoints.add(waypoint);
        saveWaypoints();
        return waypoint;
    }

    /** Adds a death marker, dropping the oldest ones of this world beyond {@code kept}. */
    public static void addDeathWaypoint(String name, Vec3 position, String dimension, int kept) {
        Waypoint added = addWaypointAt(name, position, dimension);
        if (added == null) {
            return;
        }
        added.death = true;
        List<Waypoint> deaths = new ArrayList<>(getWaypoints().stream().filter(w -> w.death).toList());
        if (deaths.size() > kept) {
            waypoints.removeAll(deaths.subList(0, deaths.size() - kept));
        }
        saveWaypoints();
    }

    /** Removes the matching waypoints of the current world without a chat message. */
    public static void removeWaypoints(java.util.function.Predicate<Waypoint> filter) {
        String world = currentWorldKey();
        if (waypoints.removeIf(waypoint -> isVisibleIn(waypoint, world) && filter.test(waypoint))) {
            saveWaypoints();
        }
    }

    /** Assigns all legacy (unassigned) waypoints to the current world. */
    public static void claimUnassignedWaypoints() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        String world = currentWorldKey();
        int claimed = 0;
        for (Waypoint waypoint : waypoints) {
            if (waypoint.isUnassigned()) {
                waypoint.world = world;
                claimed++;
            }
        }
        if (claimed > 0) {
            saveWaypoints();
        }
        client.player.sendSystemMessage(ModText.line("Waypoints", claimed == 0
                ? "No unassigned waypoints."
                : "Moved " + claimed + " older waypoint(s) to this world."));
    }

    private static final int LIST_PAGE = 6;

    public static void listWaypoints() {
        listWaypoints(1);
    }

    /** One page of the current world's waypoints, nearest first. */
    public static void listWaypoints(int requestedPage) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }

        String dimension = client.level.dimension().identifier().toString();
        Vec3 here = client.player.position();
        List<Waypoint> visible = new ArrayList<>(getWaypoints());
        if (visible.isEmpty()) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "None saved for this world yet. /waypoint add"));
            return;
        }
        // Waypoints of this dimension first, each group by distance.
        visible.sort(java.util.Comparator.<Waypoint, Boolean>comparing(w -> !w.dimension.equals(dimension))
                .thenComparingDouble(w -> here.distanceToSqr(w.position)));
        int pages = Math.ceilDiv(visible.size(), LIST_PAGE);
        int page = Math.clamp(requestedPage, 1, pages);

        MutableComponent message = Component.empty().append(ModText.heading("Waypoints", visible.size() + " saved"));
        boolean anyUnassigned = false;
        for (Waypoint wp : visible.subList((page - 1) * LIST_PAGE, Math.min(visible.size(), page * LIST_PAGE))) {
            anyUnassigned |= wp.isUnassigned();
            boolean sameDimension = wp.dimension.equals(dimension);
            String where = sameDimension ? String.format(Locale.ROOT, "%.0fm", here.distanceTo(wp.position))
                    : wp.dimension.substring(wp.dimension.lastIndexOf(':') + 1).replace('_', ' ');
            message.append("\n")
                    .append(ModText.colored("■ ", colorOf(wp)))
                    .append(ModText.colored(wp.name, ModText.TEXT))
                    .append(ModText.colored("  " + where, ModText.ACCENT))
                    .append(ModText.colored(wp.isUnassigned() ? "  any world" : "", ModText.DIM))
                    .append("\n   ")
                    .append(ModText.colored(String.format(Locale.ROOT, "%.0f %.0f %.0f  ", wp.position.x, wp.position.y,
                            wp.position.z), ModText.MUTED))
                    .append(ModText.button("tp", ModText.SUCCESS, new ClickEvent.RunCommand("/waypoint tp " + wp.id),
                            "Teleport to " + wp.name + " (needs /tp permission, or creative in singleplayer)"))
                    .append(" ")
                    .append(ModText.button("track", ModText.ACCENT, new ClickEvent.RunCommand("/waypoint track " + wp.id),
                            "Show an arrow to this waypoint on the HUD"))
                    .append(" ")
                    .append(ModText.button("rename", ModText.ARGUMENT,
                            new ClickEvent.SuggestCommand("/waypoint rename " + wp.id + " "),
                            "Type the new name after the command"))
                    .append(" ")
                    .append(ModText.button("✕", ModText.DANGER,
                            new ClickEvent.SuggestCommand("/waypoint delete " + wp.id),
                            "Puts the delete command in the chat box; press Enter to confirm"));
        }

        if (pages > 1) {
            message.append("\n")
                    .append(pageButton("◀ previous", page - 1, page > 1))
                    .append(ModText.colored("  page " + page + "/" + pages + "  ", ModText.MUTED))
                    .append(pageButton("next ▶", page + 1, page < pages));
        }
        if (anyUnassigned) {
            message.append("\n")
                    .append(ModText.colored("\"any world\" ones come from an older version ", ModText.MUTED))
                    .append(ModText.button("move them here", ModText.ACCENT,
                            new ClickEvent.SuggestCommand("/waypoint claim"),
                            "Assigns every \"any world\" waypoint to the world you are in"));
        }
        client.player.sendSystemMessage(message);
    }

    private static Component pageButton(String label, int page, boolean active) {
        return active ? ModText.button(label, ModText.ACCENT, new ClickEvent.RunCommand("/waypoint list " + page),
                "Page " + page) : ModText.colored("[" + label + "]", ModText.DIM);
    }

    public static void teleportToWaypoint(String waypointId) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }

        Waypoint waypoint = findWaypointById(waypointId);
        if (waypoint == null) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Unknown waypoint."));
            return;
        }

        String here = client.level.dimension().identifier().toString();
        boolean sameDimension = waypoint.dimension.equals(here);
        String coords = String.format(Locale.ROOT, "%.2f %.2f %.2f", waypoint.position.x, waypoint.position.y, waypoint.position.z);

        // Prefer the server's /tp when this player may use it: it works on servers and across dimensions.
        if (serverHasCommand(client, "tp") && (sameDimension || serverHasCommand(client, "execute"))) {
            String command = sameDimension
                    ? "tp @s " + coords
                    : "execute in " + waypoint.dimension + " run tp @s " + coords;
            client.player.connection.sendCommand(command);
            client.player.sendOverlayMessage(ModText.line("Waypoints", "Teleporting to " + waypoint.name));
            return;
        }

        if (!sameDimension) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Cannot teleport: it is in " + waypoint.dimension
                    + " and you don't have /tp here."));
            return;
        }

        // Singleplayer without cheats: moving the client is accepted by the integrated server.
        if (client.getSingleplayerServer() != null && client.player.getAbilities().instabuild) {
            client.player.setPos(waypoint.position.x, waypoint.position.y, waypoint.position.z);
            client.player.sendOverlayMessage(ModText.line("Waypoints", "Teleported to " + waypoint.name));
            return;
        }

        client.player.sendSystemMessage(ModText.line("Waypoints", "Cannot use /tp here. Follow it with /waypoint track "
                + waypoint.id));
    }

    /** True when the server sent this player a command tree containing {@code name}, i.e. they may run it. */
    public static boolean serverHasCommand(Minecraft client, String name) {
        try {
            return client.getConnection() != null
                    && client.getConnection().getCommands() != null
                    && client.getConnection().getCommands().getRoot().getChild(name) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- tracking & other dimensions --------------------------------------------------------------------------

    private static String trackedId;

    /** The waypoint shown in the HUD arrow, if any (and still visible in this world). */
    public static Waypoint getTracked() {
        if (trackedId == null) {
            return null;
        }
        return findWaypointById(trackedId);
    }

    public static void track(String idOrNearest) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }
        if ("off".equalsIgnoreCase(idOrNearest) || "none".equalsIgnoreCase(idOrNearest)) {
            trackedId = null;
            client.player.sendOverlayMessage(Component.literal("Stopped tracking waypoints"));
            return;
        }
        Waypoint target = "nearest".equalsIgnoreCase(idOrNearest) ? nearestVisible() : findWaypointById(idOrNearest);
        if (target == null) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Unknown waypoint here."));
            return;
        }
        trackedId = target.id;
        client.player.sendOverlayMessage(ModText.line("Waypoints", "Tracking " + target.name));
    }

    private static Waypoint nearestVisible() {
        Minecraft client = Minecraft.getInstance();
        String here = client.level.dimension().identifier().toString();
        Vec3 me = new Vec3(client.player.getX(), client.player.getY(), client.player.getZ());
        Waypoint best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Waypoint waypoint : getWaypoints()) {
            Vec3 pos = positionIn(waypoint, here);
            if (pos == null) {
                continue;
            }
            double distance = pos.distanceToSqr(me);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = waypoint;
            }
        }
        return best;
    }

    /**
     * Where the waypoint is from the point of view of {@code dimension}: its own position in the same dimension,
     * the matching nether/overworld coordinates across the nether link, or {@code null}.
     */
    public static Vec3 positionIn(Waypoint waypoint, String dimension) {
        double scale = WaypointMath.scale(waypoint.dimension, dimension);
        if (scale == 0.0) {
            return null;
        }
        if (scale == 1.0) {
            return waypoint.position;
        }
        return new Vec3(waypoint.position.x * scale, waypoint.position.y, waypoint.position.z * scale);
    }

    public static void deleteWaypoint(String waypointId) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        Waypoint waypoint = findWaypointById(waypointId);
        if (waypoint == null) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Unknown waypoint."));
            return;
        }

        waypoints.removeIf(wp -> wp.id.equals(waypointId));
        saveWaypoints();

        // Success message
        client.player.sendSystemMessage(ModText.line("Waypoints", "Deleted " + waypoint.name));
    }

    public static void renameWaypoint(String waypointId, String newName) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        Waypoint waypoint = findWaypointById(waypointId);
        if (waypoint == null) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Unknown waypoint."));
            return;
        }

        String trimmed = newName == null ? "" : newName.trim();
        if (trimmed.isEmpty()) {
            client.player.sendSystemMessage(ModText.line("Waypoints", "Type a name after the command."));
            return;
        }

        String oldName = waypoint.name;
        waypoint.name = trimmed;
        saveWaypoints();

        // Success message
        client.player.sendSystemMessage(ModText.line("Waypoints",
                "Renamed " + oldName + " to " + waypoint.name));
    }

    /** Looks a waypoint up among the ones visible in the current world, so ids from other worlds can't be touched. */
    private static Waypoint findWaypointById(String id) {
        String world = currentWorldKey();
        return waypoints.stream()
                .filter(wp -> wp.id.equals(id) && isVisibleIn(wp, world))
                .findFirst()
                .orElse(null);
    }
}
