package me.m0dii.modules.datapack.remote;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class RemoteMirrorTest {
    @TempDir
    Path temp;
    private Path serverDir;
    private Path mirrorDir;
    private RemoteFiles files;
    private RemoteMirror mirror;
    private static final Gson GSON = new Gson();

    /** The server side of the wire, answering in-process. */
    private CompletableFuture<RemoteMirror.Reply> serve(String op, String args, byte[] body) {
        try {
            JsonObject json = JsonParser.parseString(args).getAsJsonObject();
            switch (op) {
                case "manifest":
                    return CompletableFuture.completedFuture(new RemoteMirror.Reply(GSON.toJson(files.manifest()), null));
                case "fetch":
                    List<String> paths = new ArrayList<>();
                    json.getAsJsonArray("paths").forEach(p -> paths.add(p.getAsString()));
                    return CompletableFuture.completedFuture(new RemoteMirror.Reply("{}", files.fetch(paths)));
                case "apply":
                    List<RemoteFiles.Change> changes = new ArrayList<>();
                    json.getAsJsonArray("changes").forEach(c -> changes.add(GSON.fromJson(c, RemoteFiles.Change.class)));
                    var result = files.apply(changes, RemoteZips.unpack(body, files.maxFile(), files.maxTotal(), 500),
                            json.get("force").getAsBoolean());
                    return CompletableFuture.completedFuture(new RemoteMirror.Reply(GSON.toJson(result), null));
                default:
                    return CompletableFuture.failedFuture(new IOException("unknown op " + op));
            }
        } catch (IOException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        serverDir = temp.resolve("server/datapacks");
        mirrorDir = temp.resolve("client/mirror");
        Files.createDirectories(serverDir.resolve("pack/data/ns/function"));
        Files.writeString(serverDir.resolve("pack/data/ns/function/a.mcfunction"), "say a");
        Files.writeString(serverDir.resolve("pack/pack.mcmeta"), "{}");
        files = new RemoteFiles(serverDir, 8_000_000, 64_000_000, 5000);
        mirror = new RemoteMirror(mirrorDir, this::serve, 8_000_000, 64_000_000);
    }

    @Test
    void pullCopiesTheServersPacks() throws Exception {
        var summary = mirror.pull().get();
        assertEquals(2, summary.downloaded());
        assertEquals("say a", Files.readString(mirrorDir.resolve("pack/data/ns/function/a.mcfunction")));
        assertFalse(mirror.dirty());
    }

    @Test
    void editsAndNewFilesAndDeletesGoUp() throws Exception {
        mirror.pull().get();
        Files.writeString(mirrorDir.resolve("pack/data/ns/function/a.mcfunction"), "say changed");
        Files.writeString(mirrorDir.resolve("pack/data/ns/function/b.mcfunction"), "say b");
        Files.delete(mirrorDir.resolve("pack/pack.mcmeta"));
        assertTrue(mirror.dirty());
        var summary = mirror.push(false).get();
        assertTrue(summary.clean());
        assertEquals(2, summary.uploaded());
        assertEquals(1, summary.deleted());
        assertEquals("say changed", Files.readString(serverDir.resolve("pack/data/ns/function/a.mcfunction")));
        assertEquals("say b", Files.readString(serverDir.resolve("pack/data/ns/function/b.mcfunction")));
        assertFalse(Files.exists(serverDir.resolve("pack/pack.mcmeta")));
        assertFalse(mirror.dirty());
    }

    @Test
    void pullDoesNotBringBackAFileDeletedHere() throws Exception {
        mirror.pull().get();
        Files.delete(mirrorDir.resolve("pack/pack.mcmeta"));
        assertEquals(0, mirror.pull().get().downloaded());
        assertFalse(Files.exists(mirrorDir.resolve("pack/pack.mcmeta")));
        assertEquals(1, mirror.push(false).get().deleted());
    }

    @Test
    void theNextSessionDoesNotBringBackWhatTheServerDeleted() throws Exception {
        mirror.pull().get();
        Path gone = Path.of("pack/data/ns/function/a.mcfunction");
        Files.delete(serverDir.resolve(gone));
        RemoteMirror later = new RemoteMirror(mirrorDir, this::serve, 8_000_000, 64_000_000);
        assertEquals(1, later.pull().get().deleted());
        assertFalse(Files.exists(mirrorDir.resolve(gone)));
        assertEquals(0, later.push(false).get().uploaded());
        assertFalse(Files.exists(serverDir.resolve(gone)));
    }

    @Test
    void anEmptiedMirrorDoesNotDeleteTheServersFiles() throws Exception {
        mirror.pull().get();
        Files.delete(mirrorDir.resolve("pack/data/ns/function/a.mcfunction"));
        Files.delete(mirrorDir.resolve("pack/pack.mcmeta"));
        RemoteMirror later = new RemoteMirror(mirrorDir, this::serve, 8_000_000, 64_000_000);
        assertEquals(0, later.push(false).get().deleted());
        assertTrue(Files.exists(serverDir.resolve("pack/pack.mcmeta")));
    }

    @Test
    void longPathsAreSplitToFitTheChannel() throws Exception {
        mirror.pull().get();
        Path folder = mirrorDir.resolve("pack/data/ns/function/" + "deep_folder_name/".repeat(6));
        Files.createDirectories(folder);
        for (int i = 0; i < 60; i++) {
            Files.writeString(folder.resolve("f" + i + ".mcfunction"), "say " + i);
        }
        int[] longest = {0};
        RemoteMirror measured = new RemoteMirror(mirrorDir, (op, args, body) -> {
            longest[0] = Math.max(longest[0], args.length());
            return serve(op, args, body);
        }, 8_000_000, 64_000_000);
        assertEquals(60, measured.push(false).get().uploaded());
        assertTrue(longest[0] <= 8000, "longest request: " + longest[0]);
    }

    @Test
    void aFileChangedOnTheServerIsNotOverwrittenSilently() throws Exception {
        mirror.pull().get();
        Files.writeString(serverDir.resolve("pack/data/ns/function/a.mcfunction"), "say by someone else");
        Files.writeString(mirrorDir.resolve("pack/data/ns/function/a.mcfunction"), "say mine");
        var summary = mirror.push(false).get();
        assertEquals(List.of("pack/data/ns/function/a.mcfunction"), summary.conflicts());
        assertEquals("say by someone else", Files.readString(serverDir.resolve("pack/data/ns/function/a.mcfunction")));
        assertEquals("say mine", Files.readString(mirrorDir.resolve("pack/data/ns/function/a.mcfunction")));
        // Forcing is the editor's explicit choice.
        assertTrue(mirror.push(true).get().clean());
        assertEquals("say mine", Files.readString(serverDir.resolve("pack/data/ns/function/a.mcfunction")));
    }

    @Test
    void pullKeepsYourChangesAndTakesTheRest() throws Exception {
        mirror.pull().get();
        Files.writeString(mirrorDir.resolve("pack/pack.mcmeta"), "{\"mine\":1}");
        Files.writeString(serverDir.resolve("pack/data/ns/function/a.mcfunction"), "say new on server");
        Files.writeString(serverDir.resolve("pack/data/ns/function/c.mcfunction"), "say c");
        var summary = mirror.pull().get();
        assertEquals(2, summary.downloaded());
        assertEquals("say new on server", Files.readString(mirrorDir.resolve("pack/data/ns/function/a.mcfunction")));
        assertEquals("{\"mine\":1}", Files.readString(mirrorDir.resolve("pack/pack.mcmeta")));
    }

    @Test
    void hostilePathsAreRefused() throws Exception {
        for (String bad : new String[]{"../evil.txt", "/abs.txt", "a/../../b", "a\b", "C:/x", "pack/.", "con.txt", "x/", ""}) {
            assertNull(RemotePaths.clean(bad), bad);
        }
        var result = files.apply(List.of(new RemoteFiles.Change("write", "../escape.txt", null)),
                Map.of("../escape.txt", "x".getBytes(StandardCharsets.UTF_8)), false);
        assertEquals(1, result.refused().size());
        assertFalse(Files.exists(temp.resolve("server/escape.txt")));
        byte[] bomb = RemoteZips.pack(Map.of("pack/big.bin", new byte[2_000_000]));
        assertThrows(IOException.class, () -> RemoteZips.unpack(bomb, 1_000_000, 10_000_000, 10));
    }

    @Test
    void emptyFoldersAreCleanedAfterADelete() throws Exception {
        mirror.pull().get();
        Files.delete(mirrorDir.resolve("pack/data/ns/function/a.mcfunction"));
        mirror.push(false).get();
        assertFalse(Files.exists(serverDir.resolve("pack/data")));
        assertTrue(Files.exists(serverDir.resolve("pack/pack.mcmeta")));
    }
}
