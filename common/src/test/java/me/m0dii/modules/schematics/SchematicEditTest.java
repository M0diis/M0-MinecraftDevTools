package me.m0dii.modules.schematics;

import me.m0dii.modules.schematics.edit.SchematicEdits;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchematicEditTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Schematic box(int x, int y, int z) {
        return new Schematic("test", "me", x, y, z);
    }

    // ---- palette replace ----

    @Test
    void swappingABlockKeepsTheStateOfStairs() {
        Schematic schematic = box(3, 1, 1);
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)
                .setValue(BlockStateProperties.HALF, Half.TOP);
        schematic.set(0, 0, 0, stairs);
        schematic.set(1, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(2, 0, 0, stairs);

        SchematicEdits.Outcome outcome = SchematicEdits.swapBlock(schematic, Blocks.OAK_STAIRS, Blocks.SPRUCE_STAIRS);

        assertEquals(2, outcome.changed());
        BlockState swapped = outcome.schematic().get(0, 0, 0);
        assertSame(Blocks.SPRUCE_STAIRS, swapped.getBlock());
        assertEquals(Direction.WEST, swapped.getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Half.TOP, swapped.getValue(BlockStateProperties.HALF));
        assertSame(Blocks.STONE, outcome.schematic().get(1, 0, 0).getBlock());
        // The original is untouched, which is what makes undo possible.
        assertSame(Blocks.OAK_STAIRS, schematic.get(0, 0, 0).getBlock());
    }

    @Test
    void swappingToABlockWithFewerPropertiesDropsThemAndKeepsBlockEntities() {
        Schematic schematic = box(1, 1, 1);
        schematic.set(0, 0, 0, Blocks.OAK_STAIRS.defaultBlockState());
        CompoundTag tag = new CompoundTag();
        tag.putString("marker", "kept");
        schematic.setBlockEntity(0, 0, 0, tag);

        Schematic result = SchematicEdits.swapBlock(schematic, Blocks.OAK_STAIRS, Blocks.STONE).schematic();

        assertSame(Blocks.STONE, result.get(0, 0, 0).getBlock());
        assertEquals("kept", result.blockEntity(0, 0, 0).getStringOr("marker", ""));
        assertNotSame(tag, result.blockEntity(0, 0, 0));
    }

    @Test
    void swappingABlockThatIsNotThereChangesNothing() {
        Schematic schematic = box(1, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        SchematicEdits.Outcome outcome = SchematicEdits.swapBlock(schematic, Blocks.DIRT, Blocks.GRASS_BLOCK);
        assertEquals(0, outcome.changed());
        assertSame(schematic, outcome.schematic());
    }

    @Test
    void swappingOneExactStateLeavesTheOthers() {
        Schematic schematic = box(2, 1, 1);
        BlockState north = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState south = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        schematic.set(0, 0, 0, north);
        schematic.set(1, 0, 0, south);
        Schematic result = SchematicEdits.swapState(schematic, north, Blocks.BLAST_FURNACE.defaultBlockState())
                .schematic();
        assertSame(Blocks.BLAST_FURNACE, result.get(0, 0, 0).getBlock());
        assertEquals(south, result.get(1, 0, 0));
    }

    @Test
    void swappingByRuleAppliesTheReplacementToEveryMatch() {
        Schematic schematic = box(3, 1, 1);
        schematic.set(0, 0, 0, Blocks.OAK_PLANKS.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.BIRCH_PLANKS.defaultBlockState());
        schematic.set(2, 0, 0, Blocks.STONE.defaultBlockState());
        SchematicEdits.Outcome outcome = SchematicEdits.swapWhere(schematic,
                state -> state.is(Blocks.OAK_PLANKS) || state.is(Blocks.BIRCH_PLANKS),
                state -> Blocks.SPRUCE_PLANKS.defaultBlockState());
        assertEquals(2, outcome.changed());
        assertSame(Blocks.SPRUCE_PLANKS, outcome.schematic().get(0, 0, 0).getBlock());
        assertSame(Blocks.SPRUCE_PLANKS, outcome.schematic().get(1, 0, 0).getBlock());
        assertSame(Blocks.STONE, outcome.schematic().get(2, 0, 0).getBlock());
    }

    @Test
    void absentCellsStayAbsentWhenStatesAreMapped() {
        Schematic schematic = box(2, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        Schematic result = SchematicEdits.swapBlock(schematic, Blocks.STONE, Blocks.DIRT).schematic();
        assertNull(result.get(1, 0, 0));
    }

    @Test
    void mergingTwoStatesIntoOneKeepsEveryCell() {
        Schematic schematic = box(2, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.COBBLESTONE.defaultBlockState());
        Schematic result = schematic.mapStates(state -> Blocks.DIRT.defaultBlockState());
        assertSame(Blocks.DIRT, result.get(0, 0, 0).getBlock());
        assertSame(Blocks.DIRT, result.get(1, 0, 0).getBlock());
        assertEquals(1, result.palette().size());
        assertEquals(2L, result.countStates().get(Blocks.DIRT.defaultBlockState()));
    }

    // ---- layers ----

    @Test
    void aSliceKeepsOnlyTheLayersAndTheirData() {
        Schematic schematic = box(2, 4, 2);
        for (int y = 0; y < 4; y++) {
            schematic.set(0, y, 0, y % 2 == 0 ? Blocks.STONE.defaultBlockState() : Blocks.DIRT.defaultBlockState());
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("marker", "layer2");
        schematic.setBlockEntity(0, 2, 0, tag);
        schematic.addEntity(0.5, 2.5, 0.5, new CompoundTag());
        schematic.addEntity(0.5, 0.5, 0.5, new CompoundTag());

        Schematic slice = schematic.slice(1, 2);

        assertEquals(2, slice.sizeY());
        assertSame(Blocks.DIRT, slice.get(0, 0, 0).getBlock());
        assertSame(Blocks.STONE, slice.get(0, 1, 0).getBlock());
        assertEquals("layer2", slice.blockEntity(0, 1, 0).getStringOr("marker", ""));
        assertEquals(1, slice.entities().size());
        assertEquals(1.5, slice.entities().get(0).y(), 1e-9);
    }

    @Test
    void layersAreCountedFromOneAndEitherWayRound() {
        Schematic schematic = box(1, 5, 1);
        for (int y = 0; y < 5; y++) {
            schematic.set(0, y, 0, Blocks.STONE.defaultBlockState());
        }
        assertEquals(3, SchematicEdits.layers(schematic, 2, 4).sizeY());
        assertEquals(3, SchematicEdits.layers(schematic, 4, 2).sizeY());
        assertEquals(1, SchematicEdits.layers(schematic, 5, 5).sizeY());
        // Out of range is clamped rather than failing.
        assertEquals(5, SchematicEdits.layers(schematic, -3, 99).sizeY());
    }

    // ---- vertical rotation ----

    @Test
    void turningAroundXMovesBlocksAndSwapsHeightAndDepth() {
        Schematic schematic = box(2, 3, 4);
        schematic.set(1, 2, 3, Blocks.GOLD_BLOCK.defaultBlockState());
        Schematic turned = schematic.rotatedAround(Direction.Axis.X, 1);
        assertEquals(2, turned.sizeX());
        assertEquals(4, turned.sizeY());
        assertEquals(3, turned.sizeZ());
        // x stays, y takes z, z counts down from the old top.
        assertSame(Blocks.GOLD_BLOCK, turned.get(1, 3, 0).getBlock());
        assertEquals(1L, turned.countStates().get(Blocks.GOLD_BLOCK.defaultBlockState()));
    }

    @Test
    void turningAroundZMovesBlocksAndSwapsWidthAndHeight() {
        Schematic schematic = box(2, 3, 4);
        schematic.set(1, 2, 3, Blocks.GOLD_BLOCK.defaultBlockState());
        Schematic turned = schematic.rotatedAround(Direction.Axis.Z, 1);
        assertEquals(3, turned.sizeX());
        assertEquals(2, turned.sizeY());
        assertEquals(4, turned.sizeZ());
        // x counts down from the old top, y takes x, z stays.
        assertSame(Blocks.GOLD_BLOCK, turned.get(0, 1, 3).getBlock());
    }

    @Test
    void fourQuarterTurnsAreTheIdentityOnEveryCell() {
        Schematic schematic = box(3, 4, 5);
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 5; z++) {
                for (int x = 0; x < 3; x++) {
                    if ((x + y * 3 + z * 7) % 3 != 0) {
                        schematic.set(x, y, z, (x + y + z) % 2 == 0
                                ? Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING,
                                Direction.values()[(x + y + z) % 6])
                                : Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS,
                                Direction.Axis.values()[(x * y + z) % 3]));
                    }
                }
            }
        }
        for (Direction.Axis axis : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z}) {
            Schematic back = schematic.rotatedAround(axis, 4);
            assertEquals(schematic.sizeX(), back.sizeX());
            assertEquals(schematic.sizeY(), back.sizeY());
            assertEquals(schematic.sizeZ(), back.sizeZ());
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 5; z++) {
                    for (int x = 0; x < 3; x++) {
                        assertEquals(schematic.get(x, y, z), back.get(x, y, z), axis + " at " + x + "," + y + "," + z);
                    }
                }
            }
            // Turning back the other way after turning once is also the identity.
            Schematic there = schematic.rotatedAround(axis, 1);
            Schematic returned = there.rotatedAround(axis, -1);
            assertEquals(schematic.get(2, 3, 4), returned.get(2, 3, 4));
        }
    }

    @Test
    void blocksThatFaceUpAndDownTurnWithTheBuild() {
        assertEquals(Direction.NORTH, Schematic.turnDirection(Direction.UP, Direction.Axis.X));
        assertEquals(Direction.DOWN, Schematic.turnDirection(Direction.NORTH, Direction.Axis.X));
        assertEquals(Direction.UP, Schematic.turnDirection(Direction.EAST, Direction.Axis.Z));
        assertEquals(Direction.EAST, Schematic.turnDirection(Direction.DOWN, Direction.Axis.Z));
        // The axis a rotation is around does not move.
        assertEquals(Direction.EAST, Schematic.turnDirection(Direction.EAST, Direction.Axis.X));
        assertEquals(Direction.NORTH, Schematic.turnDirection(Direction.NORTH, Direction.Axis.Z));

        BlockState dispenser = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        assertEquals(Direction.NORTH, Schematic.turnState(dispenser, Direction.Axis.X)
                .getValue(BlockStateProperties.FACING));
        BlockState log = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        assertEquals(Direction.Axis.Z, Schematic.turnState(log, Direction.Axis.X).getValue(BlockStateProperties.AXIS));
        assertEquals(Direction.Axis.X, Schematic.turnState(log, Direction.Axis.Z).getValue(BlockStateProperties.AXIS));
    }

    @Test
    void aBlockThatCannotFaceTheNewWayKeepsItsState() {
        // Stairs only face sideways; turning around X would send north to down, which they cannot do.
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        assertEquals(stairs, Schematic.turnState(stairs, Direction.Axis.X));
    }

    @Test
    void theDirectionMapAgreesWithThePositionMap() {
        // A hopper under a dispenser pointing up, turned around X: the block above becomes the block to the north,
        // and the dispenser must point at it.
        Schematic schematic = box(1, 2, 3);
        schematic.set(0, 0, 1, Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        schematic.set(0, 1, 1, Blocks.STONE.defaultBlockState());
        Schematic turned = schematic.rotatedAround(Direction.Axis.X, 1);
        // Find the dispenser and check that the block it faces is the stone.
        for (int y = 0; y < turned.sizeY(); y++) {
            for (int z = 0; z < turned.sizeZ(); z++) {
                BlockState state = turned.get(0, y, z);
                if (state != null && state.is(Blocks.DISPENSER)) {
                    Direction facing = state.getValue(BlockStateProperties.FACING);
                    BlockState target = turned.get(0, y + facing.getStepY(), z + facing.getStepZ());
                    assertTrue(target != null && target.is(Blocks.STONE), "the dispenser faces " + facing);
                }
            }
        }
    }

    @Test
    void turningAroundYIsNotThisMethod() {
        assertThrows(IllegalArgumentException.class, () -> box(1, 1, 1).rotatedAround(Direction.Axis.Y, 1));
    }

    // ---- entities travel with the build ----

    private static CompoundTag frame(String item) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:item_frame");
        CompoundTag stack = new CompoundTag();
        stack.putString("id", item);
        stack.putInt("count", 1);
        tag.put("Item", stack);
        return tag;
    }

    @Test
    void entitiesMoveWithRotationsAndFlips() {
        Schematic schematic = box(4, 2, 6);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.addEntity(1.5, 0.5, 4.5, frame("minecraft:apple"));

        Schematic yawed = schematic.transformed(Mirror.NONE, Rotation.CLOCKWISE_90);
        // Clockwise: new x = old z from the far edge, new z = old x.
        assertEquals(6 - 4.5, yawed.entities().get(0).x(), 1e-9);
        assertEquals(1.5, yawed.entities().get(0).z(), 1e-9);

        Schematic flipped = schematic.flippedVertically();
        assertEquals(2 - 0.5, flipped.entities().get(0).y(), 1e-9);

        Schematic sideways = schematic.rotatedAround(Direction.Axis.X, 1);
        assertEquals(1, sideways.entities().size());
        assertEquals(4.5, sideways.entities().get(0).y(), 1e-9);
        assertEquals(2 - 0.5, sideways.entities().get(0).z(), 1e-9);
    }

    @Test
    void entitiesSurviveTheLitematicFile() throws IOException {
        Schematic schematic = box(3, 3, 3);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        CompoundTag tag = frame("minecraft:apple");
        ListTag pos = new ListTag();
        pos.add(net.minecraft.nbt.DoubleTag.valueOf(1.25));
        pos.add(net.minecraft.nbt.DoubleTag.valueOf(2.0));
        pos.add(net.minecraft.nbt.DoubleTag.valueOf(0.75));
        tag.put("Pos", pos);
        schematic.addEntity(1.25, 2.0, 0.75, tag);

        byte[] bytes = LitematicCodec.toBytes(schematic);
        Schematic read = LitematicCodec.fromBytes(bytes, Schematic.MAX_CELLS).schematic();

        assertEquals(1, read.entities().size());
        assertEquals(1.25, read.entities().get(0).x(), 1e-9);
        assertEquals(0.75, read.entities().get(0).z(), 1e-9);
        assertEquals("minecraft:apple", read.entities().get(0).tag().getCompoundOrEmpty("Item").getStringOr("id", ""));
    }
}
