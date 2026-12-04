package me.m0dii.modules.map;

import java.util.HashMap;
import java.util.Map;

/** Distinct colours per biome, close to what seed viewers commonly use. */
public final class BiomeColors {
    private static final Map<String, Integer> COLORS = new HashMap<>();

    static {
        put("ocean", 0x000070);
        put("deep_ocean", 0x000030);
        put("warm_ocean", 0x0000AC);
        put("lukewarm_ocean", 0x000090);
        put("deep_lukewarm_ocean", 0x000040);
        put("cold_ocean", 0x202070);
        put("deep_cold_ocean", 0x202038);
        put("frozen_ocean", 0x7070D6);
        put("deep_frozen_ocean", 0x404090);
        put("river", 0x0000FF);
        put("frozen_river", 0xA0A0FF);
        put("beach", 0xFADE55);
        put("snowy_beach", 0xFAF0C0);
        put("stony_shore", 0xA2A284);
        put("plains", 0x8DB360);
        put("sunflower_plains", 0xB5DB88);
        put("snowy_plains", 0xFFFFFF);
        put("ice_spikes", 0xB4DCDC);
        put("desert", 0xFA9418);
        put("swamp", 0x07F9B2);
        put("mangrove_swamp", 0x2CCC8E);
        put("forest", 0x056621);
        put("flower_forest", 0x2D8E49);
        put("birch_forest", 0x307444);
        put("old_growth_birch_forest", 0x589C6C);
        put("dark_forest", 0x40511A);
        put("pale_garden", 0x8A9585);
        put("taiga", 0x0B6659);
        put("snowy_taiga", 0x31554A);
        put("old_growth_pine_taiga", 0x596651);
        put("old_growth_spruce_taiga", 0x818E79);
        put("savanna", 0xBDB25F);
        put("savanna_plateau", 0xA79D64);
        put("windswept_savanna", 0xE5DA87);
        put("windswept_hills", 0x606060);
        put("windswept_gravelly_hills", 0x888888);
        put("windswept_forest", 0x507050);
        put("jungle", 0x537B09);
        put("sparse_jungle", 0x628B17);
        put("bamboo_jungle", 0x768E14);
        put("badlands", 0xD94515);
        put("eroded_badlands", 0xFF6D3D);
        put("wooded_badlands", 0xB09765);
        put("meadow", 0x60A445);
        put("cherry_grove", 0xFF91C8);
        put("grove", 0x47726C);
        put("snowy_slopes", 0xC4C4C4);
        put("frozen_peaks", 0xB0C7E0);
        put("jagged_peaks", 0xDCDCC8);
        put("stony_peaks", 0x7B8F74);
        put("mushroom_fields", 0xFF00FF);
        put("dripstone_caves", 0x4E3012);
        put("lush_caves", 0x283800);
        put("deep_dark", 0x0F252F);
        put("nether_wastes", 0x572526);
        put("soul_sand_valley", 0x4D3A2E);
        put("crimson_forest", 0x981A11);
        put("warped_forest", 0x49907B);
        put("basalt_deltas", 0x645F63);
        put("the_end", 0x8080FF);
        put("end_highlands", 0xB2B25E);
        put("end_midlands", 0xCCCC7A);
        put("small_end_islands", 0x4B4B86);
        put("end_barrens", 0x9B9B54);
        put("the_void", 0x101018);
    }

    private BiomeColors() {
    }

    private static void put(String name, int rgb) {
        COLORS.put("minecraft:" + name, 0xFF000000 | rgb);
    }

    /** An opaque colour for a biome id; unknown (modded) biomes get a stable colour of their own. */
    public static int of(String id) {
        Integer color = COLORS.get(id);
        if (color != null) {
            return color;
        }
        int hash = id.hashCode() * 0x9E3779B1;
        return 0xFF000000 | 0x404040 | (hash >>> 8 & 0x9F9F9F);
    }
}
