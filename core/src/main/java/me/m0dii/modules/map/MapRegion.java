package me.m0dii.modules.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Colours and heights of a 256×256 block square (16×16 chunks), in two styles: vanilla map colours and colours
 * taken from the block textures. A colour of 0 means "not explored".
 */
public final class MapRegion extends MapData {
    private static final int MAGIC = 0x4D304D50; // "M0MP"
    /** 2 added the texture colours. */
    private static final int VERSION = 2;

    final int[] colors = new int[SIZE * SIZE];
    final int[] textureColors = new int[SIZE * SIZE];
    final short[] heights = new short[SIZE * SIZE];

    public MapRegion(int regionX, int regionZ) {
        super(regionX, regionZ);
    }

    public int color(int blockX, int blockZ) {
        return colors[index(blockX, blockZ)];
    }

    /** The colour from the block textures; the map colour for areas recorded before those were kept. */
    public int textureColor(int blockX, int blockZ) {
        int i = index(blockX, blockZ);
        return textureColors[i] != 0 ? textureColors[i] : colors[i];
    }

    public int height(int blockX, int blockZ) {
        return heights[index(blockX, blockZ)];
    }

    public void set(int blockX, int blockZ, int color, int textureColor, int height) {
        int i = index(blockX, blockZ);
        short stored = (short) Math.clamp(height, Short.MIN_VALUE, Short.MAX_VALUE);
        if (colors[i] == color && textureColors[i] == textureColor && heights[i] == stored) {
            return;
        }
        colors[i] = color;
        textureColors[i] = textureColor;
        heights[i] = stored;
        dirty = true;
        revision++;
    }

    @Override
    MapRegion copy() {
        MapRegion copy = new MapRegion(regionX, regionZ);
        copy.copyFrom(this);
        return copy;
    }

    @Override
    void copyFrom(MapData other) {
        MapRegion source = (MapRegion) other;
        System.arraycopy(source.colors, 0, colors, 0, colors.length);
        System.arraycopy(source.textureColors, 0, textureColors, 0, textureColors.length);
        System.arraycopy(source.heights, 0, heights, 0, heights.length);
    }

    @Override
    protected int magic() {
        return MAGIC;
    }

    @Override
    protected int version() {
        return VERSION;
    }

    @Override
    protected void writeBody(DataOutputStream out) throws IOException {
        writeInts(out, colors);
        writeShorts(out, heights);
        writeInts(out, textureColors);
    }

    @Override
    protected void readBody(DataInputStream in, int fileVersion) throws IOException {
        readInts(in, colors);
        readShorts(in, heights);
        if (fileVersion >= 2) {
            readInts(in, textureColors);
        }
    }
}
