package me.m0dii.modules.datapack.glyph;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Draws text with a game font the way the game does: glyph pictures from the font's bitmaps, spaces, a dark drop
 * shadow, colour, bold and italic. Fonts with pictures (your own glyphs) work the same as the default font.
 */
public final class McFont {
    private final GlyphRenderer glyphs;
    private final Map<Integer, Double> spaces;
    private final Map<Long, BufferedImage> tinted = new java.util.concurrent.ConcurrentHashMap<>();

    /** @param resolved a font whose {@code reference} providers were already resolved, see {@link GlyphFont#resolve} */
    public McFont(GlyphFont resolved, Function<String, BufferedImage> textures) {
        this.glyphs = new GlyphRenderer(resolved, textures);
        this.spaces = resolved.advances();
    }

    /** The width of a run of text in game pixels. */
    public double width(String text, boolean bold) {
        double width = 0;
        for (int c : text.codePoints().toArray()) {
            width += advance(c) + (bold && advance(c) > 0 ? 1 : 0);
        }
        return width;
    }

    private double advance(int c) {
        GlyphRenderer.Cell cell = glyphs.cell(c);
        if (cell != null) {
            return cell.advance();
        }
        return spaces.getOrDefault(c, 0.0);
    }

    public boolean has(int codePoint) {
        return glyphs.cell(codePoint) != null || spaces.containsKey(codePoint);
    }

    /**
     * @param x     left edge in screen pixels; @param y top of the line (a line is 9 game pixels tall)
     * @param scale screen pixels per game pixel
     * @return the x after the text
     */
    public double draw(Graphics2D g, String text, double x, int y, int rgb, boolean shadow, int scale, boolean bold, boolean italic) {
        if (shadow) {
            drawRun(g, text, x + scale, y + scale, (rgb & 0xFCFCFC) >> 2, scale, bold, italic);
        }
        return drawRun(g, text, x, y, rgb, scale, bold, italic);
    }

    private double drawRun(Graphics2D g, String text, double x, int y, int rgb, int scale, boolean bold, boolean italic) {
        for (int c : text.codePoints().toArray()) {
            GlyphRenderer.Cell cell = glyphs.cell(c);
            if (cell == null) {
                x += spaces.getOrDefault(c, 0.0) * scale;
                continue;
            }
            BufferedImage image = tint(c, cell, rgb);
            double factor = cell.height() / (double) cell.h();
            int w = (int) Math.round(cell.w() * factor * scale);
            int h = cell.height() * scale;
            int top = y + (7 - cell.ascent()) * scale;
            java.awt.geom.AffineTransform saved = g.getTransform();
            if (italic) {
                // The game leans glyphs by a quarter of their height.
                g.shear(-0.25, 0);
                g.translate(0.25 * (top + h), 0);
            }
            g.drawImage(image, (int) Math.round(x), top, w, h, null);
            if (bold) {
                g.drawImage(image, (int) Math.round(x) + scale, top, w, h, null);
            }
            g.setTransform(saved);
            x += (cell.advance() + (bold ? 1 : 0)) * scale;
        }
        return x;
    }

    private BufferedImage tint(int c, GlyphRenderer.Cell cell, int rgb) {
        long key = ((long) c << 24) | rgb;
        return tinted.computeIfAbsent(key, k -> {
            BufferedImage out = new BufferedImage(cell.w(), cell.h(), BufferedImage.TYPE_INT_ARGB);
            int r = (rgb >> 16) & 0xFF;
            int gr = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            for (int yy = 0; yy < cell.h(); yy++) {
                for (int xx = 0; xx < cell.w(); xx++) {
                    int argb = cell.image().getRGB(cell.x() + xx, cell.y() + yy);
                    int a = argb >>> 24;
                    if (a == 0) {
                        continue;
                    }
                    int pr = ((argb >> 16) & 0xFF) * r / 255;
                    int pg = ((argb >> 8) & 0xFF) * gr / 255;
                    int pb = (argb & 0xFF) * b / 255;
                    out.setRGB(xx, yy, a << 24 | pr << 16 | pg << 8 | pb);
                }
            }
            return out;
        });
    }

    /** The runs of a component, drawn in a row. */
    public double drawRuns(Graphics2D g, List<McText.Run> runs, double x, int y, boolean shadow, int scale,
                           Function<String, McFont> fonts) {
        for (McText.Run run : runs) {
            McFont font = run.font() == null ? this : fonts.apply(run.font());
            font = font == null ? this : font;
            x = font.draw(g, run.text(), x, y, run.color(), shadow, scale, run.bold(), run.italic());
            if (run.underlined() || run.strikethrough()) {
                double start = x - font.width(run.text(), run.bold()) * scale;
                g.setColor(new java.awt.Color(run.color()));
                if (run.underlined()) {
                    g.fillRect((int) start, y + 8 * scale, (int) (x - start), scale);
                }
                if (run.strikethrough()) {
                    g.fillRect((int) start, y + 4 * scale, (int) (x - start), scale);
                }
            }
        }
        return x;
    }

    public double widthRuns(List<McText.Run> runs, Function<String, McFont> fonts) {
        double width = 0;
        for (McText.Run run : runs) {
            McFont font = run.font() == null ? this : fonts.apply(run.font());
            font = font == null ? this : font;
            width += font.width(run.text(), run.bold());
        }
        return width;
    }
}
