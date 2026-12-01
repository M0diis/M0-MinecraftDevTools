package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.M0DevTools;
import me.m0dii.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/** Saves everything explored in one layer as a PNG in the screenshots folder. */
final class MapExporter {
    /** Longest side of the image; larger maps are scaled down. */
    private static final int MAX_SIDE = 8192;

    private MapExporter() {
    }

    /** Runs on the map's disk thread, after pending saves; {@code report} is called from that thread. */
    static void export(MapStorage storage, MapStorage.Key key, boolean textureColors, Consumer<String> report) {
        storage.saveAll();
        String name = "m0-map-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png";
        Path target = Platform.gameDir().resolve("screenshots").resolve(name);
        storage.runOnDiskThread(() -> {
            try {
                report.accept(write(storage, key, textureColors, target));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                M0DevTools.LOGGER.warn("Map export failed", e);
                report.accept("Map export failed: " + e.getMessage());
            }
        });
    }

    private static String write(MapStorage storage, MapStorage.Key key, boolean textureColors, Path target)
            throws IOException {
        List<int[]> regions = storage.savedRegions(key);
        if (regions.isEmpty()) {
            return "Nothing explored here yet";
        }
        int minX = regions.stream().mapToInt(r -> r[0]).min().getAsInt();
        int maxX = regions.stream().mapToInt(r -> r[0]).max().getAsInt();
        int minZ = regions.stream().mapToInt(r -> r[1]).min().getAsInt();
        int maxZ = regions.stream().mapToInt(r -> r[1]).max().getAsInt();
        long blocksX = (long) (maxX - minX + 1) * MapRegion.SIZE;
        long blocksZ = (long) (maxZ - minZ + 1) * MapRegion.SIZE;
        int step = (int) Math.max(1, (Math.max(blocksX, blocksZ) + MAX_SIDE - 1) / MAX_SIDE);

        try (NativeImage image = new NativeImage((int) (blocksX / step), (int) (blocksZ / step), true)) {
            for (int[] coordinates : regions) {
                MapRegion region = new MapRegion(coordinates[0], coordinates[1]);
                region.read(storage.regionFile(key, coordinates[0], coordinates[1]));
                long offsetX = (long) (coordinates[0] - minX) * MapRegion.SIZE;
                long offsetZ = (long) (coordinates[1] - minZ) * MapRegion.SIZE;
                for (long z = (offsetZ + step - 1) / step; z * step < offsetZ + MapRegion.SIZE && z < image.getHeight(); z++) {
                    for (long x = (offsetX + step - 1) / step; x * step < offsetX + MapRegion.SIZE && x < image.getWidth(); x++) {
                        int blockX = (int) (x * step - offsetX);
                        int blockZ = (int) (z * step - offsetZ);
                        image.setPixel((int) x, (int) z, textureColors
                                ? region.textureColor(blockX, blockZ) : region.color(blockX, blockZ));
                    }
                }
            }
            Files.createDirectories(target.getParent());
            image.writeToFile(target);
        }
        return "Map saved to screenshots/" + target.getFileName() + (step > 1 ? " (1:" + step + ")" : "");
    }
}
