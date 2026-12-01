package me.m0dii.gui.theme;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;

/**
 * Small pixel icons for navigation, drawn straight from bitmaps so that they stay crisp at every GUI scale and need no
 * font support. Each bitmap is at most {@value #SIZE} x {@value #SIZE}; {@code #} is a lit pixel.
 */
public final class NavIcons {
    public static final int SIZE = 9;

    private static final Map<String, String[]> ICONS = Map.ofEntries(
            // A frame with a selected element: arranging the HUD.
            Map.entry("canvas", new String[]{
                    "#########",
                    "#.......#",
                    "#.#####.#",
                    "#.#...#.#",
                    "#.#...#.#",
                    "#.#####.#",
                    "#.......#",
                    "#########"}),
            Map.entry("keyboard", new String[]{
                    "#########",
                    "#.#.#.#.#",
                    "#########",
                    "#.#.#.#.#",
                    "#.#####.#",
                    "#########"}),
            Map.entry("bolt", new String[]{
                    "......##.",
                    ".....##..",
                    "....##...",
                    "...#####.",
                    ".....##..",
                    "....##...",
                    "...##....",
                    "..##....."}),
            Map.entry("gear", new String[]{
                    "...###...",
                    ".#.###.#.",
                    "..#####..",
                    "###...###",
                    "###...###",
                    "###...###",
                    "..#####..",
                    ".#.###.#.",
                    "...###..."}),
            Map.entry("prompt", new String[]{
                    "##.......",
                    ".##......",
                    "..##.....",
                    ".##......",
                    "##.......",
                    ".........",
                    "....#####",
                    "....#####"}),
            // A block, seen from a corner.
            Map.entry("cube", new String[]{
                    "...###...",
                    ".##...##.",
                    "#..#.#..#",
                    "#...#...#",
                    "#...#...#",
                    ".##.#.##.",
                    "...###..."}),
            Map.entry("braces", new String[]{
                    "..##.##..",
                    ".#.....#.",
                    ".#.....#.",
                    "##.....##",
                    ".#.....#.",
                    ".#.....#.",
                    "..##.##.."}),
            Map.entry("radar", new String[]{
                    "..#####..",
                    ".#.....#.",
                    "#..###..#",
                    "#.#...#.#",
                    "#.#.#.#.#",
                    "#.#...#.#",
                    "#..###..#",
                    ".#.....#.",
                    "..#####.."}),
            Map.entry("slash", new String[]{
                    "#########",
                    "#.....#.#",
                    "#....#..#",
                    "#...#...#",
                    "#..#....#",
                    "#.#.....#",
                    "#########"}),
            Map.entry("chat", new String[]{
                    "#########",
                    "#.......#",
                    "#.#####.#",
                    "#.......#",
                    "#.###...#",
                    "#########",
                    "..###....",
                    "...#....."}),
            Map.entry("sliders", new String[]{
                    "#########",
                    "...##....",
                    "...##....",
                    "#########",
                    "......##.",
                    "......##.",
                    "#########"}));

    private NavIcons() {
    }

    public static boolean has(String id) {
        return ICONS.containsKey(id);
    }

    /** Draws the icon centred in a {@link #SIZE} square whose top left corner is {@code x, y}. */
    public static void draw(GuiGraphicsExtractor g, String id, int x, int y, int color) {
        String[] rows = ICONS.get(id);
        if (rows == null) {
            return;
        }
        int top = y + (SIZE - rows.length) / 2;
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int left = x + (SIZE - line.length()) / 2;
            int start = -1;
            for (int col = 0; col <= line.length(); col++) {
                boolean lit = col < line.length() && line.charAt(col) == '#';
                if (lit && start < 0) {
                    start = col;
                } else if (!lit && start >= 0) {
                    g.fill(left + start, top + row, left + col, top + row + 1, color);
                    start = -1;
                }
            }
        }
    }
}
