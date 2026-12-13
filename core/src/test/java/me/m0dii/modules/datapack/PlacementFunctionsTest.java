package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlacementFunctionsTest {
    private static final Map<String, String> MODELS = Map.of(
            "a:block/stair", "{\"parent\":\"minecraft:block/stairs\",\"textures\":{}}",
            "minecraft:block/stairs", "{\"elements\":[{\"from\":[0,0,0],\"to\":[16,8,16],\"faces\":{}}]}",
            "a:item/crate", "{\"elements\":[{\"from\":[5,0,5],\"to\":[11,10,11],\"faces\":{}}]}",
            "a:block/cube", "{\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{}}]}");

    @Test
    void picksTheClosestVanillaBlock() {
        assertTrue(PlacementFunctions.shapeOf("a:block/stair", MODELS::get).block().contains("stone_stairs"));
        assertEquals("minecraft:stone", PlacementFunctions.shapeOf("a:block/cube", MODELS::get).block());
        var crate = PlacementFunctions.shapeOf("a:item/crate", MODELS::get);
        assertTrue(crate.interaction());
        assertEquals(0.375, crate.width(), 0.001);
        assertEquals(0.625, crate.height(), 0.001);
    }

    @Test
    void writesFunctionsForBothWaysOfPlacing() {
        var files = PlacementFunctions.files("a", "ruby_stairs", PlacementFunctions.shapeOf("a:block/stair", MODELS::get));
        assertTrue(files.get("function/place/ruby_stairs.mcfunction").contains("setblock ~ ~ ~ minecraft:stone_stairs"));
        String spawn = files.get("function/place/ruby_stairs_spawn.mcfunction");
        assertTrue(spawn.contains("\"minecraft:item_model\":\"a:ruby_stairs\""));
        assertTrue(spawn.contains("[facing=south] run summon minecraft:item_display"));
        assertTrue(spawn.contains("Rotation:[90f,0f]"));
        assertTrue(files.get("function/place/ruby_stairs_give.mcfunction").contains("give @s minecraft:stone_stairs[minecraft:item_model=\"a:ruby_stairs\""));
        assertTrue(files.get("function/place/ruby_stairs_check.mcfunction").contains("schedule function a:place/ruby_stairs_check 5t"));
        assertTrue(files.get("function/place/ruby_stairs_ray.mcfunction").contains("function a:place/ruby_stairs_ray"));
        String advancement = files.get("advancement/place/ruby_stairs.json");
        assertTrue(advancement.contains("\"type\": \"minecraft:match_tool\"") && advancement.contains("minecraft:placed_block") && advancement.contains("\"type\": \"minecraft:match_tool\"") && advancement.contains("a:place/ruby_stairs_placed"));
        com.google.gson.JsonParser.parseString(advancement);
    }

    @Test
    void readsTheModelOfAnItemDefinition() {
        assertEquals("a:item/x", PlacementFunctions.modelOf("{\"model\":{\"type\":\"minecraft:model\",\"model\":\"a:item/x\"}}"));
        assertNull(PlacementFunctions.modelOf("nope"));
    }
}
