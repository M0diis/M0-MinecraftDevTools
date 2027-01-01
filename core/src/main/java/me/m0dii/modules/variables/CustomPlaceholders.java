package me.m0dii.modules.variables;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.m0dii.ModInfo;
import me.m0dii.platform.Platform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Placeholders you define yourself: a name and a template, e.g. {@code my.hp} = {@code {hp}/{max_hp}}. */
public final class CustomPlaceholders {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.\\-]{0,63}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {
    }.getType();
    private static final Map<String, String> DEFS = new LinkedHashMap<>();
    private static boolean loaded;

    private CustomPlaceholders() {
    }

    public static boolean validName(@Nullable String name) {
        return name != null && NAME.matcher(name).matches() && !name.startsWith("var.");
    }

    private static Path file() {
        return Platform.configDir().resolve("m0-dev-tools-placeholders.json");
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = file();
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            Map<String, String> read = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), MAP_TYPE);
            if (read != null) {
                read.forEach((k, v) -> {
                    if (validName(k) && v != null) {
                        DEFS.put(k, v);
                    }
                });
            }
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not read {}: {}", path, e.toString());
            ConfigFileSafety.backupUnreadable(path, e);
        }
    }

    public static synchronized @Nullable String template(@NotNull String name) {
        ensureLoaded();
        return DEFS.get(name);
    }

    public static synchronized @NotNull Map<String, String> all() {
        ensureLoaded();
        return new TreeMap<>(DEFS);
    }

    public static synchronized boolean define(@NotNull String name, @NotNull String template) {
        ensureLoaded();
        if (!validName(name) || template.length() > 2000 || DEFS.size() >= 200 && !DEFS.containsKey(name)) {
            return false;
        }
        DEFS.put(name, template);
        save();
        return true;
    }

    public static synchronized boolean remove(@NotNull String name) {
        ensureLoaded();
        boolean removed = DEFS.remove(name) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    private static void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            ConfigFileSafety.writeAtomically(path, GSON.toJson(DEFS, MAP_TYPE));
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not save custom placeholders: {}", e.toString());
        }
    }
}
