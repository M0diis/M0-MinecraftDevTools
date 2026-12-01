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

/** Region textures of the world map, kept only while the screen is open. */
final class MapTextures {
    private static final int MAX_TEXTURES = 200;
    /** Uploading is spread over frames so that zooming out does not stutter. */
    private static final int UPLOADS_PER_FRAME = 8;

    private static final class Entry {
        Identifier id;
        DynamicTexture texture;
        int revision = -1;
    }

    private final LinkedHashMap<Long, Entry> textures = new LinkedHashMap<>(64, 0.75f, true);
    private int uploads;
    private int nextId;
    /** Whether the textures show the colours of the block textures instead of the vanilla map colours. */
    private boolean textureColors;

    void setTextureColors(boolean value) {
        if (textureColors != value) {
            textureColors = value;
            close();
        }
    }

    void beginFrame() {
        uploads = 0;
    }

    /** The texture of a ready region, or {@code null} while it still waits for its first upload. */
    @Nullable Identifier get(MapRegion region) {
        long key = ((long) region.regionX << 32) | (region.regionZ & 0xFFFFFFFFL);
        Entry entry = textures.get(key);
        if ((entry == null || entry.revision != region.revision()) && uploads < UPLOADS_PER_FRAME) {
            uploads++;
            if (entry == null) {
                entry = new Entry();
                entry.id = Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "map/region_" + nextId++);
                entry.texture = new DynamicTexture(() -> "M0 map region", MapRegion.SIZE, MapRegion.SIZE, true);
                Minecraft.getInstance().getTextureManager().register(entry.id, entry.texture);
                textures.put(key, entry);
                evict();
            }
            NativeImage pixels = entry.texture.getPixels();
            for (int z = 0; z < MapRegion.SIZE; z++) {
                for (int x = 0; x < MapRegion.SIZE; x++) {
                    pixels.setPixel(x, z, textureColors ? region.textureColor(x, z) : region.color(x, z));
                }
            }
            entry.texture.upload();
            entry.revision = region.revision();
        }
        return entry == null ? null : entry.id;
    }

    private void evict() {
        Iterator<Map.Entry<Long, Entry>> iterator = textures.entrySet().iterator();
        while (textures.size() > MAX_TEXTURES && iterator.hasNext()) {
            Minecraft.getInstance().getTextureManager().release(iterator.next().getValue().id);
            iterator.remove();
        }
    }

    void close() {
        textures.values().forEach(entry -> Minecraft.getInstance().getTextureManager().release(entry.id));
        textures.clear();
    }
}
