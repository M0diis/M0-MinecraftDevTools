package me.m0dii.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.m0dii.ModInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * One settings object kept in a JSON file: read on first use, created with defaults when missing, cleaned on the way
 * in and out. Not thread safe by itself; the owning settings class synchronizes.
 */
public final class JsonSettings<T> {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final String label;
    private final Class<T> type;
    private final Supplier<T> defaults;
    private final UnaryOperator<T> sanitizer;
    private T value;

    /** @param label what the file holds, for log messages. */
    public JsonSettings(Path file, String label, Class<T> type, Supplier<T> defaults, UnaryOperator<T> sanitizer) {
        this.file = file;
        this.label = label;
        this.type = type;
        this.defaults = defaults;
        this.sanitizer = sanitizer;
    }

    /** The settings, loading them first if needed. */
    public T get() {
        if (value == null) {
            load();
        }
        return value;
    }

    /** Like {@link #get()}, but cleans the settings again, for callers that edit the object in place. */
    public T sanitized() {
        value = sanitizer.apply(get());
        return value;
    }

    public void set(T newValue) {
        value = newValue;
    }

    public void updateAndSave(Runnable update) {
        get();
        update.run();
        sanitized();
        save();
    }

    public void load() {
        if (!Files.exists(file)) {
            value = defaults.get();
            save();
            return;
        }
        try {
            T loaded = GSON.fromJson(Files.readString(file), type);
            value = sanitizer.apply(loaded == null ? defaults.get() : loaded);
        } catch (Exception e) {
            ModInfo.LOGGER.error("Failed to load {}: {}", label, e.getMessage());
            ConfigFileSafety.backupUnreadable(file, e);
            value = defaults.get();
        }
    }

    public void save() {
        try {
            ConfigFileSafety.writeAtomically(file, GSON.toJson(sanitizer.apply(get())));
        } catch (IOException e) {
            ModInfo.LOGGER.error("Failed to save {}: {}", label, e.getMessage());
        }
    }
}
