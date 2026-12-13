package me.m0dii.modules.datapack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Finds models and textures that files point at but nobody has. */
public final class AssetCheck {
    private AssetCheck() {
    }

    /** A model file: its parent, its textures and the {@code #variables} its faces use. */
    public static List<Problem> model(String text, Predicate<String> modelExists, Predicate<String> textureExists) {
        List<Problem> out = new ArrayList<>();
        JsonObject json = parse(text, out);
        if (json == null) {
            return out;
        }
        boolean hasParent = json.has("parent") && json.get("parent").isJsonPrimitive();
        if (hasParent) {
            String parent = json.get("parent").getAsString();
            if (!parent.endsWith("builtin/generated") && !parent.endsWith("builtin/entity") && !parent.endsWith("builtin/missing")
                    && !modelExists.test(ModelPreview.normal(parent))) {
                out.add(missing(text, parent, "Parent model " + parent + " does not exist"));
            }
        }
        Set<String> defined = new LinkedHashSet<>();
        if (json.has("textures") && json.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("textures").entrySet()) {
                defined.add(entry.getKey());
                if (!entry.getValue().isJsonPrimitive()) {
                    continue;
                }
                String value = entry.getValue().getAsString();
                if (!value.startsWith("#") && !textureExists.test(ModelPreview.normal(value))) {
                    out.add(missing(text, value, "Texture " + value + " does not exist"));
                }
            }
        }
        // Without a parent nothing can fill in a variable later.
        if (!hasParent && json.has("elements") && json.get("elements").isJsonArray()) {
            Set<String> reported = new LinkedHashSet<>();
            for (JsonElement element : json.getAsJsonArray("elements")) {
                if (!element.isJsonObject() || !element.getAsJsonObject().has("faces") || !element.getAsJsonObject().get("faces").isJsonObject()) {
                    continue;
                }
                for (JsonElement face : element.getAsJsonObject().getAsJsonObject("faces").asMap().values()) {
                    if (face.isJsonObject() && face.getAsJsonObject().has("texture")) {
                        String ref = face.getAsJsonObject().get("texture").getAsString();
                        if (ref.startsWith("#") && !defined.contains(ref.substring(1)) && reported.add(ref)) {
                            out.add(missing(text, ref, "Face uses " + ref + " but \"textures\" has no \"" + ref.substring(1) + "\""));
                        }
                    }
                }
            }
        }
        return out;
    }

    /** A block state file or an item definition: every model it names must exist. */
    public static List<Problem> modelReferences(String text, Predicate<String> modelExists) {
        List<Problem> out = new ArrayList<>();
        JsonObject json = parse(text, out);
        if (json == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        walk(json, value -> {
            if (seen.add(value) && !modelExists.test(ModelPreview.normal(value))) {
                out.add(missing(text, value, "Model " + value + " does not exist"));
            }
        });
        return out;
    }

    private static void walk(JsonElement element, java.util.function.Consumer<String> found) {
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                if (entry.getKey().equals("model") && entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isString()) {
                    found.accept(entry.getValue().getAsString());
                } else {
                    walk(entry.getValue(), found);
                }
            }
        } else if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(item -> walk(item, found));
        }
    }

    private static JsonObject parse(String text, List<Problem> out) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (root.isJsonObject()) {
                return root.getAsJsonObject();
            }
            out.add(Problem.error(0, 0, "Expected a JSON object"));
        } catch (RuntimeException e) {
            out.add(Problem.error(0, 0, "Not valid JSON"));
        }
        return null;
    }

    private static Problem missing(String text, String needle, String message) {
        int index = text.indexOf("\"" + needle + "\"");
        int line = 0;
        int column = 0;
        if (index >= 0) {
            for (int i = 0; i < index; i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                    column = 0;
                } else {
                    column++;
                }
            }
        }
        return new Problem(null, line, column, message, false);
    }
}
