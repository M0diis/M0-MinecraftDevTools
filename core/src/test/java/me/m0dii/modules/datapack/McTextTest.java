package me.m0dii.modules.datapack;

import com.google.gson.JsonParser;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.McFont;
import me.m0dii.modules.datapack.glyph.McText;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class McTextTest {
    @Test
    void componentsBecomeStyledRuns() {
        var runs = McText.runs(JsonParser.parseString("""
                [{"text":"A","color":"gold","bold":true},{"text":"B","font":"my:icons"},"C"]"""), 0xFFFFFF);
        assertEquals(3, runs.size());
        assertEquals(0xFFAA00, runs.get(0).color());
        assertTrue(runs.get(0).bold());
        assertEquals("my:icons", runs.get(1).font());
        // The first entry styles the ones after it, as in the game.
        assertEquals(0xFFAA00, runs.get(2).color());
        assertEquals(0x55FF55, McText.runs(JsonParser.parseString("{\"text\":\"x\",\"color\":\"green\"}"), 0).getFirst().color());
        assertEquals(0x112233, McText.colour("#112233"));
    }

    @Test
    void fontsMeasureAndDrawGlyphs() {
        BufferedImage sheet = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 5; x++) {
                sheet.setRGB(x, y, 0xFFFFFFFF);
            }
        }
        GlyphFont font = GlyphFont.parse("""
                {"providers":[{"type":"space","advances":{" ":4}},
                 {"type":"bitmap","file":"t:font/x.png","height":8,"ascent":7,"chars":["a "]}]}""");
        McFont mc = new McFont(font, id -> sheet);
        // 'a' is five pixels wide plus one; the blank cell next to it is not a glyph, so the space provider rules.
        assertEquals(6.0, mc.width("a", false));
        assertEquals(10.0, mc.width("a ", false));
        assertEquals(7.0, mc.width("a", true));
        BufferedImage canvas = new BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB);
        var g = canvas.createGraphics();
        mc.draw(g, "a", 2, 2, 0xFF0000, true, 1, false, false);
        g.dispose();
        assertEquals(0xFFFF0000, canvas.getRGB(2, 2));
        assertEquals(0, canvas.getRGB(30, 10));
    }

    @Test
    void referencesAreFollowed() {
        GlyphFont base = GlyphFont.parse("{\"providers\":[{\"type\":\"reference\",\"id\":\"minecraft:include/space\"}]}");
        GlyphFont resolved = GlyphFont.resolve(base, id -> id.equals("minecraft:include/space")
                ? "{\"providers\":[{\"type\":\"space\",\"advances\":{\" \":4}}]}" : null);
        assertEquals(4.0, resolved.advances().get((int) ' '));
    }
}
