package me.m0dii.modules.map;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * One kind of map data of a 256×256 block square, stored as its own file. Written and read on the client thread
 * only; the disk thread works on copies.
 */
abstract class MapData {
    static final int SHIFT = 8;
    static final int SIZE = 1 << SHIFT;
    static final int MASK = SIZE - 1;

    public final int regionX;
    public final int regionZ;

    /** Raised on every change, so textures know when to upload again. */
    protected int revision;
    protected boolean dirty;
    private boolean ready;

    MapData(int regionX, int regionZ) {
        this.regionX = regionX;
        this.regionZ = regionZ;
    }

    static int index(int blockX, int blockZ) {
        return ((blockZ & MASK) << SHIFT) | (blockX & MASK);
    }

    public int revision() {
        return revision;
    }

    public boolean isDirty() {
        return dirty;
    }

    void markSaved() {
        dirty = false;
    }

    /** False while the file is still being read; nothing may be written before that. */
    public boolean isReady() {
        return ready;
    }

    void markReady() {
        ready = true;
        revision++;
    }

    /** An independent copy of the contents, for writing on another thread. */
    abstract MapData copy();

    /** Takes over the contents read from disk. */
    abstract void copyFrom(MapData other);

    protected abstract int magic();

    protected abstract int version();

    protected abstract void writeBody(DataOutputStream out) throws IOException;

    protected abstract void readBody(DataInputStream in, int fileVersion) throws IOException;

    final void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(temp))))) {
            out.writeInt(magic());
            out.writeInt(version());
            writeBody(out);
        }
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    final void read(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            int fileMagic = in.readInt();
            int fileVersion = in.readInt();
            if (fileMagic != magic() || fileVersion < 1 || fileVersion > version()) {
                throw new IOException("Not a map data file: " + file);
            }
            readBody(in, fileVersion);
        }
    }

    private static byte[] readExactly(DataInputStream in, int length) throws IOException {
        byte[] bytes = in.readNBytes(length);
        if (bytes.length != length) {
            throw new EOFException("Truncated map data file");
        }
        return bytes;
    }

    static void writeInts(DataOutputStream out, int[] values) throws IOException {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(values.length * Integer.BYTES);
        buffer.asIntBuffer().put(values);
        out.write(buffer.array());
    }

    static void writeShorts(DataOutputStream out, short[] values) throws IOException {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(values.length * Short.BYTES);
        buffer.asShortBuffer().put(values);
        out.write(buffer.array());
    }

    static void readInts(DataInputStream in, int[] target) throws IOException {
        java.nio.ByteBuffer.wrap(readExactly(in, target.length * Integer.BYTES)).asIntBuffer().get(target);
    }

    static void readShorts(DataInputStream in, short[] target) throws IOException {
        java.nio.ByteBuffer.wrap(readExactly(in, target.length * Short.BYTES)).asShortBuffer().get(target);
    }

    static void readBytes(DataInputStream in, byte[] target) throws IOException {
        System.arraycopy(readExactly(in, target.length), 0, target, 0, target.length);
    }
}
