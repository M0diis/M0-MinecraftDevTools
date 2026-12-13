package me.m0dii.modules.datapack.nbt;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Reads and writes the binary NBT format that structure files, level data and many other files use. */
public final class NbtIo {
    private static final int MAX_DEPTH = 512;
    private static final int MAX_ARRAY = 64 * 1024 * 1024;

    /** A whole file: its root tag with the name the file gave it, and whether it was gzip-compressed. */
    public record File(String name, Tag root, boolean gzip) {
    }

    private NbtIo() {
    }

    public static File read(byte[] bytes) throws IOException {
        boolean gzip = bytes.length > 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
        try (DataInputStream in = new DataInputStream(gzip ? new GZIPInputStream(new ByteArrayInputStream(bytes))
                : new ByteArrayInputStream(bytes))) {
            int id = in.readUnsignedByte();
            Tag.Type type = Tag.Type.of(id);
            if (type == null || type == Tag.Type.END) {
                throw new IOException("Not an NBT file (first byte " + id + ").");
            }
            String name = in.readUTF();
            return new File(name, payload(in, type, 0), gzip);
        } catch (java.io.EOFException e) {
            throw new IOException("The file ends in the middle of a tag.", e);
        }
    }

    public static byte[] write(File file) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(file.gzip() ? new GZIPOutputStream(bytes) : bytes)) {
            out.writeByte(file.root().type.ordinal());
            out.writeUTF(file.name());
            payload(out, file.root());
        }
        return bytes.toByteArray();
    }

    private static Tag payload(DataInputStream in, Tag.Type type, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("Nested too deeply.");
        }
        switch (type) {
            case BYTE:
                return Tag.ofByte(in.readByte());
            case SHORT:
                return Tag.ofShort(in.readShort());
            case INT:
                return Tag.ofInt(in.readInt());
            case LONG:
                return Tag.ofLong(in.readLong());
            case FLOAT:
                return Tag.ofFloat(in.readFloat());
            case DOUBLE:
                return Tag.ofDouble(in.readDouble());
            case STRING:
                return Tag.ofString(in.readUTF());
            case BYTE_ARRAY: {
                byte[] values = new byte[length(in)];
                in.readFully(values);
                return Tag.ofBytes(values);
            }
            case INT_ARRAY: {
                int[] values = new int[length(in)];
                for (int i = 0; i < values.length; i++) {
                    values[i] = in.readInt();
                }
                return Tag.ofInts(values);
            }
            case LONG_ARRAY: {
                long[] values = new long[length(in)];
                for (int i = 0; i < values.length; i++) {
                    values[i] = in.readLong();
                }
                return Tag.ofLongs(values);
            }
            case LIST: {
                Tag.Type element = Tag.Type.of(in.readUnsignedByte());
                int count = length(in);
                if (element == null) {
                    throw new IOException("A list has an unknown element type.");
                }
                Tag list = Tag.list(element);
                ArrayList<Tag> items = new ArrayList<>(Math.min(count, 1024));
                for (int i = 0; i < count; i++) {
                    if (element == Tag.Type.END) {
                        throw new IOException("A list of END has items.");
                    }
                    items.add(payload(in, element, depth + 1));
                }
                list.value = items;
                return list;
            }
            case COMPOUND: {
                Tag compound = Tag.compound();
                while (true) {
                    Tag.Type child = Tag.Type.of(in.readUnsignedByte());
                    if (child == null) {
                        throw new IOException("A compound has an unknown tag type.");
                    }
                    if (child == Tag.Type.END) {
                        return compound;
                    }
                    compound.map().put(in.readUTF(), payload(in, child, depth + 1));
                }
            }
            default:
                throw new IOException("Unexpected " + type);
        }
    }

    private static int length(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_ARRAY) {
            throw new IOException("Bad length " + length);
        }
        return length;
    }

    private static void payload(DataOutputStream out, Tag tag) throws IOException {
        switch (tag.type) {
            case BYTE -> out.writeByte((Byte) tag.value);
            case SHORT -> out.writeShort((Short) tag.value);
            case INT -> out.writeInt((Integer) tag.value);
            case LONG -> out.writeLong((Long) tag.value);
            case FLOAT -> out.writeFloat((Float) tag.value);
            case DOUBLE -> out.writeDouble((Double) tag.value);
            case STRING -> out.writeUTF((String) tag.value);
            case BYTE_ARRAY -> {
                out.writeInt(((byte[]) tag.value).length);
                out.write((byte[]) tag.value);
            }
            case INT_ARRAY -> {
                out.writeInt(((int[]) tag.value).length);
                for (int v : (int[]) tag.value) {
                    out.writeInt(v);
                }
            }
            case LONG_ARRAY -> {
                out.writeInt(((long[]) tag.value).length);
                for (long v : (long[]) tag.value) {
                    out.writeLong(v);
                }
            }
            case LIST -> {
                Tag.Type element = tag.items().isEmpty() ? tag.listType : tag.items().getFirst().type;
                out.writeByte(tag.items().isEmpty() && element == Tag.Type.END ? 0 : element.ordinal());
                out.writeInt(tag.items().size());
                for (Tag item : tag.items()) {
                    payload(out, item);
                }
            }
            case COMPOUND -> {
                for (var entry : tag.map().entrySet()) {
                    out.writeByte(entry.getValue().type.ordinal());
                    out.writeUTF(entry.getKey());
                    payload(out, entry.getValue());
                }
                out.writeByte(0);
            }
            case END -> throw new IOException("Cannot write END");
        }
    }
}
