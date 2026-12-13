package me.m0dii.modules.datapack.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A resource pack font file ({@code assets/<ns>/font/<name>.json}): a list of providers that give characters their
 * look. This reads and rewrites it while keeping everything it does not understand, hands out unused private-use
 * code points for new glyphs, and knows the standard negative-space trick for moving text sideways.
 */
public final class GlyphFont {
    /** The private use area: characters no real text uses, so pack makers put their pictures there. */
    public static final int PRIVATE_FIRST = 0xE000;
    public static final int PRIVATE_LAST = 0xF8FF;

    /** A bitmap provider: a picture cut into a grid, one character per cell. */
    public record Bitmap(String file, int height, int ascent, List<String> chars) {
        public int rows() {
            return chars.size();
        }

        public int columns() {
            return chars.stream().mapToInt(row -> row.codePointCount(0, row.length())).max().orElse(0);
        }
    }

    private final JsonObject root;

    private GlyphFont(JsonObject root) {
        this.root = root;
    }

    public static GlyphFont empty() {
        JsonObject root = new JsonObject();
        root.add("providers", new JsonArray());
        return new GlyphFont(root);
    }

    /** @throws IllegalArgumentException when the text is not a font file */
    public static GlyphFont parse(String json) {
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Not valid JSON");
        }
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("A font file is a JSON object");
        }
        JsonObject object = parsed.getAsJsonObject();
        if (!object.has("providers") || !object.get("providers").isJsonArray()) {
            object.add("providers", new JsonArray());
        }
        return new GlyphFont(object);
    }

    public String toJson() {
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    /**
     * The font with every {@code reference} provider replaced by the providers of the font it names, so that the
     * result lists everything that draws characters. {@code loader} gives the JSON text of a font id such as
     * {@code minecraft:include/default}, or null.
     */
    public static GlyphFont resolve(GlyphFont font, java.util.function.Function<String, String> loader) {
        GlyphFont out = empty();
        flatten(font, loader, out.providers(), 0);
        return out;
    }

    private static void flatten(GlyphFont font, java.util.function.Function<String, String> loader, JsonArray into, int depth) {
        for (JsonElement element : font.providers()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject provider = element.getAsJsonObject();
            if ("reference".equals(type(provider)) && provider.has("id") && depth < 8) {
                String text = loader.apply(provider.get("id").getAsString());
                if (text != null) {
                    try {
                        flatten(parse(text), loader, into, depth + 1);
                    } catch (IllegalArgumentException e) {
                        // A reference that is not a font adds nothing.
                    }
                }
            } else {
                into.add(provider.deepCopy());
            }
        }
    }

    public JsonArray providers() {
        return root.getAsJsonArray("providers");
    }

    // ---- reading ----

    /** The bitmap providers, in file order. */
    public List<Bitmap> bitmaps() {
        List<Bitmap> list = new ArrayList<>();
        for (JsonElement element : providers()) {
            if (element.isJsonObject() && "bitmap".equals(type(element.getAsJsonObject()))) {
                list.add(bitmap(element.getAsJsonObject()));
            }
        }
        return list;
    }

    private static String type(JsonObject provider) {
        return provider.has("type") ? provider.get("type").getAsString().replace("minecraft:", "") : "";
    }

    private static Bitmap bitmap(JsonObject provider) {
        List<String> chars = new ArrayList<>();
        if (provider.has("chars") && provider.get("chars").isJsonArray()) {
            provider.getAsJsonArray("chars").forEach(row -> chars.add(row.getAsString()));
        }
        return new Bitmap(provider.has("file") ? provider.get("file").getAsString() : "",
                provider.has("height") ? provider.get("height").getAsInt() : 8,
                provider.has("ascent") ? provider.get("ascent").getAsInt() : 7, chars);
    }

    /** Every code point some provider defines. */
    public Set<Integer> used() {
        Set<Integer> used = new HashSet<>();
        for (JsonElement element : providers()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject provider = element.getAsJsonObject();
            switch (type(provider)) {
                case "bitmap" -> bitmap(provider).chars().forEach(row -> row.codePoints().filter(c -> c != 0).forEach(used::add));
                case "space" -> {
                    if (provider.has("advances") && provider.get("advances").isJsonObject()) {
                        provider.getAsJsonObject("advances").keySet().forEach(key -> key.codePoints().forEach(used::add));
                    }
                }
                default -> {
                }
            }
        }
        return used;
    }

    /** The advances of every {@code space} provider together: character to pixels. */
    public Map<Integer, Double> advances() {
        Map<Integer, Double> advances = new LinkedHashMap<>();
        for (JsonElement element : providers()) {
            if (element.isJsonObject() && "space".equals(type(element.getAsJsonObject()))
                    && element.getAsJsonObject().has("advances")) {
                element.getAsJsonObject().getAsJsonObject("advances").entrySet().forEach(
                        entry -> advances.putIfAbsent(entry.getKey().codePointAt(0), entry.getValue().getAsDouble()));
            }
        }
        return advances;
    }

    // ---- code points ----

    /** The first private-use character no provider uses yet, or -1 when the area is full. */
    public int nextFree() {
        return nextFree(used(), PRIVATE_FIRST);
    }

    public static int nextFree(Set<Integer> used, int from) {
        for (int c = from; c <= PRIVATE_LAST; c++) {
            if (!used.contains(c)) {
                return c;
            }
        }
        return -1;
    }

    /** {@code \}{@code uE000} for a code point: how it is written in JSON and in commands. */
    public static String escape(int codePoint) {
        if (codePoint > 0xFFFF) {
            return String.format("\\u%04X\\u%04X", Character.highSurrogate(codePoint), Character.lowSurrogate(codePoint));
        }
        return String.format("\\u%04X", codePoint);
    }

    public static String show(int codePoint) {
        return new String(Character.toChars(codePoint));
    }

    // ---- changing ----

    /**
     * Adds one picture as a single-character bitmap provider and returns the code point it was given, or -1 when
     * none are free.
     */
    public int addGlyph(String file, int height, int ascent) {
        int c = nextFree();
        if (c < 0) {
            return -1;
        }
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", file);
        provider.addProperty("height", height);
        provider.addProperty("ascent", ascent);
        JsonArray chars = new JsonArray();
        chars.add(new JsonPrimitive(show(c)));
        provider.add("chars", chars);
        providers().add(provider);
        return c;
    }

    /** Adds a picture cut into a grid of {@code columns} by {@code rows} characters, each given the next free code point. */
    public int[] addSheet(String file, int height, int ascent, int columns, int rows) {
        Set<Integer> taken = used();
        int[] assigned = new int[columns * rows];
        int from = PRIVATE_FIRST;
        JsonArray chars = new JsonArray();
        for (int r = 0; r < rows; r++) {
            StringBuilder row = new StringBuilder();
            for (int c = 0; c < columns; c++) {
                int code = nextFree(taken, from);
                if (code < 0) {
                    return new int[0];
                }
                taken.add(code);
                from = code + 1;
                assigned[r * columns + c] = code;
                row.appendCodePoint(code);
            }
            chars.add(new JsonPrimitive(row.toString()));
        }
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", file);
        provider.addProperty("height", height);
        provider.addProperty("ascent", ascent);
        provider.add("chars", chars);
        providers().add(provider);
        return assigned;
    }

    /** Adds the standard set of negative and positive spaces so text can be moved sideways by any number of pixels. */
    public void addNegativeSpace() {
        Map<Integer, Double> existing = advances();
        if (existing.containsValue(-1.0) && existing.containsValue(1.0)) {
            return;
        }
        JsonObject advances = new JsonObject();
        for (Map.Entry<Integer, Integer> entry : SpaceMath.standard().entrySet()) {
            advances.addProperty(show(entry.getKey()), entry.getValue());
        }
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "space");
        provider.add("advances", advances);
        providers().add(provider);
    }

    public void removeProvider(int index) {
        providers().remove(index);
    }
}
