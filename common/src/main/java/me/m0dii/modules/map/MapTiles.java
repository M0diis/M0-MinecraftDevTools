package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.M0DevToolsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Textured tiles of the world map: the world as it looks from above, block by block. A tile is a 256×256 texture;
 * the closer the zoom, the fewer blocks it covers. Kept only while the screen is open.
 */
final class MapTiles {
    static final int PIXELS = 256;
    private static final int MAX_TILES = 128;
    private static final int BUILDS_PER_FRAME = 6;

    private record TileKey(int texelsPerBlock, int tileX, int tileZ) {
    }

    private static final class Tile {
        Identifier id;
        DynamicTexture texture;
        int revision = -1;
    }

    private final LinkedHashMap<TileKey, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true);
    private int builds;
    private int nextId;

    /** 16, 8 or 4 texture pixels per block, for the number of screen pixels a block covers. */
    static int texelsPerBlock(double screenPixelsPerBlock) {
        return screenPixelsPerBlock >= 16 ? 16 : screenPixelsPerBlock >= 8 ? 8 : 4;
    }

    void beginFrame() {
        builds = 0;
    }

    /**
     * The texture of a tile, rebuilding it when the map changed there. {@code null} until it was built once.
     *
     * @param tileX tile coordinate: the tile starts at block {@code tileX * (256 / texelsPerBlock)}
     */
    @Nullable Identifier get(MapStorage storage, MapStorage.Key layer, MapRegion region, MapDetail detail,
                             int texelsPerBlock, int tileX, int tileZ) {
        int blocks = PIXELS / texelsPerBlock;
        int blockX = tileX * blocks;
        int blockZ = tileZ * blocks;
        TileKey key = new TileKey(texelsPerBlock, tileX, tileZ);
        Tile tile = tiles.get(key);
        int revision = detail.revision(blockX, blockZ, blocks);
        if ((tile == null || tile.revision != revision) && builds < BUILDS_PER_FRAME) {
            builds++;
            if (tile == null) {
                tile = new Tile();
                tile.id = Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "map/tile_" + nextId++);
                tile.texture = new DynamicTexture(() -> "M0 map tile", PIXELS, PIXELS, true);
                Minecraft.getInstance().getTextureManager().register(tile.id, tile.texture);
                tiles.put(key, tile);
                evict();
            }
            paint(tile.texture.getPixels(), storage, layer, region, detail, texelsPerBlock, blockX, blockZ);
            tile.texture.upload();
            tile.revision = revision;
        }
        return tile == null ? null : tile.id;
    }

    private static void paint(NativeImage image, MapStorage storage, MapStorage.Key layer, MapRegion region,
                              MapDetail detail, int texels, int startX, int startZ) {
        BlockStyles.Style water = BlockStyles.of(Blocks.WATER.defaultBlockState());
        int blocks = PIXELS / texels;
        for (int dz = 0; dz < blocks; dz++) {
            for (int dx = 0; dx < blocks; dx++) {
                int x = startX + dx;
                int z = startZ + dz;
                MapDetail.Column column = detail.column(x, z);
                boolean empty = column.equals(MapDetail.Column.EMPTY);
                int height = region.height(x, z);
                // Cliffs throw a soft shadow onto the blocks south and east of them.
                int northDrop = empty ? 0 : height(storage, layer, region, x, z - 1, height) - height;
                int westDrop = empty ? 0 : height(storage, layer, region, x - 1, z, height) - height;
                double slope = column.waterDepth() > 0 ? 1.0 : MapMath.slopeShade(height, height - northDrop);
                BlockStyles.Style ground = BlockStyles.of(column.ground());
                BlockStyles.Style top = BlockStyles.of(column.top());

                for (int py = 0; py < texels; py++) {
                    for (int px = 0; px < texels; px++) {
                        int color;
                        if (empty) {
                            // Cave walls, unexplored ground and areas recorded without block details.
                            color = region.textureColor(x, z);
                        } else {
                            int sample = py * BlockStyles.SIZE / texels * BlockStyles.SIZE + px * BlockStyles.SIZE / texels;
                            int base = ground.average() == 0 ? 0xFF202028 : MapMath.shade(ground.average(), 0.65);
                            int groundTint = column.waterDepth() > 0 ? MapDetail.NO_TINT : column.tint();
                            color = MapMath.over(MapMath.multiply(base, groundTint),
                                    MapMath.multiply(ground.pixels()[sample], groundTint));
                            if (column.waterDepth() > 0) {
                                int surface = MapMath.multiply(water.pixels()[sample] | 0xFF000000, column.tint());
                                color = MapMath.shade(
                                        MapMath.mix(color, surface, MapMath.waterOpacity(column.waterDepth())),
                                        MapMath.waterShade(column.waterDepth()));
                            }
                            color = MapMath.over(color, MapMath.multiply(top.pixels()[sample], column.topTint()));
                            double shadow = Math.min(MapMath.edgeShadow(northDrop, py, texels),
                                    MapMath.edgeShadow(westDrop, px, texels));
                            color = MapMath.shade(color, slope * shadow);
                        }
                        image.setPixel(dx * texels + px, dz * texels + py, color);
                    }
                }
            }
        }
    }

    private static int height(MapStorage storage, MapStorage.Key layer, MapRegion region, int x, int z, int fallback) {
        int regionX = x >> MapData.SHIFT;
        int regionZ = z >> MapData.SHIFT;
        MapRegion other = regionX == region.regionX && regionZ == region.regionZ
                ? region : storage.loadedRegion(layer, regionX, regionZ);
        return other == null || !other.isReady() || other.color(x, z) == 0 ? fallback : other.height(x, z);
    }

    private void evict() {
        Iterator<Map.Entry<TileKey, Tile>> iterator = tiles.entrySet().iterator();
        while (tiles.size() > MAX_TILES && iterator.hasNext()) {
            Minecraft.getInstance().getTextureManager().release(iterator.next().getValue().id);
            iterator.remove();
        }
    }

    void close() {
        tiles.values().forEach(tile -> Minecraft.getInstance().getTextureManager().release(tile.id));
        tiles.clear();
    }
}
