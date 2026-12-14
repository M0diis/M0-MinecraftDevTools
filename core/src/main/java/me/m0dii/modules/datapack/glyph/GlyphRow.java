package me.m0dii.modules.datapack.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A line of text made of words and font glyphs, as a list of parts that can be edited one by one instead of as JSON
 * full of invisible private-use characters. {@link #parse} reads a text component, {@link #toJson} writes it back: runs
 * of glyphs and spaces share one piece of text, words are their own, and a glyph that does something when clicked gets a
 * piece of its own so the click belongs to it alone.
 */
public final class GlyphRow {
    private static final String SHOW = "dialog show @s ";

    public sealed interface Part permits Words, Glyph, Gap, Other {
    }

    /** Ordinary text; {@code color} is a name or {@code #RRGGBB}, or null for none. */
    public record Words(String text, String color) implements Part {
    }

    /** One character of a font. {@code click} is a dialog it opens when clicked (null for none), {@code tip} a hover hint. */
    public record Glyph(String font, int code, String click, String tip) implements Part {
    }

    /** Space in pixels; negative moves back. Written with the font's negative-space characters. */
    public record Gap(int pixels) implements Part {
    }

    /** A piece this editor does not understand; kept as it is. */
    public record Other(JsonElement json) implements Part {
    }

    /** @param tall an empty line is put above, because glyphs taller than a line of text reach up into it */
    public record Row(boolean tall, List<Part> parts) {
    }

    private static final Set<String> GLYPH_KEYS = Set.of("text", "font", "click_event", "hover_event", "color");
    private static final Set<String> WORD_KEYS = Set.of("text", "color");

    private GlyphRow() {
    }

    /** True for a component that holds a glyph of a custom font, so the row editor is worth offering. */
    public static boolean hasGlyphs(JsonElement element) {
        if (element == null) {
            return false;
        }
        if (element.isJsonArray()) {
            for (JsonElement e : element.getAsJsonArray()) {
                if (hasGlyphs(e)) {
                    return true;
                }
            }
            return false;
        }
        if (element.isJsonObject()) {
            JsonObject o = element.getAsJsonObject();
            return o.has("font") && o.has("text") && o.get("text").isJsonPrimitive()
                    && o.get("text").getAsString().codePoints().anyMatch(c -> c >= GlyphFont.PRIVATE_FIRST && c <= GlyphFont.PRIVATE_LAST);
        }
        return false;
    }

    public static Row parse(JsonElement contents) {
        List<JsonElement> items = new ArrayList<>();
        if (contents == null || contents.isJsonNull()) {
            // Nothing yet.
        } else if (contents.isJsonArray()) {
            contents.getAsJsonArray().forEach(items::add);
        } else {
            items.add(contents);
        }
        boolean tall = false;
        int at = 0;
        if (!items.isEmpty() && isString(items.getFirst(), "")) {
            at = 1;
        }
        if (at < items.size() && isString(items.get(at), "\n")) {
            tall = true;
            at++;
        }
        List<Part> parts = new ArrayList<>();
        for (; at < items.size(); at++) {
            add(parts, items.get(at));
        }
        return new Row(tall, parts);
    }

    private static boolean isString(JsonElement e, String value) {
        return e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() && e.getAsString().equals(value);
    }

    private static void add(List<Part> parts, JsonElement item) {
        if (item.isJsonPrimitive()) {
            parts.add(new Words(item.getAsString(), null));
            return;
        }
        if (!item.isJsonObject() || !item.getAsJsonObject().has("text") || !item.getAsJsonObject().get("text").isJsonPrimitive()) {
            parts.add(new Other(item));
            return;
        }
        JsonObject o = item.getAsJsonObject();
        String text = o.get("text").getAsString();
        String font = o.has("font") && o.get("font").isJsonPrimitive() ? o.get("font").getAsString() : null;
        if (font == null || font.equals("minecraft:default") || font.equals("default")) {
            if (WORD_KEYS.containsAll(o.keySet())) {
                parts.add(new Words(text, o.has("color") ? o.get("color").getAsString() : null));
            } else {
                parts.add(new Other(item));
            }
            return;
        }
        int count = text.codePointCount(0, text.length());
        boolean interactive = o.has("click_event") || o.has("hover_event");
        if (!GLYPH_KEYS.containsAll(o.keySet()) || (interactive && count != 1)) {
            parts.add(new Other(item));
            return;
        }
        String click = null;
        String tip = null;
        if (o.has("click_event")) {
            JsonObject c = o.get("click_event").isJsonObject() ? o.getAsJsonObject("click_event") : null;
            String action = c != null && c.has("action") ? c.get("action").getAsString() : "";
            if (action.equals("show_dialog") && c.has("dialog") && c.get("dialog").isJsonPrimitive()) {
                click = c.get("dialog").getAsString();
            } else if (action.equals("run_command") && c.has("command") && c.get("command").isJsonPrimitive()
                    && c.get("command").getAsString().startsWith(SHOW)) {
                click = c.get("command").getAsString().substring(SHOW.length());
            } else {
                parts.add(new Other(item));
                return;
            }
        }
        if (o.has("hover_event")) {
            JsonObject h = o.get("hover_event").isJsonObject() ? o.getAsJsonObject("hover_event") : null;
            if (h == null || !h.has("action") || !h.get("action").getAsString().equals("show_text") || !h.has("value")
                    || !h.get("value").isJsonPrimitive()) {
                parts.add(new Other(item));
                return;
            }
            tip = h.get("value").getAsString();
        }
        Map<Integer, Integer> spaces = SpaceMath.standard();
        int[] chars = text.codePoints().toArray();
        int pending = 0;
        boolean inGap = false;
        for (int c : chars) {
            Integer advance = spaces.get(c);
            if (advance != null) {
                pending += advance;
                inGap = true;
                continue;
            }
            if (inGap) {
                parts.add(new Gap(pending));
                pending = 0;
                inGap = false;
            }
            parts.add(new Glyph(font, c, click, tip));
        }
        if (inGap) {
            parts.add(new Gap(pending));
        }
    }

    public static JsonElement toJson(Row row) {
        // A gap is written in the font of the glyph before it, or else of the one after it.
        String[] gapFont = new String[row.parts().size()];
        String last = null;
        for (int i = 0; i < gapFont.length; i++) {
            if (row.parts().get(i) instanceof Glyph g) {
                last = g.font();
            } else if (row.parts().get(i) instanceof Gap) {
                gapFont[i] = last;
            }
        }
        String next = null;
        for (int i = gapFont.length - 1; i >= 0; i--) {
            if (row.parts().get(i) instanceof Glyph g) {
                next = g.font();
            } else if (row.parts().get(i) instanceof Gap && gapFont[i] == null) {
                gapFont[i] = next;
            }
        }
        JsonArray out = new JsonArray();
        out.add("");
        if (row.tall()) {
            out.add("\n");
        }
        StringBuilder run = new StringBuilder();
        String runFont = null;
        for (int i = 0; i < row.parts().size(); i++) {
            Part part = row.parts().get(i);
            switch (part) {
                case Words w -> {
                    flush(out, run, runFont);
                    runFont = null;
                    if (w.color() == null || w.color().isEmpty()) {
                        if (w.text().isEmpty()) {
                            break;
                        }
                        JsonObject t = new JsonObject();
                        t.addProperty("text", w.text());
                        out.add(t);
                    } else {
                        JsonObject t = new JsonObject();
                        t.addProperty("text", w.text());
                        t.addProperty("color", w.color());
                        out.add(t);
                    }
                }
                case Other o -> {
                    flush(out, run, runFont);
                    runFont = null;
                    out.add(o.json());
                }
                case Gap g -> {
                    if (gapFont[i] == null) {
                        break;
                    }
                    if (runFont != null && !runFont.equals(gapFont[i])) {
                        flush(out, run, runFont);
                    }
                    runFont = gapFont[i];
                    run.append(SpaceMath.shift(g.pixels()));
                }
                case Glyph g -> {
                    boolean clickable = g.click() != null && !g.click().isBlank();
                    if (clickable || (g.tip() != null && !g.tip().isBlank())) {
                        flush(out, run, runFont);
                        runFont = null;
                        JsonObject c = new JsonObject();
                        c.addProperty("text", new String(Character.toChars(g.code())));
                        c.addProperty("font", g.font());
                        if (clickable) {
                            JsonObject click = new JsonObject();
                            // A command, not show_dialog: text clicks that point at each other (a toggle's on and off
                            // states) are sent nested inside one another and overflow the stack when they form a cycle.
                            click.addProperty("action", "run_command");
                            click.addProperty("command", SHOW + g.click());
                            c.add("click_event", click);
                        }
                        if (g.tip() != null && !g.tip().isBlank()) {
                            JsonObject hover = new JsonObject();
                            hover.addProperty("action", "show_text");
                            hover.addProperty("value", g.tip());
                            c.add("hover_event", hover);
                        }
                        out.add(c);
                    } else {
                        if (runFont != null && !runFont.equals(g.font())) {
                            flush(out, run, runFont);
                        }
                        runFont = g.font();
                        run.appendCodePoint(g.code());
                    }
                }
            }
        }
        flush(out, run, runFont);
        return out;
    }

    private static void flush(JsonArray out, StringBuilder run, String font) {
        if (run.length() > 0 && font != null) {
            JsonObject o = new JsonObject();
            o.addProperty("text", run.toString());
            o.addProperty("font", font);
            out.add(o);
        }
        run.setLength(0);
    }

    /** A new, empty row. */
    public static Row empty() {
        return new Row(true, new ArrayList<>());
    }

    public static JsonPrimitive text(String s) {
        return new JsonPrimitive(s);
    }
}
