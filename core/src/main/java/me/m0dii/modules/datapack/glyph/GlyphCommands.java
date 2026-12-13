package me.m0dii.modules.datapack.glyph;

import java.util.ArrayList;
import java.util.List;

/**
 * Ready-made commands for the usual places packs put a glyph: the sidebar, the player list (TAB), above a head, the
 * action bar, titles, boss bars and chat. {@code font} is the font id such as {@code ns:icons}.
 */
public final class GlyphCommands {
    /** What to show with a recipe: its name, why, and the commands. */
    public record Recipe(String place, String note, List<String> commands) {
    }

    private GlyphCommands() {
    }

    /** A text component that shows a glyph in a font. */
    public static String component(String text, String font) {
        return "{\"text\":\"" + text + "\",\"font\":\"" + font + "\"}";
    }

    /** @param glyph the escaped character, such as {@code }; @param shift pixels to move it (negative = left), 0 for none */
    public static List<Recipe> recipes(String glyph, String font, int shift) {
        String moved = shift == 0 ? glyph : SpaceEscapes.escape(SpaceMath.shift(shift)) + glyph;
        String c = component(moved, font);
        List<Recipe> recipes = new ArrayList<>();
        recipes.add(new Recipe("Chat", "Shows in chat for you.", List.of("tellraw @s " + c)));
        recipes.add(new Recipe("Action bar", "Above the hotbar.", List.of("title @s actionbar " + c)));
        recipes.add(new Recipe("Title", "Big text in the middle of the screen.", List.of("title @s times 10 60 10", "title @s title " + c)));
        recipes.add(new Recipe("Boss bar", "As the name of a boss bar; give the bar a colour and style to taste.", List.of(
                "bossbar add m0glyph " + c, "bossbar set minecraft:m0glyph players @s", "bossbar set minecraft:m0glyph visible true")));
        recipes.add(new Recipe("Sidebar title", "The title of the scoreboard on the right of the screen.", List.of(
                "scoreboard objectives add m0side dummy " + c, "scoreboard objectives setdisplay sidebar m0side",
                "scoreboard objectives modify m0side numberformat blank")));
        recipes.add(new Recipe("Sidebar line", "A sidebar line made of the glyph: a team's prefix on a made-up player name.", List.of(
                "scoreboard objectives add m0side dummy {\"text\":\"Sidebar\"}", "scoreboard objectives setdisplay sidebar m0side",
                "team add m0line1", "team modify m0line1 prefix " + c, "team join m0line1 \"§1\"",
                "scoreboard players set \"§1\" m0side 1", "scoreboard objectives modify m0side numberformat blank")));
        recipes.add(new Recipe("Sidebar numbers", "Replaces the red score numbers on the right of each line.", List.of(
                "scoreboard objectives modify m0side numberformat fixed " + c)));
        recipes.add(new Recipe("Player list (TAB)", "In front of your name in the TAB list, over your head and in chat: a team prefix.", List.of(
                "team add m0tab", "team modify m0tab prefix " + c, "team join m0tab @s")));
        recipes.add(new Recipe("Player list suffix", "After your name in the TAB list.", List.of(
                "team add m0tab", "team modify m0tab suffix " + c, "team join m0tab @s")));
        recipes.add(new Recipe("Item name", "As the name of the item in your hand.", List.of(
                "item replace entity @s weapon.mainhand with minecraft:paper[minecraft:item_name=" + c + "]")));
        return recipes;
    }

    /** Escapes private-use characters the way commands and JSON want them. */
    static final class SpaceEscapes {
        static String escape(String text) {
            StringBuilder out = new StringBuilder();
            text.codePoints().forEach(c -> out.append(GlyphFont.escape(c)));
            return out.toString();
        }
    }
}
