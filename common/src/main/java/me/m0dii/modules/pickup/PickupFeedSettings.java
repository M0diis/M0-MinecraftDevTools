package me.m0dii.modules.pickup;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.m0dii.M0DevTools;
import me.m0dii.utils.ConfigFileSafety;
import me.m0dii.platform.Platform;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class PickupFeedSettings {
    public enum Direction {
        UP,
        DOWN
    }

    public enum Style {
        /** A shaded row across the whole panel. */
        CLASSIC,
        /** A box as wide as its text, with a stripe in the rarity colour. */
        CARD,
        /** Icons with their amount, without names. */
        COMPACT,
        /** Text and icon without any background. */
        MINIMAL
    }

    public enum Animation {
        SLIDE,
        FADE,
        NONE
    }

    public enum Source {
        /** Items, arrows and experience the server says you picked up. */
        PICKUPS,
        /** Anything that raises an inventory count, including crafting and taking from containers. */
        INVENTORY
    }

    public static final class Data {
        public int durationMs = 4500;
        public int maxLines = 12;
        public float iconScale = 1.0f;
        public Direction direction = Direction.UP;
        public Style style = Style.CLASSIC;
        public Animation animation = Animation.SLIDE;
        public Source source = Source.PICKUPS;
        public boolean showIcon = true;
        public boolean showName = true;
        public boolean showCount = true;
        /** "Stone x3" instead of "+3 Stone". */
        public boolean countAfterName = false;
        public boolean showTotal = false;
        public boolean rarityColors = true;
        public boolean combine = true;
        public boolean showExperience = true;
        public boolean hideInCreative = false;
        public List<String> hiddenItems = new ArrayList<>();
    }

    private static final Path CONFIG_FILE = Platform.configDir().resolve("m0-dev-tools-pickup-feed.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Data data = new Data();
    private static boolean loaded = false;

    private PickupFeedSettings() {
    }

    public static synchronized @NotNull Data get() {
        ensureLoaded();
        data = sanitize(data);
        return data;
    }

    public static synchronized void updateAndSave(@NotNull Runnable update) {
        ensureLoaded();
        update.run();
        data = sanitize(data);
        save();
    }

    public static synchronized void load() {
        loaded = true;
        if (!Files.exists(CONFIG_FILE)) {
            data = new Data();
            save();
            return;
        }

        try {
            Data loadedData = GSON.fromJson(Files.readString(CONFIG_FILE), Data.class);
            data = sanitize(loadedData == null ? new Data() : loadedData);
        } catch (Exception e) {
            M0DevTools.LOGGER.error("Failed to load pickup feed settings: {}", e.getMessage());
            data = new Data();
        }
    }

    public static synchronized void save() {
        ensureLoaded();
        try {
            ConfigFileSafety.writeAtomically(CONFIG_FILE, GSON.toJson(sanitize(data)));
        } catch (IOException e) {
            M0DevTools.LOGGER.error("Failed to save pickup feed settings: {}", e.getMessage());
        }
    }

    private static void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    private static Data sanitize(Data raw) {
        Data clean = new Data();
        if (raw == null) {
            return clean;
        }
        clean.durationMs = Math.clamp(raw.durationMs, 1000, 15000);
        clean.maxLines = Math.clamp(raw.maxLines, 1, 40);
        clean.iconScale = Math.clamp(raw.iconScale, 0.5f, 2.5f);
        clean.direction = raw.direction == null ? Direction.UP : raw.direction;
        clean.style = raw.style == null ? clean.style : raw.style;
        clean.animation = raw.animation == null ? clean.animation : raw.animation;
        clean.source = raw.source == null ? clean.source : raw.source;
        clean.showIcon = raw.showIcon;
        clean.showName = raw.showName;
        clean.showCount = raw.showCount;
        clean.countAfterName = raw.countAfterName;
        clean.showTotal = raw.showTotal;
        clean.rarityColors = raw.rarityColors;
        clean.combine = raw.combine;
        clean.showExperience = raw.showExperience;
        clean.hideInCreative = raw.hideInCreative;
        if (raw.hiddenItems != null) {
            clean.hiddenItems = new ArrayList<>(raw.hiddenItems.stream().filter(Objects::nonNull).distinct().toList());
        }
        return clean;
    }
}

