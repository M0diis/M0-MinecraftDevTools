package me.m0dii.modules.schematics.materials;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The player's changes to a counted material list: an item can be given a fixed amount (which also adds items the
 * schematic does not contain, such as scaffolding) or left out (stone you already have in a chest, say). Kept per
 * schematic, in a file next to it.
 */
public final class MaterialEdits {
    private final Map<String, Long> amounts = new TreeMap<>();
    private final Set<String> ignored = new TreeSet<>();

    public boolean isEmpty() {
        return amounts.isEmpty() && ignored.isEmpty();
    }

    public boolean isEdited(String item) {
        return amounts.containsKey(item) || ignored.contains(item);
    }

    public boolean isIgnored(String item) {
        return ignored.contains(item);
    }

    public Map<String, Long> amounts() {
        return Map.copyOf(amounts);
    }

    public Set<String> ignoredItems() {
        return Set.copyOf(ignored);
    }

    /** Fixes how many of an item are needed. Zero means none are needed, which is not the same as ignoring it. */
    public void setAmount(String item, long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("An amount cannot be negative.");
        }
        amounts.put(item, amount);
        ignored.remove(item);
    }

    public void setIgnored(String item, boolean ignore) {
        if (ignore) {
            ignored.add(item);
            amounts.remove(item);
        } else {
            ignored.remove(item);
        }
    }

    /** Goes back to the counted amount of one item. */
    public void reset(String item) {
        amounts.remove(item);
        ignored.remove(item);
    }

    public void clear() {
        amounts.clear();
        ignored.clear();
    }

    /** The counted lines with the edits applied. Fixed amounts replace the counted ones and lose their breakdown. */
    public List<MaterialList.Line> apply(List<MaterialList.Line> counted) {
        List<MaterialList.Line> result = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        for (MaterialList.Line line : counted) {
            seen.add(line.item());
            if (ignored.contains(line.item())) {
                continue;
            }
            Long fixed = amounts.get(line.item());
            if (fixed == null) {
                result.add(line);
            } else if (fixed > 0) {
                result.add(new MaterialList.Line(line.item(), fixed, 0, 0));
            }
        }
        amounts.forEach((item, amount) -> {
            if (!seen.contains(item) && amount > 0) {
                result.add(new MaterialList.Line(item, amount, 0, 0));
            }
        });
        result.sort(Comparator.comparingLong(MaterialList.Line::total).reversed()
                .thenComparing(MaterialList.Line::item));
        return result;
    }

    public String toJson() {
        JsonObject root = new JsonObject();
        JsonObject amountsJson = new JsonObject();
        amounts.forEach(amountsJson::addProperty);
        root.add("amounts", amountsJson);
        com.google.gson.JsonArray ignoredJson = new com.google.gson.JsonArray();
        ignored.forEach(ignoredJson::add);
        root.add("ignored", ignoredJson);
        return root.toString();
    }

    /** Reads what {@link #toJson} wrote; anything unreadable is skipped rather than failing the whole file. */
    public static MaterialEdits fromJson(String json) {
        MaterialEdits edits = new MaterialEdits();
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return edits;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (root.has("amounts") && root.get("amounts").isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("amounts").entrySet()) {
                    try {
                        long amount = entry.getValue().getAsLong();
                        if (amount >= 0) {
                            edits.amounts.put(entry.getKey(), amount);
                        }
                    } catch (RuntimeException ignoredEntry) {
                        // A hand-edited file may hold anything; the other entries are still good.
                    }
                }
            }
            if (root.has("ignored") && root.get("ignored").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("ignored")) {
                    if (element.isJsonPrimitive()) {
                        edits.ignored.add(element.getAsString());
                    }
                }
            }
            edits.ignored.removeAll(edits.amounts.keySet());
        } catch (RuntimeException e) {
            return new MaterialEdits();
        }
        return edits;
    }
}
