package net.zhivchik.seedmap.catalog;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BiomePalette {
    private static final Map<String, Integer> COLORS = new HashMap<>();
    private static final Map<Holder<Biome>, Integer> CACHE = new ConcurrentHashMap<>();

    static {
        put("ocean", 0x0B2A8C);
        put("deep_ocean", 0x061A5E);
        put("warm_ocean", 0x1A55C9);
        put("lukewarm_ocean", 0x1446AE);
        put("deep_lukewarm_ocean", 0x0C2F7D);
        put("cold_ocean", 0x24357F);
        put("deep_cold_ocean", 0x18245A);
        put("frozen_ocean", 0x7E87D8);
        put("deep_frozen_ocean", 0x4D569E);
        put("river", 0x2D6BE6);
        put("frozen_river", 0xA7B4FF);

        put("beach", 0xF0D97A);
        put("snowy_beach", 0xF4EED0);
        put("stony_shore", 0x9C9C86);
        put("mushroom_fields", 0xC94BD6);

        put("plains", 0x8DB360);
        put("sunflower_plains", 0xB5D879);
        put("meadow", 0x67AE4D);
        put("forest", 0x2E7A33);
        put("flower_forest", 0x45A35A);
        put("birch_forest", 0x3F8C55);
        put("old_growth_birch_forest", 0x5BA470);
        put("dark_forest", 0x3C5220);
        put("pale_garden", 0x8F978F);
        put("cherry_grove", 0xF39DCB);
        put("swamp", 0x3E8F72);
        put("mangrove_swamp", 0x2CB08A);

        put("taiga", 0x1E6C60);
        put("snowy_taiga", 0x3B6157);
        put("old_growth_pine_taiga", 0x5B6B52);
        put("old_growth_spruce_taiga", 0x7D8A73);
        put("snowy_plains", 0xF2F7FA);
        put("ice_spikes", 0xB7E0E5);
        put("grove", 0x5C8B83);
        put("snowy_slopes", 0xD2D8DE);
        put("frozen_peaks", 0xB6BCD9);
        put("jagged_peaks", 0xE0E3D2);
        put("stony_peaks", 0x8A9682);

        put("windswept_hills", 0x6E6E6E);
        put("windswept_gravelly_hills", 0x8E8E8E);
        put("windswept_forest", 0x587457);
        put("windswept_savanna", 0xD9CF86);

        put("desert", 0xF2A93B);
        put("savanna", 0xBDB25F);
        put("savanna_plateau", 0xA79D64);
        put("badlands", 0xD9541E);
        put("wooded_badlands", 0xB59A66);
        put("eroded_badlands", 0xF07040);
        put("jungle", 0x4E8A0E);
        put("sparse_jungle", 0x66951E);
        put("bamboo_jungle", 0x7AA21A);

        put("dripstone_caves", 0x6B4A2B);
        put("lush_caves", 0x4C7A12);
        put("deep_dark", 0x0B2A33);

        put("nether_wastes", 0xA63A32);
        put("soul_sand_valley", 0x5E4A3E);
        put("crimson_forest", 0xC2181B);
        put("warped_forest", 0x2E8F82);
        put("basalt_deltas", 0x4A4446);

        put("the_end", 0x6C5FA8);
        put("end_highlands", 0xCDC88C);
        put("end_midlands", 0xB3AE78);
        put("end_barrens", 0x8C8862);
        put("small_end_islands", 0x231C38);
        put("the_void", 0x05050A);
    }

    private static void put(String path, int rgb) {
        COLORS.put("minecraft:" + path, 0xFF000000 | rgb);
    }

    public static int color(Holder<Biome> biome) {
        Integer c = CACHE.get(biome);
        if (c != null) return c;
        String id = biome.unwrapKey().map(k -> k.identifier().toString()).orElse("unknown");
        int col = COLORS.getOrDefault(id, hashColor(id));
        CACHE.put(biome, col);
        return col;
    }

    private static int hashColor(String id) {
        int h = id.hashCode() * 0x9E3779B1;
        int r = 60 + ((h >>> 16) & 0x7F);
        int g = 60 + ((h >>> 8) & 0x7F);
        int b = 60 + (h & 0x7F);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static int darken(int argb, float f) {
        int r = (int) (((argb >> 16) & 0xFF) * f);
        int g = (int) (((argb >> 8) & 0xFF) * f);
        int b = (int) ((argb & 0xFF) * f);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static void clearCache() {
        CACHE.clear();
    }
}
