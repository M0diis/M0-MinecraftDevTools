package me.m0dii.modules.datapack;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import me.m0dii.modules.datapack.remote.RemoteLink;
import me.m0dii.modules.datapack.remote.RemoteMirror;
import me.m0dii.modules.selectorxray.SelectorXrayEvaluator;
import me.m0dii.modules.selectorxray.SelectorXrayModule;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The editor's view of a world on a server that has the mod and lets this player edit. The datapacks are a local
 * copy ({@link RemoteMirror}) that is sent back as you work; commands, data lookups, scores and profiling are
 * answered by the server. Textures, models and the resource packs are the local game's own.
 */
public final class RemoteDatapackGame implements DatapackGame {
    private static final Gson GSON = new Gson();
    /** Characters of JSON one request may carry; the channel stops at 8000. */
    private static final int MAX_CHECK = 7500;

    private final RemoteLink link = RemoteLink.INSTANCE;
    private final RemoteMirror mirror;
    private final String world;
    private final int[] format;
    private volatile Consumer<String> notice = text -> {
    };
    private volatile List<String> conflicts = List.of();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "M0 datapack sync");
        thread.setDaemon(true);
        return thread;
    });
    private ScheduledFuture<?> scheduled;
    private final int connection;

    private RemoteDatapackGame(RemoteMirror mirror, String world, int[] format, int connection) {
        this.connection = connection;
        this.mirror = mirror;
        this.world = world;
        this.format = format;
    }

    /** Asks the server whether editing is allowed, then copies its datapacks down. Fails with the reason when refused. */
    public static CompletableFuture<RemoteDatapackGame> connect() {
        RemoteLink link = RemoteLink.INSTANCE;
        int connection = link.connection();
        return link.hello().thenCompose(hello -> {
            if (!hello.get("allowed").getAsBoolean()) {
                return CompletableFuture.failedFuture(new IllegalStateException(hello.get("reason").getAsString()));
            }
            String world = hello.get("world").getAsString();
            var formatJson = hello.getAsJsonArray("packFormat");
            Minecraft client = Minecraft.getInstance();
            var server = client.getCurrentServer();
            String address = server == null ? "local" : server.ip;
            String folder = RemotePathsName.of(address, world);
            Path dir = client.gameDirectory.toPath().resolve("m0-remote").resolve(folder).resolve("datapacks");
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                return CompletableFuture.failedFuture(e);
            }
            RemoteMirror mirror = new RemoteMirror(dir, link.bound(connection), hello.get("maxFile").getAsLong(), hello.get("maxTotal").getAsLong());
            RemoteDatapackGame game = new RemoteDatapackGame(mirror, world,
                    new int[]{formatJson.get(0).getAsInt(), formatJson.get(1).getAsInt()}, connection);
            return mirror.pull().thenApply(summary -> game);
        });
    }

    /** Names a folder for one server and world: readable, with a hash so two servers never share one. */
    private static final class RemotePathsName {
        static String of(String address, String world) {
            String readable = (address + "_" + world).replaceAll("[^A-Za-z0-9_.-]", "_");
            if (readable.length() > 40) {
                readable = readable.substring(0, 40);
            }
            return readable + "_" + me.m0dii.modules.datapack.remote.RemotePaths.sha1((address + "|" + world).getBytes(StandardCharsets.UTF_8)).substring(0, 8);
        }
    }

    // ---- syncing ----

    @Override
    public boolean remote() {
        return true;
    }

    @Override
    public synchronized void filesChanged() {
        if (scheduled != null) {
            scheduled.cancel(false);
        }
        scheduled = timer.schedule(() -> flush().whenComplete((text, failure) -> {
            if (failure != null) {
                notice.accept("Could not send changes to the server: " + message(failure));
            } else if (!text.isEmpty()) {
                notice.accept(text);
            }
        }), 800, TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized CompletableFuture<String> flush() {
        if (scheduled != null) {
            scheduled.cancel(false);
            scheduled = null;
        }
        return mirror.push(false).thenApply(summary -> {
            conflicts = summary.conflicts();
            if (!summary.conflicts().isEmpty()) {
                return "These files changed on the server too, so yours were not sent: "
                        + String.join(", ", summary.conflicts().stream().limit(4).toList()) + ".";
            }
            if (!summary.refused().isEmpty()) {
                return "The server refused: " + summary.refused().getFirst();
            }
            return summary.uploaded() + summary.deleted() > 0 ? "Sent " + summary.uploaded() + " file(s) to the server"
                    + (summary.deleted() > 0 ? ", removed " + summary.deleted() : "") + "." : "";
        });
    }

    /** Sends your versions even where the server's file changed since you last saw it. */
    @Override
    public CompletableFuture<String> forceFlush() {
        return mirror.push(true).thenApply(summary -> {
            conflicts = List.of();
            return "Sent " + summary.uploaded() + " file(s), replacing the server's versions.";
        });
    }

    @Override
    public List<String> conflicts() {
        return conflicts;
    }

    @Override
    public CompletableFuture<String> pull() {
        return mirror.pull().thenApply(summary -> {
            conflicts = summary.conflicts();
            return summary.describe();
        });
    }

    @Override
    public void onSyncNotice(Consumer<String> listener) {
        this.notice = listener == null ? text -> {
        } : listener;
    }

    private static String message(Throwable failure) {
        Throwable cause = failure.getCause() != null && failure instanceof java.util.concurrent.CompletionException ? failure.getCause() : failure;
        return String.valueOf(cause.getMessage());
    }

    // ---- requests ----

    private <T> CompletableFuture<T> ask(String op, Map<String, ?> args, Type type) {
        return ask(op, args, type, 60);
    }

    private <T> CompletableFuture<T> ask(String op, Map<String, ?> args, Type type, int timeout) {
        return link.sameConnection(connection).thenCompose(ok -> link.ensureAllowed()).thenCompose(ok -> link.request(op, GSON.toJson(args), null, timeout)).thenApply(bytes ->
                GSON.<T>fromJson(new String(bytes, StandardCharsets.UTF_8), type));
    }

    @Override
    public Path datapacksDir() {
        return mirror.dir();
    }

    @Override
    public String worldName() {
        return world + " (server)";
    }

    @Override
    public int[] packFormat() {
        return format.clone();
    }

    @Override
    public CompletableFuture<List<Error>> check(List<String> commands) {
        // One request holds a limited number of characters, so a long function is checked in parts.
        CompletableFuture<List<Error>> all = CompletableFuture.completedFuture(new ArrayList<>());
        List<String> part = new ArrayList<>();
        int length = 0;
        for (String command : commands) {
            int added = GSON.toJson(command).length() + 1;
            if (!part.isEmpty() && length + added > MAX_CHECK) {
                all = checkPart(all, part);
                part = new ArrayList<>();
                length = 0;
            }
            part.add(command);
            length += added;
        }
        return part.isEmpty() ? all : checkPart(all, part);
    }

    private CompletableFuture<List<Error>> checkPart(CompletableFuture<List<Error>> before, List<String> part) {
        if (part.size() == 1 && GSON.toJson(part.getFirst()).length() > MAX_CHECK) {
            // One command too long for a request goes unchecked; the others keep their places.
            return before.thenApply(errors -> {
                errors.add(null);
                return errors;
            });
        }
        return before.thenCompose(errors -> this.<List<Error>>ask("check", Map.of("commands", part), new TypeToken<List<Error>>() {
        }.getType()).thenApply(more -> {
            errors.addAll(more);
            return errors;
        }));
    }

    @Override
    public CompletableFuture<List<Completion>> complete(String command, int cursor) {
        return ask("complete", Map.of("command", command, "cursor", cursor), new TypeToken<List<Completion>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<List<String>> reload() {
        // The server reloads what is on its disk, so what was edited has to be there first.
        return flush().thenCompose(note -> {
            if (!conflicts.isEmpty()) {
                return CompletableFuture.<List<String>>failedFuture(new IllegalStateException(note));
            }
            return ask("reload", Map.of(), new TypeToken<List<String>>() {
            }.getType(), 180);
        });
    }

    @Override
    public CompletableFuture<List<String>> run(List<String> commands) {
        return ask("run", Map.of("commands", commands), new TypeToken<List<String>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<List<WatchRow>> watch(Set<String> objectives, Set<String> storages) {
        return ask("watch", Map.of("objectives", objectives, "storages", storages), new TypeToken<List<WatchRow>>() {
        }.getType());
    }

    // The game's registries are the same on both sides of the connection, so the editor reads its own.

    private static RegistryAccess access() {
        var level = Minecraft.getInstance().level;
        return level == null ? null : level.registryAccess();
    }

    @Override
    public List<String> registryIds(String registry) {
        RegistryAccess access = access();
        return access == null ? List.of() : DatapackServer.registryIds(access, registry);
    }

    @Override
    public List<String> registryNames() {
        RegistryAccess access = access();
        return access == null ? List.of() : DatapackServer.registryNames(access);
    }

    @Override
    public List<String> tagIds(String registry) {
        RegistryAccess access = access();
        return access == null ? List.of() : DatapackServer.tagIds(access, registry);
    }

    @Override
    public List<String> tagMembers(String registry, String tag) {
        RegistryAccess access = access();
        return access == null ? List.of() : DatapackServer.tagMembers(access, registry, tag);
    }

    @Override
    public CompletableFuture<List<ObjectiveView>> scoreboard() {
        return ask("scoreboard", Map.of(), new TypeToken<List<ObjectiveView>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<Void> scoreTracking(boolean on, boolean reset) {
        return this.<Object>ask("scoreTracking", Map.of("on", on, "reset", reset), Object.class).thenApply(x -> null);
    }

    @Override
    public CompletableFuture<List<ScoreEvent>> scoreEvents(long id) {
        return ask("scoreEvents", Map.of("id", id), new TypeToken<List<ScoreEvent>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<Void> xrayOff() {
        return ClientAssets.xrayOff();
    }

    @Override
    public CompletableFuture<Profile> profiling(boolean on, boolean reset) {
        return ask("profiling", Map.of("on", on, "reset", reset), Profile.class);
    }

    @Override
    public CompletableFuture<Profile> profile() {
        return ask("profile", Map.of(), Profile.class);
    }

    @Override
    public CompletableFuture<List<String>> dataIds(String folder) {
        return ask("dataIds", Map.of("folder", folder), new TypeToken<List<String>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<String> dataText(String folder, String id) {
        return this.<JsonObject>ask("dataText", Map.of("folder", folder, "id", id), JsonObject.class)
                .thenApply(json -> json.get("text").getAsString());
    }

    @Override
    public CompletableFuture<byte[]> dataBytes(String folder, String id, String extension) {
        return link.sameConnection(connection).thenCompose(ok -> link.ensureAllowed()).thenCompose(ok -> link.request("dataBytes",
                GSON.toJson(Map.of("folder", folder, "id", id, "extension", extension)), null, 60));
    }

    @Override
    public CompletableFuture<List<String>> validate(String relativePath, String json) {
        if (GSON.toJson(json).length() + relativePath.length() > MAX_CHECK) {
            // Too big for one request; the server cannot check it, and the editor only loses the live codec check.
            return CompletableFuture.completedFuture(List.of());
        }
        return ask("validate", Map.of("path", relativePath, "json", json), new TypeToken<List<String>>() {
        }.getType());
    }

    @Override
    public CompletableFuture<List<String>> fieldHints(String relativePath, String objectPath, String type) {
        Map<String, Object> args = new java.util.HashMap<>();
        args.put("path", relativePath);
        args.put("objectPath", objectPath);
        if (type != null) {
            args.put("type", type);
        }
        return ask("fieldHints", args, new TypeToken<List<String>>() {
        }.getType());
    }

    @Override
    public String elementsDir(String registry) {
        return DatapackServer.elementsDir(registry);
    }

    @Override
    public CompletableFuture<List<String>> xray(String selector) {
        return this.<SelectorXrayEvaluator.Wire>ask("xray", Map.of("selector", selector), SelectorXrayEvaluator.Wire.class, 15)
                .thenCompose(wire -> {
                    var result = SelectorXrayEvaluator.fromWire(wire);
                    return Minecraft.getInstance().submit(() -> {
                        SelectorXrayModule.INSTANCE.showResult(result);
                        return SelectorXrayEvaluator.describe(result);
                    });
                });
    }

    // ---- the local game ----

    @Override
    public Path resourcePacksDir() {
        return ClientAssets.resourcePacksDir();
    }

    @Override
    public int[] resourcePackFormat() {
        return ClientAssets.resourcePackFormat();
    }

    @Override
    public CompletableFuture<List<String>> assetIds(String folder, String extension) {
        return ClientAssets.assetIds(folder, extension);
    }

    @Override
    public CompletableFuture<byte[]> assetBytes(String folder, String id, String extension) {
        return ClientAssets.assetBytes(folder, id, extension);
    }

    @Override
    public byte[] icon(String id) {
        return ClientAssets.icon(id);
    }

    @Override
    public CompletableFuture<String> enableResourcePack(String folderName) {
        return ClientAssets.enableResourcePack(folderName);
    }

    @Override
    public CompletableFuture<String> resourcePackState(String folderName) {
        return ClientAssets.resourcePackState(folderName);
    }

    @Override
    public CompletableFuture<List<String>> crosshair() {
        return ClientAssets.crosshair();
    }
}
