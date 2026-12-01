package me.m0dii.modules.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.m0dii.M0DevTools;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.utils.ConfigFileSafety;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Provides the {@link SeedWorld} of the world you are in: from the integrated server, or from the seed entered for
 * this server (remembered per world).
 */
final class SeedWorlds {
    /** The kind of world a server generates; only used with an entered seed. */
    enum WorldType {
        DEFAULT, LARGE_BIOMES, AMPLIFIED
    }

    record Entered(String seed, WorldType type) {
        static final Entered NONE = new Entered("", WorldType.DEFAULT);

        OptionalLong value() {
            // As the world creation screen reads it: a number, or text that is hashed into one.
            return WorldOptions.parseSeed(seed);
        }
    }

    private record Key(String world, String dimension, long seed, WorldType type) {
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "M0 Map Seed");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    private static final Map<String, Entered> ENTERED = new HashMap<>();

    private static CompletableFuture<HolderLookup.Provider> vanillaRegistries;
    private static Key cachedKey;
    private static CompletableFuture<SeedWorld> cached;
    private static Object cachedServerLevel;

    private SeedWorlds() {
    }

    static boolean singleplayer() {
        return Minecraft.getInstance().getSingleplayerServer() != null;
    }

    /**
     * The seed world of a dimension. {@code null} when no seed is known; otherwise a future that is not done while
     * it is being built, and holds {@code null} when it cannot be built.
     */
    static @Nullable CompletableFuture<SeedWorld> get(String dimension) {
        Minecraft client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server != null) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.dimension().identifier().toString().equals(dimension)) {
                    if (level != cachedServerLevel) {
                        cachedServerLevel = level;
                        cachedKey = null;
                        cached = CompletableFuture.completedFuture(SeedWorld.ofServer(level));
                    }
                    return cached;
                }
            }
            return null;
        }
        String world = WaypointHandler.currentWorldKey();
        if (world == null) {
            return null;
        }
        Entered entered = entered(world);
        OptionalLong seed = entered.value();
        if (seed.isEmpty()) {
            return null;
        }
        Key key = new Key(world, dimension, seed.getAsLong(), entered.type());
        if (!key.equals(cachedKey)) {
            cachedKey = key;
            cachedServerLevel = null;
            cached = createVanilla(key);
        }
        return cached;
    }

    /** Vanilla generation for any seed, also used to compare with a real world in tests. */
    static CompletableFuture<SeedWorld> createVanilla(String dimension, long seed, WorldType type) {
        return createVanilla(new Key("", dimension, seed, type));
    }

    private static CompletableFuture<SeedWorld> createVanilla(Key key) {
        return vanillaRegistries().thenApplyAsync(registries -> {
            ResourceKey<WorldPreset> preset = switch (key.type()) {
                case DEFAULT -> WorldPresets.NORMAL;
                case LARGE_BIOMES -> WorldPresets.LARGE_BIOMES;
                case AMPLIFIED -> WorldPresets.AMPLIFIED;
            };
            ResourceKey<LevelStem> stem = Level.NETHER.identifier().toString().equals(key.dimension()) ? LevelStem.NETHER
                    : Level.END.identifier().toString().equals(key.dimension()) ? LevelStem.END
                    : Level.OVERWORLD.identifier().toString().equals(key.dimension()) ? LevelStem.OVERWORLD : null;
            if (stem == null) {
                return null;
            }
            return registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).value()
                    .createWorldDimensions().get(stem)
                    .map(found -> SeedWorld.ofVanilla(registries, key.dimension(), key.seed(), found.generator(), WORKER))
                    .orElse(null);
        }, WORKER).exceptionally(error -> {
            M0DevTools.LOGGER.warn("Could not set up world generation for the map", error);
            return null;
        });
    }

    /** The world generation data of the vanilla data pack, loaded once, the way the world creation screen does. */
    private static synchronized CompletableFuture<HolderLookup.Provider> vanillaRegistries() {
        if (vanillaRegistries == null || vanillaRegistries.isCompletedExceptionally()) {
            vanillaRegistries = CompletableFuture.supplyAsync(() -> {
                // Only the vanilla data pack: mods and the server's data packs are not known here.
                try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA,
                        List.<PackResources>of(ServerPacksSource.createVanillaPackSource().fullResources()))) {
                    LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
                    // Views with tags only: the game's own registries stay untouched.
                    List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(
                            resources, layers.getLayer(RegistryLayer.STATIC));
                    RegistryAccess.Frozen context = layers.getAccessForLoading(RegistryLayer.WORLD);
                    List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(context, tags);
                    RegistryAccess.Frozen world = RegistryDataLoader.load(
                            resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
                    return HolderLookup.Provider.create(Stream.concat(lookups.stream(), world.listRegistries()));
                }
            }, WORKER);
        }
        return vanillaRegistries;
    }

    // ---- entered seeds ------------------------------------------------------------------------------------------

    private static Path file(String world) {
        return me.m0dii.M0DevToolsClient.SETTINGS_FOLDER.toPath().resolve("map")
                .resolve(MapMath.worldFolder(world)).resolve("seed.json");
    }

    static Entered entered(String world) {
        return ENTERED.computeIfAbsent(world, key -> {
            Path file = file(key);
            if (!Files.exists(file)) {
                return Entered.NONE;
            }
            try {
                JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                return new Entered(json.get("seed").getAsString(), WorldType.valueOf(json.get("type").getAsString()));
            } catch (IOException | RuntimeException e) {
                M0DevTools.LOGGER.warn("Could not read {}: {}", file, e.getMessage());
                return Entered.NONE;
            }
        });
    }

    static void enter(String world, Entered entered) {
        ENTERED.put(world, entered);
        JsonObject json = new JsonObject();
        json.addProperty("seed", entered.seed());
        json.addProperty("type", entered.type().name());
        try {
            ConfigFileSafety.writeAtomically(file(world), json.toString());
        } catch (IOException e) {
            M0DevTools.LOGGER.warn("Could not save the seed: {}", e.getMessage());
        }
    }

    /** Forgets the world that was left. */
    static void clear() {
        cachedKey = null;
        cached = null;
        cachedServerLevel = null;
    }
}
