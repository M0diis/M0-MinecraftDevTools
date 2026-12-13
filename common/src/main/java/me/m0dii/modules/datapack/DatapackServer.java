package me.m0dii.modules.datapack;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.ContextChain;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * What the datapack editor asks of a running server: parsing and running commands, reloading, reading the game's
 * data files and registries, checking JSON against the game's codecs. Nothing here touches client classes, so the
 * same code answers the integrated server and a dedicated server. Every method runs on the server thread.
 */
public final class DatapackServer {
    private static final java.util.Map<String, java.util.List<com.google.gson.JsonElement>> SAMPLES =
            new java.util.concurrent.ConcurrentHashMap<>();

    private DatapackServer() {
    }

    /** Reloading data packs changes what the game's files look like. */
    static void forgetSamples() {
        SAMPLES.clear();
    }

    /** Running commands and reloading need cheats, the same as typing them in chat. */
    public static void requireOperator(ServerPlayer player) {
        if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
            throw new IllegalStateException("Enable cheats (or get operator) to do this.");
        }
    }

    public static List<DatapackGame.Error> check(MinecraftServer s, List<String> commands) {
        var dispatcher = s.getCommands().getDispatcher();
        CommandSourceStack source = s.createCommandSourceStack();
        List<DatapackGame.Error> errors = new ArrayList<>(commands.size());
        for (String command : commands) {
            ParseResults<CommandSourceStack> parse = dispatcher.parse(command, source);
            CommandSyntaxException exception = Commands.getParseException(parse);
            if (exception != null) {
                errors.add(new DatapackGame.Error(Math.max(0, exception.getCursor()), exception.getMessage()));
            } else if (ContextChain.tryFlatten(parse.getContext().build(command)).isEmpty()) {
                errors.add(new DatapackGame.Error(command.length(), "Incomplete command."));
            } else {
                errors.add(null);
            }
        }
        return errors;
    }

    public static CompletableFuture<List<DatapackGame.Completion>> complete(MinecraftServer s, String command, int cursor) {
        var dispatcher = s.getCommands().getDispatcher();
        var parse = dispatcher.parse(new StringReader(command), s.createCommandSourceStack());
        return dispatcher.getCompletionSuggestions(parse, cursor).thenApply(suggestions -> suggestions.getList().stream()
                .map(x -> new DatapackGame.Completion(x.getRange().getStart(), x.getRange().getEnd(), x.getText()))
                .toList());
    }

    public static CompletableFuture<List<String>> reload(MinecraftServer s, ServerPlayer actor) {
        requireOperator(actor);
        forgetSamples();
        PackRepository repository = s.getPackRepository();
        repository.reload();
        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        List<String> disabled = s.getWorldData().getDataConfiguration().dataPacks().getDisabled();
        // Like /reload: newly added packs are switched on unless they were disabled on purpose.
        for (String id : repository.getAvailableIds()) {
            if (!selected.contains(id) && !disabled.contains(id) && id.startsWith("file/")) {
                selected.add(id);
            }
        }
        LogCapture capture = LogCapture.begin();
        try {
            return s.reloadResources(selected).handle((ignored, failure) -> {
                List<String> messages = new ArrayList<>(capture.finish());
                if (failure != null) {
                    messages.add("Reload failed, the previous data is still in use: " + failure.getMessage());
                }
                return messages;
            });
        } catch (RuntimeException e) {
            capture.finish();
            throw e;
        }
    }

    public static List<String> run(MinecraftServer s, ServerPlayer player, List<String> commands) {
        requireOperator(player);
        List<String> feedback = new ArrayList<>();
        CommandSource collector = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                feedback.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = s.createCommandSourceStack().withSource(collector).withEntity(player)
                .withLevel(player.level()).withPosition(player.position()).withRotation(player.getRotationVector());
        for (String command : commands) {
            feedback.add("> " + command);
            s.getCommands().performPrefixedCommand(source, command);
        }
        return feedback;
    }

    public static List<DatapackGame.WatchRow> watch(MinecraftServer s, Set<String> objectives, Set<String> storages) {
        List<DatapackGame.WatchRow> rows = new ArrayList<>();
        Scoreboard scoreboard = s.getScoreboard();
        for (String name : objectives) {
            Objective objective = scoreboard.getObjective(name);
            if (objective == null) {
                rows.add(new DatapackGame.WatchRow(name, "", "(no such objective)"));
                continue;
            }
            for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
                if (rows.size() >= 500) {
                    break;
                }
                rows.add(new DatapackGame.WatchRow(name, entry.owner(), Integer.toString(entry.value())));
            }
        }
        for (String name : storages) {
            Identifier id = Identifier.tryParse(name);
            if (id != null) {
                String value = s.getCommandStorage().get(id).toString();
                rows.add(new DatapackGame.WatchRow("storage", name, value.length() > 2000 ? value.substring(0, 2000) + "…" : value));
            }
        }
        return rows;
    }

    public static List<String> registryIds(net.minecraft.core.RegistryAccess access, String registry) {
        Identifier id = Identifier.tryParse(registry);
        if (id == null) {
            return List.of();
        }
        ResourceKey<Registry<Object>> key = ResourceKey.createRegistryKey(id);
        return access.lookup(key)
                .map(found -> found.keySet().stream().map(Identifier::toString).sorted().toList())
                .orElse(List.of());
    }

    public static List<String> registryNames(net.minecraft.core.RegistryAccess access) {
        return access.registries()
                .map(entry -> entry.key().identifier().toString()).sorted().toList();
    }

    public static String elementsDir(String registry) {
        Identifier id = Identifier.tryParse(registry);
        return id == null ? registry : net.minecraft.core.registries.Registries.elementsDirPath(ResourceKey.createRegistryKey(id));
    }

    public static List<String> tagIds(net.minecraft.core.RegistryAccess access, String registry) {
        return registryOf(access, registry).map(found -> found.listTags()
                .map(tag -> tag.key().location().toString()).sorted().toList()).orElse(List.of());
    }

    public static List<String> tagMembers(net.minecraft.core.RegistryAccess access, String registry, String tag) {
        Identifier tagId = Identifier.tryParse(tag.startsWith("#") ? tag.substring(1) : tag);
        if (tagId == null) {
            return List.of();
        }
        return registryOf(access, registry).flatMap(found -> tagMembersOf(found, tagId)).orElse(List.of());
    }

    private static <T> java.util.Optional<List<String>> tagMembersOf(Registry<T> found, Identifier tagId) {
        return found.get(net.minecraft.tags.TagKey.create(found.key(), tagId))
                .map(set -> set.stream().flatMap(holder -> holder.unwrapKey().stream())
                        .map(key -> key.identifier().toString()).sorted().toList());
    }

    private static java.util.Optional<Registry<Object>> registryOf(net.minecraft.core.RegistryAccess access, String registry) {
        Identifier id = Identifier.tryParse(registry);
        if (id == null) {
            return java.util.Optional.empty();
        }
        return access.lookup(ResourceKey.<Object>createRegistryKey(id));
    }

    public static List<String> dataIds(MinecraftServer s, String folder) {
        return s.getResourceManager().listResources(folder, id -> true).keySet().stream()
                .map(id -> {
                    String path = id.getPath().substring(folder.length() + 1);
                    int dot = path.lastIndexOf('.');
                    return id.getNamespace() + ":" + (dot < 0 ? path : path.substring(0, dot));
                }).distinct().sorted().toList();
    }

    public static String dataText(MinecraftServer s, String folder, String id) {
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null) {
            throw new IllegalArgumentException("Not an id: " + id);
        }
        for (String extension : new String[]{".json", ".mcfunction", ".txt"}) {
            Identifier file = Identifier.fromNamespaceAndPath(parsed.getNamespace(), folder + "/" + parsed.getPath() + extension);
            var resource = s.getResourceManager().getResource(file);
            if (resource.isPresent()) {
                try (var reader = resource.get().openAsReader()) {
                    return reader.lines().collect(java.util.stream.Collectors.joining("\n")) + "\n";
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        }
        throw new IllegalStateException(id + " has no file in " + folder + ".");
    }

    public static byte[] dataBytes(MinecraftServer s, String folder, String id, String extension) {
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null) {
            throw new IllegalArgumentException("Not an id: " + id);
        }
        var resource = s.getResourceManager().getResource(
                Identifier.fromNamespaceAndPath(parsed.getNamespace(), folder + "/" + parsed.getPath() + extension));
        if (resource.isEmpty()) {
            throw new IllegalStateException(id + " has no file in " + folder + ".");
        }
        try (var in = resource.get().open()) {
            return in.readAllBytes();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Every folder whose files the game decodes with a codec: dynamic registries plus the reloadable types. */
    private static java.util.Map<String, com.mojang.serialization.Codec<?>> codecs(MinecraftServer server) {
        java.util.Map<String, com.mojang.serialization.Codec<?>> codecs = new java.util.LinkedHashMap<>();
        for (var list : java.util.List.of(net.minecraft.resources.RegistryDataLoader.WORLD_REGISTRIES,
                net.minecraft.resources.RegistryDataLoader.DIMENSION_REGISTRIES,
                net.minecraft.resources.RegistryDataLoader.SYNCHRONIZED_REGISTRIES,
                net.minecraft.resources.RegistryDataLoader.RELOADABLE_REGISTRIES)) {
            for (var data : list) {
                codecs.put(net.minecraft.core.registries.Registries.elementsDirPath(data.key()), data.elementCodec());
            }
        }
        return codecs;
    }

    /** The longest known folder the path lives in, or null. */
    private static String folderOf(java.util.Collection<String> folders, String relativePath) {
        String best = null;
        for (String folder : folders) {
            if (relativePath.startsWith(folder + "/") && (best == null || folder.length() > best.length())) {
                best = folder;
            }
        }
        return best;
    }

    public static List<String> validate(MinecraftServer s, String relativePath, String json) {
        var codecs = codecs(s);
        String folder = folderOf(codecs.keySet(), relativePath);
        if (folder == null) {
            return List.<String>of();
        }
        com.google.gson.JsonElement element;
        try {
            element = com.google.gson.JsonParser.parseString(json);
        } catch (RuntimeException e) {
            return List.<String>of();
        }
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, s.registryAccess());
        var result = codecs.get(folder).parse(ops, element);
        List<String> problems = new ArrayList<>();
        result.error().ifPresent(error -> {
            for (String part : error.message().split("; ")) {
                String clean = part.replaceAll("MapLike\\[.*", "").strip();
                if (clean.length() > 200) {
                    clean = clean.substring(0, 200) + "...";
                }
                if (!clean.isEmpty() && !problems.contains(clean) && problems.size() < 6) {
                    problems.add(clean);
                }
            }
        });
        return problems;
    }

    public static List<String> fieldHints(MinecraftServer s, String relativePath, String objectPath, String type) {
        String folder = folderOf(codecs(s).keySet(), relativePath);
        if (folder == null) {
            return List.<String>of();
        }
        var samples = SAMPLES.computeIfAbsent(folder, key -> {
            List<com.google.gson.JsonElement> parsed = new ArrayList<>();
            for (var resource : s.getResourceManager().listResources(key, id -> id.getPath().endsWith(".json")).values()) {
                if (parsed.size() >= 2500) {
                    break;
                }
                try (var reader = resource.openAsReader()) {
                    parsed.add(com.google.gson.JsonParser.parseReader(reader));
                } catch (java.io.IOException | RuntimeException e) {
                    // A file that does not parse tells us nothing about the shape.
                }
            }
            return parsed;
        });
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (com.google.gson.JsonElement root : samples) {
            collect(root, objectPath.isEmpty() ? new String[0] : objectPath.split("/"), 0, type, counts);
        }
        return counts.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(java.util.Map.Entry.comparingByKey()))
                .map(java.util.Map.Entry::getKey).limit(40).toList();
    }

    private static void collect(com.google.gson.JsonElement node, String[] path, int depth, String type,
                                java.util.Map<String, Integer> counts) {
        if (node.isJsonArray()) {
            for (com.google.gson.JsonElement child : node.getAsJsonArray()) {
                collect(child, path, depth, type, counts);
            }
            return;
        }
        if (!node.isJsonObject()) {
            return;
        }
        com.google.gson.JsonObject object = node.getAsJsonObject();
        if (depth == path.length) {
            if (type == null || !object.has("type") || type.equals(object.get("type").getAsString())) {
                object.keySet().forEach(key -> counts.merge(key, 1, Integer::sum));
            }
            return;
        }
        if (object.has(path[depth])) {
            collect(object.get(path[depth]), path, depth + 1, type, counts);
        }
    }

}
