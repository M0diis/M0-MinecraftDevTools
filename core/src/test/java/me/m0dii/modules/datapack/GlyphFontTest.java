package me.m0dii.modules.datapack;

import me.m0dii.modules.datapack.glyph.GlyphCommands;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.SpaceMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GlyphFontTest {
    @Test
    void newGlyphsGetFreshPrivateUseCharacters() {
        GlyphFont font = GlyphFont.empty();
        int a = font.addGlyph("my:font/a.png", 8, 7);
        int b = font.addGlyph("my:font/b.png", 8, 7);
        assertEquals(0xE000, a);
        assertEquals(0xE001, b);
        assertEquals(2, font.bitmaps().size());
        assertEquals(java.util.Set.of(0xE000, 0xE001), font.used());
        GlyphFont again = GlyphFont.parse(font.toJson());
        assertEquals(2, again.bitmaps().size());
        assertEquals(0xE002, again.nextFree());
    }

    @Test
    void sheetsAssignOneCharacterPerCell() {
        GlyphFont font = GlyphFont.empty();
        int[] assigned = font.addSheet("my:font/icons.png", 16, 12, 4, 2);
        assertEquals(8, assigned.length);
        var bitmap = font.bitmaps().getFirst();
        assertEquals(4, bitmap.columns());
        assertEquals(2, bitmap.rows());
        assertEquals(0xE007, assigned[7]);
    }

    @Test
    void negativeSpaceCanMoveByAnyAmount() {
        GlyphFont font = GlyphFont.empty();
        font.addNegativeSpace();
        font.addNegativeSpace();
        assertEquals(1, font.providers().size());
        for (int pixels : new int[]{-1, -2, -37, -300, 5, 64, 1000}) {
            assertEquals(pixels, SpaceMath.total(SpaceMath.shift(pixels)), "shift " + pixels);
        }
        assertEquals(-1.0, font.advances().get(0xF800));
    }

    @Test
    void unknownProvidersSurviveARewrite() {
        GlyphFont font = GlyphFont.parse("{\"providers\":[{\"type\":\"ttf\",\"file\":\"x.ttf\",\"size\":11,\"oversample\":2},"
                + "{\"type\":\"reference\",\"id\":\"minecraft:include/space\"}],\"custom\":1}");
        font.addGlyph("a:b.png", 8, 7);
        String json = font.toJson();
        assertTrue(json.contains("\"ttf\"") && json.contains("reference") && json.contains("\"custom\""));
    }

    @Test
    void escapesAndRecipes() {
        assertEquals("\\uE000", GlyphFont.escape(0xE000));
        var recipes = GlyphCommands.recipes("\\uE000", "my:icons", -8);
        assertTrue(recipes.stream().anyMatch(r -> r.place().equals("Sidebar title") && r.commands().getFirst().contains("\"font\":\"my:icons\"")));
        assertTrue(recipes.stream().anyMatch(r -> r.commands().stream().anyMatch(c -> c.contains("\\uF803"))));
    }
}
