package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reads a block or item model file into cuboids ready to draw: follows {@code parent} links, resolves {@code #name}
 * texture variables and applies the default UVs. Nothing here touches the game; files come through a lookup function.
 */
public final class ModelPreview {
    public enum Face {
        NORTH, SOUTH, EAST, WEST, UP, DOWN
    }

    /** One face of a cuboid: the texture id and the part of it used, in 0-16 texture units {u1, v1, u2, v2}. */
    public record FaceView(String texture, double[] uv, int rotation, boolean cull) {
    }

    /** A box from {@code from} to {@code to} (0-16 units) with optional rotation about one axis. */
    public record Element(double[] from, double[] to, Map<Face, FaceView> faces, char axis, double angle,
                          double[] origin) {
    }

    public record Model(List<Element> elements, Map<String, String> textures, boolean flat, List<String> problems) {
    }

    private static final int MAX_PARENTS = 16;

    private ModelPreview() {
    }

    /**
     * @param id     model id such as {@code minecraft:block/stone} or {@code my_pack:item/ruby}
     * @param lookup returns the JSON text of {@code assets/<ns>/models/<path>.json}, or null when there is none
     */
    public static Model load(String id, Function<String, String> lookup) {
        List<String> problems = new ArrayList<>();
        Map<String, String> textures = new HashMap<>();
        List<JsonObject> elements = new ArrayList<>();
        boolean flat = false;
        String current = id;
        for (int depth = 0; current != null && depth < MAX_PARENTS; depth++) {
            if (current.endsWith("builtin/generated") || current.endsWith("builtin/entity")) {
                flat = true;
                break;
            }
            String text = lookup.apply(normal(current));
            if (text == null) {
                problems.add("No model file for " + current);
                break;
            }
            JsonObject json;
            try {
                json = JsonParser.parseString(text).getAsJsonObject();
            } catch (RuntimeException e) {
                problems.add(current + " is not valid JSON.");
                break;
            }
            if (json.has("textures") && json.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("textures").entrySet()) {
                    // A child's own value wins over the parent's.
                    textures.putIfAbsent(entry.getKey(), entry.getValue().getAsString());
                }
            }
            if (elements.isEmpty() && json.has("elements") && json.get("elements").isJsonArray()) {
                for (JsonElement element : json.getAsJsonArray("elements")) {
                    elements.add(element.getAsJsonObject());
                }
            }
            current = json.has("parent") ? json.get("parent").getAsString() : null;
        }
        List<Element> parsed = new ArrayList<>();
        for (JsonObject element : elements) {
            try {
                parsed.add(element(element, textures));
            } catch (RuntimeException e) {
                problems.add("An element could not be read: " + e.getMessage());
            }
        }
        return new Model(List.copyOf(parsed), Map.copyOf(textures), flat, List.copyOf(problems));
    }

    /** Adds the default namespace and returns {@code namespace:path}. */
    public static String normal(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    /** The texture an id such as {@code #side} stands for, following variables until a real id is reached. */
    public static String resolve(String reference, Map<String, String> textures) {
        String current = reference;
        for (int i = 0; i < 12 && current != null && current.startsWith("#"); i++) {
            current = textures.get(current.substring(1));
        }
        return current == null || current.startsWith("#") ? null : normal(current);
    }

    private static Element element(JsonObject json, Map<String, String> textures) {
        double[] from = numbers(json.getAsJsonArray("from"));
        double[] to = numbers(json.getAsJsonArray("to"));
        Map<Face, FaceView> faces = new java.util.EnumMap<>(Face.class);
        JsonObject all = json.has("faces") ? json.getAsJsonObject("faces") : new JsonObject();
        for (Face face : Face.values()) {
            String key = face.name().toLowerCase(java.util.Locale.ROOT);
            if (!all.has(key)) {
                continue;
            }
            JsonObject f = all.getAsJsonObject(key);
            String texture = resolve(f.has("texture") ? f.get("texture").getAsString() : null, textures);
            double[] uv = f.has("uv") ? numbers(f.getAsJsonArray("uv")) : defaultUv(face, from, to);
            faces.put(face, new FaceView(texture, uv, f.has("rotation") ? f.get("rotation").getAsInt() : 0,
                    !f.has("cullface")));
        }
        char axis = 'y';
        double angle = 0;
        double[] origin = {8, 8, 8};
        if (json.has("rotation") && json.get("rotation").isJsonObject()) {
            JsonObject rotation = json.getAsJsonObject("rotation");
            axis = rotation.get("axis").getAsString().charAt(0);
            angle = rotation.get("angle").getAsDouble();
            if (rotation.has("origin")) {
                origin = numbers(rotation.getAsJsonArray("origin"));
            }
        }
        return new Element(from, to, faces, axis, angle, origin);
    }

    /** The UVs a face gets when the file gives none: the part of the box that faces that way, as in the game. */
    static double[] defaultUv(Face face, double[] from, double[] to) {
        return switch (face) {
            case DOWN -> new double[]{from[0], 16 - to[2], to[0], 16 - from[2]};
            case UP -> new double[]{from[0], from[2], to[0], to[2]};
            case NORTH -> new double[]{16 - to[0], 16 - to[1], 16 - from[0], 16 - from[1]};
            case SOUTH -> new double[]{from[0], 16 - to[1], to[0], 16 - from[1]};
            case WEST -> new double[]{from[2], 16 - to[1], to[2], 16 - from[1]};
            case EAST -> new double[]{16 - to[2], 16 - to[1], 16 - from[2], 16 - from[1]};
        };
    }

    private static double[] numbers(JsonArray array) {
        double[] values = new double[array.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = array.get(i).getAsDouble();
        }
        return values;
    }
}
