package me.m0dii.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Stores the {@link Setting} fields of a class as one JSON object keyed by field name. A value that is missing or
 * unreadable keeps what the field holds, and out of range numbers are clamped.
 */
public final class ConfigFile {
    private static final Logger LOGGER = LogManager.getLogger("m0-dev-tools");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ConfigFile() {
    }

    public static void load(Class<?> type, Path file) {
        if (!Files.exists(file)) {
            save(type, file);
            return;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOGGER.warn("Could not read {}, keeping the current settings: {}", file, e.toString());
            backUp(file);
            return;
        }
        for (Field field : type.getDeclaredFields()) {
            Setting setting = field.getAnnotation(Setting.class);
            JsonElement element = setting == null ? null : json.get(field.getName());
            if (element != null && !element.isJsonNull()) {
                read(field, setting, element);
            }
        }
    }

    public static synchronized void save(Class<?> type, Path file) {
        JsonObject json = new JsonObject();
        try {
            for (Field field : type.getDeclaredFields()) {
                if (field.isAnnotationPresent(Setting.class) && Modifier.isStatic(field.getModifiers())) {
                    json.add(field.getName(), GSON.toJsonTree(field.get(null), field.getType()));
                }
            }
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            // Written next to the target first, so a crash while writing cannot leave half a file.
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(json), StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | IllegalAccessException | IllegalArgumentException e) {
            LOGGER.warn("Could not save {}: {}", file, e.toString());
        }
    }

    /** The value limited to the range of the setting, boxed as the type of the field. */
    public static Object clamp(Class<?> type, Setting setting, double value) {
        double limited = setting.max() > setting.min() ? Math.clamp(value, setting.min(), setting.max()) : value;
        if (type == int.class) {
            return (int) Math.round(limited);
        }
        if (type == float.class) {
            return (float) limited;
        }
        return limited;
    }

    private static void read(Field field, Setting setting, JsonElement element) {
        Class<?> type = field.getType();
        try {
            Object value;
            if (type == int.class && setting.max() <= setting.min()) {
                // A color is an int without a range and must keep all of its bits.
                value = element.getAsInt();
            } else if (type == int.class || type == double.class || type == float.class) {
                double number = element.getAsDouble();
                if (!Double.isFinite(number)) {
                    return;
                }
                value = clamp(type, setting, number);
            } else if (type == boolean.class) {
                if (!element.getAsJsonPrimitive().isBoolean()) {
                    return;
                }
                value = element.getAsBoolean();
            } else {
                // Unknown enum constants come back as null.
                value = GSON.fromJson(element, type);
            }
            if (value != null) {
                field.set(null, value);
            }
        } catch (IllegalAccessException | RuntimeException e) {
            LOGGER.warn("Ignoring the setting {}: {}", field.getName(), e.toString());
        }
    }

    private static void backUp(Path file) {
        try {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("Could not back up {}: {}", file, e.toString());
        }
    }
}
