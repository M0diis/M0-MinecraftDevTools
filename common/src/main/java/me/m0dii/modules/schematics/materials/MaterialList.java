package me.m0dii.modules.schematics.materials;

import me.m0dii.modules.schematics.Schematic;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a schematic is built from: the items of its blocks, of what its containers hold, and of the entities it has
 * (item frames, armor stands, minecarts and boats, with what they hold). Counting works on the palette, so it costs
 * the same for a small build and a huge one.
 */
public final class MaterialList {
    /** How many of an item the schematic needs, and where from. */
    public record Line(String item, long blocks, long containers, long entities) {
        public long total() {
            return blocks + containers + entities;
        }

        Line plus(Line other) {
            return new Line(item, blocks + other.blocks, containers + other.containers, entities + other.entities);
        }
    }

    private MaterialList() {
    }

    /** All lines, the most needed first (ties by name). */
    public static List<Line> count(Schematic schematic) {
        Map<String, long[]> counts = new HashMap<>();
        for (Map.Entry<BlockState, Long> entry : schematic.countStates().entrySet()) {
            String item = itemOf(entry.getKey());
            long amount = (long) blockItemCount(entry.getKey()) * entry.getValue();
            if (item != null && amount > 0) {
                counts.computeIfAbsent(item, k -> new long[3])[0] += amount;
            }
        }
        Map<String, Long> found = new HashMap<>();
        for (CompoundTag tag : schematic.blockEntityTags()) {
            SchematicItems.count(tag, found);
        }
        found.forEach((item, amount) -> counts.computeIfAbsent(item, k -> new long[3])[1] += amount);
        found.clear();
        for (Schematic.EntityData entity : schematic.entities()) {
            String own = entityItem(entity.tag().getStringOr("id", ""));
            if (own != null) {
                counts.computeIfAbsent(own, k -> new long[3])[2]++;
            }
            SchematicItems.count(entity.tag(), found);
        }
        found.forEach((item, amount) -> counts.computeIfAbsent(item, k -> new long[3])[2] += amount);
        List<Line> lines = new ArrayList<>();
        counts.forEach((item, parts) -> lines.add(new Line(item, parts[0], parts[1], parts[2])));
        lines.sort(Comparator.comparingLong(Line::total).reversed().thenComparing(Line::item));
        return lines;
    }

    /** The item id of a block, or {@code null} for blocks with no item (fire, water, technical blocks). */
    public static @Nullable String itemOf(BlockState state) {
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? null : BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** How many items a block takes: none for the second half of two-block blocks, two for double slabs. */
    public static int blockItemCount(BlockState state) {
        if (state.isAir()) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return 0;
        }
        return state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
    }

    /**
     * The item that places an entity of a build (item frame, painting, armor stand, minecart, boat), or {@code null}
     * for anything else, so that a mob or arrow in a file is not mistaken for material.
     */
    static @Nullable String entityItem(String entityId) {
        Identifier id = Identifier.tryParse(entityId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        String path = id.getPath();
        boolean placeable = path.endsWith("item_frame") || path.equals("painting") || path.equals("armor_stand")
                || path.endsWith("minecart") || path.endsWith("boat") || path.endsWith("raft");
        return placeable ? id.toString() : null;
    }

    /** Totals by item id, for the code that compares them with what is available. */
    public static Map<String, Long> totals(List<Line> lines) {
        Map<String, Long> totals = new HashMap<>();
        lines.forEach(line -> totals.merge(line.item(), line.total(), Long::sum));
        return totals;
    }
}
