package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackImporterTest {
    @TempDir
    Path temp;

    private Path zip(String... namesAndText) throws IOException {
        Path file = temp.resolve("source.zip");
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndText.length; i += 2) {
                zip.putNextEntry(new ZipEntry(namesAndText[i]));
                zip.write(namesAndText[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return file;
    }

    @Test
    void listsOnlyDataAndAssets() throws IOException {
        Path file = zip("data/a/function/x.mcfunction", "say hi", "assets/a/lang/en_us.json", "{}", "META-INF/MANIFEST.MF", "x",
                "data/../evil.txt", "bad", "pack.mcmeta", "{}");
        try (PackImporter importer = PackImporter.open(file)) {
            List<String> paths = importer.entries().stream().map(PackImporter.Entry::path).toList();
            assertEquals(List.of("assets/a/lang/en_us.json", "data/a/function/x.mcfunction"), paths);
            assertEquals(List.of("a"), importer.namespaces());
        }
    }

    @Test
    void rejectsUnsafePaths() {
        assertFalse(PackImporter.allowed("data/../x"));
        assertFalse(PackImporter.allowed("data/a//b"));
        assertFalse(PackImporter.allowed("/data/a/b"));
        assertFalse(PackImporter.allowed("data\\a\\b"));
        assertFalse(PackImporter.allowed("other/a/b"));
        assertTrue(PackImporter.allowed("data/a/b.json"));
    }

    @Test
    void copiesAndRenamesTheNamespace() throws IOException {
        Path file = zip("data/old/function/x.mcfunction", "function old:y\nsay minecraft:thing\ndata modify storage older:z {}",
                "data/old/tags/function/load.json", "{\"values\":[\"old:x\"]}");
        Path pack = temp.resolve("packs/mine");
        Files.createDirectories(pack);
        PackWorkspace workspace = new PackWorkspace(temp.resolve("packs"));
        try (PackImporter importer = PackImporter.open(file)) {
            var result = importer.copy(importer.entries(), pack, workspace, null, null, "old", "new", false);
            assertEquals(2, result.copied());
            assertTrue(result.problems().isEmpty(), result.problems().toString());
        }
        String text = Files.readString(pack.resolve("data/new/function/x.mcfunction"));
        assertTrue(text.contains("function new:y"), text);
        assertTrue(text.contains("minecraft:thing"), text);
        assertTrue(text.contains("older:z"), "a longer namespace that merely starts the same is left alone: " + text);
        assertTrue(Files.readString(pack.resolve("data/new/tags/function/load.json")).contains("new:x"));
    }

    @Test
    void skipsExistingUnlessAskedToOverwrite() throws IOException {
        Path file = zip("data/a/x.txt", "new");
        Path pack = temp.resolve("packs/mine");
        Files.createDirectories(pack.resolve("data/a"));
        Files.writeString(pack.resolve("data/a/x.txt"), "old");
        PackWorkspace workspace = new PackWorkspace(temp.resolve("packs"));
        try (PackImporter importer = PackImporter.open(file)) {
            assertEquals(1, importer.copy(importer.entries(), pack, workspace, null, null, null, null, false).skipped());
            assertEquals("old", Files.readString(pack.resolve("data/a/x.txt")));
            assertEquals(1, importer.copy(importer.entries(), pack, workspace, null, null, null, null, true).copied());
            assertEquals("new", Files.readString(pack.resolve("data/a/x.txt")));
        }
    }
}
