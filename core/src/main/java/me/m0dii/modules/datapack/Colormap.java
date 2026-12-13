package me.m0dii.modules.datapack;

import java.awt.image.BufferedImage;
import java.util.List;

/** The grass and foliage colour maps: the game looks a biome's colour up from its temperature and downfall. */
public final class Colormap {
    public record Biome(String name, double temperature, double downfall) {
    }

    /** Common vanilla biomes; the values are the biome files'. */
    public static final List<Biome> BIOMES = List.of(
            new Biome("plains", 0.8, 0.4), new Biome("forest", 0.7, 0.8), new Biome("birch_forest", 0.6, 0.6),
            new Biome("taiga", 0.25, 0.8), new Biome("snowy_plains", 0.0, 0.5), new Biome("swamp", 0.8, 0.9),
            new Biome("jungle", 0.95, 0.9), new Biome("savanna", 2.0, 0.0), new Biome("desert", 2.0, 0.0),
            new Biome("badlands", 2.0, 0.0), new Biome("river", 0.5, 0.5), new Biome("meadow", 0.5, 0.8));

    private Colormap() {
    }

    /** The pixel the game reads for a biome: {x, y}. */
    public static int[] pixel(BufferedImage map, double temperature, double downfall) {
        double t = Math.clamp(temperature, 0.0, 1.0);
        double d = Math.clamp(downfall, 0.0, 1.0) * t;
        int x = (int) Math.round((1.0 - t) * (map.getWidth() - 1));
        int y = (int) Math.round((1.0 - d) * (map.getHeight() - 1));
        return new int[]{x, y};
    }

    /** The colour (0xRRGGBB) the game would use. */
    public static int lookup(BufferedImage map, double temperature, double downfall) {
        int[] p = pixel(map, temperature, downfall);
        return map.getRGB(p[0], p[1]) & 0xFFFFFF;
    }

    /** True for the files the game treats as colour maps. */
    public static boolean isColormap(String path) {
        String p = path.replace('\\', '/');
        return p.contains("/textures/colormap/") && p.endsWith(".png");
    }
}
