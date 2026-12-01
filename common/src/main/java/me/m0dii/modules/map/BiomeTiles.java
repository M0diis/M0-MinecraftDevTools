package me.m0dii.modules.map;

import me.m0dii.M0DevTools;
import me.m0dii.M0DevToolsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.BiomeResolver;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** The biome map predicted by the seed, as textures computed in the background. Kept while the screen is open. */
final class BiomeTiles {
    static final int SAMPLES = 64;
    private static final int MAX_TILES = 400;
    private static final int MAX_PENDING = 24;
    /** One sample per this many screen units, at least. */
    private static final double SAMPLE_SIZE = 3.0;

    private record Key(int step, int x, int z) {
    }

    private static final class Tile {
        Identifier id;
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "M0 Map Biomes");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    private final LinkedHashMap<Key, Tile> tiles = new LinkedHashMap<>(128, 0.75f, true);
    private final SeedWorld world;
    private BiomeResolver resolver;
    private int pending;
    private int nextId;
    private boolean closed;

    BiomeTiles(SeedWorld world) {
        this.world = world;
    }

    /** Blocks between two samples at a zoom (screen units per block): a power of two, at least one biome cell. */
    static int step(double zoom) {
        int step = 4;
        while (step * zoom < SAMPLE_SIZE) {
            step *= 2;
        }
        return step;
    }

    /** The texture of the tile covering {@code SAMPLES * step} blocks; {@code null} while it is computed. */
    @Nullable Identifier get(int step, int tileX, int tileZ) {
        Key key = new Key(step, tileX, tileZ);
        Tile tile = tiles.get(key);
        if (tile != null) {
            return tile.id;
        }
        if (pending >= MAX_PENDING || closed) {
            return null;
        }
        Tile created = new Tile();
        tiles.put(key, created);
        pending++;
        worker.execute(() -> {
            int[] colors = compute(key);
            Minecraft.getInstance().execute(() -> {
                pending--;
                if (closed || colors == null || tiles.get(key) != created) {
                    return;
                }
                DynamicTexture texture = new DynamicTexture(() -> "M0 map biomes", SAMPLES, SAMPLES, true);
                for (int i = 0; i < colors.length; i++) {
                    texture.getPixels().setPixel(i % SAMPLES, i / SAMPLES, colors[i]);
                }
                created.id = Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "map/biomes_" + nextId++);
                Minecraft.getInstance().getTextureManager().register(created.id, texture);
                texture.upload();
                evict();
            });
        });
        return null;
    }

    private int[] compute(Key key) {
        try {
            if (resolver == null) {
                resolver = world.biomes();
            }
            int[] colors = new int[SAMPLES * SAMPLES];
            int size = SAMPLES * key.step();
            int quartY = world.surfaceBiomeY() >> 2;
            for (int z = 0; z < SAMPLES; z++) {
                if (Thread.currentThread().isInterrupted()) {
                    return null;
                }
                for (int x = 0; x < SAMPLES; x++) {
                    int blockX = key.x() * size + x * key.step() + key.step() / 2;
                    int blockZ = key.z() * size + z * key.step() + key.step() / 2;
                    colors[z * SAMPLES + x] = BiomeColors.of(
                            SeedWorld.id(resolver.getNoiseBiome(blockX >> 2, quartY, blockZ >> 2)));
                }
            }
            return colors;
        } catch (RuntimeException e) {
            M0DevTools.LOGGER.warn("Could not compute biomes: {}", e.toString());
            return null;
        }
    }

    /** Tiles still being computed. */
    int pending() {
        return pending;
    }

    private void evict() {
        Iterator<Map.Entry<Key, Tile>> iterator = tiles.entrySet().iterator();
        while (tiles.size() > MAX_TILES && iterator.hasNext()) {
            Tile tile = iterator.next().getValue();
            if (tile.id != null) {
                Minecraft.getInstance().getTextureManager().release(tile.id);
                iterator.remove();
            }
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        try {
            if (!worker.awaitTermination(200, TimeUnit.MILLISECONDS)) {
                M0DevTools.LOGGER.debug("Biome worker still running");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        tiles.values().forEach(tile -> {
            if (tile.id != null) {
                Minecraft.getInstance().getTextureManager().release(tile.id);
            }
        });
        tiles.clear();
    }
}
