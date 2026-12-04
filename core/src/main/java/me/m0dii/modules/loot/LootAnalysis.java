package me.m0dii.modules.loot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the JSON of a loot table (what the game's own codec writes, so datapack and mod tables look the same) and
 * works out what it can hand out and how likely each thing is. Nothing here needs the game, so it is tested on plain
 * JSON. What the game itself rolls is shown by the simulation; this is the structure behind it.
 */
public final class LootAnalysis {
    /**
     * A number as the table gives it: fixed, or a range with an average. {@code known} is false for things that
     * depend on the game (scores, enchantment levels).
     */
    public record Range(double min, double max, double average, boolean known) {
        static final Range ONE = exact(1);
        static final Range UNKNOWN = new Range(1, 1, 1, false);

        static Range exact(double value) {
            return new Range(value, value, value, true);
        }

        /** A range whose values are equally likely, so that the average is the middle. */
        static Range between(double min, double max, boolean known) {
            return new Range(min, max, (min + max) / 2, known);
        }

        boolean isExact() {
            return known && min == max;
        }

        public String text() {
            if (!known) {
                return "?";
            }
            return min == max ? number(min) : number(min) + "-" + number(max);
        }
    }

    /**
     * One entry of a pool.
     *
     * @param kind        item, tag, loot_table, dynamic, empty, group, alternatives or sequence
     * @param name        the item, tag or table; empty for entries that only group others
     * @param probability the share of the pool's rolls that pick this entry, among entries chosen by weight
     * @param count       how many it gives (a {@code set_count} function), one when the table does not say
     * @param bonus       the amount depends on an enchantment (Fortune, Looting)
     */
    public record Entry(String kind, String name, int weight, double probability, Range count, boolean bonus,
                        List<String> conditions, List<String> functions, List<Entry> children) {
        public boolean isItem() {
            return kind.equals("item");
        }
    }

    public record Pool(Range rolls, Range bonusRolls, List<String> conditions, List<String> functions,
                       List<Entry> entries, int totalWeight) {
    }

    public record Table(String type, List<Pool> pools, List<String> functions) {
        public static final Table EMPTY = new Table("", List.of(), List.of());
    }

    /** What a table gives per roll on average. {@code approximate} when conditions or tags make that a guess. */
    public record Expected(Map<String, Double> perRoll, boolean approximate) {
    }

    private LootAnalysis() {
    }

    public static Table parse(String json) {
        JsonElement root = JsonParser.parseString(json);
        return root.isJsonObject() ? parse(root.getAsJsonObject()) : Table.EMPTY;
    }

    public static Table parse(JsonObject table) {
        List<Pool> pools = new ArrayList<>();
        for (JsonElement element : array(table, "pools")) {
            if (element.isJsonObject()) {
                pools.add(pool(element.getAsJsonObject()));
            }
        }
        return new Table(string(table, "type"), pools, functions(table));
    }

    private static Pool pool(JsonObject pool) {
        List<Entry> entries = new ArrayList<>();
        int total = 0;
        List<JsonObject> raw = new ArrayList<>();
        for (JsonElement element : array(pool, "entries")) {
            if (element.isJsonObject()) {
                raw.add(element.getAsJsonObject());
                total += weight(element.getAsJsonObject());
            }
        }
        for (JsonObject entry : raw) {
            entries.add(entry(entry, total));
        }
        return new Pool(range(pool.get("rolls")), pool.has("bonus_rolls") ? range(pool.get("bonus_rolls"))
                : Range.exact(0), conditions(pool), functions(pool), entries, total);
    }

    private static int weight(JsonObject entry) {
        return entry.has("weight") && entry.get("weight").isJsonPrimitive() ? Math.max(0, entry.get("weight").getAsInt())
                : 1;
    }

    private static Entry entry(JsonObject entry, int poolWeight) {
        String kind = shorten(string(entry, "type"));
        String name = switch (kind) {
            case "item", "tag", "dynamic" -> shorten(string(entry, "name"));
            case "loot_table" -> entry.has("value") && entry.get("value").isJsonPrimitive()
                    ? entry.get("value").getAsString() : "(inline table)";
            default -> "";
        };
        int weight = weight(entry);
        Range count = Range.ONE;
        boolean bonus = false;
        List<String> functionNames = new ArrayList<>();
        for (JsonObject function : functionObjects(entry)) {
            String id = functionId(function);
            functionNames.add(describeFunction(id, function));
            if (id.equals("set_count") && function.has("count")) {
                Range set = range(function.get("count"));
                boolean add = function.has("add") && function.get("add").getAsBoolean();
                count = add ? new Range(count.min() + set.min(), count.max() + set.max(),
                        count.average() + set.average(), count.known() && set.known())
                        : set;
            } else if (id.equals("apply_bonus") || id.equals("looting_enchant") || id.equals("enchanted_count_increase")) {
                bonus = true;
            }
        }
        List<Entry> children = new ArrayList<>();
        for (JsonElement child : array(entry, "children")) {
            if (child.isJsonObject()) {
                children.add(entry(child.getAsJsonObject(), 0));
            }
        }
        double probability = poolWeight <= 0 ? 0 : (double) weight / poolWeight;
        return new Entry(kind, name, weight, probability, count, bonus, conditions(entry), functionNames, children);
    }

    // ---- numbers ----

    /**
     * A number provider. Plain numbers are constants; objects have a type: constant, uniform, binomial, the
     * arithmetic ones (add, mul, avg, min, max, sub, div, pow, negate, floor...) and weighted lists. A name that
     * refers to a provider registered elsewhere, or anything that depends on the game, is unknown.
     */
    static Range range(@Nullable JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return Range.ONE;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            return Range.exact(element.getAsDouble());
        }
        if (!element.isJsonObject()) {
            return Range.UNKNOWN;
        }
        JsonObject object = element.getAsJsonObject();
        String type = shorten(string(object, "type"));
        if (type.isEmpty()) {
            type = object.has("value") ? "constant" : object.has("min") && object.has("max") ? "uniform" : "";
        }
        return switch (type) {
            case "constant" -> range(object.get("value"));
            case "uniform" -> {
                Range low = range(object.get("min"));
                Range high = range(object.get("max"));
                yield Range.between(low.min(), high.max(), low.known() && high.known());
            }
            case "binomial" -> {
                Range n = range(object.get("n"));
                Range p = range(object.get("p"));
                yield n.known() && p.known() ? new Range(0, n.max(), n.average() * p.average(), true) : Range.UNKNOWN;
            }
            case "add", "mul", "avg", "min", "max" -> aggregate(type, inputs(object, "inputs"));
            case "sub" -> {
                Range left = range(object.get("left"));
                Range right = range(object.get("right"));
                yield new Range(left.min() - right.max(), left.max() - right.min(), left.average() - right.average(),
                        left.known() && right.known());
            }
            case "div" -> {
                Range left = range(object.get("left"));
                Range right = range(object.get("right"));
                yield right.isExact() && right.min() != 0 && left.known()
                        ? ordered(left.min() / right.min(), left.max() / right.min(), left.average() / right.min())
                        : Range.UNKNOWN;
            }
            case "pow" -> {
                Range base = range(object.get("base"));
                Range exponent = range(object.get("exponent"));
                yield base.isExact() && exponent.isExact() ? Range.exact(Math.pow(base.min(), exponent.min()))
                        : Range.UNKNOWN;
            }
            case "negate" -> unary(object, value -> -value);
            case "abs" -> unary(object, Math::abs);
            case "floor" -> unary(object, Math::floor);
            case "ceil" -> unary(object, Math::ceil);
            case "round" -> unary(object, value -> (double) Math.round(value));
            case "truncate" -> unary(object, value -> value < 0 ? Math.ceil(value) : Math.floor(value));
            case "sqrt" -> unary(object, value -> Math.sqrt(Math.max(0, value)));
            case "from_int", "from_float" -> unary(object, value -> value);
            case "weighted_list" -> weighted(object);
            default -> Range.UNKNOWN;
        };
    }

    private static Range ordered(double a, double b, double average) {
        return new Range(Math.min(a, b), Math.max(a, b), average, true);
    }

    private static Range unary(JsonObject object, java.util.function.DoubleUnaryOperator operation) {
        Range input = range(object.get("input"));
        if (!input.known()) {
            return Range.UNKNOWN;
        }
        return ordered(operation.applyAsDouble(input.min()), operation.applyAsDouble(input.max()),
                operation.applyAsDouble(input.average()));
    }

    private static List<Range> inputs(JsonObject object, String key) {
        List<Range> result = new ArrayList<>();
        for (JsonElement element : array(object, key)) {
            result.add(range(element));
        }
        return result;
    }

    private static Range aggregate(String type, List<Range> inputs) {
        if (inputs.isEmpty() || inputs.stream().anyMatch(input -> !input.known())) {
            return Range.UNKNOWN;
        }
        if (type.equals("avg")) {
            double min = 0;
            double max = 0;
            double average = 0;
            for (Range input : inputs) {
                min += input.min();
                max += input.max();
                average += input.average();
            }
            return new Range(min / inputs.size(), max / inputs.size(), average / inputs.size(), true);
        }
        Range result = inputs.getFirst();
        for (Range next : inputs.subList(1, inputs.size())) {
            result = switch (type) {
                case "add" -> new Range(result.min() + next.min(), result.max() + next.max(),
                        result.average() + next.average(), true);
                case "mul" -> {
                    double[] corners = {result.min() * next.min(), result.min() * next.max(),
                            result.max() * next.min(), result.max() * next.max()};
                    yield new Range(java.util.Arrays.stream(corners).min().getAsDouble(),
                            java.util.Arrays.stream(corners).max().getAsDouble(), result.average() * next.average(),
                            true);
                }
                case "min" -> new Range(Math.min(result.min(), next.min()), Math.min(result.max(), next.max()),
                        Math.min(result.average(), next.average()), true);
                case "max" -> new Range(Math.max(result.min(), next.min()), Math.max(result.max(), next.max()),
                        Math.max(result.average(), next.average()), true);
                default -> result;
            };
        }
        return result;
    }

    /** A weighted list: {@code distribution} is a list of {@code data} with a {@code weight}. */
    private static Range weighted(JsonObject object) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum = 0;
        double weights = 0;
        for (JsonElement element : array(object, "distribution")) {
            if (!element.isJsonObject()) {
                return Range.UNKNOWN;
            }
            JsonObject entry = element.getAsJsonObject();
            Range value = range(entry.has("data") ? entry.get("data") : entry.get("value"));
            double weight = entry.has("weight") && entry.get("weight").isJsonPrimitive()
                    ? entry.get("weight").getAsDouble() : 1;
            if (!value.known() || weight <= 0) {
                return Range.UNKNOWN;
            }
            min = Math.min(min, value.min());
            max = Math.max(max, value.max());
            sum += weight * value.average();
            weights += weight;
        }
        return weights <= 0 ? Range.UNKNOWN : new Range(min, max, sum / weights, true);
    }

    // ---- conditions and functions ----

    /**
     * The conditions on a pool, entry or function. The game writes one {@code condition} (several are an
     * {@code all_of}); older data packs have a {@code conditions} list. Both are read.
     */
    private static List<String> conditions(JsonObject owner) {
        List<String> result = new ArrayList<>();
        JsonElement single = owner.get("condition");
        if (single != null && single.isJsonObject()) {
            result.add(describeCondition(single.getAsJsonObject()));
        } else if (single != null && single.isJsonPrimitive()) {
            result.add(shorten(single.getAsString()));
        }
        for (JsonElement element : array(owner, "conditions")) {
            if (element.isJsonObject()) {
                result.add(describeCondition(element.getAsJsonObject()));
            }
        }
        return result;
    }

    /**
     * The functions on a pool, entry or table, flattened into a list. The game writes one {@code modifier}: a
     * function with a {@code type}, a list of them, or a {@code sequence}. Older data packs have a {@code functions}
     * list of functions with a {@code function} key. A name that stands for a function registered elsewhere shows
     * as itself.
     */
    private static List<JsonObject> functionObjects(JsonObject owner) {
        List<JsonObject> result = new ArrayList<>();
        flattenFunctions(owner.get("modifier"), result, 0);
        for (JsonElement element : array(owner, "functions")) {
            flattenFunctions(element, result, 0);
        }
        return result;
    }

    private static void flattenFunctions(@Nullable JsonElement element, List<JsonObject> into, int depth) {
        if (element == null || depth > 8) {
            return;
        }
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> flattenFunctions(child, into, depth + 1));
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (functionId(object).equals("sequence")) {
                for (JsonElement child : array(object, "functions")) {
                    flattenFunctions(child, into, depth + 1);
                }
            } else {
                into.add(object);
            }
        } else if (element.isJsonPrimitive()) {
            JsonObject reference = new JsonObject();
            reference.addProperty("type", element.getAsString());
            into.add(reference);
        }
    }

    private static String functionId(JsonObject function) {
        String type = string(function, "type");
        return shorten(type.isEmpty() ? string(function, "function") : type);
    }

    private static List<String> functions(JsonObject owner) {
        List<String> result = new ArrayList<>();
        for (JsonObject function : functionObjects(owner)) {
            result.add(describeFunction(functionId(function), function));
        }
        return result;
    }

    static String describeCondition(JsonObject condition) {
        String type = string(condition, "type");
        String id = shorten(type.isEmpty() ? string(condition, "condition") : type);
        return switch (id) {
            case "random_chance" -> "chance " + percent(range(condition.get("chance")));
            case "random_chance_with_enchanted_bonus" -> "chance " + percent(range(condition.get("unenchanted_chance")))
                    + " and more with an enchantment";
            case "killed_by_player" -> "killed by a player";
            case "survives_explosion" -> "survives explosions";
            case "table_bonus" -> "chance depends on an enchantment";
            case "match_tool" -> "tool matches";
            case "block_state_property" -> "block state " + (condition.has("block") ? "of " + shorten(string(condition,
                    "block")) : "matches");
            case "entity_properties" -> "entity matches";
            case "damage_source_properties" -> "damage matches";
            case "location_check" -> "place matches";
            case "weather_check" -> "weather matches";
            case "time_check" -> "time matches";
            case "value_check", "int_value_check", "float_value_check" -> "value matches";
            case "match_block" -> "block matches";
            case "entity_scores" -> "score matches";
            case "environment_attribute_check" -> "environment matches";
            case "enchantment_active_check" -> "enchantment active";
            case "inverted" -> "not (" + (condition.has("term") && condition.get("term").isJsonObject()
                    ? describeCondition(condition.getAsJsonObject("term")) : "?") + ")";
            case "any_of", "all_of" -> (id.equals("any_of") ? "any of " : "all of ") + describeTerms(condition);
            default -> id.isEmpty() ? "?" : id.replace('_', ' ');
        };
    }

    private static String describeTerms(JsonObject condition) {
        List<String> terms = new ArrayList<>();
        for (JsonElement term : array(condition, "terms")) {
            if (term.isJsonObject()) {
                terms.add(describeCondition(term.getAsJsonObject()));
            }
        }
        return "(" + String.join(", ", terms) + ")";
    }

    static String describeFunction(String id, JsonObject function) {
        return switch (id) {
            case "set_count" -> "count " + range(function.get("count")).text()
                    + (function.has("add") && function.get("add").getAsBoolean() ? " added" : "");
            case "apply_bonus" -> "more with " + (function.has("enchantment") ? shorten(string(function, "enchantment"))
                    : "an enchantment");
            case "looting_enchant", "enchanted_count_increase" -> "more with an enchantment";
            case "explosion_decay" -> "lost in explosions";
            case "enchant_randomly" -> "random enchantment";
            case "enchant_with_levels" -> "enchanted at level " + range(function.get("levels")).text();
            case "set_potion" -> "potion " + shorten(string(function, "id"));
            case "set_name" -> "named";
            case "furnace_smelt" -> "smelted when burning";
            case "limit_count" -> "limited";
            default -> id.isEmpty() ? "?" : id.replace('_', ' ');
        };
    }

    // ---- expectation ----

    /** Items handed out per roll of the whole table, on average, if no condition ever fails. */
    public static Expected expected(Table table) {
        Map<String, Double> items = new TreeMap<>();
        boolean[] approximate = {false};
        for (Pool pool : table.pools()) {
            if (!pool.conditions().isEmpty() || !pool.rolls().known()) {
                approximate[0] = true;
            }
            double rolls = pool.rolls().average();
            for (Entry entry : pool.entries()) {
                add(items, entry, rolls * entry.probability(), approximate);
            }
        }
        return new Expected(items, approximate[0]);
    }

    private static void add(Map<String, Double> items, Entry entry, double weight, boolean[] approximate) {
        if (!entry.conditions().isEmpty() || entry.bonus() || !entry.count().known()) {
            approximate[0] = true;
        }
        switch (entry.kind()) {
            case "item" -> items.merge(entry.name(), weight * entry.count().average(), Double::sum);
            case "tag" -> {
                approximate[0] = true;
                items.merge("#" + entry.name(), weight * entry.count().average(), Double::sum);
            }
            case "loot_table" -> {
                approximate[0] = true;
                items.merge("(table " + entry.name() + ")", weight, Double::sum);
            }
            case "group" -> entry.children().forEach(child -> add(items, child, weight, approximate));
            case "alternatives", "sequence" -> {
                // Which child applies depends on conditions; the first is the usual answer.
                approximate[0] = true;
                if (!entry.children().isEmpty()) {
                    add(items, entry.children().getFirst(), weight, approximate);
                }
            }
            default -> {
            }
        }
    }

    // ---- helpers ----

    private static List<JsonElement> array(JsonObject object, String key) {
        List<JsonElement> result = new ArrayList<>();
        JsonElement element = object.get(key);
        if (element != null && element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            array.forEach(result::add);
        }
        return result;
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    /** {@code minecraft:item} to {@code item}; other namespaces are kept whole. */
    public static String shorten(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private static String percent(Range chance) {
        return chance.known() ? number(chance.average() * 100) + "%" : "?";
    }

    private static String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value)
                : String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
