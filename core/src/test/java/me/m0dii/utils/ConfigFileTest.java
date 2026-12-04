package me.m0dii.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFileTest {
    enum Mode {
        FIRST, SECOND
    }

    static final class Settings {
        @Setting(name = "Flag")
        static boolean flag;
        @Setting(name = "Count", min = 1, max = 10)
        static int count;
        @Setting(name = "Color")
        static int color;
        @Setting(name = "Ratio", min = 0, max = 1)
        static float ratio;
        @Setting(name = "Mode")
        static Mode mode;

        static void reset() {
            flag = false;
            count = 5;
            color = 0x66000000;
            ratio = 0.5f;
            mode = Mode.FIRST;
        }
    }

    @TempDir
    Path folder;

    @Test
    void savedSettingsAreReadBack() {
        Path file = folder.resolve("settings.json");
        Settings.reset();
        Settings.flag = true;
        Settings.color = 0xFF99E2FF;
        Settings.mode = Mode.SECOND;
        ConfigFile.save(Settings.class, file);
        Settings.reset();

        ConfigFile.load(Settings.class, file);

        assertTrue(Settings.flag);
        assertEquals(0xFF99E2FF, Settings.color);
        assertEquals(Mode.SECOND, Settings.mode);
    }

    @Test
    void badValuesKeepTheDefaultAndNumbersAreClamped() throws IOException {
        Path file = folder.resolve("settings.json");
        Files.writeString(file, "{\"flag\":\"yes\",\"count\":99,\"ratio\":\"x\",\"mode\":\"THIRD\",\"other\":1}");
        Settings.reset();

        ConfigFile.load(Settings.class, file);

        assertEquals(false, Settings.flag);
        assertEquals(10, Settings.count);
        assertEquals(0.5f, Settings.ratio);
        assertEquals(Mode.FIRST, Settings.mode);
    }

    @Test
    void anUnreadableFileIsBackedUpAndLeftAlone() throws IOException {
        Path file = folder.resolve("settings.json");
        Files.writeString(file, "{ not json");
        Settings.reset();

        ConfigFile.load(Settings.class, file);

        assertEquals(5, Settings.count);
        assertEquals("{ not json", Files.readString(folder.resolve("settings.json.broken")));
    }

    @Test
    void aMissingFileIsCreated() {
        Path file = folder.resolve("nested/settings.json");
        Settings.reset();

        ConfigFile.load(Settings.class, file);

        assertTrue(Files.exists(file));
    }
}
