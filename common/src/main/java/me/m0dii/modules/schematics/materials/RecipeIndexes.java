package me.m0dii.modules.schematics.materials;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the game's crafting recipes into a {@link RawMaterials.RecipeIndex}. Only crafting-table recipes are used:
 * smelting, stonecutting and smithing are not how a builder thinks about what a block is made of.
 */
public final class RecipeIndexes {
    private RecipeIndexes() {
    }

    /** An index with no recipes: everything is raw. */
    public static RawMaterials.RecipeIndex empty() {
        return item -> List.of();
    }

    /** Builds an index from loaded recipes (a server's recipe manager holds them all). */
    public static RawMaterials.RecipeIndex fromRecipes(Collection<? extends RecipeHolder<?>> holders) {
        List<? extends RecipeHolder<?>> ordered = holders.stream()
                .sorted(Comparator.comparing(holder -> holder.id().identifier().toString())).toList();
        Map<String, List<RawMaterials.Recipe>> byOutput = new HashMap<>();
        for (RecipeHolder<?> holder : ordered) {
            Recipe<?> recipe = holder.value();
            if (!(recipe instanceof ShapedRecipe) && !(recipe instanceof ShapelessRecipe)) {
                continue;
            }
            ItemStack result = recipe instanceof ShapedRecipe shaped ? shaped.assemble(CraftingInput.EMPTY)
                    : ((ShapelessRecipe) recipe).assemble(CraftingInput.EMPTY);
            if (result.isEmpty()) {
                continue;
            }
            Map<String, Integer> inputs = new LinkedHashMap<>();
            for (Ingredient ingredient : recipe.placementInfo().ingredients()) {
                String chosen = choose(ingredient);
                if (chosen != null) {
                    inputs.merge(chosen, 1, Integer::sum);
                }
            }
            String output = BuiltInRegistries.ITEM.getKey(result.getItem()).toString();
            // A recipe that needs its own result (dyeing, repairs, "uncraft" loops) tells nothing about its makeup.
            if (!inputs.isEmpty() && !inputs.containsKey(output)) {
                byOutput.computeIfAbsent(output, key -> new ArrayList<>())
                        .add(new RawMaterials.Recipe(result.getCount(), Map.copyOf(inputs)));
            }
        }
        return RawMaterials.indexOf(byOutput);
    }

    /** Of the items an ingredient accepts, the first in the item registry: oak for "any planks". */
    static String choose(Ingredient ingredient) {
        return ingredient.items().map(Holder::value).min(Comparator.comparingInt(BuiltInRegistries.ITEM::getId))
                .map(item -> BuiltInRegistries.ITEM.getKey(item).toString()).orElse(null);
    }
}
