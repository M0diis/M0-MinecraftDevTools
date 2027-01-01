package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PackSearchTest {
    @TempDir
    Path pack;

    private void file(String path, String text) throws IOException {
        Path file = pack.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test
    void findsMatchesWithLineAndColumn() throws IOException {
        file("data/a/function/one.mcfunction", "say hi\nsay Ruby here\n");
        file("data/a/tags/x.json", "{\"values\":[\"a:ruby\"]}");
        file("data/a/textures/skip.png", "ruby");
        var result = PackSearch.search(List.of(pack), new PackSearch.Options("ruby", false, false, false, ""), 100);
        assertEquals(2, result.hits().size());
        assertEquals(2, result.files());
        var hit = result.hits().stream().filter(h -> h.file().getFileName().toString().endsWith(".mcfunction")).findFirst().orElseThrow();
        assertEquals(1, hit.line());
        assertEquals(4, hit.column());
        assertEquals(4, hit.length());
        assertEquals("say Ruby here", hit.text());
    }

    @Test
    void caseWholeWordAndRegexSwitchesWork() throws IOException {
        file("a.json", "cat concat Cat");
        assertEquals(3, PackSearch.search(List.of(pack), new PackSearch.Options("cat", false, false, false, ""), 100).hits().size());
        assertEquals(2, PackSearch.search(List.of(pack), new PackSearch.Options("cat", true, false, false, ""), 100).hits().size());
        assertEquals(2, PackSearch.search(List.of(pack), new PackSearch.Options("cat", false, true, false, ""), 100).hits().size());
        assertEquals(2, PackSearch.search(List.of(pack), new PackSearch.Options("c\\w+t?", true, false, true, ""), 100).hits().size());
        assertNotNull(PackSearch.search(List.of(pack), new PackSearch.Options("(", false, false, true, ""), 100).error());
    }

    @Test
    void theMaskPicksFiles() throws IOException {
        file("data/a/function/f.mcfunction", "needle");
        file("data/a/tags/t.json", "needle");
        file("notes.md", "needle");
        assertEquals(1, PackSearch.search(List.of(pack), new PackSearch.Options("needle", false, false, false, "*.json"), 100).hits().size());
        assertEquals(2, PackSearch.search(List.of(pack), new PackSearch.Options("needle", false, false, false, "*.json, *.md"), 100).hits().size());
        assertEquals(1, PackSearch.search(List.of(pack), new PackSearch.Options("needle", false, false, false, "data/a/function/*"), 100).hits().size());
    }

    @Test
    void replaceMatchesLineByLineLikeTheSearch() throws IOException {
        file("a.mcfunction", "say a\r\nsay b\nsay \"x\nend\"");
        var anchored = new PackSearch.Options("^say ", true, false, true, "");
        assertEquals(3, PackSearch.search(List.of(pack), anchored, 100).hits().size());
        assertArrayEquals(new int[]{3, 1}, PackSearch.replaceAll(List.of(pack), anchored, "tell ", Files::writeString));
        assertEquals("tell a\r\ntell b\ntell \"x\nend\"", Files.readString(pack.resolve("a.mcfunction")));
        // A class that could cross a newline must not eat the next line.
        PackSearch.replaceAll(List.of(pack), new PackSearch.Options("\"x[^\"]*", true, false, true, ""), "y", Files::writeString);
        assertEquals("tell a\r\ntell b\ntell y\nend\"", Files.readString(pack.resolve("a.mcfunction")));
    }

    @Test
    void theLimitStopsTheSearch() throws IOException {
        file("a.json", "x x x x x x x x");
        var result = PackSearch.search(List.of(pack), new PackSearch.Options("x", false, false, false, ""), 3);
        assertEquals(3, result.hits().size());
        assertTrue(result.truncated());
    }

    @Test
    void replaceAllRewritesEveryFileAndKeepsGroups() throws IOException {
        file("a.json", "{\"id\":\"old:thing\"}");
        file("b.mcfunction", "give old:thing\nsay old:thing\n");
        var opts = new PackSearch.Options("old:(\\w+)", true, false, true, "");
        int[] done = PackSearch.replaceAll(List.of(pack), opts, "new:$1_v2", Files::writeString);
        assertArrayEquals(new int[]{3, 2}, done);
        assertEquals("{\"id\":\"new:thing_v2\"}", Files.readString(pack.resolve("a.json")));
        assertEquals("give new:thing_v2\nsay new:thing_v2\n", Files.readString(pack.resolve("b.mcfunction")));
        // Plain text takes a dollar sign literally.
        file("c.json", "price");
        PackSearch.replaceAll(List.of(pack), new PackSearch.Options("price", true, false, false, "c.json"), "$5", Files::writeString);
        assertEquals("$5", Files.readString(pack.resolve("c.json")));
    }
}
