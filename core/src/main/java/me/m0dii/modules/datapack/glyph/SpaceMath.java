package me.m0dii.modules.datapack.glyph;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The negative-space trick: a {@code space} font provider gives characters an advance, negative ones move the next
 * character left. With one character for each power of two (both ways) any shift can be built from a few of them.
 */
public final class SpaceMath {
    /** First character of the standard set; the area is also used by many packs, so the font can change it. */
    public static final int NEGATIVE_BASE = 0xF800;
    public static final int POSITIVE_BASE = 0xF810;
    private static final int POWERS = 11;

    private SpaceMath() {
    }

    /** Character to advance: F800+i is minus 2^i pixels, F810+i is plus 2^i. */
    public static Map<Integer, Integer> standard() {
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < POWERS; i++) {
            map.put(NEGATIVE_BASE + i, -(1 << i));
        }
        for (int i = 0; i < POWERS; i++) {
            map.put(POSITIVE_BASE + i, 1 << i);
        }
        return map;
    }

    /** The characters that together move the cursor by {@code pixels} (negative = left), written as text. */
    public static String shift(int pixels) {
        StringBuilder out = new StringBuilder();
        int base = pixels < 0 ? NEGATIVE_BASE : POSITIVE_BASE;
        int left = Math.abs(pixels);
        for (int i = POWERS - 1; i >= 0; i--) {
            while (left >= (1 << i)) {
                out.appendCodePoint(base + i);
                left -= 1 << i;
            }
        }
        return out.toString();
    }

    /** The sum of the advances of the characters in {@code text}, using the standard set. */
    public static int total(String text) {
        Map<Integer, Integer> map = standard();
        return text.codePoints().map(c -> map.getOrDefault(c, 0)).sum();
    }
}
