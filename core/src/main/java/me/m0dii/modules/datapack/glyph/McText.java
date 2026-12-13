package me.m0dii.modules.datapack.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** A JSON text component flattened into runs that each have one style, the way the game draws them. */
public final class McText {
    /** One piece of text with its style; {@code color} is 0xRRGGBB, {@code font} null for the default font. */
    public record Run(String text, int color, boolean bold, boolean italic, boolean underlined, boolean strikethrough, String font) {
    }

    private McText() {
    }

    public static List<Run> runs(JsonElement component, int defaultColor) {
        List<Run> runs = new ArrayList<>();
        collect(component, new Run("", defaultColor, false, false, false, false, null), runs);
        return runs;
    }

    private static void collect(JsonElement element, Run parent, List<Run> out) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            out.add(new Run(element.getAsString(), parent.color(), parent.bold(), parent.italic(), parent.underlined(),
                    parent.strikethrough(), parent.font()));
            return;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            Run style = parent;
            for (int i = 0; i < array.size(); i++) {
                // The first entry styles the ones after it, as in the game.
                if (i == 0 && array.get(i).isJsonObject()) {
                    style = styled(array.get(i).getAsJsonObject(), parent);
                    collect(array.get(i), parent, out);
                } else {
                    collect(array.get(i), style, out);
                }
            }
            return;
        }
        JsonObject object = element.getAsJsonObject();
        Run style = styled(object, parent);
        if (object.has("text")) {
            collect(object.get("text"), style, out);
        } else if (object.has("translate")) {
            String key = object.get("translate").getAsString();
            out.add(new Run(object.has("fallback") ? object.get("fallback").getAsString() : key, style.color(), style.bold(),
                    style.italic(), style.underlined(), style.strikethrough(), style.font()));
        } else if (object.has("keybind")) {
            out.add(new Run(object.get("keybind").getAsString(), style.color(), style.bold(), style.italic(), style.underlined(),
                    style.strikethrough(), style.font()));
        }
        if (object.has("extra") && object.get("extra").isJsonArray()) {
            for (JsonElement extra : object.getAsJsonArray("extra")) {
                collect(extra, style, out);
            }
        }
    }

    private static Run styled(JsonObject object, Run parent) {
        int color = parent.color();
        if (object.has("color")) {
            int named = colour(object.get("color").getAsString());
            if (named >= 0) {
                color = named;
            }
        }
        return new Run("", color,
                flag(object, "bold", parent.bold()), flag(object, "italic", parent.italic()),
                flag(object, "underlined", parent.underlined()), flag(object, "strikethrough", parent.strikethrough()),
                object.has("font") ? object.get("font").getAsString() : parent.font());
    }

    private static boolean flag(JsonObject object, String key, boolean fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsBoolean() : fallback;
    }

    /** A colour name or {@code #RRGGBB} as 0xRRGGBB, or -1. */
    public static int colour(String name) {
        if (name.startsWith("#") && name.length() == 7) {
            try {
                return Integer.parseInt(name.substring(1), 16);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return switch (name) {
            case "black" -> 0x000000;
            case "dark_blue" -> 0x0000AA;
            case "dark_green" -> 0x00AA00;
            case "dark_aqua" -> 0x00AAAA;
            case "dark_red" -> 0xAA0000;
            case "dark_purple" -> 0xAA00AA;
            case "gold" -> 0xFFAA00;
            case "gray" -> 0xAAAAAA;
            case "dark_gray" -> 0x555555;
            case "blue" -> 0x5555FF;
            case "green" -> 0x55FF55;
            case "aqua" -> 0x55FFFF;
            case "red" -> 0xFF5555;
            case "light_purple" -> 0xFF55FF;
            case "yellow" -> 0xFFFF55;
            case "white" -> 0xFFFFFF;
            default -> -1;
        };
    }
}
