package me.m0dii.modules.datapack;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatapackCoreTest {

    @TempDir
    Path dir;

    @Test
    void createsAPackAndRefusesPathsOutsideIt() throws IOException {
        PackWorkspace workspace = new PackWorkspace(dir);

        Path pack = workspace.createPack("demo", "demo", "A \"test\"", 100, 0);

        assertEquals(List.of(pack), workspace.packs());
        assertTrue(Files.isDirectory(pack.resolve("data/demo/function")));
        assertEquals("A \"test\"", JsonParser.parseString(workspace.read(pack.resolve("pack.mcmeta")))
                .getAsJsonObject().getAsJsonObject("pack").get("description").getAsString());
        assertThrows(IOException.class, () -> workspace.write(dir.resolve("../escape.txt"), "no"));
        assertThrows(IOException.class, () -> workspace.createPack("../x", "x", "", 1, 0));
        assertThrows(IOException.class, () -> workspace.createPack("y", "Bad Namespace", "", 1, 0));
        assertThrows(IOException.class, () -> workspace.delete(dir));
    }

    @Test
    void applyingATemplateTwiceKeepsFilesAndMergesTags() throws IOException {
        PackWorkspace workspace = new PackWorkspace(dir);
        Path pack = workspace.createPack("demo", "demo", "", 100, 0);
        PackTemplates.Template loop = PackTemplates.all().stream().filter(t -> t.id().equals("tick_loop")).findFirst().orElseThrow();

        workspace.apply(pack, loop.files("demo", "one"));
        workspace.write(pack.resolve("data/demo/function/one/tick.mcfunction"), "say mine\n");
        workspace.apply(pack, loop.files("demo", "one"));
        workspace.apply(pack, loop.files("demo", "two"));

        assertEquals("say mine\n", workspace.read(pack.resolve("data/demo/function/one/tick.mcfunction")));
        var tick = JsonParser.parseString(workspace.read(pack.resolve("data/minecraft/tags/function/tick.json")))
                .getAsJsonObject().getAsJsonArray("values");
        assertEquals("[\"demo:one/tick\",\"demo:two/tick\"]", tick.toString());
    }

    @Test
    void everyTemplateProducesValidFiles() {
        for (PackTemplates.Template template : PackTemplates.all()) {
            template.files("ns", "name").forEach((path, text) -> {
                assertFalse(path.contains("{ns}") || text.contains("{ns}") || text.contains("{name}"), path);
                if (path.endsWith(".json")) {
                    assertTrue(JsonTools.syntaxError(text).isEmpty(), path);
                }
            });
        }
    }

    @Test
    void derivesResourceIds() {
        Path pack = dir.resolve("p");

        assertEquals("a:b/c", PackWorkspace.resourceId(pack, pack.resolve("data/a/function/b/c.mcfunction")));
        assertEquals("a:t", PackWorkspace.resourceId(pack, pack.resolve("data/a/tags/function/t.json")));
        assertNull(PackWorkspace.resourceId(pack, pack.resolve("pack.mcmeta")));
    }

    @Test
    void mapsCommandPositionsThroughContinuations() {
        List<Mcfunction.Command> commands = Mcfunction.commands("# c\n  execute as @a \\\n    run say hi\n$say $(x)\n");

        assertEquals("execute as @a run say hi", commands.getFirst().text());
        assertArrayEquals(new int[]{1, 2}, commands.getFirst().position(0));
        assertArrayEquals(new int[]{2, 4}, commands.getFirst().position(14));
        assertEquals(14, commands.getFirst().index(2, 4));
        assertTrue(commands.get(1).macro());
    }

    @Test
    void lintsSlashesAndEmptyMacros() {
        List<Problem> problems = Mcfunction.lint(Mcfunction.commands("/say a\n$say b\nsay c\n"));

        assertEquals(List.of(0, 1), problems.stream().map(Problem::line).toList());
    }

    @Test
    void locatesJsonErrors() {
        assertTrue(JsonTools.syntaxError("{\"a\":[1,2]}").isEmpty());
        assertEquals(2, JsonTools.syntaxError("{\n\"a\": 1,\n}").orElseThrow().line());
        assertTrue(JsonTools.syntaxError("// no\n{}").isPresent());
        assertTrue(JsonTools.syntaxError("{} {}").isPresent());
    }

    @Test
    void tidiesTheRegistryReport() {
        String report = """
                Registry loading errors:
                > Errors in registry minecraft:predicate:
                >> Errors in element a:one:
                java.lang.IllegalStateException: Failed to parse a:one
                \tat x.Y.z(Y.java:1)
                Caused by: java.lang.IllegalStateException: No key type
                \tat x.Y.z(Y.java:2)
                >> Errors in element a:two:
                java.lang.IllegalStateException: Broken
                """;

        assertEquals(List.of("a:one: No key type", "a:two: java.lang.IllegalStateException: Broken"), LogProblems.tidy(report));
        assertEquals(List.of("Failed here"), LogProblems.tidy("Failed\n\tat a.B(C.java)\nhere"));
    }

    @Test
    void matchesLogMessagesToTheMostSpecificFile() {
        Path a = dir.resolve("a.mcfunction");
        Path b = dir.resolve("b.mcfunction");

        List<Problem> problems = LogProblems.match(
                List.of("Failed to load function x:a/b: Whilst parsing command on line 3: Unknown command", "Something else"),
                Map.of("x:a", List.of(a), "x:a/b", List.of(b)));

        assertEquals(b.toString(), problems.getFirst().file());
        assertEquals(2, problems.getFirst().line());
        assertNull(problems.get(1).file());
    }
}
