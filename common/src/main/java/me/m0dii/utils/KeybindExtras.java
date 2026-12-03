package me.m0dii.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.M0DevTools;
import me.m0dii.platform.Platform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Extra keys for game actions: the key of an action in the Controls screen stays as it is, and any number of further
 * keys or mouse buttons trigger the same action. Saved next to the other settings of this mod.
 */
public final class KeybindExtras {
    private static final Path FILE = Platform.configDir().resolve("m0-dev-tools-extra-keybinds.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Action name (such as {@code key.attack}) to the saved names of its extra keys. */
    private static final Map<String, List<String>> BY_ACTION = new TreeMap<>();
    private static volatile Map<InputConstants.Key, List<KeyMapping>> byKey = Map.of();
    private static volatile boolean dirty = true;
    private static boolean loaded;

    private KeybindExtras() {
    }

    public static synchronized void load() {
        loaded = true;
        BY_ACTION.clear();
        if (Files.exists(FILE)) {
            try {
                Map<String, List<String>> read = GSON.fromJson(Files.readString(FILE),
                        new TypeToken<Map<String, List<String>>>() {
                        }.getType());
                if (read != null) {
                    read.forEach((action, keys) -> {
                        if (action != null && keys != null && !keys.isEmpty()) {
                            BY_ACTION.put(action, new ArrayList<>(keys));
                        }
                    });
                }
            } catch (IOException | RuntimeException e) {
                ConfigFileSafety.backupUnreadable(FILE, e);
            }
        }
        dirty = true;
    }

    private static void save() {
        try {
            ConfigFileSafety.writeAtomically(FILE, GSON.toJson(new LinkedHashMap<>(BY_ACTION)));
        } catch (IOException e) {
            M0DevTools.LOGGER.warn("Could not save the extra keybinds: {}", e.getMessage());
        }
    }

    private static InputConstants.Key parse(String name) {
        try {
            InputConstants.Key key = InputConstants.getKey(name);
            return key == null || key.equals(InputConstants.UNKNOWN) ? null : key;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The keys that also trigger this action. */
    public static synchronized List<InputConstants.Key> keysOf(KeyMapping mapping) {
        List<InputConstants.Key> keys = new ArrayList<>();
        for (String name : BY_ACTION.getOrDefault(mapping.getName(), List.of())) {
            InputConstants.Key key = parse(name);
            if (key != null) {
                keys.add(key);
            }
        }
        return keys;
    }

    /** Every action with extra keys, and those keys. */
    public static synchronized Map<KeyMapping, List<InputConstants.Key>> all() {
        Map<KeyMapping, List<InputConstants.Key>> result = new LinkedHashMap<>();
        for (String action : BY_ACTION.keySet()) {
            KeyMapping mapping = KeyMapping.get(action);
            if (mapping != null) {
                List<InputConstants.Key> keys = keysOf(mapping);
                if (!keys.isEmpty()) {
                    result.put(mapping, keys);
                }
            }
        }
        return result;
    }

    /** Adds a key to an action. Returns why it could not, or null. */
    public static synchronized String add(KeyMapping mapping, InputConstants.Key key) {
        if (key == null || key.equals(InputConstants.UNKNOWN)) {
            return "That is not a key.";
        }
        if (mapping.matches(key)) {
            return "That is already the key of " + mapping.getName() + ".";
        }
        List<String> keys = BY_ACTION.computeIfAbsent(mapping.getName(), k -> new ArrayList<>());
        if (keys.contains(key.getName())) {
            return "That key is already an extra key of this action.";
        }
        keys.add(key.getName());
        dirty = true;
        save();
        return null;
    }

    public static synchronized boolean remove(KeyMapping mapping, InputConstants.Key key) {
        List<String> keys = BY_ACTION.get(mapping.getName());
        if (keys == null || !keys.remove(key.getName())) {
            return false;
        }
        if (keys.isEmpty()) {
            BY_ACTION.remove(mapping.getName());
        }
        dirty = true;
        save();
        return true;
    }

    /** What the key handler asks for each press: the actions that this key triggers as an extra key. */
    public static List<KeyMapping> mappingsFor(InputConstants.Key key) {
        if (!loaded) {
            load();
        }
        if (BY_ACTION.isEmpty()) {
            return List.of();
        }
        if (dirty) {
            rebuild();
        }
        List<KeyMapping> mappings = byKey.get(key);
        return mappings == null ? List.of() : mappings;
    }

    private static synchronized void rebuild() {
        Map<InputConstants.Key, List<KeyMapping>> next = new HashMap<>();
        for (Map.Entry<KeyMapping, List<InputConstants.Key>> entry : all().entrySet()) {
            for (InputConstants.Key key : entry.getValue()) {
                // An action whose own key is this one fires through the normal path.
                if (!entry.getKey().matches(key)) {
                    next.computeIfAbsent(key, k -> new ArrayList<>()).add(entry.getKey());
                }
            }
        }
        byKey = next;
        dirty = false;
    }

    /** Frees the key of an action, so it no longer clashes with another one. */
    public static void unbind(KeyMapping mapping) {
        Minecraft client = Minecraft.getInstance();
        mapping.setKey(InputConstants.UNKNOWN);
        KeyMapping.resetMapping();
        if (client.options != null) {
            client.options.save();
        }
    }
}
