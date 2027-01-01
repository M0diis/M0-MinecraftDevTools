package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PackFileOpsTest {
    @TempDir
    Path root;

    @Test
    void trashAndRestoreBringBackAFolder() throws Exception {
        PackWorkspace ws = new PackWorkspace(root);
        Path folder = root.resolve("p/data/ns/function");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("a.mcfunction"), "say hi");
        Path kept = ws.trash(folder);
        assertFalse(Files.exists(folder));
        ws.restore(kept, folder);
        assertEquals("say hi", Files.readString(folder.resolve("a.mcfunction")));
        assertFalse(Files.exists(kept));
    }

    @Test
    void renameCanChangeOnlyTheCase() throws Exception {
        PackWorkspace ws = new PackWorkspace(root);
        Path folder = Files.createDirectories(root.resolve("p/assets"));
        Files.writeString(folder.resolve("Stone.png"), "x");
        ws.rename(folder.resolve("Stone.png"), "stone.png");
        try (var files = Files.list(folder)) {
            assertEquals(java.util.List.of("stone.png"), files.map(f -> f.getFileName().toString()).toList());
        }
    }

    @Test
    void deletingALinkedPackKeepsTheRealFiles(@TempDir Path outside) throws Exception {
        Path real = Files.createDirectories(outside.resolve("checkout"));
        Files.writeString(real.resolve("pack.mcmeta"), "{}");
        Path link = root.resolve("linked");
        if (System.getProperty("os.name").startsWith("Windows")) {
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), real.toString()).start().waitFor());
        } else {
            Files.createSymbolicLink(link, real);
        }
        PackWorkspace ws = new PackWorkspace(root);
        Path copy = ws.copy(link, root);
        assertTrue(Files.exists(copy.resolve("pack.mcmeta")));
        Path kept = ws.trash(link);
        assertFalse(Files.exists(link));
        assertTrue(Files.exists(real.resolve("pack.mcmeta")));
        assertThrows(java.io.IOException.class, () -> ws.restore(kept, link));
    }

    @Test
    void copyPicksAFreeNameAndMoveRefusesOverwrite() throws Exception {
        PackWorkspace ws = new PackWorkspace(root);
        Path dir = root.resolve("p/data/ns/function");
        Files.createDirectories(dir);
        Path a = dir.resolve("a.mcfunction");
        Files.writeString(a, "x");
        Path copy = ws.copy(a, dir);
        assertEquals("a_copy.mcfunction", copy.getFileName().toString());
        assertEquals("a_copy2.mcfunction", ws.copy(a, dir).getFileName().toString());
        Path other = root.resolve("p/data/ns/other");
        Files.createDirectories(other);
        Path moved = ws.move(copy, other);
        assertTrue(Files.exists(moved));
        Files.writeString(other.resolve("a.mcfunction"), "y");
        assertThrows(java.io.IOException.class, () -> ws.move(a, other));
        assertThrows(java.io.IOException.class, () -> ws.move(other, other.resolve("sub")));
    }

    @Test
    void assetsHaveIds() {
        Path pack = root.resolve("p");
        assertEquals("my:block/ruby", PackWorkspace.resourceId(pack, pack.resolve("assets/my/textures/block/ruby.png")));
        assertEquals("my:item/gem", PackWorkspace.resourceId(pack, pack.resolve("assets/my/models/item/gem.json")));
        assertEquals("my:ruby", PackWorkspace.resourceId(pack, pack.resolve("assets/my/blockstates/ruby.json")));
        assertEquals("my:a/b", PackWorkspace.resourceId(pack, pack.resolve("data/my/function/a/b.mcfunction")));
    }

    @Test
    void resourceTemplatesComeWithTextures() throws Exception {
        PackWorkspace ws = new PackWorkspace(root);
        Path pack = root.resolve("rp");
        Files.createDirectories(pack);
        for (PackTemplates.Template template : PackTemplates.resourceTemplates()) {
            var files = template.files("my", "ruby");
            long textures = files.keySet().stream().filter(f -> f.contains("/textures/")).count();
            assertTrue(textures >= 1, template.id() + " has no texture");
            ws.apply(pack, files);
        }
        assertTrue(Files.size(pack.resolve("assets/my/textures/block/ruby_top.png")) > 50);
        assertNotNull(javax.imageio.ImageIO.read(pack.resolve("assets/my/textures/item/ruby.png").toFile()));
    }

    @Test
    void everyResourceTemplateIsValidJson() {
        assertTrue(PackTemplates.resourceTemplates().size() >= 14);
        for (PackTemplates.Template template : PackTemplates.resourceTemplates()) {
            template.files("my", "ruby").forEach((path, text) -> {
                if (path.endsWith(".json")) {
                    assertDoesNotThrow(() -> com.google.gson.JsonParser.parseString(text), template.id() + " " + path);
                }
            });
        }
        var stairs = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("stairs_block")).findFirst().orElseThrow();
        var state = com.google.gson.JsonParser.parseString(stairs.files("my", "ruby").get("assets/my/blockstates/ruby.json")).getAsJsonObject();
        assertEquals(40, state.getAsJsonObject("variants").size());
    }

    @Test
    void fontTemplatesDefineGlyphsAndBringPictures() throws Exception {
        var icons = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("icon_font")).findFirst().orElseThrow();
        var files = icons.files("my", "icons");
        var font = me.m0dii.modules.datapack.glyph.GlyphFont.parse(files.get("assets/my/font/icons.json"));
        assertEquals(1, font.bitmaps().size());
        assertEquals(4, font.bitmaps().getFirst().columns());
        assertEquals(2, font.bitmaps().getFirst().rows());
        assertTrue(font.advances().containsValue(-8.0) && font.advances().containsValue(8.0));
        assertTrue(files.containsKey("assets/my/textures/font/icons_icons.png"));
        var banner = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("banner_font")).findFirst().orElseThrow();
        assertTrue(banner.files("my", "title").containsKey("assets/my/textures/font/title_banner.png"));
    }

    @Test
    void dialogTemplatesAreValidJson() {
        long dialogs = PackTemplates.all().stream().filter(t -> t.id().startsWith("dialog_")).count();
        assertTrue(dialogs >= 5);
        for (var template : PackTemplates.all()) {
            if (template.id().startsWith("dialog_")) {
                template.files("my", "menu").forEach((path, text) -> assertDoesNotThrow(
                        () -> com.google.gson.JsonParser.parseString(text), template.id() + " " + path));
            }
        }
    }

    @Test
    void dialogJsonBecomesSnbt() {
        var json = com.google.gson.JsonParser.parseString("{\"type\":\"minecraft:notice\",\"pause\":false,\"width\":200,\"title\":\"A \\\"b\\\"\",\"body\":[{\"x\":1.5}]}");
        assertEquals("{\"type\":\"minecraft:notice\",\"pause\":false,\"width\":200,\"title\":\"A \\\"b\\\"\",\"body\":[{\"x\":1.5}]}",
                me.m0dii.modules.datapack.DialogSnbt.of(json));
    }
}
