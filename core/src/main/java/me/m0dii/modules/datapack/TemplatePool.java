package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/** A {@code worldgen/template_pool} file: the pieces a jigsaw block can pull in, with their weights. */
public record TemplatePool(String fallback, List<Entry> entries) {

    /**
     * One weighted choice. {@code location} is the structure id, or null for empty and feature elements; a list
     * element holds several structures placed together, all of which are in {@code parts}.
     */
    public record Entry(int weight, String kind, String location, String projection, List<String> parts) {
        public boolean placesStructure() {
            return location != null;
        }
    }

    public static TemplatePool parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        String fallback = root.has("fallback") ? root.get("fallback").getAsString() : "minecraft:empty";
        List<Entry> entries = new ArrayList<>();
        JsonArray elements = root.has("elements") && root.get("elements").isJsonArray() ? root.getAsJsonArray("elements") : new JsonArray();
        for (JsonElement item : elements) {
            if (!item.isJsonObject()) {
                continue;
            }
            JsonObject object = item.getAsJsonObject();
            int weight = object.has("weight") ? Math.max(1, object.get("weight").getAsInt()) : 1;
            JsonObject element = object.has("element") && object.get("element").isJsonObject() ? object.getAsJsonObject("element") : new JsonObject();
            String kind = element.has("element_type") ? element.get("element_type").getAsString().replace("minecraft:", "") : "single_pool_element";
            String projection = element.has("projection") ? element.get("projection").getAsString() : "rigid";
            List<String> parts = new ArrayList<>();
            collect(element, parts);
            entries.add(new Entry(weight, kind, parts.isEmpty() ? null : parts.getFirst(), projection, List.copyOf(parts)));
        }
        return new TemplatePool(fallback, List.copyOf(entries));
    }

    private static void collect(JsonObject element, List<String> out) {
        if (element.has("location") && element.get("location").isJsonPrimitive()) {
            out.add(element.get("location").getAsString());
        }
        if (element.has("elements") && element.get("elements").isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray("elements")) {
                if (child.isJsonObject()) {
                    collect(child.getAsJsonObject(), out);
                }
            }
        }
    }

    public int totalWeight() {
        return entries.stream().mapToInt(Entry::weight).sum();
    }
}
