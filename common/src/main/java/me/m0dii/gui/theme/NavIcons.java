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
            Map.entry("category:All", new String[]{
                    "###.###..",
                    "###.###..",
                    "###.###..",
                    ".........",
                    "###.###..",
                    "###.###..",
                    "###.###.."}),
            Map.entry("category:Enabled", new String[]{
                    "........#",
                    ".......##",
                    "......##.",
                    "#....##..",
                    "##..##...",
                    ".####....",
                    "..##....."}),
            Map.entry("category:Favourites", new String[]{
                    "....#....",
                    "....#....",
                    "...###...",
                    "#########",
                    ".#######.",
                    "..#####..",
                    ".###.###.",
                    ".##...##."}),
            Map.entry("category:Building", new String[]{
                    "#########",
                    "#...#...#",
                    "#########",
                    "..#...#..",
                    "#########",
                    "#...#...#",
                    "#########"}),
            Map.entry("category:World Overlays", new String[]{
                    "...###...",
                    ".##.#.##.",
                    ".#..#..#.",
                    "#########",
                    ".#..#..#.",
                    ".##.#.##.",
                    "...###..."}),
            Map.entry("category:Vision", new String[]{
                    "...###...",
                    ".##...##.",
                    "#..###..#",
                    "#..###..#",
                    ".##...##.",
                    "...###..."}),
            Map.entry("category:Navigation", new String[]{
                    "........#",
                    ".....####",
                    "..######.",
                    "#######..",
                    "...###...",
                    "...##....",
                    "...#....."}),
            Map.entry("category:Inventory & Items", new String[]{
                    "..#####..",
                    "..#...#..",
                    "#########",
                    "#.......#",
                    "#..###..#",
                    "#.......#",
                    "#########"}),
            Map.entry("category:Movement", new String[]{
                    "#...#....",
                    ".#...#...",
                    "..#...#..",
                    "...#...#.",
                    "..#...#..",
                    ".#...#...",
                    "#...#...."}),
            Map.entry("category:Gameplay", new String[]{
                    "......###",
                    ".....####",
                    "....###..",
                    "#..###...",
                    ".####....",
                    "..##.....",
                    ".##.#....",
                    "##......."}),
            Map.entry("category:Technical", new String[]{
                    "..#.#.#..",
                    ".#######.",
                    "##.....##",
                    ".#.###.#.",
                    "##.....##",
                    ".#######.",
                    "..#.#.#.."}),
            Map.entry("category:HUD", new String[]{
                    "#########",
                    "#.......#",
                    "#.##....#",
                    "#.......#",
                    "#....##.#",
                    "#########",
                    "...###..."}),
            Map.entry("category:Chat & UI", new String[]{
                    "#########",
                    "#.......#",
                    "#.#.#.#.#",
                    "#.......#",
                    "#########",
                    "..##.....",
                    "..#......"}),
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
            Map.entry("pin", new String[]{
                    "...###...",
                    "..#####..",
                    "..##.##..",
                    "..#####..",
                    "...###...",
                    "....#....",
                    "....#....",
                    "....#...."}),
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
            Map.entry("eye", new String[]{
                    ".........",
                    "..#####..",
                    ".#.....#.",
                    "#..###..#",
                    "#.#####.#",
                    "#..###..#",
                    ".#.....#.",
                    "..#####..",
                    "........."}),
            Map.entry("book", new String[]{
                    ".........",
                    ".###.###.",
                    "#...#...#",
                    "#.#.#.#.#",
                    "#...#...#",
                    "#.#.#.#.#",
                    "#...#...#",
                    ".#######.",
                    "........."}),
            Map.entry("gauge", new String[]{
                    ".........",
                    "......#..",
                    "......#..",
                    "..#...#..",
                    "..#.#.#..",
                    "..#.#.#..",
                    "#.#.#.#..",
                    "#########",
                    "........."}),
            Map.entry("packets", new String[]{
                    "....#....",
                    "...###...",
                    "..#.#.#..",
                    "....#....",
                    "....#....",
                    "....#.#..",
                    "..#.#.#..",
                    "...###...",
                    "....#...."}),
            Map.entry("route", new String[]{
                    "##.......",
                    "##.......",
                    "..#......",
                    "..######.",
                    "......#..",
                    ".....#...",
                    "....#.##.",
                    "....#.##.",
                    "........."}),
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
            Map.entry("save", new String[]{
                    "#########",
                    "#.#####.#",
                    "#.#...#.#",
                    "#.#####.#",
                    "#.......#",
                    "#.#####.#",
                    "#.#...#.#",
                    "#.#...#.#",
                    "#########"}),
            // An arrow leaving a frame: close the editor.
            Map.entry("exit", new String[]{
                    "###......",
                    "#........",
                    "#....#...",
                    "#....##..",
                    "#.######.",
                    "#....##..",
                    "#....#...",
                    "#........",
                    "###......"}),
            Map.entry("check", new String[]{
                    "......##.",
                    ".....##..",
                    "#...##...",
                    "##.##....",
                    ".###.....",
                    "..#......"}),
            Map.entry("chevron_left", new String[]{
                    "...##",
                    "..##.",
                    ".##..",
                    "##...",
                    ".##..",
                    "..##.",
                    "...##"}),
            Map.entry("chevron_right", new String[]{
                    "##...",
                    ".##..",
                    "..##.",
                    "...##",
                    "..##.",
                    ".##..",
                    "##..."}),
            Map.entry("plus", new String[]{
                    "...##...",
                    "...##...",
                    "...##...",
                    "########",
                    "########",
                    "...##...",
                    "...##...",
                    "...##..."}),
            Map.entry("menu", new String[]{
                    "#########",
                    ".........",
                    "#########",
                    ".........",
                    "#########"}),
            Map.entry("minus", new String[]{
                    "#######"}),
            Map.entry("trash", new String[]{
                    "...###...",
                    "#########",
                    ".#.....#.",
                    ".#.#.#.#.",
                    ".#.#.#.#.",
                    ".#.#.#.#.",
                    ".#.....#.",
                    ".#######."}),
            Map.entry("pencil", new String[]{
                    "......##.",
                    ".....###.",
                    "....###..",
                    "...###...",
                    "..###....",
                    ".###.....",
                    "###......",
                    "##......."}),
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
    private static final Map<String, int[]> BOUNDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Lit-pixel bounds of an icon as {minCol, minRow, width, height}; bitmaps are not all the same size or padded alike. */
    private static int[] bounds(String id, String[] rows) {
        return BOUNDS.computeIfAbsent(id, k -> {
            int minCol = Integer.MAX_VALUE;
            int maxCol = -1;
            int minRow = Integer.MAX_VALUE;
            int maxRow = -1;
            for (int row = 0; row < rows.length; row++) {
                for (int col = 0; col < rows[row].length(); col++) {
                    if (rows[row].charAt(col) == '#') {
                        minCol = Math.min(minCol, col);
                        maxCol = Math.max(maxCol, col);
                        minRow = Math.min(minRow, row);
                        maxRow = Math.max(maxRow, row);
                    }
                }
            }
            if (maxCol < 0) {
                return new int[]{0, 0, SIZE, SIZE};
            }
            return new int[]{minCol, minRow, maxCol - minCol + 1, maxRow - minRow + 1};
        });
    }

    /** Draws the icon with its visible pixels centered in the {@link #SIZE} square at {@code x, y}. */
    public static void draw(GuiGraphicsExtractor g, String id, int x, int y, int color) {
        drawCentered(g, id, x, y, SIZE, SIZE, color);
    }

    /** Draws the icon with its visible pixels centered in the {@code w} x {@code h} box at {@code x, y}. */
    public static void drawCentered(GuiGraphicsExtractor g, String id, int x, int y, int w, int h, int color) {
        String[] rows = ICONS.get(id);
        if (rows == null) {
            return;
        }
        int[] b = bounds(id, rows);
        int originX = x + (w - b[2]) / 2 - b[0];
        int originY = y + (h - b[3]) / 2 - b[1];
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int start = -1;
            for (int col = 0; col <= line.length(); col++) {
                boolean lit = col < line.length() && line.charAt(col) == '#';
                if (lit && start < 0) {
                    start = col;
                } else if (!lit && start >= 0) {
                    g.fill(originX + start, originY + row, originX + col, originY + row + 1, color);
                    start = -1;
                }
            }
        }
    }
}
