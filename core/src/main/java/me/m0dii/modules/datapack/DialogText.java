package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/** Text components as the dialog designer shows them: a plain string when it can be, JSON when it must be. */
public final class DialogText {
    private DialogText() {
    }

    /** What to show in a text field for a component. */
    public static String edit(JsonElement component) {
        if (component == null || component.isJsonNull()) {
            return "";
        }
        if (component.isJsonPrimitive()) {
            return component.getAsString();
        }
        return component.toString();
    }

    /** The component for what was typed: JSON when it starts like JSON, else the text itself. */
    public static JsonElement parse(String typed) {
        String text = typed == null ? "" : typed.strip();
        if (text.startsWith("{") || text.startsWith("[")) {
            try {
                return JsonParser.parseString(text);
            } catch (RuntimeException e) {
                // Not valid JSON: keep it as the words the author typed.
            }
        }
        return new JsonPrimitive(typed == null ? "" : typed);
    }

    /** The words of a component without styling, for drawing a preview. */
    public static String plain(JsonElement component) {
        StringBuilder out = new StringBuilder();
        collect(component, out);
        return out.toString();
    }

    private static void collect(JsonElement element, StringBuilder out) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            out.append(element.getAsString());
        } else if (element.isJsonArray()) {
            for (JsonElement part : (JsonArray) element) {
                collect(part, out);
            }
        } else {
            JsonObject object = element.getAsJsonObject();
            if (object.has("text")) {
                collect(object.get("text"), out);
            } else if (object.has("translate")) {
                collect(object.get("translate"), out);
            }
            if (object.has("extra")) {
                collect(object.get("extra"), out);
            }
        }
    }

    /** The colour named by a component (the first {@code color} found), as 0xRRGGBB, or -1. */
    public static int colour(JsonElement component) {
        if (component != null && component.isJsonObject() && component.getAsJsonObject().has("color")) {
            String name = component.getAsJsonObject().get("color").getAsString();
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
        if (component != null && component.isJsonArray() && !component.getAsJsonArray().isEmpty()) {
            return colour(component.getAsJsonArray().get(0));
        }
        return -1;
    }
}
