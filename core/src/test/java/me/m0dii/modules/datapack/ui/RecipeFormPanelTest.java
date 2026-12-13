package me.m0dii.modules.datapack.ui;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecipeFormPanelTest {
    @Test
    void describesEveryIngredientShape() {
        assertEquals("minecraft:stick", RecipeFormPanel.describe(JsonParser.parseString("\"minecraft:stick\"")));
        assertEquals("minecraft:stick", RecipeFormPanel.describe(JsonParser.parseString("{\"item\":\"minecraft:stick\"}")));
        assertEquals("#minecraft:planks", RecipeFormPanel.describe(JsonParser.parseString("{\"tag\":\"minecraft:planks\"}")));
        assertEquals("a +2", RecipeFormPanel.describe(JsonParser.parseString("[\"a\",\"b\",\"c\"]")));
        assertEquals("", RecipeFormPanel.describe(JsonParser.parseString("[]")));
        assertEquals("", RecipeFormPanel.describe(null));
    }
}
