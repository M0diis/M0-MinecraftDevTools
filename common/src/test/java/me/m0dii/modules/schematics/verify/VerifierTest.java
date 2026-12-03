package me.m0dii.modules.schematics.verify;

import me.m0dii.modules.schematics.Schematic;
import me.m0dii.modules.schematics.edit.EditHistory;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VerifierTest {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** A world made of a map; positions not in it are air, positions in {@code unloaded} are not loaded. */
    private static final class FakeWorld implements SchematicVerifier.World {
        final Map<String, BlockState> blocks = new HashMap<>();
        final java.util.Set<String> unloaded = new java.util.HashSet<>();

        FakeWorld put(int x, int y, int z, BlockState state) {
            blocks.put(x + "," + y + "," + z, state);
            return this;
        }

        @Override
        public BlockState stateAt(int x, int y, int z) {
            String key = x + "," + y + "," + z;
            return unloaded.contains(key) ? null : blocks.getOrDefault(key, AIR);
        }
    }

    private static Schematic row(BlockState... states) {
        Schematic schematic = new Schematic("t", "me", states.length, 1, 1);
        for (int i = 0; i < states.length; i++) {
            schematic.set(i, 0, 0, states[i]);
        }
        return schematic;
    }

    // ---- classifying ----

    @Test
    void everyKindOfDifferenceIsToldApart() {
        BlockEquivalence none = BlockEquivalence.NONE;
        BlockState furnaceNorth = Blocks.FURNACE.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState furnaceSouth = furnaceNorth.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        assertEquals(SchematicVerifier.Status.CORRECT, SchematicVerifier.classify(STONE, STONE, none));
        assertEquals(SchematicVerifier.Status.CORRECT, SchematicVerifier.classify(AIR, Blocks.CAVE_AIR.defaultBlockState(), none));
        assertEquals(SchematicVerifier.Status.MISSING, SchematicVerifier.classify(STONE, AIR, none));
        // Water and grass give way to a placed block, so a spot with them is just as missing as an empty one.
        assertEquals(SchematicVerifier.Status.MISSING,
                SchematicVerifier.classify(STONE, Blocks.SHORT_GRASS.defaultBlockState(), none));
        assertEquals(SchematicVerifier.Status.WRONG_BLOCK, SchematicVerifier.classify(STONE, DIRT, none));
        assertEquals(SchematicVerifier.Status.WRONG_STATE, SchematicVerifier.classify(furnaceNorth, furnaceSouth, none));
        assertEquals(SchematicVerifier.Status.EXTRA, SchematicVerifier.classify(AIR, STONE, none));
        assertEquals(SchematicVerifier.Status.UNLOADED, SchematicVerifier.classify(STONE, null, none));
    }

    // ---- a whole comparison ----

    @Test
    void theReportCountsEachKindAndTheProgress() {
        Schematic schematic = row(STONE, STONE, STONE, DIRT, AIR);
        FakeWorld world = new FakeWorld()
                .put(0, 0, 0, STONE)             // right
                // 1: missing
                .put(2, 0, 0, DIRT)              // wrong block
                .put(3, 0, 0, DIRT)              // right
                .put(4, 0, 0, STONE);            // extra

        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 100);

        assertEquals(4, report.total());
        assertEquals(2, report.correct());
        assertEquals(1, report.missing());
        assertEquals(1, report.wrongBlock());
        assertEquals(0, report.wrongState());
        assertEquals(1, report.extra());
        assertEquals(0.5, report.progress(), 1e-9);
        assertTrue(report.complete());
        assertEquals(3, report.errors().size());
        assertEquals(SchematicVerifier.Status.MISSING, report.errors().get(0).status());
        assertEquals(1, report.errors().get(0).x());
        assertSame(STONE, report.errors().get(1).expected());
        assertSame(DIRT, report.errors().get(1).actual());
    }

    @Test
    void anEmptyBuildIsComplete() {
        Schematic schematic = row(AIR, AIR);
        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, new FakeWorld(), BlockEquivalence.NONE, 10);
        assertEquals(0, report.total());
        assertEquals(1.0, report.progress(), 1e-9);
    }

    @Test
    void unloadedChunksAreNeitherRightNorWrong() {
        Schematic schematic = row(STONE, STONE);
        FakeWorld world = new FakeWorld().put(0, 0, 0, STONE);
        world.unloaded.add("1,0,0");
        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 10);
        assertEquals(1, report.correct());
        assertEquals(1, report.unloaded());
        assertEquals(0, report.missing());
        assertNull(report.errors().get(0).actual());
    }

    @Test
    void errorsAreCappedButStillCounted() {
        Schematic schematic = new Schematic("t", "me", 50, 1, 1);
        for (int x = 0; x < 50; x++) {
            schematic.set(x, 0, 0, STONE);
        }
        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, new FakeWorld(), BlockEquivalence.NONE, 5);
        assertEquals(5, report.errors().size());
        assertEquals(50, report.missing());
    }

    @Test
    void layersAndBlockTypesAreSummarised() {
        Schematic schematic = new Schematic("t", "me", 2, 3, 1);
        for (int y = 0; y < 3; y++) {
            schematic.set(0, y, 0, STONE);
            schematic.set(1, y, 0, y == 2 ? DIRT : STONE);
        }
        FakeWorld world = new FakeWorld();
        for (int y = 0; y < 2; y++) {
            world.put(0, y, 0, STONE).put(1, y, 0, STONE);
        }
        world.put(0, 2, 0, STONE);

        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 10);

        assertEquals(List.of(2L, 2L, 2L), java.util.Arrays.stream(report.layerTotal()).boxed().toList());
        assertEquals(List.of(2L, 2L, 1L), java.util.Arrays.stream(report.layerCorrect()).boxed().toList());
        assertEquals(2, report.firstUnfinishedLayer());
        // Dirt is entirely missing, stone is mostly there; the worst-off block comes first.
        assertEquals("minecraft:dirt", report.blocks().get(0).block());
        assertEquals(1, report.blocks().get(0).missing());
        assertEquals("minecraft:stone", report.blocks().get(1).block());
        assertEquals(5, report.blocks().get(1).total());
        assertEquals(5, report.blocks().get(1).correct());
    }

    @Test
    void aFinishedBuildHasNoUnfinishedLayer() {
        Schematic schematic = row(STONE);
        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, new FakeWorld().put(0, 0, 0, STONE),
                BlockEquivalence.NONE, 10);
        assertEquals(-1, report.firstUnfinishedLayer());
    }

    @Test
    void whatIsPlacedRightIsCountedAsItems() {
        Schematic schematic = row(STONE, STONE, DIRT);
        FakeWorld world = new FakeWorld().put(0, 0, 0, STONE).put(2, 0, 0, DIRT);
        Map<String, Long> placed = SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 10).placedItems();
        assertEquals(Map.of("minecraft:stone", 1L, "minecraft:dirt", 1L), placed);
    }

    @Test
    void aRunCanBeSteppedAndReportsItsProgressAlongTheWay() {
        Schematic schematic = new Schematic("t", "me", 10, 1, 1);
        for (int x = 0; x < 10; x++) {
            schematic.set(x, 0, 0, STONE);
        }
        FakeWorld world = new FakeWorld();
        for (int x = 0; x < 10; x++) {
            world.put(x, 0, 0, STONE);
        }
        SchematicVerifier.Run run = new SchematicVerifier.Run(schematic, world, BlockEquivalence.NONE, 10);
        assertFalse(run.isDone());
        run.step(4);
        assertEquals(0.4, run.fraction(), 1e-9);
        assertEquals(4, run.report().correct());
        assertFalse(run.report().complete());
        run.step(4);
        run.step(4);
        assertTrue(run.isDone());
        assertEquals(10, run.report().correct());
        assertTrue(run.report().complete());
        // Stepping a finished run is harmless.
        run.step(100);
        assertEquals(10, run.report().correct());
    }

    @Test
    void cellsThatAreNotPartOfTheSchematicAreSkipped() {
        Schematic schematic = new Schematic("t", "me", 3, 1, 1);
        schematic.set(0, 0, 0, STONE);
        // Cells 1 and 2 are absent: whatever stands there is none of the schematic's business.
        FakeWorld world = new FakeWorld().put(0, 0, 0, STONE).put(1, 0, 0, DIRT).put(2, 0, 0, DIRT);
        SchematicVerifier.Report report = SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 10);
        assertEquals(0, report.extra());
        assertEquals(0, report.wrong());
        assertEquals(1, report.correct());
    }

    // ---- equivalence ----

    @Test
    void anEquivalentBlockCountsAsRight() {
        BlockEquivalence rules = BlockEquivalence.parse(List.of("group stone cobblestone"), new ArrayList<>());
        assertEquals(SchematicVerifier.Status.CORRECT,
                SchematicVerifier.classify(STONE, Blocks.COBBLESTONE.defaultBlockState(), rules));
        assertEquals(SchematicVerifier.Status.CORRECT,
                SchematicVerifier.classify(Blocks.COBBLESTONE.defaultBlockState(), STONE, rules));
        assertEquals(SchematicVerifier.Status.WRONG_BLOCK, SchematicVerifier.classify(STONE, DIRT, rules));
    }

    @Test
    void groupsJoinWhenTheyShareABlock() {
        BlockEquivalence rules = new BlockEquivalence();
        rules.addGroup(List.of(Blocks.STONE, Blocks.COBBLESTONE));
        rules.addGroup(List.of(Blocks.COBBLESTONE, Blocks.ANDESITE));
        assertTrue(rules.sameBlock(Blocks.STONE, Blocks.ANDESITE));
        assertFalse(rules.sameBlock(Blocks.STONE, Blocks.DIRT));
    }

    @Test
    void takingABlockOutOfItsGroupSplitsTheGroup() {
        BlockEquivalence rules = new BlockEquivalence();
        rules.addGroup(List.of(Blocks.STONE, Blocks.COBBLESTONE, Blocks.ANDESITE));
        assertTrue(rules.removeBlock(Blocks.COBBLESTONE));
        assertTrue(rules.sameBlock(Blocks.STONE, Blocks.ANDESITE));
        assertFalse(rules.sameBlock(Blocks.STONE, Blocks.COBBLESTONE));
        rules.removeBlock(Blocks.ANDESITE);
        assertTrue(rules.groups().isEmpty());
        assertFalse(rules.removeBlock(Blocks.DIRT));
    }

    @Test
    void ignoredPropertiesAreNotCompared() {
        BlockEquivalence rules = new BlockEquivalence();
        rules.ignoreProperty("lit", true);
        BlockState off = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, false);
        BlockState on = off.setValue(BlockStateProperties.LIT, true);
        assertEquals(SchematicVerifier.Status.CORRECT, SchematicVerifier.classify(off, on, rules));
        // Facing still matters.
        BlockState turned = off.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        assertEquals(SchematicVerifier.Status.WRONG_STATE, SchematicVerifier.classify(off, turned, rules));
        rules.ignoreProperty("LIT", false);
        assertEquals(SchematicVerifier.Status.WRONG_STATE, SchematicVerifier.classify(off, on, rules));
    }

    @Test
    void aGroupNeedsTwoDifferentBlocks() {
        assertThrows(IllegalArgumentException.class,
                () -> new BlockEquivalence().addGroup(List.of(Blocks.STONE, Blocks.STONE)));
    }

    @Test
    void rulesRoundTripThroughText() {
        BlockEquivalence rules = new BlockEquivalence();
        rules.addGroup(List.of(Blocks.STONE, Blocks.COBBLESTONE));
        rules.ignoreProperty("powered", true);
        rules.ignoreProperty("lit", true);
        List<String> problems = new ArrayList<>();
        BlockEquivalence read = BlockEquivalence.parse(rules.toLines(), problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertTrue(read.sameBlock(Blocks.STONE, Blocks.COBBLESTONE));
        assertEquals(java.util.Set.of("lit", "powered"), read.ignoredProperties());
        assertEquals(rules.toLines(), read.toLines());
    }

    @Test
    void unreadableRuleLinesAreReportedAndSkipped() {
        List<String> problems = new ArrayList<>();
        BlockEquivalence rules = BlockEquivalence.parse(List.of(
                "# a comment", "", "group stone minecraft:cobblestone", "group stone nonsense_block", "frobnicate x y",
                "group alone"), problems);
        assertTrue(rules.sameBlock(Blocks.STONE, Blocks.COBBLESTONE));
        assertTrue(problems.stream().anyMatch(p -> p.contains("frobnicate")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("nonsense_block")));
        assertTrue(BlockEquivalence.NONE.isEmpty());
    }

    @Test
    void equivalenceReachesTheWholeReport() {
        Schematic schematic = row(STONE, STONE);
        FakeWorld world = new FakeWorld().put(0, 0, 0, STONE).put(1, 0, 0, Blocks.COBBLESTONE.defaultBlockState());
        BlockEquivalence rules = BlockEquivalence.parse(List.of("group stone cobblestone"), new ArrayList<>());
        assertEquals(1.0, SchematicVerifier.verify(schematic, world, rules, 10).progress(), 1e-9);
        assertEquals(0.5, SchematicVerifier.verify(schematic, world, BlockEquivalence.NONE, 10).progress(), 1e-9);
    }

    // ---- history ----

    @Test
    void undoAndRedoWalkBackAndForthInOrder() {
        EditHistory<String> history = new EditHistory<>(10);
        history.push(new EditHistory.Entry<>("swap", false, "a", "b"));
        history.push(new EditHistory.Entry<>("paste", true, "b", "b"));
        history.push(new EditHistory.Entry<>("rotate", false, "b", "c"));

        assertEquals("rotate", history.undo().label());
        assertEquals("paste", history.undo().label());
        assertEquals("paste", history.peekRedo().label());
        assertEquals("paste", history.redo().label());
        assertEquals("rotate", history.redo().label());
        assertNull(history.redo());
        assertEquals(3, history.undoSize());
    }

    @Test
    void aNewStepClearsWhatCouldHaveBeenRedone() {
        EditHistory<String> history = new EditHistory<>(10);
        history.push(new EditHistory.Entry<>("one", false, "a", "b"));
        history.undo();
        assertTrue(history.canRedo());
        history.push(new EditHistory.Entry<>("two", false, "a", "c"));
        assertFalse(history.canRedo());
        assertEquals("two", history.peekUndo().label());
    }

    @Test
    void theOldestStepsFallOffAtTheLimit() {
        EditHistory<Integer> history = new EditHistory<>(3);
        for (int i = 0; i < 5; i++) {
            history.push(new EditHistory.Entry<>("s" + i, false, i, i + 1));
        }
        assertEquals(3, history.undoSize());
        assertEquals("s4", history.undo().label());
        assertEquals("s3", history.undo().label());
        assertEquals("s2", history.undo().label());
        assertNull(history.undo());
        assertFalse(history.canUndo());
        history.clear();
        assertFalse(history.canRedo());
    }
}
