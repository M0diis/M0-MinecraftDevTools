package me.m0dii.modules.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which blocks make up each column of a 256×256 block square, for the textured view. Block states are stored by
 * name in a palette, so the file stays valid across game and mod versions.
 *
 * <p>A column has a ground block, optionally water above it, and optionally something on top that does not cover
 * the whole block (a fence, a flower, glass).
 */
public final class MapDetail extends MapData {
    private static final int MAGIC = 0x4D305458; // "M0TX"
    private static final int VERSION = 1;
    private static final int CHUNKS = SIZE >> 4;
    private static final int MAX_PALETTE = 0xFFFF;
    /** White: multiplying with it changes nothing. */
    public static final int NO_TINT = 0xFFFFFF;

    /**
     * One column. {@code tint} colours the ground, or the water when there is any ({@code waterDepth > 0}).
     * Empty names mean "nothing there".
     */
    public record Column(String ground, int tint, String top, int topTint, int waterDepth) {
        public static final Column EMPTY = new Column("", NO_TINT, "", NO_TINT, 0);
    }

    private final List<String> palette = new ArrayList<>(List.of(""));
    private final Map<String, Integer> indices = new HashMap<>(Map.of("", 0));
    private final short[] ground = new short[SIZE * SIZE];
    private final short[] tint = new short[SIZE * SIZE];
    private final short[] top = new short[SIZE * SIZE];
    private final short[] topTint = new short[SIZE * SIZE];
    private final byte[] depth = new byte[SIZE * SIZE];
    private final int[] chunkRevisions = new int[CHUNKS * CHUNKS];

    public MapDetail(int regionX, int regionZ) {
        super(regionX, regionZ);
    }

    /** Tints are kept in 16 bits (5-6-5). */
    static short packTint(int rgb) {
        return (short) (((rgb >> 8) & 0xF800) | ((rgb >> 5) & 0x07E0) | ((rgb >> 3) & 0x001F));
    }

    static int unpackTint(short packed) {
        int r = (packed >> 11) & 0x1F;
        int g = (packed >> 5) & 0x3F;
        int b = packed & 0x1F;
        return ((r << 3 | r >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (b << 3 | b >> 2);
    }

    private short paletteIndex(String name) {
        Integer index = indices.get(name);
        if (index == null) {
            if (palette.size() >= MAX_PALETTE) {
                return 0;
            }
            index = palette.size();
            palette.add(name);
            indices.put(name, index);
        }
        return index.shortValue();
    }

    private String name(short index) {
        int i = index & 0xFFFF;
        return i < palette.size() ? palette.get(i) : "";
    }

    public Column column(int blockX, int blockZ) {
        int i = index(blockX, blockZ);
        if (ground[i] == 0 && top[i] == 0 && depth[i] == 0) {
            return Column.EMPTY;
        }
        return new Column(name(ground[i]), unpackTint(tint[i]), name(top[i]), unpackTint(topTint[i]), depth[i] & 0xFF);
    }

    public void set(int blockX, int blockZ, Column column) {
        int i = index(blockX, blockZ);
        short newGround = paletteIndex(column.ground());
        short newTint = packTint(column.tint());
        short newTop = paletteIndex(column.top());
        short newTopTint = packTint(column.topTint());
        byte newDepth = (byte) Math.clamp(column.waterDepth(), 0, 255);
        if (ground[i] == newGround && tint[i] == newTint && top[i] == newTop && topTint[i] == newTopTint
                && depth[i] == newDepth) {
            return;
        }
        ground[i] = newGround;
        tint[i] = newTint;
        top[i] = newTop;
        topTint[i] = newTopTint;
        depth[i] = newDepth;
        chunkRevisions[chunkIndex(blockX, blockZ)]++;
        dirty = true;
        revision++;
    }

    private static int chunkIndex(int blockX, int blockZ) {
        return ((blockZ & MASK) >> 4) * CHUNKS + ((blockX & MASK) >> 4);
    }

    /** Changes whenever a column of the square of {@code blocks} (a multiple of 16) at this block changes. */
    public int revision(int blockX, int blockZ, int blocks) {
        int sum = 0;
        for (int z = 0; z < blocks; z += 16) {
            for (int x = 0; x < blocks; x += 16) {
                sum += chunkRevisions[chunkIndex(blockX + x, blockZ + z)];
            }
        }
        // Loading the file changes everything at once.
        return sum + (isReady() ? 1 : 0);
    }

    @Override
    MapDetail copy() {
        MapDetail copy = new MapDetail(regionX, regionZ);
        copy.copyFrom(this);
        return copy;
    }

    @Override
    void copyFrom(MapData other) {
        MapDetail source = (MapDetail) other;
        palette.clear();
        palette.addAll(source.palette);
        indices.clear();
        for (int i = 0; i < palette.size(); i++) {
            indices.put(palette.get(i), i);
        }
        System.arraycopy(source.ground, 0, ground, 0, ground.length);
        System.arraycopy(source.tint, 0, tint, 0, tint.length);
        System.arraycopy(source.top, 0, top, 0, top.length);
        System.arraycopy(source.topTint, 0, topTint, 0, topTint.length);
        System.arraycopy(source.depth, 0, depth, 0, depth.length);
        Arrays.fill(chunkRevisions, 0);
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
        out.writeInt(palette.size());
        for (String name : palette) {
            out.writeUTF(name);
        }
        writeShorts(out, ground);
        writeShorts(out, tint);
        writeShorts(out, top);
        writeShorts(out, topTint);
        out.write(depth);
    }

    @Override
    protected void readBody(DataInputStream in, int fileVersion) throws IOException {
        int size = in.readInt();
        if (size < 1 || size > MAX_PALETTE) {
            throw new IOException("Bad palette size " + size);
        }
        palette.clear();
        indices.clear();
        for (int i = 0; i < size; i++) {
            String name = in.readUTF();
            palette.add(name);
            indices.put(name, i);
        }
        readShorts(in, ground);
        readShorts(in, tint);
        readShorts(in, top);
        readShorts(in, topTint);
        readBytes(in, depth);
    }
}
