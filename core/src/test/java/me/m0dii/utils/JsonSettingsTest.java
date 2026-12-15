package me.m0dii.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonSettingsTest {
    static final class Data {
        int size = 5;
    }

    @TempDir
    Path dir;

    private JsonSettings<Data> store(Path file) {
        return new JsonSettings<>(file, "test settings", Data.class, Data::new, data -> {
            data.size = Math.clamp(data.size, 1, 10);
            return data;
        });
    }

    @Test
    void createsMissingFileWithDefaults() {
        Path file = dir.resolve("a.json");

        assertEquals(5, store(file).get().size);
        assertTrue(Files.exists(file));
    }

    @Test
    void sanitizesLoadedAndSavedValues() throws IOException {
        Path file = dir.resolve("b.json");
        Files.writeString(file, "{\"size\": 99}");
        JsonSettings<Data> settings = store(file);

        assertEquals(10, settings.get().size);
        settings.updateAndSave(() -> settings.get().size = -3);
        assertEquals(1, store(file).get().size);
    }

    @Test
    void fallsBackToDefaultsOnUnreadableFile() throws IOException {
        Path file = dir.resolve("c.json");
        Files.writeString(file, "not json");

        assertEquals(5, store(file).get().size);
    }
}
