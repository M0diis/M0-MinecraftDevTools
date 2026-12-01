package me.m0dii.modules.map;

import me.m0dii.M0DevTools;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The explored map on disk and in memory. A layer is one (world, dimension, surface or cave) combination; each of
 * its regions has a file with colours and one with block details. All methods are for the client thread; files are
 * read and written on one background thread, so a save and a later load of the same file keep their order.
 */
public final class MapStorage {
    private static final String COLORS = ".m0map";
    private static final String DETAILS = ".m0tex";
    private static final int MAX_REGIONS = 160;
    private static final int MAX_DETAILS = 48;

    public record Key(String world, String dimension, boolean cave) {
    }

    private record RegionId(Key key, int x, int z) {
    }

    private final Path root;
    private final ExecutorService disk = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "M0 Map IO");
        thread.setDaemon(true);
        return thread;
    });
    /** Finished loads, applied on the client thread by {@link #applyLoaded()}. */
    private final Queue<Runnable> loaded = new ConcurrentLinkedQueue<>();
    private final Cache<MapRegion> regions = new Cache<>(COLORS, MAX_REGIONS, MapRegion::new);
    private final Cache<MapDetail> details = new Cache<>(DETAILS, MAX_DETAILS, MapDetail::new);

    public MapStorage(Path root) {
        this.root = root;
    }

    public Path folder(Key key) {
        return root.resolve(MapMath.worldFolder(key.world()))
                .resolve(MapMath.dimensionFolder(key.dimension()))
                .resolve(key.cave() ? "cave" : "surface");
    }

    /**
     * The colours of the region at the given region coordinates, starting to load them when needed. The result may
     * not be {@link MapRegion#isReady() ready} yet.
     */
    public MapRegion region(Key key, int regionX, int regionZ) {
        return regions.get(new RegionId(key, regionX, regionZ));
    }

    /** Like {@link #region} for the block details. */
    public MapDetail detail(Key key, int regionX, int regionZ) {
        return details.get(new RegionId(key, regionX, regionZ));
    }

    /** Like {@link #region} but without loading anything. */
    public @Nullable MapRegion loadedRegion(Key key, int regionX, int regionZ) {
        return regions.entries.get(new RegionId(key, regionX, regionZ));
    }

    public @Nullable MapDetail loadedDetail(Key key, int regionX, int regionZ) {
        return details.entries.get(new RegionId(key, regionX, regionZ));
    }

    /**
     * Reads a saved region without keeping it in memory. The result, or {@code null} when it could not be read, is
     * passed on from {@link #applyLoaded()}.
     */
    void readRegion(Key key, int regionX, int regionZ, Consumer<@Nullable MapRegion> result) {
        Path file = regionFile(key, regionX, regionZ);
        disk.execute(() -> {
            MapRegion region = new MapRegion(regionX, regionZ);
            try {
                region.read(file);
                region.markReady();
            } catch (IOException e) {
                M0DevTools.LOGGER.warn("Could not read map data {}: {}", file, e.getMessage());
                region = null;
            }
            MapRegion read = region;
            loaded.add(() -> result.accept(read));
        });
    }

    public void applyLoaded() {
        Runnable next;
        while ((next = loaded.poll()) != null) {
            next.run();
        }
    }

    /** Frees memory after the world map looked at a large area. */
    public void trim() {
        regions.evict(MAX_REGIONS / 4);
        details.evict(MAX_DETAILS / 3);
    }

    public void saveAll() {
        regions.saveAll();
        details.saveAll();
    }

    /** Saves everything and forgets it, for leaving a world. */
    public void unloadAll() {
        saveAll();
        regions.entries.clear();
        details.entries.clear();
        loaded.clear();
    }

    /** Waits for pending disk work; used when the game closes and by tests. */
    public void flush() {
        try {
            disk.submit(() -> {
            }).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            M0DevTools.LOGGER.warn("Map data may not be saved completely: {}", e.toString());
        }
    }

    /** Runs a task after all queued saves (map export). */
    public void runOnDiskThread(Runnable task) {
        disk.execute(task);
    }

    /** Dimensions that have map data for this world. */
    public List<String> dimensions(String world) {
        Path folder = root.resolve(MapMath.worldFolder(world));
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> children = Files.list(folder)) {
            return children.filter(Files::isDirectory)
                    .map(path -> MapMath.dimensionFromFolder(path.getFileName().toString()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Region coordinates {@code {x, z}} of every saved region of a layer. */
    List<int[]> savedRegions(Key key) throws IOException {
        return savedFiles(key, COLORS);
    }

    List<int[]> savedDetails(Key key) throws IOException {
        return savedFiles(key, DETAILS);
    }

    private List<int[]> savedFiles(Key key, String extension) throws IOException {
        Path folder = folder(key);
        List<int[]> result = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return result;
        }
        try (Stream<Path> files = Files.list(folder)) {
            files.forEach(path -> {
                String[] parts = path.getFileName().toString().split("\\.");
                if (parts.length == 4 && "r".equals(parts[0]) && extension.equals("." + parts[3])) {
                    try {
                        result.add(new int[]{Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
                    } catch (NumberFormatException ignored) {
                        // not one of ours
                    }
                }
            });
        }
        return result;
    }

    Path regionFile(Key key, int regionX, int regionZ) {
        return regions.file(new RegionId(key, regionX, regionZ));
    }

    Path detailFile(Key key, int regionX, int regionZ) {
        return details.file(new RegionId(key, regionX, regionZ));
    }

    /** The loaded files of one kind, least recently used first. */
    private final class Cache<T extends MapData> {
        private final LinkedHashMap<RegionId, T> entries = new LinkedHashMap<>(64, 0.75f, true);
        private final String extension;
        private final int limit;
        private final BiFunction<Integer, Integer, T> factory;

        Cache(String extension, int limit, BiFunction<Integer, Integer, T> factory) {
            this.extension = extension;
            this.limit = limit;
            this.factory = factory;
        }

        Path file(RegionId id) {
            return folder(id.key()).resolve("r." + id.x() + "." + id.z() + extension);
        }

        T get(RegionId id) {
            T entry = entries.get(id);
            if (entry != null) {
                return entry;
            }
            T created = factory.apply(id.x(), id.z());
            evict(limit - 1);
            entries.put(id, created);
            Path file = file(id);
            disk.execute(() -> {
                T fromDisk = null;
                if (Files.exists(file)) {
                    try {
                        fromDisk = factory.apply(id.x(), id.z());
                        fromDisk.read(file);
                    } catch (IOException e) {
                        M0DevTools.LOGGER.warn("Could not read map data {}: {}", file, e.getMessage());
                        fromDisk = null;
                    }
                }
                T result = fromDisk;
                loaded.add(() -> {
                    if (result != null) {
                        created.copyFrom(result);
                    }
                    created.markReady();
                });
            });
            return created;
        }

        void evict(int keep) {
            Iterator<Map.Entry<RegionId, T>> iterator = entries.entrySet().iterator();
            while (entries.size() > keep && iterator.hasNext()) {
                Map.Entry<RegionId, T> eldest = iterator.next();
                if (!eldest.getValue().isReady()) {
                    continue;
                }
                save(eldest.getKey(), eldest.getValue());
                iterator.remove();
            }
        }

        void saveAll() {
            entries.forEach(this::save);
        }

        private void save(RegionId id, T data) {
            if (!data.isDirty()) {
                return;
            }
            MapData copy = data.copy();
            data.markSaved();
            Path file = file(id);
            disk.execute(() -> {
                try {
                    copy.write(file);
                } catch (IOException e) {
                    M0DevTools.LOGGER.warn("Could not save map data {}: {}", file, e.getMessage());
                }
            });
        }
    }
}
