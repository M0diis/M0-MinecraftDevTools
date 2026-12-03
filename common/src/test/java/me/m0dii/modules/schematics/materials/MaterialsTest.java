package me.m0dii.modules.schematics.materials;

import me.m0dii.modules.schematics.Schematic;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaterialsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static CompoundTag stack(String id, int count) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putInt("count", count);
        return tag;
    }

    private static CompoundTag withItems(String id, CompoundTag... stacks) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        ListTag items = new ListTag();
        for (CompoundTag stack : stacks) {
            items.add(stack);
        }
        tag.put("Items", items);
        return tag;
    }

    private static Map<String, Long> items(CompoundTag tag) {
        Map<String, Long> found = new HashMap<>();
        SchematicItems.count(tag, found);
        return found;
    }

    // ---- finding items in NBT ----

    @Test
    void aChestsStacksAreCountedAndItsOwnIdIsNot() {
        Map<String, Long> found = items(withItems("minecraft:chest", stack("minecraft:apple", 5),
                stack("minecraft:apple", 7), stack("minecraft:stone", 64)));
        assertEquals(12L, found.get("minecraft:apple"));
        assertEquals(64L, found.get("minecraft:stone"));
        assertFalse(found.containsKey("minecraft:chest"));
    }

    @Test
    void whatIsInsideAShulkerBoxInsideAChestIsCountedToo() {
        CompoundTag content = new CompoundTag();
        content.putInt("slot", 0);
        content.put("item", stack("minecraft:diamond", 3));
        ListTag container = new ListTag();
        container.add(content);
        CompoundTag shulker = stack("minecraft:shulker_box", 1);
        CompoundTag components = new CompoundTag();
        components.put("minecraft:container", container);
        shulker.put("components", components);

        Map<String, Long> found = items(withItems("minecraft:chest", shulker));

        assertEquals(1L, found.get("minecraft:shulker_box"));
        assertEquals(3L, found.get("minecraft:diamond"));
    }

    @Test
    void aStackedContainerMultipliesWhatItHolds() {
        CompoundTag content = new CompoundTag();
        content.put("item", stack("minecraft:diamond", 2));
        ListTag container = new ListTag();
        container.add(content);
        CompoundTag bundle = stack("minecraft:bundle", 4);
        CompoundTag components = new CompoundTag();
        components.put("minecraft:container", container);
        bundle.put("components", components);
        assertEquals(8L, items(withItems("minecraft:chest", bundle)).get("minecraft:diamond"));
    }

    @Test
    void anItemFrameHoldsItsItemUnderItem() {
        CompoundTag frame = new CompoundTag();
        frame.putString("id", "minecraft:item_frame");
        frame.put("Item", stack("minecraft:clock", 1));
        assertEquals(Map.of("minecraft:clock", 1L), items(frame));
    }

    @Test
    void dataWithoutAPositiveCountIsNotAStack() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:chest");
        tag.putInt("count", 0);
        assertTrue(items(tag).isEmpty());
        assertTrue(items(new CompoundTag()).isEmpty());
    }

    @Test
    void absurdNestingDoesNotOverflowTheStack() {
        CompoundTag deep = new CompoundTag();
        CompoundTag at = deep;
        for (int i = 0; i < 500; i++) {
            CompoundTag child = new CompoundTag();
            at.put("c", child);
            at = child;
        }
        at.put("x", stack("minecraft:stone", 1));
        // Nested beyond the limit: it must come back, with or without the stone.
        items(deep);
    }

    // ---- counting a schematic ----

    @Test
    void blocksContainersAndEntitiesAreCountedSeparately() {
        Schematic schematic = new Schematic("t", "me", 4, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(2, 0, 0, Blocks.CHEST.defaultBlockState());
        schematic.setBlockEntity(2, 0, 0, withItems("minecraft:chest", stack("minecraft:stone", 10)));
        CompoundTag frame = new CompoundTag();
        frame.putString("id", "minecraft:item_frame");
        frame.put("Item", stack("minecraft:stone", 2));
        schematic.addEntity(3.5, 0.5, 0.5, frame);

        Map<String, MaterialList.Line> byItem = new HashMap<>();
        MaterialList.count(schematic).forEach(line -> byItem.put(line.item(), line));

        MaterialList.Line stone = byItem.get("minecraft:stone");
        assertEquals(2, stone.blocks());
        assertEquals(10, stone.containers());
        assertEquals(2, stone.entities());
        assertEquals(14, stone.total());
        assertEquals(1, byItem.get("minecraft:chest").blocks());
        // The item frame itself is something to craft, too.
        assertEquals(1, byItem.get("minecraft:item_frame").entities());
    }

    @Test
    void mobsInAFileAreNotMaterial() {
        Schematic schematic = new Schematic("t", "me", 1, 1, 1);
        CompoundTag zombie = new CompoundTag();
        zombie.putString("id", "minecraft:tnt");
        schematic.addEntity(0.5, 0.5, 0.5, zombie);
        assertTrue(MaterialList.count(schematic).isEmpty());
    }

    @Test
    void doubleSlabsTakeTwoItemsAndTallBlocksOne() {
        Schematic schematic = new Schematic("t", "me", 3, 2, 1);
        schematic.set(0, 0, 0, Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE));
        schematic.set(1, 0, 0, Blocks.OAK_SLAB.defaultBlockState());
        schematic.set(2, 0, 0, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        schematic.set(2, 1, 0, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        Map<String, Long> totals = MaterialList.totals(MaterialList.count(schematic));
        assertEquals(3L, totals.get("minecraft:oak_slab"));
        assertEquals(1L, totals.get("minecraft:tall_grass"));
    }

    @Test
    void airAndBlocksWithoutAnItemAreNotCounted() {
        Schematic schematic = new Schematic("t", "me", 3, 1, 1);
        schematic.set(0, 0, 0, Blocks.AIR.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.FIRE.defaultBlockState());
        schematic.set(2, 0, 0, Blocks.WATER.defaultBlockState());
        assertTrue(MaterialList.count(schematic).isEmpty());
    }

    @Test
    void linesAreSortedByAmountThenName() {
        Schematic schematic = new Schematic("t", "me", 4, 1, 1);
        schematic.set(0, 0, 0, Blocks.DIRT.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(2, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(3, 0, 0, Blocks.ANDESITE.defaultBlockState());
        List<MaterialList.Line> lines = MaterialList.count(schematic);
        assertEquals("minecraft:stone", lines.get(0).item());
        assertEquals("minecraft:andesite", lines.get(1).item());
        assertEquals("minecraft:dirt", lines.get(2).item());
    }

    // ---- editing the list ----

    private static List<MaterialList.Line> sample() {
        return List.of(new MaterialList.Line("minecraft:stone", 100, 0, 0),
                new MaterialList.Line("minecraft:chest", 2, 0, 0),
                new MaterialList.Line("minecraft:apple", 0, 5, 0));
    }

    @Test
    void anAmountReplacesTheCountedOne() {
        MaterialEdits edits = new MaterialEdits();
        edits.setAmount("minecraft:stone", 40);
        List<MaterialList.Line> result = edits.apply(sample());
        assertEquals(40, result.stream().filter(l -> l.item().equals("minecraft:stone")).findFirst().get().total());
        assertTrue(edits.isEdited("minecraft:stone"));
    }

    @Test
    void anAmountOfZeroRemovesTheItemButAnIgnoredOneToo() {
        MaterialEdits edits = new MaterialEdits();
        edits.setAmount("minecraft:stone", 0);
        edits.setIgnored("minecraft:chest", true);
        List<String> items = edits.apply(sample()).stream().map(MaterialList.Line::item).toList();
        assertEquals(List.of("minecraft:apple"), items);
    }

    @Test
    void anAmountForAnItemNotInTheSchematicAddsIt() {
        MaterialEdits edits = new MaterialEdits();
        edits.setAmount("minecraft:scaffolding", 64);
        List<MaterialList.Line> result = edits.apply(sample());
        assertEquals(4, result.size());
        assertEquals("minecraft:scaffolding", result.get(1).item());
    }

    @Test
    void ignoringAndFixingAreExclusiveAndResettable() {
        MaterialEdits edits = new MaterialEdits();
        edits.setIgnored("minecraft:stone", true);
        edits.setAmount("minecraft:stone", 5);
        assertFalse(edits.isIgnored("minecraft:stone"));
        edits.setIgnored("minecraft:stone", true);
        assertTrue(edits.amounts().isEmpty());
        edits.reset("minecraft:stone");
        assertFalse(edits.isEdited("minecraft:stone"));
        assertTrue(edits.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> edits.setAmount("minecraft:stone", -1));
    }

    @Test
    void editsSurviveTheirFileAndAGarbledFileIsHarmless() {
        MaterialEdits edits = new MaterialEdits();
        edits.setAmount("minecraft:stone", 40);
        edits.setIgnored("minecraft:chest", true);
        MaterialEdits read = MaterialEdits.fromJson(edits.toJson());
        assertEquals(Map.of("minecraft:stone", 40L), read.amounts());
        assertEquals(java.util.Set.of("minecraft:chest"), read.ignoredItems());

        assertTrue(MaterialEdits.fromJson("not json {").isEmpty());
        assertTrue(MaterialEdits.fromJson("[1,2]").isEmpty());
        assertEquals(Map.of("minecraft:ok", 3L),
                MaterialEdits.fromJson("{\"amounts\":{\"minecraft:ok\":3,\"minecraft:bad\":\"x\",\"minecraft:neg\":-4}}")
                        .amounts());
    }

    // ---- raw materials ----

    private static RawMaterials.Recipe recipe(int out, Object... inputs) {
        Map<String, Integer> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < inputs.length; i += 2) {
            map.put((String) inputs[i], (Integer) inputs[i + 1]);
        }
        return new RawMaterials.Recipe(out, map);
    }

    private static RawMaterials.RecipeIndex wood() {
        return RawMaterials.indexOf(Map.of(
                "minecraft:oak_planks", List.of(recipe(4, "minecraft:oak_log", 1)),
                "minecraft:oak_stairs", List.of(recipe(4, "minecraft:oak_planks", 6)),
                "minecraft:oak_slab", List.of(recipe(6, "minecraft:oak_planks", 3)),
                "minecraft:stick", List.of(recipe(4, "minecraft:oak_planks", 2)),
                "minecraft:oak_button", List.of(recipe(1, "minecraft:oak_planks", 1)),
                "minecraft:chest", List.of(recipe(1, "minecraft:oak_planks", 8))));
    }

    @Test
    void itemsBreakDownToTheirRawMaterials() {
        RawMaterials.Result result = RawMaterials.expand(Map.of("minecraft:oak_stairs", 8L), wood());
        // 8 stairs = 2 crafts = 12 planks = 3 crafts = 3 logs.
        assertEquals(Map.of("minecraft:oak_log", 3L), result.raw());
        assertEquals(8L, result.crafted().get("minecraft:oak_stairs"));
        assertEquals(12L, result.crafted().get("minecraft:oak_planks"));
    }

    @Test
    void roundingUpHappensOncePerItemNotOncePerUse() {
        // 6 slabs need 3 planks and 1 button needs 1: 4 planks in all, which is one craft of planks and one log.
        // Rounding each use on its own would have made two crafts and asked for two logs.
        RawMaterials.Result result = RawMaterials.expand(
                Map.of("minecraft:oak_slab", 6L, "minecraft:oak_button", 1L), wood());
        assertEquals(4L, result.crafted().get("minecraft:oak_planks"));
        assertEquals(Map.of("minecraft:oak_log", 1L), result.raw());
    }

    @Test
    void oneCraftServesSeveralUses() {
        // Three slabs worth 3 planks each and three sticks worth 2 each: 15 planks = 4 crafts, not 1+1+1+1+1+1 = 6.
        RawMaterials.Result result = RawMaterials.expand(
                Map.of("minecraft:oak_slab", 18L, "minecraft:stick", 12L), wood());
        // 18 slabs = 3 crafts = 9 planks; 12 sticks = 3 crafts = 6 planks; 15 planks = 4 crafts = 4 logs.
        assertEquals(Map.of("minecraft:oak_log", 4L), result.raw());
    }

    @Test
    void itemsWithoutARecipeAreRawAndCountedAsTheyAre() {
        RawMaterials.Result result = RawMaterials.expand(Map.of("minecraft:dirt", 7L, "minecraft:oak_log", 2L), wood());
        assertEquals(Map.of("minecraft:dirt", 7L, "minecraft:oak_log", 2L), result.raw());
        assertTrue(result.crafted().isEmpty());
    }

    @Test
    void aCircleOfRecipesDoesNotLoopForever() {
        // Iron blocks from ingots and ingots from blocks: the classic compress and decompress pair.
        RawMaterials.RecipeIndex circle = RawMaterials.indexOf(Map.of(
                "test:block", List.of(recipe(1, "test:thing", 9)),
                "test:thing", List.of(recipe(9, "test:block", 1))));
        RawMaterials.Result result = RawMaterials.expand(Map.of("test:block", 2L), circle);
        assertEquals(Map.of("test:thing", 18L), result.raw());
        assertEquals(2L, result.crafted().get("test:block"));
    }

    @Test
    void theNextRecipeIsUsedWhenTheFirstCirclesBack() {
        RawMaterials.RecipeIndex index = RawMaterials.indexOf(Map.of(
                "test:ingot", List.of(recipe(9, "test:block", 1), recipe(1, "test:ore", 1)),
                "test:block", List.of(recipe(1, "test:ingot", 9))));
        RawMaterials.Result result = RawMaterials.expand(Map.of("test:block", 1L), index);
        // The block needs 9 ingots; the ingot's first recipe needs the block again, so its second one is used.
        assertEquals(Map.of("test:ore", 9L), result.raw());
    }

    @Test
    void metalsAndGemsAreWhereTheBreakdownStops() {
        assertTrue(RawMaterials.isBaseItem("minecraft:iron_ingot"));
        assertTrue(RawMaterials.isBaseItem("minecraft:diamond"));
        assertTrue(RawMaterials.isBaseItem("minecraft:gold_nugget"));
        assertFalse(RawMaterials.isBaseItem("minecraft:iron_block"));
        assertFalse(RawMaterials.isBaseItem("minecraft:stick"));
        RawMaterials.RecipeIndex index = RawMaterials.indexOf(Map.of(
                "minecraft:iron_block", List.of(recipe(1, "minecraft:iron_ingot", 9)),
                "minecraft:iron_ingot", List.of(recipe(1, "minecraft:raw_iron", 1))));
        assertEquals(Map.of("minecraft:iron_ingot", 9L),
                RawMaterials.expand(Map.of("minecraft:iron_block", 1L), index).raw());
    }

    @Test
    void anEmptyRequestGivesAnEmptyResult() {
        RawMaterials.Result result = RawMaterials.expand(Map.of(), wood());
        assertTrue(result.raw().isEmpty());
        assertNull(result.crafted().get("anything"));
    }
}
