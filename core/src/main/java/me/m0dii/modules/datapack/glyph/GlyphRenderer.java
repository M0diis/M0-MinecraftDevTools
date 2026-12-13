package me.m0dii.modules.datapack.glyph;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Draws text the way the game would with a font file: custom pictures, spaces, and plain letters for the rest. */
public final class GlyphRenderer {
    /** Where one character comes from. */
    public record Cell(BufferedImage image, int x, int y, int w, int h, int height, int ascent, double advance) {
    }

    private final GlyphFont font;
    private final Map<Integer, Cell> cells = new HashMap<>();
    private final Map<Integer, Double> spaces;

    /** @param textures gives the picture for a texture id such as {@code my:font/icons} (no extension), or null */
    public GlyphRenderer(GlyphFont font, Function<String, BufferedImage> textures) {
        this.font = font;
        this.spaces = font.advances();
        for (GlyphFont.Bitmap bitmap : font.bitmaps()) {
            String id = bitmap.file().endsWith(".png") ? bitmap.file().substring(0, bitmap.file().length() - 4) : bitmap.file();
            BufferedImage image = textures.apply(id);
            if (image == null || bitmap.rows() == 0 || bitmap.columns() == 0) {
                continue;
            }
            int cw = image.getWidth() / bitmap.columns();
            int ch = image.getHeight() / bitmap.rows();
            for (int row = 0; row < bitmap.rows(); row++) {
                int[] points = bitmap.chars().get(row).codePoints().toArray();
                for (int col = 0; col < points.length; col++) {
                    if (points[col] == 0) {
                        continue;
                    }
                    int trimmed = trimmedWidth(image, col * cw, row * ch, cw, ch);
                    if (trimmed == 0) {
                        // A blank square is not a glyph; a space provider (or nothing) gives that character its width.
                        continue;
                    }
                    double scale = bitmap.height() / (double) ch;
                    cells.putIfAbsent(points[col], new Cell(image, col * cw, row * ch, cw, ch, bitmap.height(), bitmap.ascent(),
                            trimmed * scale + 1));
                }
            }
        }
    }

    /** The cell for a character, or null when no bitmap defines it. */
    public Cell cell(int codePoint) {
        return cells.get(codePoint);
    }

    /** Width in pixels up to the last column that has anything drawn in it, like the game measures it. */
    private static int trimmedWidth(BufferedImage image, int x, int y, int w, int h) {
        for (int col = w - 1; col >= 0; col--) {
            for (int row = 0; row < h; row++) {
                if ((image.getRGB(x + col, y + row) >>> 24) != 0) {
                    return col + 1;
                }
            }
        }
        return 0;
    }

    /** @param scale how many screen pixels one game pixel becomes */
    public BufferedImage render(String text, int scale) {
        int[] points = text.codePoints().toArray();
        double width = 0;
        // Plain letters are drawn 8 pixels tall above the baseline, so leave room even with no pictures.
        int top = 8;
        int bottom = 8;
        for (int c : points) {
            Cell cell = cells.get(c);
            if (cell != null) {
                width += cell.advance();
                top = Math.max(top, cell.ascent());
                bottom = Math.max(bottom, cell.height() - cell.ascent());
            } else if (spaces.containsKey(c)) {
                width += spaces.get(c);
            } else {
                width += 6;
            }
        }
        int pad = 4;
        int w = (int) Math.max(16, Math.ceil(Math.abs(width) * scale)) + pad * 2 + 32 * scale;
        int h = (top + bottom + 4) * scale + pad * 2;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setColor(new Color(0x2B2E36));
        g.fillRect(0, 0, w, h);
        int baseline = pad + (top + 2) * scale;
        // A negative space can move the cursor left of where it started; leave room for that.
        double x = pad + 16 * scale;
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 8 * scale));
        for (int c : points) {
            Cell cell = cells.get(c);
            if (cell != null) {
                double factor = cell.height() / (double) cell.h();
                int dw = (int) Math.round(cell.w() * factor * scale);
                int dh = cell.height() * scale;
                g.drawImage(cell.image(), (int) Math.round(x), baseline - cell.ascent() * scale, (int) Math.round(x) + dw,
                        baseline - cell.ascent() * scale + dh, cell.x(), cell.y(), cell.x() + cell.w(), cell.y() + cell.h(), null);
                x += cell.advance() * scale;
            } else if (spaces.containsKey(c)) {
                x += spaces.get(c) * scale;
            } else {
                g.setColor(new Color(0xD4D7DE));
                g.drawString(new String(Character.toChars(c)), (int) x, baseline);
                x += 6 * scale;
            }
        }
        g.dispose();
        return out;
    }

    public GlyphFont font() {
        return font;
    }

    /** Escapes like {@code \}{@code uE000} in typed text become the characters they name. */
    public static String unescape(String typed) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < typed.length(); i++) {
            char c = typed.charAt(i);
            if (c == '\\' && i + 5 < typed.length() && typed.charAt(i + 1) == 'u') {
                try {
                    out.append((char) Integer.parseInt(typed.substring(i + 2, i + 6), 16));
                    i += 5;
                    continue;
                } catch (NumberFormatException e) {
                    // Not an escape after all.
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    public static List<Integer> sorted(java.util.Collection<Integer> codes) {
        return codes.stream().sorted().toList();
    }
}
