package me.m0dii.modules.schematics.edit;

import me.m0dii.modules.schematics.Schematic;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.function.Function;

/** The edits that can be made to a schematic: swapping blocks, turning it on its side and cutting out layers. */
public final class SchematicEdits {
    /** What an edit did, for the message that tells the player. */
    public record Outcome(Schematic schematic, long changed) {
    }

    private SchematicEdits() {
    }

    /**
     * Replaces every state of one block with the same state of another: stairs keep their facing, half and shape, a
     * log keeps its axis. Properties the new block does not have are dropped; properties that only it has take their
     * defaults.
     */
    public static Outcome swapBlock(Schematic schematic, Block from, Block to) {
        if (from == to) {
            return new Outcome(schematic, 0);
        }
        long changed = schematic.countStates().entrySet().stream()
                .filter(entry -> entry.getKey().getBlock() == from).mapToLong(java.util.Map.Entry::getValue).sum();
        if (changed == 0) {
            return new Outcome(schematic, 0);
        }
        return new Outcome(schematic.mapStates(state -> state.getBlock() == from ? carryOver(state, to) : state),
                changed);
    }

    /** Replaces one exact state with another. */
    public static Outcome swapState(Schematic schematic, BlockState from, BlockState to) {
        long changed = schematic.countStates().getOrDefault(from, 0L);
        if (changed == 0 || from == to) {
            return new Outcome(schematic, 0);
        }
        return new Outcome(schematic.mapStates(state -> state == from ? to : state), changed);
    }

    /** A palette replacement by rule, such as "every wood slab to the same slab in spruce". */
    public static Outcome swapWhere(Schematic schematic, java.util.function.Predicate<BlockState> match,
                                    Function<BlockState, BlockState> replacement) {
        long changed = schematic.countStates().entrySet().stream().filter(entry -> match.test(entry.getKey()))
                .mapToLong(java.util.Map.Entry::getValue).sum();
        if (changed == 0) {
            return new Outcome(schematic, 0);
        }
        return new Outcome(schematic.mapStates(state -> match.test(state) ? replacement.apply(state) : state),
                changed);
    }

    /** The state of {@code block} that has the same property values as {@code state} wherever both have the property. */
    public static BlockState carryOver(BlockState state, Block block) {
        BlockState result = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            result = copyProperty(state, result, property);
        }
        return result;
    }

    private static <T extends Comparable<T>> BlockState copyProperty(BlockState from, BlockState to,
                                                                      Property<T> property) {
        if (!to.hasProperty(property)) {
            // The same name and type on another block is a different Property object, as for stairs and slabs.
            for (Property<?> candidate : to.getProperties()) {
                if (candidate.getName().equals(property.getName()) && candidate.getValueClass() == property.getValueClass()) {
                    return copyByName(from, to, property, candidate);
                }
            }
            return to;
        }
        T value = from.getValue(property);
        return property.getPossibleValues().contains(value) ? to.setValue(property, value) : to;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copyByName(BlockState from, BlockState to, Property<?> source, Property<?> target) {
        Comparable value = from.getValue((Property) source);
        return target.getPossibleValues().contains(value) ? to.setValue((Property) target, value) : to;
    }

    /** Quarter turns around the X axis (north goes down) or the Z axis (east goes up). */
    public static Schematic rotateVertically(Schematic schematic, Direction.Axis axis, int quarterTurns) {
        return schematic.rotatedAround(axis, quarterTurns);
    }

    /** Only layers {@code fromLayer} to {@code toLayer}, counted from 1 at the bottom, inclusive. */
    public static Schematic layers(Schematic schematic, int fromLayer, int toLayer) {
        return schematic.slice(Math.min(fromLayer, toLayer) - 1, Math.max(fromLayer, toLayer) - 1);
    }
}
