package me.m0dii.modules.datapack.remote;

import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerPlayConnectionEvents;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.m0dii.ModInfo;
import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.DatapackServer;
import me.m0dii.modules.datapack.FunctionProbe;
import me.m0dii.modules.datapack.ScoreTracker;
import me.m0dii.modules.selectorxray.SelectorXrayEvaluator;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Answers the datapack editor of a connected player: the server's datapack files, and the same questions about
 * commands, data, scores and profiling that an integrated server answers directly. Nothing is answered unless
 * {@link DatapackRemoteConfig} allows that player; every write and every command is logged.
 */
public final class DatapackRemoteServer {
    private static final Gson GSON = new Gson();
    private static final long PART_LIFETIME_MS = 120_000;
    private static final int MAX_PARTS_PER_PLAYER = 8;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "M0 datapack editor files");
        thread.setDaemon(true);
        return thread;
    });

    private record Key(UUID player, int id) {
    }

    private static final class Partial {
        final long started = System.currentTimeMillis();
        String op;
        String args;
        int nextSeq;
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
    }

    /** Pieces of requests that are still arriving; only touched on the server thread. */
    private static final Map<Key, Partial> PARTS = new HashMap<>();
    private static boolean registered;

    private DatapackRemoteServer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID left = handler.player.getUUID();
            server.execute(() -> PARTS.keySet().removeIf(key -> key.player().equals(left)));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PARTS.clear();
            ScoreTracker.stop();
            FunctionProbe.set(false, true);
        });
        ServerPlayNetworking.registerGlobalReceiver(DatapackRemotePayloads.RequestPayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    ServerPlayer player = context.player();
                    if (player != null) {
                        receive(context.server(), player, payload);
                    }
                }));
    }

    /** The answer to "may this player edit?", with the reason when not. */
    public record Decision(boolean allowed, String reason) {
    }

    public static Decision decide(MinecraftServer server, ServerPlayer player) {
        if (server.isSingleplayerOwner(player.nameAndId())) {
            return new Decision(true, "");
        }
        DatapackRemoteConfig config = DatapackRemoteConfig.get(server.isDedicatedServer());
        if (!config.enabled) {
            return new Decision(false, "Remote datapack editing is turned off on this server. An owner can turn it on in config/"
                    + DatapackRemoteConfig.FILE_NAME + ".");
        }
        int minimum = Math.clamp(config.minimumLevel, 2, 4);
        var needed = minimum >= 4 ? Commands.LEVEL_OWNERS : minimum == 3 ? Commands.LEVEL_ADMINS : Commands.LEVEL_GAMEMASTERS;
        boolean enough = Commands.hasPermission(needed).test(player.createCommandSourceStack());
        boolean listed = config.listed(player.getGameProfile().name(), player.getUUID().toString());
        if (listed || enough) {
            return new Decision(true, "");
        }
        return new Decision(false, "You need permission level " + minimum + ", or to be on the server's allowedPlayers list, to edit its datapacks.");
    }

    private static void receive(MinecraftServer server, ServerPlayer player, DatapackRemotePayloads.RequestPayload piece) {
        long now = System.currentTimeMillis();
        PARTS.values().removeIf(part -> now - part.started > PART_LIFETIME_MS);
        Key key = new Key(player.getUUID(), piece.id());
        Partial part;
        if (piece.seq() == 0) {
            long mine = PARTS.keySet().stream().filter(k -> k.player().equals(player.getUUID())).count();
            if (mine >= MAX_PARTS_PER_PLAYER) {
                reply(server, player, piece.id(), false, "Too many requests at once.");
                return;
            }
            if (!piece.last()) {
                // Nothing is kept for a player who may not edit; the check when the request is complete stays.
                Decision decision = decide(server, player);
                if (!decision.allowed()) {
                    reply(server, player, piece.id(), false, decision.reason());
                    return;
                }
            }
            part = new Partial();
            part.op = piece.op();
            part.args = piece.args();
            PARTS.put(key, part);
        } else {
            part = PARTS.get(key);
            if (part == null) {
                // The rest of a request that was already refused.
                return;
            }
            if (part.nextSeq != piece.seq()) {
                PARTS.remove(key);
                reply(server, player, piece.id(), false, "A request arrived out of order.");
                return;
            }
        }
        part.nextSeq = piece.seq() + 1;
        DatapackRemoteConfig config = DatapackRemoteConfig.get(false);
        if (part.body.size() + (long) piece.body().length > config.maxTotalBytes() + 1_000_000) {
            PARTS.remove(key);
            reply(server, player, piece.id(), false, "That upload is bigger than this server allows.");
            return;
        }
        part.body.writeBytes(piece.body());
        if (!piece.last()) {
            return;
        }
        PARTS.remove(key);
        dispatch(server, player, piece.id(), part.op, part.args, part.body.toByteArray());
    }

    // ---- operations ----

    private record Hello(boolean allowed, String reason, String world, int[] packFormat, long maxFile, long maxTotal,
                         boolean dedicated, String version) {
    }

    private static void dispatch(MinecraftServer server, ServerPlayer player, int id, String op, String argsText, byte[] body) {
        try {
            Decision decision = decide(server, player);
            if (op.equals("hello")) {
                DatapackRemoteConfig config = DatapackRemoteConfig.get(server.isDedicatedServer());
                var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
                reply(server, player, id, true, GSON.toJson(new Hello(decision.allowed(), decision.reason(),
                        server.getWorldData().getLevelName(), new int[]{format.major(), format.minor()},
                        config.maxFileBytes(), config.maxTotalBytes(), server.isDedicatedServer(),
                        SharedConstants.getCurrentVersion().name())));
                return;
            }
            if (!decision.allowed()) {
                reply(server, player, id, false, decision.reason());
                return;
            }
            JsonObject args = JsonParser.parseString(argsText == null || argsText.isEmpty() ? "{}" : argsText).getAsJsonObject();
            switch (op) {
                case "manifest", "fetch", "apply" -> files(server, player, id, op, args, body);
                default -> game(server, player, id, op, args);
            }
        } catch (RuntimeException e) {
            ModInfo.LOGGER.warn("Datapack editor request {} failed", op, e);
            reply(server, player, id, false, String.valueOf(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private static RemoteFiles filesOf(MinecraftServer server) {
        DatapackRemoteConfig config = DatapackRemoteConfig.get(false);
        return new RemoteFiles(server.getWorldPath(LevelResource.DATAPACK_DIR), config.maxFileBytes(), config.maxTotalBytes(),
                config.maxFileCount());
    }

    private static void files(MinecraftServer server, ServerPlayer player, int id, String op, JsonObject args, byte[] body) {
        RemoteFiles files = filesOf(server);
        String who = player.getGameProfile().name();
        IO.execute(() -> {
            try {
                switch (op) {
                    case "manifest" -> {
                        Files.createDirectories(files.root());
                        reply(server, player, id, true, GSON.toJson(files.manifest()));
                    }
                    case "fetch" -> {
                        List<String> paths = new ArrayList<>();
                        args.getAsJsonArray("paths").forEach(p -> paths.add(p.getAsString()));
                        reply(server, player, id, true, files.fetch(paths));
                    }
                    default -> {
                        List<RemoteFiles.Change> changes = new ArrayList<>();
                        for (JsonElement change : args.getAsJsonArray("changes")) {
                            changes.add(GSON.fromJson(change, RemoteFiles.Change.class));
                        }
                        boolean force = args.has("force") && args.get("force").getAsBoolean();
                        Files.createDirectories(files.root());
                        var result = files.apply(changes, RemoteZips.unpack(body, files.maxFile(), files.maxTotal(),
                                files.maxFiles()), force);
                        ModInfo.LOGGER.info("[datapack editor] {} changed {} file(s) in the world's datapacks{}: {}", who,
                                result.applied(), force ? " (forced)" : "",
                                changes.stream().limit(20).map(c -> c.op() + " " + c.path()).toList());
                        reply(server, player, id, true, GSON.toJson(result));
                    }
                }
            } catch (IOException | RuntimeException e) {
                ModInfo.LOGGER.warn("Datapack editor file request {} from {} failed: {}", op, who, e.toString());
                reply(server, player, id, false, String.valueOf(e.getMessage()));
            }
        });
    }

    private static Set<String> strings(JsonObject args, String key) {
        Set<String> set = new HashSet<>();
        if (args.has(key)) {
            args.getAsJsonArray(key).forEach(e -> set.add(e.getAsString()));
        }
        return set;
    }

    private static void game(MinecraftServer server, ServerPlayer player, int id, String op, JsonObject args) {
        Object result;
        switch (op) {
            case "check" -> {
                List<String> commands = new ArrayList<>();
                args.getAsJsonArray("commands").forEach(c -> commands.add(c.getAsString()));
                result = DatapackServer.check(server, commands);
            }
            case "complete" -> {
                done(server, player, id, DatapackServer.complete(server, args.get("command").getAsString(), args.get("cursor").getAsInt()));
                return;
            }
            case "reload" -> {
                ModInfo.LOGGER.info("[datapack editor] {} reloaded data packs", player.getGameProfile().name());
                done(server, player, id, DatapackServer.reload(server, player));
                return;
            }
            case "run" -> {
                List<String> commands = new ArrayList<>();
                args.getAsJsonArray("commands").forEach(c -> commands.add(c.getAsString()));
                ModInfo.LOGGER.info("[datapack editor] {} ran: {}", player.getGameProfile().name(), commands);
                result = DatapackServer.run(server, player, commands);
            }
            case "watch" -> result = DatapackServer.watch(server, strings(args, "objectives"), strings(args, "storages"));
            case "profiling" -> {
                FunctionProbe.set(args.get("on").getAsBoolean(), args.get("reset").getAsBoolean());
                result = FunctionProbe.snapshot();
            }
            case "profile" -> result = FunctionProbe.snapshot();
            case "scoreboard" -> result = ScoreTracker.snapshot(server);
            case "scoreTracking" -> {
                ScoreTracker.set(server, args.get("on").getAsBoolean(), args.get("reset").getAsBoolean());
                result = Map.of();
            }
            case "scoreEvents" -> result = ScoreTracker.after(args.get("id").getAsLong());
            case "dataIds" -> result = DatapackServer.dataIds(server, args.get("folder").getAsString());
            case "dataText" -> result = Map.of("text", DatapackServer.dataText(server, args.get("folder").getAsString(), args.get("id").getAsString()));
            case "dataBytes" -> {
                reply(server, player, id, true, DatapackServer.dataBytes(server, args.get("folder").getAsString(),
                        args.get("id").getAsString(), args.get("extension").getAsString()));
                return;
            }
            case "validate" -> result = DatapackServer.validate(server, args.get("path").getAsString(), args.get("json").getAsString());
            case "fieldHints" -> result = DatapackServer.fieldHints(server, args.get("path").getAsString(),
                    args.get("objectPath").getAsString(), args.has("type") && !args.get("type").isJsonNull() ? args.get("type").getAsString() : null);
            case "xray" -> {
                try {
                    result = SelectorXrayEvaluator.toWire(SelectorXrayEvaluator.evaluate(server, player, args.get("selector").getAsString().strip()));
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | IllegalArgumentException e) {
                    reply(server, player, id, false, e.getMessage());
                    return;
                }
            }
            default -> {
                reply(server, player, id, false, "Unknown request: " + op);
                return;
            }
        }
        reply(server, player, id, true, GSON.toJson(result));
    }

    private static <T> void done(MinecraftServer server, ServerPlayer player, int id, CompletableFuture<T> future) {
        future.whenComplete((value, failure) -> {
            if (failure != null) {
                reply(server, player, id, false, String.valueOf(failure.getMessage()));
            } else {
                reply(server, player, id, true, GSON.toJson(value));
            }
        });
    }

    private static void reply(MinecraftServer server, ServerPlayer player, int id, boolean ok, String text) {
        reply(server, player, id, ok, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Sends the answer in pieces, from whichever thread has it. */
    private static void reply(MinecraftServer server, ServerPlayer player, int id, boolean ok, byte[] data) {
        int size = DatapackRemotePayloads.REPLY_CHUNK;
        int pieces = Math.max(1, (data.length + size - 1) / size);
        server.execute(() -> {
            for (int i = 0; i < pieces; i++) {
                int from = i * size;
                byte[] part = java.util.Arrays.copyOfRange(data, from, Math.min(data.length, from + size));
                ServerPlayNetworking.send(player, new DatapackRemotePayloads.ReplyPayload(id, ok, i, i == pieces - 1, part));
            }
        });
    }
}
