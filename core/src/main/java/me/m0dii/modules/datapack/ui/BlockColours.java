package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The average colour of a block's picture, for drawing whole structures as coloured cubes. Call off the event thread. */
final class BlockColours {
    private static final Map<String, Integer> CACHE = new ConcurrentHashMap<>();

    private BlockColours() {
    }

    static int of(DatapackGame game, String state) {
        String id = state.replaceAll("\\[.*", "");
        return CACHE.computeIfAbsent(id, key -> {
            try {
                byte[] png = game.icon(key);
                if (png != null) {
                    BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
                    if (image != null) {
                        long r = 0;
                        long g = 0;
                        long b = 0;
                        long n = 0;
                        for (int y = 0; y < image.getHeight(); y++) {
                            for (int x = 0; x < image.getWidth(); x++) {
                                int argb = image.getRGB(x, y);
                                if ((argb >>> 24) > 100) {
                                    r += (argb >> 16) & 0xFF;
                                    g += (argb >> 8) & 0xFF;
                                    b += argb & 0xFF;
                                    n++;
                                }
                            }
                        }
                        if (n > 0) {
                            return (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
                        }
                    }
                }
            } catch (Exception e) {
                // Fall back to a made-up colour.
            }
            return java.awt.Color.HSBtoRGB((key.hashCode() & 0xFFFF) / 65535f, 0.4f, 0.7f) & 0xFFFFFF;
        });
    }
}
