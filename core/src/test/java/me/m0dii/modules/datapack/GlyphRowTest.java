package me.m0dii.modules.datapack;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import me.m0dii.modules.datapack.glyph.GlyphRow;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GlyphRowTest {
    @Test
    void everyRowOfTheShowcaseDemoSurvivesAParseAndAWrite() {
        int rows = 0;
        for (String json : ShowcaseGlyphs.dialogs().values()) {
            for (JsonElement message : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("body")) {
                JsonElement contents = message.getAsJsonObject().get("contents");
                if (contents.isJsonArray() && GlyphRow.hasGlyphs(contents)) {
                    rows++;
                    assertEquals(contents, GlyphRow.toJson(GlyphRow.parse(contents)), "a row changed when it was read and written");
                }
            }
        }
        assertTrue(rows > 100, "the demo has rows to check");
    }

    @Test
    void partsAreWordsGlyphsAndGaps() {
        JsonElement json = JsonParser.parseString("""
                ["","\\n",{"text":"\\uF803\\uE100","font":"a:f"},{"text":"Hi","color":"red"},
                 {"text":"\\uE101","font":"a:f","click_event":{"action":"show_dialog","dialog":"a:next"},"hover_event":{"action":"show_text","value":"Go"}}]
                """);
        var row = GlyphRow.parse(json);
        assertTrue(row.tall());
        assertEquals(List.of(new GlyphRow.Gap(-8), new GlyphRow.Glyph("a:f", 0xE100, null, null), new GlyphRow.Words("Hi", "red"),
                new GlyphRow.Glyph("a:f", 0xE101, "a:next", "Go")), row.parts());
    }

    @Test
    void whatIsNotUnderstoodIsKept() {
        JsonElement json = JsonParser.parseString("[\"\",{\"translate\":\"menu.quit\"},{\"text\":\"x\",\"bold\":true}]");
        var row = GlyphRow.parse(json);
        assertEquals(2, row.parts().stream().filter(p -> p instanceof GlyphRow.Other).count());
        assertEquals(json, GlyphRow.toJson(row));
    }

    @Test
    void aGapTakesTheFontOfItsNeighbour() {
        var row = new GlyphRow.Row(false, new ArrayList<>(List.of(new GlyphRow.Gap(5), new GlyphRow.Glyph("a:f", 0xE100, null, null))));
        String text = GlyphRow.toJson(row).getAsJsonArray().get(1).getAsJsonObject().get("text").getAsString();
        assertEquals(me.m0dii.modules.datapack.glyph.SpaceMath.shift(5) + "\uE100", text);
    }
}
