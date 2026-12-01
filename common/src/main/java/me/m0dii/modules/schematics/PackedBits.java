package me.m0dii.modules.schematics;

/**
 * Fixed width numbers packed back to back into longs, an entry continuing into the next long where needed. This is
 * how the litematic format stores block states.
 */
final class PackedBits {
    private PackedBits() {
    }

    /** Bits per entry for a palette of the given size; the format uses at least two. */
    static int bitsFor(int paletteSize) {
        return Math.max(2, Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(0, paletteSize - 1)));
    }

    static int length(long entries, int bits) {
        return Math.toIntExact((entries * bits + Long.SIZE - 1) / Long.SIZE);
    }

    static int get(long[] data, long index, int bits) {
        long start = index * bits;
        int word = (int) (start / Long.SIZE);
        int offset = (int) (start % Long.SIZE);
        long value = data[word] >>> offset;
        if (offset + bits > Long.SIZE) {
            value |= data[word + 1] << (Long.SIZE - offset);
        }
        return (int) (value & ((1L << bits) - 1));
    }

    /** Writes into an array that is still zero at this entry. */
    static void put(long[] data, long index, int bits, int value) {
        long start = index * bits;
        int word = (int) (start / Long.SIZE);
        int offset = (int) (start % Long.SIZE);
        data[word] |= (long) value << offset;
        if (offset + bits > Long.SIZE) {
            data[word + 1] |= (long) value >>> (Long.SIZE - offset);
        }
    }
}
