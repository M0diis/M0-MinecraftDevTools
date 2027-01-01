package me.m0dii.modules.datapack.remote;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import me.m0dii.ModInfo;
import me.m0dii.utils.ConfigFileSafety;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * A local copy of a server's datapacks folder. The editor works on the copy like on any folder; {@link #push} sends
 * what changed to the server and {@link #pull} brings in what changed there. For every file the mirror remembers
 * the hash the server had at the last sync, which is how it tells your changes from the server's, and notices both.
 */
public final class RemoteMirror {
    /** One call to the server: an operation, JSON arguments and an optional body. */
    public interface Transport {
        CompletableFuture<Reply> call(String op, String args, byte[] body);
    }

    public record Reply(String json, byte[] body) {
    }

    public record Summary(int downloaded, int uploaded, int deleted, List<String> conflicts, List<String> refused) {
        public boolean clean() {
            return conflicts.isEmpty() && refused.isEmpty();
        }

        public String describe() {
            StringBuilder text = new StringBuilder();
            text.append(downloaded).append(" downloaded, ").append(uploaded).append(" uploaded, ").append(deleted).append(" removed");
            if (!conflicts.isEmpty()) {
                text.append("; changed on the server too, kept yours: ").append(String.join(", ", conflicts.stream().limit(3).toList()));
            }
            if (!refused.isEmpty()) {
                text.append("; refused: ").append(refused.getFirst());
            }
            return text.toString();
        }
    }

    private static final Gson GSON = new Gson();
    private static final int BATCH = 60;
    /** The channel takes 8000 characters of arguments per request; this leaves room for the rest of them. */
    private static final int MAX_ARGS = 7500;

    private final Path dir;
    private final Transport transport;
    /** The server's hash for each path at the last sync. */
    private final Map<String, String> base = new ConcurrentHashMap<>();
    /** {@link #base} on disk, next to the mirror, so that the next session knows what the server had. */
    private final Path stateFile;
    /** The last pull or push; the next one starts when it is done, as both work from {@link #base}. */
    private CompletableFuture<?> last = CompletableFuture.completedFuture(null);
    private final long maxFile;
    private final long maxTotal;

    public RemoteMirror(Path dir, Transport transport, long maxFile, long maxTotal) {
        this.dir = dir.toAbsolutePath().normalize();
        this.transport = transport;
        this.maxFile = maxFile;
        this.maxTotal = maxTotal;
        this.stateFile = this.dir.resolveSibling(this.dir.getFileName() + "-sync.json");
        loadState();
    }

    private void loadState() {
        try {
            // Without local files the hashes would read as "everything was deleted here".
            if (!Files.isRegularFile(stateFile) || localHashes().isEmpty()) {
                return;
            }
            Map<String, String> saved = GSON.fromJson(Files.readString(stateFile), new TypeToken<Map<String, String>>() {
            }.getType());
            if (saved != null) {
                base.putAll(saved);
            }
        } catch (IOException | RuntimeException e) {
            base.clear();
        }
    }

    private void saveState() {
        try {
            ConfigFileSafety.writeAtomically(stateFile, GSON.toJson(base));
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not write {}: {}", stateFile, e.toString());
        }
    }

    private synchronized CompletableFuture<Summary> next(Supplier<CompletableFuture<Summary>> work) {
        CompletableFuture<Summary> result = last.handle((value, failure) -> null).thenCompose(ignored -> work.get())
                .whenComplete((summary, failure) -> saveState());
        last = result;
        return result;
    }

    public Path dir() {
        return dir;
    }

    private CompletableFuture<List<RemoteFiles.Entry>> manifest() {
        return transport.call("manifest", "{}", null).thenApply(reply ->
                GSON.<List<RemoteFiles.Entry>>fromJson(reply.json(), new TypeToken<List<RemoteFiles.Entry>>() {
                }.getType()));
    }

    /** Brings in what changed on the server. Files you changed yourself are kept and reported. */
    public CompletableFuture<Summary> pull() {
        return next(this::pullNow);
    }

    private CompletableFuture<Summary> pullNow() {
        return manifest().thenCompose(entries -> {
            try {
                Files.createDirectories(dir);
                Map<String, String> server = new LinkedHashMap<>();
                entries.forEach(e -> server.put(e.path(), e.sha1()));
                Map<String, String> local = localHashes();
                List<String> want = new ArrayList<>();
                List<String> conflicts = new ArrayList<>();
                for (RemoteFiles.Entry entry : entries) {
                    String mine = local.get(entry.path());
                    String known = base.get(entry.path());
                    if (entry.sha1().equals(mine)) {
                        base.put(entry.path(), entry.sha1());
                    // A file missing here but unchanged on the server was deleted here; the next push says so.
                    } else if (mine == null ? !entry.sha1().equals(known) : mine.equals(known)) {
                        want.add(entry.path());
                    } else if (mine != null && !entry.sha1().equals(known)) {
                        conflicts.add(entry.path());
                    }
                }
                int deleted = 0;
                for (String path : new ArrayList<>(base.keySet())) {
                    if (!server.containsKey(path)) {
                        String mine = local.get(path);
                        if (mine == null || mine.equals(base.get(path))) {
                            if (mine != null) {
                                Files.deleteIfExists(RemotePaths.resolve(dir, path));
                                deleted++;
                            }
                            base.remove(path);
                        } else {
                            conflicts.add(path);
                        }
                    }
                }
                int removed = deleted;
                return download(want, server).thenApply(count -> new Summary(count, 0, removed, conflicts, List.of()));
            } catch (IOException e) {
                return CompletableFuture.failedFuture(e);
            }
        });
    }

    private CompletableFuture<Integer> download(List<String> paths, Map<String, String> server) {
        CompletableFuture<Integer> chain = CompletableFuture.completedFuture(0);
        long[] budget = {0};
        for (List<String> batch : batches(paths)) {
            chain = chain.thenCompose(done -> transport.call("fetch", GSON.toJson(Map.of("paths", batch)), null).thenApply(reply -> {
                try {
                    Map<String, byte[]> files = RemoteZips.unpack(reply.body(), maxFile, maxTotal, BATCH + 5);
                    for (Map.Entry<String, byte[]> file : files.entrySet()) {
                        budget[0] += file.getValue().length;
                        if (budget[0] > maxTotal) {
                            throw new IOException("The server's packs are bigger than the allowed size.");
                        }
                        Path target = RemotePaths.resolve(dir, file.getKey());
                        Files.createDirectories(target.getParent());
                        Files.write(target, file.getValue());
                        base.put(file.getKey(), server.getOrDefault(file.getKey(), RemotePaths.sha1(file.getValue())));
                    }
                    return done + files.size();
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }));
        }
        return chain;
    }

    private static List<List<String>> batches(List<String> paths) {
        List<List<String>> batches = new ArrayList<>();
        List<String> batch = new ArrayList<>();
        int length = 0;
        for (String path : paths) {
            int added = GSON.toJson(path).length() + 1;
            if (!batch.isEmpty() && (batch.size() >= BATCH || length + added > MAX_ARGS)) {
                batches.add(batch);
                batch = new ArrayList<>();
                length = 0;
            }
            batch.add(path);
            length += added;
        }
        if (!batch.isEmpty()) {
            batches.add(batch);
        }
        return batches;
    }

    /** Sends what you changed: new and edited files, and files you deleted. Nothing is sent when nothing changed. */
    public CompletableFuture<Summary> push(boolean force) {
        return next(() -> pushNow(force));
    }

    private CompletableFuture<Summary> pushNow(boolean force) {
        try {
            Map<String, String> local = localHashes();
            List<RemoteFiles.Change> changes = new ArrayList<>();
            Map<String, byte[]> writes = new LinkedHashMap<>();
            for (Map.Entry<String, String> file : local.entrySet()) {
                if (!file.getValue().equals(base.get(file.getKey()))) {
                    changes.add(new RemoteFiles.Change("write", file.getKey(), base.get(file.getKey())));
                    writes.put(file.getKey(), Files.readAllBytes(RemotePaths.resolve(dir, file.getKey())));
                }
            }
            for (String path : new HashSet<>(base.keySet())) {
                if (!local.containsKey(path)) {
                    changes.add(new RemoteFiles.Change("delete", path, base.get(path)));
                }
            }
            if (changes.isEmpty()) {
                return CompletableFuture.completedFuture(new Summary(0, 0, 0, List.of(), List.of()));
            }
            CompletableFuture<Summary> chain = CompletableFuture.completedFuture(new Summary(0, 0, 0, List.of(), List.of()));
            // Uploads go in pieces so that no single request is huge.
            List<List<RemoteFiles.Change>> pieces = new ArrayList<>();
            List<RemoteFiles.Change> piece = new ArrayList<>();
            long size = 0;
            int argsLength = 0;
            for (RemoteFiles.Change change : changes) {
                long length = writes.containsKey(change.path()) ? writes.get(change.path()).length : 0;
                int added = GSON.toJson(change).length() + 1;
                if (!piece.isEmpty() && (piece.size() >= BATCH || size + length > 4_000_000 || argsLength + added > MAX_ARGS)) {
                    pieces.add(piece);
                    piece = new ArrayList<>();
                    size = 0;
                    argsLength = 0;
                }
                piece.add(change);
                argsLength += added;
                size += length;
            }
            pieces.add(piece);
            for (List<RemoteFiles.Change> part : pieces) {
                Map<String, byte[]> partWrites = new LinkedHashMap<>();
                part.stream().filter(c -> c.op().equals("write")).forEach(c -> partWrites.put(c.path(), writes.get(c.path())));
                byte[] body = RemoteZips.pack(partWrites);
                String args = GSON.toJson(Map.of("changes", part, "force", force));
                chain = chain.thenCompose(total -> transport.call("apply", args, body).thenApply(reply -> {
                    RemoteFiles.Result result = GSON.fromJson(reply.json(), RemoteFiles.Result.class);
                    Set<String> failed = new HashSet<>(result.conflicts());
                    result.refused().forEach(r -> failed.add(r.substring(0, Math.max(0, r.indexOf(':')))));
                    int uploaded = 0;
                    int deleted = 0;
                    for (RemoteFiles.Change change : part) {
                        if (failed.contains(change.path())) {
                            continue;
                        }
                        if (change.op().equals("write")) {
                            base.put(change.path(), RemotePaths.sha1(partWrites.get(change.path())));
                            uploaded++;
                        } else {
                            base.remove(change.path());
                            deleted++;
                        }
                    }
                    List<String> conflicts = new ArrayList<>(total.conflicts());
                    conflicts.addAll(result.conflicts());
                    List<String> refused = new ArrayList<>(total.refused());
                    refused.addAll(result.refused());
                    return new Summary(0, total.uploaded() + uploaded, total.deleted() + deleted, conflicts, refused);
                }));
            }
            return chain;
        } catch (IOException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** True when something under the mirror differs from what the server had at the last sync. */
    public boolean dirty() {
        try {
            Map<String, String> local = localHashes();
            return !local.equals(base);
        } catch (IOException e) {
            return true;
        }
    }

    private Map<String, String> localHashes() throws IOException {
        Map<String, String> hashes = new LinkedHashMap<>();
        if (!Files.isDirectory(dir)) {
            return hashes;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted(Comparator.naturalOrder()).toList()) {
                String relative = dir.relativize(file).toString().replace('\\', '/');
                if (RemotePaths.clean(relative) != null && !Files.isSymbolicLink(file)) {
                    hashes.put(relative, RemotePaths.sha1(Files.readAllBytes(file)));
                }
            }
        }
        return hashes;
    }
}
