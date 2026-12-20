package me.m0dii.modules.recipes;

import net.minecraft.client.Minecraft;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.*;

import java.util.*;

/**
 * The recipes this client knows, indexed by what they make and what they use. In singleplayer that is every recipe
 * of the world; a server only tells the client the recipes the player has unlocked.
 */
public final class RecipeBook {
    /**
     * One recipe. {@code inputs} are its ingredient places, row by row for {@code width} places a row, each with the
     * items that fit (none for an empty place).
     */
    public record Entry(List<List<ItemStack>> inputs, int width, ItemStack station, ItemStack result) {
    }

    private final Map<Item, List<Entry>> madeBy = new HashMap<>();
    private final Map<Item, List<Entry>> usedIn = new HashMap<>();
    private final boolean complete;

    private RecipeBook(boolean complete) {
        this.complete = complete;
    }

    /** Whether these are all recipes, rather than only the unlocked ones. */
    public boolean complete() {
        return complete;
    }

    public List<Entry> madeBy(Item item) {
        return madeBy.getOrDefault(item, List.of());
    }

    public List<Entry> usedIn(Item item) {
        return usedIn.getOrDefault(item, List.of());
    }

    public static RecipeBook load(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        RecipeBook book = new RecipeBook(server != null);
        if (mc.level == null || mc.player == null) {
            return book;
        }
        ContextMap context = SlotDisplayContext.fromLevel(mc.level);
        if (server != null) {
            for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
                holder.value().display().forEach(display -> book.add(display, context));
            }
        } else {
            mc.player.getRecipeBook().getCollections().forEach(collection -> collection.getRecipes()
                    .forEach(entry -> book.add(entry.display(), context)));
        }
        return book;
    }

    private void add(RecipeDisplay display, ContextMap context) {
        List<SlotDisplay> places = new ArrayList<>();
        int width = 3;
        switch (display) {
            case ShapedCraftingRecipeDisplay shaped -> {
                places.addAll(shaped.ingredients());
                width = shaped.width();
            }
            case ShapelessCraftingRecipeDisplay shapeless -> places.addAll(shapeless.ingredients());
            case FurnaceRecipeDisplay furnace -> places.add(furnace.ingredient());
            case StonecutterRecipeDisplay stonecutter -> places.add(stonecutter.input());
            case SmithingRecipeDisplay smithing -> {
                places.add(smithing.template());
                places.add(smithing.base());
                places.add(smithing.addition());
            }
            default -> {
                return;
            }
        }
        ItemStack result = display.result().resolveForFirstStack(context);
        if (result.isEmpty()) {
            return;
        }
        List<List<ItemStack>> inputs = places.stream().map(place -> place.resolveForStacks(context)).toList();
        Entry entry = new Entry(inputs, Math.max(1, width), display.craftingStation().resolveForFirstStack(context),
                result);
        madeBy.computeIfAbsent(result.getItem(), item -> new ArrayList<>()).add(entry);
        Set<Item> used = new HashSet<>();
        inputs.forEach(options -> options.forEach(stack -> used.add(stack.getItem())));
        used.forEach(item -> usedIn.computeIfAbsent(item, key -> new ArrayList<>()).add(entry));
    }
}
