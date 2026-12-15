package me.m0dii.modules.heldlight;

import me.m0dii.ModInfo;
import me.m0dii.utils.JsonSettings;
import me.m0dii.platform.Platform;

import java.util.ArrayList;
import java.util.List;

public final class HeldLightConfigDataHandler {
    public static final class Config {
        public int brightness = 14;
        public double falloffDistance = 9.0;
        public List<String> itemWhitelist = new ArrayList<>(List.of(
                "minecraft:torch",
                "minecraft:lantern",
                "minecraft:soul_torch",
                "minecraft:glowstone",
                "minecraft:sea_lantern",
                "minecraft:jack_o_lantern"
        ));
        public List<String> tagWhitelist = new ArrayList<>(List.of("minecraft:torches"));
    }

    private static final JsonSettings<Config> STORE = new JsonSettings<>(
            Platform.configDir().resolve("m0-dev-tools-held-light.json"), "held-light config",
            Config.class, Config::new, HeldLightConfigDataHandler::sanitize);

    private HeldLightConfigDataHandler() {
    }

    public static synchronized Config get() {
        return STORE.get();
    }

    public static synchronized void updateAndSave(Runnable update) {
        STORE.updateAndSave(update);
    }

    public static synchronized void load() {
        STORE.load();
    }

    public static synchronized void save() {
        STORE.save();
    }

    private static Config sanitize(Config raw) {
        Config clean = new Config();
        if (raw == null) {
            return clean;
        }
        clean.brightness = Math.clamp(raw.brightness, 1, 15);
        clean.falloffDistance = Math.clamp(raw.falloffDistance, 1.0, 32.0);
        clean.itemWhitelist = sanitizeList(raw.itemWhitelist);
        clean.tagWhitelist = sanitizeList(raw.tagWhitelist);
        return clean;
    }

    private static List<String> sanitizeList(List<String> input) {
        List<String> out = new ArrayList<>();
        if (input == null) {
            return out;
        }
        for (String value : input) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }
}

