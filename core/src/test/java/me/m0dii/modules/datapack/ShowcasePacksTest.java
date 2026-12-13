package me.m0dii.modules.datapack;

import com.google.gson.JsonParser;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.nbt.NbtIo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ShowcasePacksTest {
    private final ShowcasePacks.Packs packs = ShowcasePacks.build(100, 0, 90, 0, 4000);

    private String text(Map<String, byte[]> pack, String path) {
        assertTrue(pack.containsKey(path), path);
        return new String(pack.get(path), StandardCharsets.UTF_8);
    }

    @Test
    void everyJsonFileParses() {
        for (var pack : List.of(packs.datapack(), packs.resourcePack())) {
            pack.forEach((path, bytes) -> {
                if (path.endsWith(".json") || path.endsWith(".mcmeta")) {
                    assertDoesNotThrow(() -> JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)), path);
                }
            });
        }
        assertTrue(packs.datapack().size() > 30);
        assertTrue(packs.resourcePack().size() > 50);
    }

    @Test
    void dialogsFormAMapFromTheEscMenu() {
        Map<String, String> dialogs = new HashMap<>();
        packs.datapack().forEach((path, bytes) -> {
            if (path.matches("data/showcase/dialog/.*\\.json")) {
                dialogs.put("showcase:" + path.substring("data/showcase/dialog/".length(), path.length() - 5), new String(bytes, StandardCharsets.UTF_8));
            }
        });
        assertTrue(dialogs.size() >= 8);
        var graph = DialogGraph.build(dialogs, Map.of(DialogGraph.PAUSE, List.of("showcase:main_menu"), DialogGraph.QUICK, List.of("showcase:shop")));
        assertTrue(graph.nodes().stream().allMatch(DialogGraph.Node::exists), "a showcase dialog points at a dialog that is not there");
        assertEquals(1, graph.node("showcase:main_menu").layer());
        assertTrue(graph.node("showcase:shop/weapons").layer() >= 2);
        assertTrue(graph.edges().contains(new DialogGraph.Edge("showcase:shop", "showcase:shop/armor", "list")));
    }

    @Test
    void theJigsawSetBuildsADungeon() throws IOException {
        Map<String, TemplatePool> pools = new HashMap<>();
        for (String name : List.of("start", "corridors", "caps", "rooms")) {
            pools.put("showcase:" + name, TemplatePool.parse(text(packs.datapack(), "data/showcase/worldgen/template_pool/" + name + ".json")));
        }
        Map<String, Structure> structures = new HashMap<>();
        for (String name : List.of("hall", "corridor", "cap")) {
            var file = NbtIo.read(packs.datapack().get("data/showcase/structure/" + name + ".nbt"));
            structures.put("showcase:" + name, Structure.of(file.root()));
        }
        assertEquals(4, structures.get("showcase:hall").jigsaws().size());
        assertEquals("north", JigsawAssembler.orientation(structures.get("showcase:hall").jigsaws().getFirst().orientation())[0]);
        int most = 0;
        for (long seed = 0; seed < 20; seed++) {
            var result = new JigsawAssembler(pools::get, structures::get).assemble("showcase:start", 6, 120, seed);
            most = Math.max(most, result.pieces().size());
            assertTrue(result.notes().isEmpty(), result.notes().toString());
        }
        assertTrue(most >= 6, "the dungeon never grew past " + most + " pieces");
    }

    @Test
    void theFontsAndItemsAreThere() {
        var font = GlyphFont.parse(text(packs.resourcePack(), "assets/showcase/font/icons.json"));
        assertEquals(1, font.bitmaps().size());
        assertTrue(packs.resourcePack().containsKey("assets/showcase/textures/font/icons_icons.png"));
        assertTrue(packs.resourcePack().containsKey("assets/showcase/items/ruby_gem.json"));
        assertTrue(text(packs.resourcePack(), "assets/showcase/lang/en_us.json").contains("item.showcase.ruby_gem"));
        assertTrue(text(packs.resourcePack(), "assets/showcase/lang/en_us.json").contains("block.showcase.ruby_slab"));
    }
}
