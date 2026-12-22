package me.m0dii.modules.scripting;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Scripts pinned to the top of the Scripts tab; kept in a small file next to the scripts. */
public final class ScriptPins {
    private static final Path FILE = Paths.get("config/m0-dev-tools/script_pins.json");
    private static final Gson GSON = new Gson();
    private static final Set<String> PINS = new LinkedHashSet<>();
    private static boolean loaded;

    private ScriptPins() {
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            if (Files.exists(FILE)) {
                List<String> names = GSON.fromJson(Files.readString(FILE), new TypeToken<List<String>>() {
                }.getType());
                if (names != null) {
                    PINS.addAll(names);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // a damaged file just means no pins
        }
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            ConfigFileSafety.writeAtomically(FILE, GSON.toJson(new ArrayList<>(PINS)));
        } catch (IOException ignored) {
            // pins are a convenience; losing them is not worth an error
        }
    }

    /** Pinned scripts that still exist, in the order they were pinned. */
    public static synchronized List<String> list() {
        load();
        List<String> out = new ArrayList<>();
        for (String name : PINS) {
            if (ScriptStorage.exists(name)) {
                out.add(name);
            }
        }
        return out;
    }

    public static synchronized boolean isPinned(String name) {
        load();
        return PINS.contains(name);
    }

    /** Pins or unpins; returns whether the script is pinned afterwards. */
    public static synchronized boolean toggle(String name) {
        load();
        boolean pinned = PINS.add(name);
        if (!pinned) {
            PINS.remove(name);
        }
        save();
        return pinned;
    }

    static synchronized void renamed(String oldName, String newName) {
        load();
        if (PINS.remove(oldName)) {
            PINS.add(newName);
            save();
        }
    }

    public static synchronized void remove(String name) {
        load();
        if (PINS.remove(name)) {
            save();
        }
    }
}
