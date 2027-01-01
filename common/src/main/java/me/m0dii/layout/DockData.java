package me.m0dii.layout;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import me.m0dii.ModInfo;
import me.m0dii.platform.Platform;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The dock pages you can change: the Info page and any page you add. Each page is a list of entries (sections, text
 * with placeholders, buttons, inputs and notes), kept in the config folder.
 */
public final class DockData {
    public static final String SECTION = "section";
    public static final String TEXT = "text";
    public static final String BUTTON = "button";
    public static final String INPUT = "input";
    public static final String NOTES = "notes";
    public static final List<String> KINDS = List.of(SECTION, TEXT, BUTTON, INPUT, NOTES);
    public static final List<String> ICONS = List.of("gauge", "pin", "book", "bolt", "eye", "cube", "braces", "chat",
            "radar", "route", "sliders", "slash", "gear", "keyboard", "prompt", "packets");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<ArrayList<Page>>() {
    }.getType();
    private static final int MAX_PAGES = 12;
    private static final int MAX_ENTRIES = 200;

    /** One line of a page. {@code label} is what is shown; {@code value} depends on the kind (see the editor). */
    public static final class Entry {
        public String kind = TEXT;
        public String label = "";
        public String value = "";

        public Entry() {
        }

        public Entry(String kind, String label, String value) {
            this.kind = kind;
            this.label = label;
            this.value = value;
        }

        public Entry copy() {
            return new Entry(this.kind, this.label, this.value);
        }
    }

    public static final class Page {
        public String id = "";
        public String name = "";
        public String icon = "gauge";
        /** True when the page lives in the left dock instead of the right one. */
        public boolean left;
        public List<Entry> entries = new ArrayList<>();
    }

    private static List<Page> pages;

    private DockData() {
    }

    private static Path file() {
        return Platform.configDir().resolve("m0-dev-tools-dock.json");
    }

    public static synchronized List<Page> pages() {
        if (pages == null) {
            pages = read();
        }
        return pages;
    }

    private static List<Page> read() {
        Path path = file();
        if (Files.isRegularFile(path)) {
            try {
                List<Page> read = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), LIST_TYPE);
                if (read != null && !read.isEmpty()) {
                    read.removeIf(p -> p == null || p.id == null || p.id.isBlank());
                    read.forEach(p -> {
                        p.entries = p.entries == null ? new ArrayList<>() : p.entries;
                        p.entries.removeIf(e -> e == null || e.kind == null || !KINDS.contains(e.kind));
                        p.entries.forEach(e -> {
                            e.label = e.label == null ? "" : e.label;
                            e.value = e.value == null ? "" : e.value;
                        });
                        p.name = p.name == null || p.name.isBlank() ? p.id : p.name;
                        p.icon = p.icon == null || !ICONS.contains(p.icon) ? "gauge" : p.icon;
                    });
                    if (!read.isEmpty()) {
                        return read;
                    }
                }
            } catch (IOException | RuntimeException e) {
                ModInfo.LOGGER.warn("Could not read {}: {}", path, e.toString());
                ConfigFileSafety.backupUnreadable(path, e);
            }
        }
        return defaults();
    }

    /** The Info page as it ships: where you are, the game, and what you look at. */
    private static List<Page> defaults() {
        Page info = new Page();
        info.id = "info";
        info.name = "Info";
        info.icon = "gauge";
        info.entries.add(new Entry(SECTION, "Position", ""));
        info.entries.add(new Entry(TEXT, "X", "{pos.xf}"));
        info.entries.add(new Entry(TEXT, "Y", "{pos.yf}"));
        info.entries.add(new Entry(TEXT, "Z", "{pos.zf}"));
        info.entries.add(new Entry(SECTION, "Game", ""));
        info.entries.add(new Entry(TEXT, "FPS", "{client.fps}"));
        info.entries.add(new Entry(TEXT, "Health", "{hp}/{max_hp}"));
        info.entries.add(new Entry(TEXT, "Food", "{food}"));
        List<Page> list = new ArrayList<>();
        list.add(info);
        return list;
    }

    public static synchronized Page add(String name) {
        List<Page> all = pages();
        if (all.size() >= MAX_PAGES) {
            return null;
        }
        Page page = new Page();
        page.id = "custom-" + System.currentTimeMillis();
        page.name = name;
        all.add(page);
        save();
        return page;
    }

    public static synchronized boolean canAddEntry(Page page) {
        return page.entries.size() < MAX_ENTRIES;
    }

    public static synchronized void remove(Page page) {
        pages().remove(page);
        save();
    }

    public static synchronized void save() {
        try {
            ConfigFileSafety.writeAtomically(file(), GSON.toJson(pages()));
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not save {}: {}", file(), e.toString());
        }
    }
}
