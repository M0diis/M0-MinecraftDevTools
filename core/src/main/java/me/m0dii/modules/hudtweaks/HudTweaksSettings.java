package me.m0dii.modules.hudtweaks;

import me.m0dii.ModInfo;
import me.m0dii.utils.JsonSettings;
import me.m0dii.platform.Platform;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;

public final class HudTweaksSettings {

    public static final float MIN_SCALE = 0.25f;
    public static final float MAX_SCALE = 6.0f;

    public enum ElementType {
        ACTION_BAR,
        BOSS_BAR,
        CROSSHAIR,
        DEBUG_SCREEN,
        HOTBAR_GROUP,
        PLAYER_LIST,
        SCOREBOARD,
        SCREEN_TITLE,
        STATUS_EFFECT,
        SUBTITLES,
        TOAST,
        TOOLTIP
    }

    public static final class ElementConfig {
        public boolean display = true;
        public float scale = 1.0f;
        public float opacity = 1.0f;
        public int offsetX = 0;
        public int offsetY = 0;
    }

    public static final class Data {
        public boolean moduleEnabled = true;
        public EnumMap<ElementType, ElementConfig> elements = new EnumMap<>(ElementType.class);
    }

    private static final JsonSettings<Data> STORE = new JsonSettings<>(
            Platform.configDir().resolve("m0-dev-tools-hud-tweaks.json"), "HUD tweaks settings",
            Data.class, HudTweaksSettings::defaults, HudTweaksSettings::sanitize);

    private HudTweaksSettings() {
    }

    public static synchronized @NotNull Data get() {
        return STORE.sanitized();
    }

    public static synchronized @NotNull ElementConfig getElement(@NotNull ElementType type) {
        return STORE.sanitized().elements.get(type);
    }

    public static synchronized void updateAndSave(@NotNull Runnable update) {
        STORE.updateAndSave(update);
    }

    public static synchronized void load() {
        STORE.load();
    }

    public static synchronized void save() {
        STORE.save();
    }

    public static synchronized void resetElement(@NotNull ElementType type) {
        updateAndSave(() -> get().elements.put(type, new ElementConfig()));
    }

    public static synchronized void resetAll() {
        updateAndSave(() -> STORE.set(defaults()));
    }

    private static Data defaults() {
        Data defaults = new Data();
        for (ElementType type : ElementType.values()) {
            defaults.elements.put(type, new ElementConfig());
        }
        return defaults;
    }

    private static Data sanitize(Data raw) {
        Data clean = defaults();
        if (raw == null) {
            return clean;
        }

        clean.moduleEnabled = raw.moduleEnabled;
        if (raw.elements != null) {
            for (ElementType type : ElementType.values()) {
                ElementConfig source = raw.elements.get(type);
                ElementConfig target = clean.elements.get(type);
                if (source == null || target == null) {
                    continue;
                }
                target.display = source.display;
                target.scale = Math.clamp(source.scale, MIN_SCALE, MAX_SCALE);
                target.opacity = Math.clamp(source.opacity, 0.0f, 1.0f);
                target.offsetX = Math.clamp(source.offsetX, -500, 500);
                target.offsetY = Math.clamp(source.offsetY, -500, 500);
            }
        }
        return clean;
    }
}

