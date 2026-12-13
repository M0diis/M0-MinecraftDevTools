package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

/**
 * Rolls a loot table many times without a world, to see what it gives and how often. It follows pools, rolls, weights,
 * {@code alternatives}, {@code group}, {@code sequence}, nested {@code loot_table} entries, {@code set_count} and
 * {@code random_chance}. Conditions and functions that need a world (the killer, tools, enchantments, luck) are not
 * played out: conditions count as passed and the names are reported in {@code notes}.
 */
public final class LootRoller {
    public record Drop(String item, int count) {
    }

    /**
     * @param totals   items and how many came out over all rolls
     * @param appeared items and in how many rolls each showed up
     * @param empty    rolls that gave nothing
     * @param notes    things that were assumed rather than played out
     */
    public record Summary(int rolls, Map<String, Long> totals, Map<String, Integer> appeared, int empty, Set<String> notes,
                          String error) {
    }

    private static final int MAX_DEPTH = 8;

    private final Function<String, String> tables;
    private final Random random;
    private final Set<String> notes = new LinkedHashSet<>();

    public LootRoller(Function<String, String> tables, long seed) {
        this.tables = tables;
        this.random = new Random(seed);
    }

    /** Rolls the table {@code times} times. */
    public static Summary simulate(String json, Function<String, String> tables, int times, long seed) {
        JsonObject table;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return new Summary(0, Map.of(), Map.of(), 0, Set.of(), "A loot table is a JSON object.");
            }
            table = root.getAsJsonObject();
        } catch (RuntimeException e) {
            return new Summary(0, Map.of(), Map.of(), 0, Set.of(), "Not valid JSON yet.");
        }
        LootRoller roller = new LootRoller(tables, seed);
        Map<String, Long> totals = new LinkedHashMap<>();
        Map<String, Integer> appeared = new LinkedHashMap<>();
        int empty = 0;
        for (int i = 0; i < times; i++) {
            List<Drop> drops = roller.roll(table);
            if (drops.isEmpty()) {
                empty++;
            }
            Set<String> seen = new LinkedHashSet<>();
            for (Drop drop : drops) {
                totals.merge(drop.item(), (long) drop.count(), Long::sum);
                seen.add(drop.item());
            }
            seen.forEach(item -> appeared.merge(item, 1, Integer::sum));
        }
        return new Summary(times, totals, appeared, empty, roller.notes, null);
    }

    /** One roll of the whole table. */
    public List<Drop> roll(JsonObject table) {
        List<Drop> out = new ArrayList<>();
        rollTable(table, out, 0);
        return out;
    }

    private void rollTable(JsonObject table, List<Drop> out, int depth) {
        if (depth > MAX_DEPTH || !table.has("pools") || !table.get("pools").isJsonArray()) {
            return;
        }
        for (JsonElement pool : table.getAsJsonArray("pools")) {
            if (pool.isJsonObject()) {
                rollPool(pool.getAsJsonObject(), out, depth);
            }
        }
    }

    private void rollPool(JsonObject pool, List<Drop> out, int depth) {
        if (!passes(pool.get("conditions"))) {
            return;
        }
        int rolls = (int) Math.floor(number(pool.get("rolls"), 1));
        JsonArray entries = pool.has("entries") && pool.get("entries").isJsonArray() ? pool.getAsJsonArray("entries") : new JsonArray();
        for (int r = 0; r < rolls; r++) {
            List<JsonObject> open = new ArrayList<>();
            int total = 0;
            for (JsonElement e : entries) {
                if (e.isJsonObject() && passes(e.getAsJsonObject().get("conditions"))) {
                    open.add(e.getAsJsonObject());
                    total += weight(e.getAsJsonObject());
                }
            }
            if (open.isEmpty() || total <= 0) {
                continue;
            }
            int pick = random.nextInt(total);
            for (JsonObject entry : open) {
                pick -= weight(entry);
                if (pick < 0) {
                    expand(entry, out, depth);
                    break;
                }
            }
        }
    }

    private static int weight(JsonObject entry) {
        return entry.has("weight") ? Math.max(0, entry.get("weight").getAsInt()) : 1;
    }

    /** Plays one chosen entry; returns whether it counted as success (for sequences and alternatives). */
    private boolean expand(JsonObject entry, List<Drop> out, int depth) {
        String type = entry.has("type") ? entry.get("type").getAsString().replace("minecraft:", "") : "item";
        switch (type) {
            case "item" -> {
                if (!entry.has("name")) {
                    return false;
                }
                int count = 1;
                int before = out.size();
                out.add(new Drop(entry.get("name").getAsString(), count));
                applyFunctions(entry.get("functions"), out, before);
                return true;
            }
            case "tag" -> {
                int before = out.size();
                String tag = "#" + (entry.has("name") ? entry.get("name").getAsString() : "?");
                out.add(new Drop(tag, 1));
                notes.add("A tag entry gives " + tag + " itself; the game picks real items from it.");
                applyFunctions(entry.get("functions"), out, before);
                return true;
            }
            case "loot_table" -> {
                String id = entry.has("value") && entry.get("value").isJsonPrimitive() ? entry.get("value").getAsString()
                        : entry.has("name") ? entry.get("name").getAsString() : null;
                if (id == null) {
                    notes.add("A nested loot table is written inline and was skipped.");
                    return false;
                }
                String text = tables.apply(id);
                if (text == null) {
                    notes.add("Loot table " + id + " could not be found.");
                    return false;
                }
                try {
                    int before = out.size();
                    rollTable(JsonParser.parseString(text).getAsJsonObject(), out, depth + 1);
                    applyFunctions(entry.get("functions"), out, before);
                } catch (RuntimeException e) {
                    notes.add("Loot table " + id + " could not be read.");
                    return false;
                }
                return true;
            }
            case "alternatives" -> {
                for (JsonElement child : children(entry)) {
                    JsonObject c = child.getAsJsonObject();
                    if (passes(c.get("conditions")) && expand(c, out, depth)) {
                        return true;
                    }
                }
                return false;
            }
            case "group" -> {
                for (JsonElement child : children(entry)) {
                    JsonObject c = child.getAsJsonObject();
                    if (passes(c.get("conditions"))) {
                        expand(c, out, depth);
                    }
                }
                return true;
            }
            case "sequence" -> {
                for (JsonElement child : children(entry)) {
                    JsonObject c = child.getAsJsonObject();
                    if (!passes(c.get("conditions")) || !expand(c, out, depth)) {
                        return false;
                    }
                }
                return true;
            }
            case "empty" -> {
                return true;
            }
            default -> {
                notes.add("Entry type " + type + " is not played out.");
                return false;
            }
        }
    }

    private static List<JsonElement> children(JsonObject entry) {
        List<JsonElement> list = new ArrayList<>();
        if (entry.has("children") && entry.get("children").isJsonArray()) {
            for (JsonElement e : entry.getAsJsonArray("children")) {
                if (e.isJsonObject()) {
                    list.add(e);
                }
            }
        }
        return list;
    }

    /** Applies the functions to the drops added since {@code from}. */
    private void applyFunctions(JsonElement functions, List<Drop> out, int from) {
        if (functions == null || !functions.isJsonArray()) {
            return;
        }
        for (JsonElement f : functions.getAsJsonArray()) {
            if (!f.isJsonObject()) {
                continue;
            }
            JsonObject fn = f.getAsJsonObject();
            if (!passes(fn.get("conditions"))) {
                continue;
            }
            String type = fn.has("function") ? fn.get("function").getAsString().replace("minecraft:", "")
                    : fn.has("type") ? fn.get("type").getAsString().replace("minecraft:", "") : "";
            switch (type) {
                case "set_count" -> {
                    boolean add = fn.has("add") && fn.get("add").getAsBoolean();
                    for (int i = from; i < out.size(); i++) {
                        int value = (int) Math.floor(number(fn.get("count"), 1));
                        Drop d = out.get(i);
                        out.set(i, new Drop(d.item(), Math.max(0, add ? d.count() + value : value)));
                    }
                }
                case "limit_count" -> {
                    JsonElement limit = fn.get("limit");
                    for (int i = from; i < out.size(); i++) {
                        Drop d = out.get(i);
                        double max = limit != null && limit.isJsonObject() && limit.getAsJsonObject().has("max")
                                ? number(limit.getAsJsonObject().get("max"), d.count()) : d.count();
                        out.set(i, new Drop(d.item(), (int) Math.min(d.count(), max)));
                    }
                }
                case "set_name", "set_lore", "set_components", "set_custom_data", "set_enchantments", "set_potion",
                     "set_item", "set_custom_model_data", "explosion_decay", "copy_components", "furnace_smelt" -> {
                    // They change the item or have no effect here; the item id stays.
                    if (type.equals("furnace_smelt") || type.equals("set_item")) {
                        notes.add(type + " can change the item; the original is shown.");
                    }
                }
                case "enchant_randomly", "enchant_with_levels", "apply_bonus", "looting_enchant", "enchanted_count_increase" ->
                        notes.add(type + " depends on enchantments or luck and is not played out.");
                default -> notes.add("Function " + type + " is not played out.");
            }
        }
        out.removeIf(d -> d.count() <= 0);
    }

    private boolean passes(JsonElement conditions) {
        if (conditions == null || !conditions.isJsonArray()) {
            return true;
        }
        for (JsonElement c : conditions.getAsJsonArray()) {
            if (!c.isJsonObject() || !passesOne(c.getAsJsonObject())) {
                return false;
            }
        }
        return true;
    }

    private boolean passesOne(JsonObject c) {
        String type = c.has("condition") ? c.get("condition").getAsString().replace("minecraft:", "")
                : c.has("type") ? c.get("type").getAsString().replace("minecraft:", "") : "";
        switch (type) {
            case "random_chance" -> {
                return random.nextDouble() < number(c.get("chance"), 1);
            }
            case "random_chance_with_enchanted_bonus" -> {
                notes.add("random_chance_with_enchanted_bonus uses its base chance (no enchantment).");
                JsonElement base = c.has("unenchanted_chance") ? c.get("unenchanted_chance") : c.get("chance");
                return random.nextDouble() < number(base, 1);
            }
            case "survives_explosion", "" -> {
                return true;
            }
            case "inverted" -> {
                return c.has("term") && c.get("term").isJsonObject() && !passesOne(c.getAsJsonObject("term"));
            }
            case "any_of" -> {
                if (c.has("terms") && c.get("terms").isJsonArray()) {
                    for (JsonElement t : c.getAsJsonArray("terms")) {
                        if (t.isJsonObject() && passesOne(t.getAsJsonObject())) {
                            return true;
                        }
                    }
                }
                return false;
            }
            case "all_of" -> {
                return !c.has("terms") || passes(c.get("terms"));
            }
            default -> {
                notes.add("Condition " + type + " needs a world and counts as passed.");
                return true;
            }
        }
    }

    /** A number provider: a plain number, {@code {min,max}}, uniform, constant or binomial. */
    private double number(JsonElement element, double fallback) {
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (element.isJsonPrimitive()) {
            return element.getAsDouble();
        }
        if (!element.isJsonObject()) {
            return fallback;
        }
        JsonObject o = element.getAsJsonObject();
        String type = o.has("type") ? o.get("type").getAsString().replace("minecraft:", "") : o.has("min") ? "uniform" : "constant";
        switch (type) {
            case "uniform" -> {
                double min = number(o.get("min"), 0);
                double max = number(o.get("max"), min);
                return min + random.nextDouble() * (max - min + (isInteger(o) ? 1 : 0));
            }
            case "binomial" -> {
                int n = (int) number(o.get("n"), 0);
                double p = number(o.get("p"), 0.5);
                int hits = 0;
                for (int i = 0; i < n; i++) {
                    if (random.nextDouble() < p) {
                        hits++;
                    }
                }
                return hits;
            }
            case "constant" -> {
                return number(o.get("value"), fallback);
            }
            default -> {
                notes.add("Number provider " + type + " is not played out.");
                return fallback;
            }
        }
    }

    /** Integer ranges include both ends; the caller floors the result. */
    private static boolean isInteger(JsonObject o) {
        return isWhole(o.get("min")) && isWhole(o.get("max"));
    }

    private static boolean isWhole(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsDouble() == Math.rint(e.getAsDouble());
    }
}
