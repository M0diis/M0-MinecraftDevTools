package me.m0dii.modules.schematics.materials;


import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Breaks items down into what they are crafted from, down to raw materials: stone bricks into stone, planks into
 * logs, and so on. Crafts are rounded up once per item, not once per use, so ten stairs and ten slabs of the same
 * planks do not each waste part of a craft.
 */
public final class RawMaterials {
    /** One way to craft an item: it yields {@code output} items from the given inputs (item id to amount). */
    public record Recipe(int output, Map<String, Integer> inputs) {
    }

    /** Where recipes come from. Recipes are listed best first: the first that does not go in a circle is used. */
    @FunctionalInterface
    public interface RecipeIndex {
        List<Recipe> recipesFor(String item);
    }

    /** What {@link #expand} found. */
    public record Result(Map<String, Long> raw, Map<String, Long> crafted) {
    }

    private RawMaterials() {
    }

    /**
     * Items that stay as they are even where a recipe could turn them back into something else: metals and gems are
     * the end of the line for a builder, while a block of them is not.
     */
    public static boolean isBaseItem(String item) {
        String path = item.contains(":") ? item.substring(item.indexOf(':') + 1) : item;
        return path.endsWith("_ingot") || path.endsWith("_nugget") || path.endsWith("_shard")
                || path.endsWith("_dust") || path.endsWith("_scrap") || path.endsWith("_dye")
                || switch (path) {
            case "diamond", "emerald", "lapis_lazuli", "redstone", "coal", "charcoal", "quartz", "glowstone_dust",
                 "slime_ball", "honey_bottle", "clay_ball", "brick", "nether_brick", "resin_brick",
                 "string", "leather", "iron_ingot", "gold_ingot", "copper_ingot", "netherite_ingot",
                 "bone", "bone_meal", "gunpowder", "blaze_rod", "ender_pearl", "amethyst_shard" -> true;
            default -> false;
        };
    }

    /**
     * @param items what is needed, by item id
     * @param index the recipes
     * @return the raw items needed, and how many of each crafted item have to be made on the way
     */
    public static Result expand(Map<String, Long> items, RecipeIndex index) {
        // Which recipe each item uses, found by walking down from what is needed; a recipe that leads back to an
        // item still being resolved is skipped, which is what breaks the ingot-block-ingot circle.
        Map<String, Recipe> chosen = new HashMap<>();
        Set<String> visiting = new HashSet<>();
        List<String> postOrder = new ArrayList<>();
        Set<String> done = new HashSet<>();
        for (String item : new TreeMap<>(items).keySet()) {
            resolve(item, index, chosen, visiting, done, postOrder);
        }
        // Consumers come before what they consume, so each item's demand is complete when it is processed.
        Map<String, Long> demand = new LinkedHashMap<>(items);
        Map<String, Long> raw = new TreeMap<>();
        Map<String, Long> crafted = new TreeMap<>();
        for (int i = postOrder.size() - 1; i >= 0; i--) {
            String item = postOrder.get(i);
            long needed = demand.getOrDefault(item, 0L);
            if (needed <= 0) {
                continue;
            }
            Recipe recipe = chosen.get(item);
            if (recipe == null) {
                raw.merge(item, needed, Long::sum);
                continue;
            }
            long crafts = (needed + recipe.output() - 1) / recipe.output();
            crafted.merge(item, crafts * recipe.output(), Long::sum);
            for (Map.Entry<String, Integer> input : recipe.inputs().entrySet()) {
                demand.merge(input.getKey(), crafts * input.getValue(), Long::sum);
            }
        }
        return new Result(raw, crafted);
    }

    private static boolean resolve(String item, RecipeIndex index, Map<String, Recipe> chosen, Set<String> visiting,
                                   Set<String> done, List<String> postOrder) {
        if (done.contains(item)) {
            return true;
        }
        if (!visiting.add(item)) {
            return false;
        }
        Recipe pick = null;
        if (!isBaseItem(item)) {
            for (Recipe candidate : index.recipesFor(item)) {
                if (candidate.output() < 1 || candidate.inputs().isEmpty()) {
                    continue;
                }
                boolean circular = false;
                for (String input : candidate.inputs().keySet()) {
                    // An input that is still being resolved sits above this item: using this recipe would circle.
                    if (visiting.contains(input) || !resolve(input, index, chosen, visiting, done, postOrder)) {
                        circular = true;
                        break;
                    }
                }
                if (!circular) {
                    pick = candidate;
                    break;
                }
            }
        }
        visiting.remove(item);
        if (pick != null) {
            chosen.put(item, pick);
        }
        done.add(item);
        postOrder.add(item);
        return true;
    }

    /** A recipe index over a plain map, for tests and for fixed tables. */
    public static RecipeIndex indexOf(Map<String, List<Recipe>> recipes) {
        return item -> recipes.getOrDefault(item, List.of());
    }

}
