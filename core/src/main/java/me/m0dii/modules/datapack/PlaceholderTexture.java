package me.m0dii.modules.datapack;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;

/** Draws a 16x16 stand-in texture for a new block or item, so it shows something real until you paint your own. */
public final class PlaceholderTexture {
    private PlaceholderTexture() {
    }

    /**
     * @param name    what the texture is for; the same name always gives the same colours
     * @param item    true for a flat item with a see-through background, false for a block tile
     * @param variant {@code top}, {@code bottom}, {@code side} or empty
     */
    public static byte[] png(String name, boolean item, String variant) {
        BufferedImage image = variant.equals("sheet") ? sheet(name) : variant.equals("banner") ? banner(name)
                : variant.equals("plant") ? plant(name) : item && variant.equals("overlay") ? overlay(name)
                : item ? item(name) : block(name, variant);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Color base(String name, float saturation, float brightness) {
        int hash = name.hashCode() * 31 + 17;
        float hue = ((hash >>> 3) & 0x3FF) / 1023f;
        return Color.getHSBColor(hue, saturation, brightness);
    }

    private static BufferedImage block(String name, String variant) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        float brightness = switch (variant) {
            case "top" -> 0.85f;
            case "bottom" -> 0.45f;
            default -> 0.68f;
        };
        Color colour = base(name, 0.5f, brightness);
        Random noise = new Random(name.hashCode() + variant.hashCode());
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double shade = 1.0 + (noise.nextDouble() - 0.5) * 0.18;
                boolean edge = x == 0 || y == 0 || x == 15 || y == 15;
                if (edge) {
                    shade *= 0.8;
                }
                if (variant.equals("side") && y < 3 && !edge) {
                    shade *= 1.15;
                }
                image.setRGB(x, y, scale(colour, shade).getRGB());
            }
        }
        return image;
    }

    private static BufferedImage item(String name) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Color fill = base(name, 0.6f, 0.9f);
        Color outline = scale(fill, 0.45);
        Color light = scale(fill, 1.25);
        // A gem: a diamond shape with a bright upper-left facet.
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double d = Math.abs(x - 7.5) + Math.abs(y - 7.5);
                if (d <= 6.5) {
                    image.setRGB(x, y, (d > 5.5 ? outline : (x < 8 && y < 8 && d < 4 ? light : fill)).getRGB());
                }
            }
        }
        return image;
    }

    /** Eight simple icons in a 4 by 2 grid of 16 pixel cells, for a font of glyphs. */
    private static BufferedImage sheet(String name) {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        for (int i = 0; i < 8; i++) {
            int x = (i % 4) * 16;
            int y = (i / 4) * 16;
            Color fill = base(name + i, 0.65f, 0.95f);
            Color edge = scale(fill, 0.45);
            int[] cx = {x + 8};
            int[] cy = {y + 8};
            g.setColor(fill);
            switch (i % 4) {
                case 0 -> g.fillOval(x + 2, y + 2, 12, 12);
                case 1 -> g.fillRect(x + 2, y + 2, 12, 12);
                case 2 -> g.fillPolygon(new int[]{x + 8, x + 14, x + 8, x + 2}, new int[]{y + 2, y + 8, y + 14, y + 8}, 4);
                default -> g.fillPolygon(new int[]{x + 8, x + 14, x + 2}, new int[]{y + 2, y + 14, y + 14}, 3);
            }
            g.setColor(edge);
            switch (i % 4) {
                case 0 -> g.drawOval(x + 2, y + 2, 11, 11);
                case 1 -> g.drawRect(x + 2, y + 2, 11, 11);
                case 2 -> g.drawPolygon(new int[]{x + 8, x + 14, x + 8, x + 2}, new int[]{y + 2, y + 8, y + 14, y + 8}, 4);
                default -> g.drawPolygon(new int[]{x + 8, x + 14, x + 2}, new int[]{y + 2, y + 14, y + 14}, 3);
            }
        }
        g.dispose();
        return image;
    }

    /** A wide banner with a border, for a glyph that frames a title. */
    private static BufferedImage banner(String name) {
        BufferedImage image = new BufferedImage(96, 16, BufferedImage.TYPE_INT_ARGB);
        Color fill = base(name, 0.45f, 0.45f);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 96; x++) {
                boolean edge = x == 0 || y == 0 || x == 95 || y == 15;
                image.setRGB(x, y, (edge ? scale(fill, 1.7) : scale(fill, 0.8 + 0.4 * y / 15.0)).getRGB());
            }
        }
        return image;
    }

    /** A small flower on a stem, with a see-through background, for crossed-sprite plants. */
    private static BufferedImage plant(String name) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Color stem = new Color(0x3E8E41);
        Color petal = base(name, 0.7f, 0.95f);
        Color centre = new Color(0xF2D04A);
        for (int y = 7; y < 16; y++) {
            image.setRGB(8, y, stem.getRGB());
            if (y == 11) {
                image.setRGB(7, y, stem.getRGB());
                image.setRGB(6, y - 1, stem.getRGB());
            }
        }
        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                if (Math.abs(dx) + Math.abs(dy) <= 3 && (dx != 0 || dy != 0)) {
                    image.setRGB(8 + dx, 4 + dy, petal.getRGB());
                }
            }
        }
        image.setRGB(8, 4, centre.getRGB());
        return image;
    }

    /** Sparkles on a see-through background, to sit over a base picture. */
    private static BufferedImage overlay(String name) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Color spark = base(name + "x", 0.3f, 1.0f);
        int[][] points = {{4, 4}, {11, 5}, {7, 9}, {10, 11}, {5, 12}};
        for (int[] p : points) {
            image.setRGB(p[0], p[1], spark.getRGB());
            image.setRGB(p[0] + 1, p[1], new Color(spark.getRed(), spark.getGreen(), spark.getBlue(), 150).getRGB());
        }
        return image;
    }

    private static Color scale(Color c, double factor) {
        return new Color(Math.clamp((int) (c.getRed() * factor), 0, 255), Math.clamp((int) (c.getGreen() * factor), 0, 255),
                Math.clamp((int) (c.getBlue() * factor), 0, 255));
    }
}
