package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.M0DevToolsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small region textures for the far zoomed out world map, where far more regions are visible than are kept in memory.
 * Regions that are not loaded are read from disk, shrunk and dropped again. Kept only while the screen is open.
 */
final class MapOverview {
    /** Texture pixels per region side: one pixel covers 4×4 blocks. */
    static final int PIXELS = 64;
    static final int MAX_TEXTURES = 2400;
    private static final int MAX_PENDING = 32;
    private static final int UPLOADS_PER_FRAME = 32;

    private static final class Entry {
        Identifier id;
        DynamicTexture texture;
        int revision = -1;
        boolean pending;
    }

    private final LinkedHashMap<Long, Entry> entries = new LinkedHashMap<>(256, 0.75f, true);
    private int pending;
    private int uploads;
    private int nextId;
    /** Raised by {@link #close()}, so that reads started before it are ignored. */
    private int generation;

    void beginFrame() {
        uploads = 0;
    }

    /**
     * The texture of a region, or {@code null} while there is none yet.
     *
     * @param loaded the region if it is in memory, which then takes precedence over the file
     */
    @Nullable Identifier get(MapStorage storage, MapStorage.Key layer, int regionX, int regionZ,
                             @Nullable MapRegion loaded, boolean textureColors) {
        long key = ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
        Entry entry = entries.get(key);
        if (entry == null) {
            entry = new Entry();
            entries.put(key, entry);
            evict();
        }
        if (loaded != null && loaded.isReady()) {
            if (entry.revision != loaded.revision() && uploads < UPLOADS_PER_FRAME) {
                uploads++;
                upload(entry, shrink(loaded, textureColors));
                entry.revision = loaded.revision();
            }
        } else if (entry.texture == null && !entry.pending && pending < MAX_PENDING) {
            entry.pending = true;
            pending++;
            Entry target = entry;
            int started = generation;
            storage.readRegion(layer, regionX, regionZ, region -> {
                if (started != generation) {
                    return;
                }
                pending--;
                // A failed read stays pending so that it is not retried every frame.
                if (region != null && entries.get(key) == target) {
                    target.pending = false;
                    upload(target, shrink(region, textureColors));
                }
            });
        }
        return entry.id;
    }

    /** Averages the explored blocks of every 4×4 square; squares without any stay transparent. */
    static int[] shrink(MapRegion region, boolean textureColors) {
        int factor = MapRegion.SIZE / PIXELS;
        int[] result = new int[PIXELS * PIXELS];
        for (int z = 0; z < PIXELS; z++) {
            for (int x = 0; x < PIXELS; x++) {
                int count = 0;
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int dz = 0; dz < factor; dz++) {
                    for (int dx = 0; dx < factor; dx++) {
                        int blockX = x * factor + dx;
                        int blockZ = z * factor + dz;
                        int color = textureColors ? region.textureColor(blockX, blockZ) : region.color(blockX, blockZ);
                        if (color != 0) {
                            count++;
                            red += color >> 16 & 0xFF;
                            green += color >> 8 & 0xFF;
                            blue += color & 0xFF;
                        }
                    }
                }
                if (count > 0) {
                    result[z * PIXELS + x] = 0xFF000000 | red / count << 16 | green / count << 8 | blue / count;
                }
            }
        }
        return result;
    }

    private void upload(Entry entry, int[] colors) {
        if (entry.texture == null) {
            entry.id = Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "map/overview_" + nextId++);
            entry.texture = new DynamicTexture(() -> "M0 map overview", PIXELS, PIXELS, true);
            Minecraft.getInstance().getTextureManager().register(entry.id, entry.texture);
        }
        NativeImage pixels = entry.texture.getPixels();
        for (int z = 0; z < PIXELS; z++) {
            for (int x = 0; x < PIXELS; x++) {
                pixels.setPixel(x, z, colors[z * PIXELS + x]);
            }
        }
        entry.texture.upload();
    }

    private void evict() {
        Iterator<Map.Entry<Long, Entry>> iterator = entries.entrySet().iterator();
        while (entries.size() > MAX_TEXTURES && iterator.hasNext()) {
            release(iterator.next().getValue());
            iterator.remove();
        }
    }

    private static void release(Entry entry) {
        if (entry.id != null) {
            Minecraft.getInstance().getTextureManager().release(entry.id);
        }
    }

    void close() {
        generation++;
        pending = 0;
        entries.values().forEach(MapOverview::release);
        entries.clear();
    }
}
