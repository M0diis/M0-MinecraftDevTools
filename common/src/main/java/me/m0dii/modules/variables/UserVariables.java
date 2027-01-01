package me.m0dii.modules.variables;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.m0dii.ModInfo;
import me.m0dii.modules.automation.AutomationEvent;
import me.m0dii.modules.automation.AutomationEventType;
import me.m0dii.modules.automation.EventBus;
import me.m0dii.platform.Platform;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Named values that survive restarts and are shared by rules, macros, scripts and the HUD: read them with
 * {@code {var.name}}, change them with the Set variable action, {@code /var} or {@code m0.vars}. Values are text; the
 * helpers parse numbers when needed. Changing a value posts a Variable changed automation event.
 */
public final class UserVariables {
    public static final int MAX_VARIABLES = 1000;
    public static final int MAX_VALUE_LENGTH = 4096;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.\\-]{1,64}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {
    }.getType();
    private static final long SAVE_DELAY_MS = 2000L;

    private static final Map<String, String> VALUES = new LinkedHashMap<>();
    private static boolean loaded;
    private static boolean dirty;
    private static long dirtyAt;

    private UserVariables() {
    }

    public static boolean validName(@Nullable String name) {
        return name != null && NAME.matcher(name).matches();
    }

    private static Path file() {
        return Platform.configDir().resolve("m0-dev-tools-variables.json");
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
                    if (validName(k) && v != null && VALUES.size() < MAX_VARIABLES) {
                        VALUES.put(k, clip(v));
                    }
                });
            }
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not read {}: {}", path, e.toString());
            ConfigFileSafety.backupUnreadable(path, e);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(UserVariables::saveNow, "m0-variables-save"));
    }

    private static String clip(String value) {
        return value.length() > MAX_VALUE_LENGTH ? value.substring(0, MAX_VALUE_LENGTH) : value;
    }

    public static synchronized @Nullable String get(@NotNull String name) {
        ensureLoaded();
        return VALUES.get(name);
    }

    public static synchronized @NotNull String get(@NotNull String name, @NotNull String fallback) {
        String value = get(name);
        return value == null ? fallback : value;
    }

    public static synchronized boolean has(@NotNull String name) {
        ensureLoaded();
        return VALUES.containsKey(name);
    }

    public static synchronized @NotNull Map<String, String> all() {
        ensureLoaded();
        return new TreeMap<>(VALUES);
    }

    /** Sets a value; returns false when the name is invalid or the limit is reached. */
    public static boolean set(@NotNull String name, @NotNull String value) {
        if (!validName(name)) {
            return false;
        }
        String old;
        String next = clip(value);
        synchronized (UserVariables.class) {
            ensureLoaded();
            if (!VALUES.containsKey(name) && VALUES.size() >= MAX_VARIABLES) {
                return false;
            }
            old = VALUES.put(name, next);
            if (next.equals(old)) {
                return true;
            }
            markDirty();
        }
        announce(name, old, next);
        return true;
    }

    public static boolean remove(@NotNull String name) {
        String old;
        synchronized (UserVariables.class) {
            ensureLoaded();
            old = VALUES.remove(name);
            if (old == null) {
                return false;
            }
            markDirty();
        }
        announce(name, old, "");
        return true;
    }

    public static synchronized int clear() {
        ensureLoaded();
        int count = VALUES.size();
        VALUES.clear();
        markDirty();
        return count;
    }

    /** Adds {@code delta} to a numeric variable (missing or non-numeric counts as 0) and returns the new value. */
    public static double add(@NotNull String name, double delta) {
        double current = number(name, 0.0D);
        double next = current + delta;
        set(name, format(next));
        return next;
    }

    public static boolean toggle(@NotNull String name) {
        boolean next = !truthy(get(name, "false"));
        set(name, Boolean.toString(next));
        return next;
    }

    public static double number(@NotNull String name, double fallback) {
        String value = get(name);
        if (value == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static boolean truthy(@Nullable String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        return v.equals("true") || v.equals("1") || v.equals("yes") || v.equals("on");
    }

    public static String format(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /**
     * Applies the argument of a Set variable action: {@code +=5}, {@code -=1}, {@code toggle}, {@code delete} or a plain
     * value. Returns a description of what happened, or null when the name is invalid.
     */
    public static @Nullable String apply(@NotNull String name, @NotNull String argument) {
        if (!validName(name)) {
            return null;
        }
        String arg = argument.trim();
        if (arg.equalsIgnoreCase("toggle")) {
            return name + " = " + toggle(name);
        }
        if (arg.equalsIgnoreCase("delete") || arg.equalsIgnoreCase("remove")) {
            remove(name);
            return name + " removed";
        }
        if ((arg.startsWith("+=") || arg.startsWith("-=")) && arg.length() > 2) {
            try {
                double amount = Double.parseDouble(arg.substring(2).trim());
                return name + " = " + format(add(name, arg.charAt(0) == '-' ? -amount : amount));
            } catch (NumberFormatException ignored) {
                // not a number: store it as text below
            }
        }
        return set(name, argument) ? name + " = " + argument : null;
    }

    private static void markDirty() {
        if (!dirty) {
            dirty = true;
            dirtyAt = System.currentTimeMillis();
        }
    }

    /** Called every client tick; writes the file shortly after the last change. */
    public static void tick() {
        if (dirty && System.currentTimeMillis() - dirtyAt >= SAVE_DELAY_MS) {
            saveNow();
        }
    }

    public static synchronized void saveNow() {
        if (!dirty) {
            return;
        }
        dirty = false;
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            ConfigFileSafety.writeAtomically(path, GSON.toJson(VALUES, MAP_TYPE));
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not save variables: {}", e.toString());
        }
    }

    private static void announce(String name, @Nullable String old, String value) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("name", name);
        attributes.put("oldValue", old == null ? "" : old);
        attributes.put("value", value);
        AutomationEvent event = new AutomationEvent(AutomationEventType.VARIABLE_CHANGED, System.currentTimeMillis(), 0L, attributes);
        client.execute(() -> EventBus.getInstance().post(event));
    }
}
