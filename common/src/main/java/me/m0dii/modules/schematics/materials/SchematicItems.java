package me.m0dii.modules.schematics.materials;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Map;

/**
 * Finds the item stacks inside block entity and entity data, however deeply they are nested: chest and barrel
 * contents, item frames, armor stands, minecart and boat chests, and the contents of shulker boxes and bundles held
 * in any of them.
 * <p>
 * A stack is any compound with a string {@code id} and a positive int {@code count}; the data of a block entity or
 * entity has an {@code id} but no {@code count}, so it is never mistaken for one.
 */
public final class SchematicItems {
    /** Containers do not nest this deep in the game; the limit only guards against hostile files. */
    private static final int MAX_DEPTH = 24;

    private SchematicItems() {
    }

    /** Adds every stack found in {@code tag} (and in the stacks inside it) to {@code into}, by item id. */
    public static void count(Tag tag, Map<String, Long> into) {
        walk(tag, 1, into, 0);
    }

    private static void walk(Tag tag, long multiplier, Map<String, Long> into, int depth) {
        if (depth > MAX_DEPTH) {
            return;
        }
        if (tag instanceof CompoundTag compound) {
            String id = compound.getStringOr("id", "");
            int count = compound.getIntOr("count", 0);
            long inner = multiplier;
            if (!id.isEmpty() && count > 0) {
                into.merge(id, multiplier * count, Long::sum);
                // What is inside a stack exists once per item of the stack.
                inner = multiplier * count;
            }
            for (String key : compound.keySet()) {
                Tag child = compound.get(key);
                if (child instanceof CompoundTag || child instanceof ListTag) {
                    walk(child, inner, into, depth + 1);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag child : list) {
                if (child instanceof CompoundTag || child instanceof ListTag) {
                    walk(child, multiplier, into, depth + 1);
                }
            }
        }
    }
}
