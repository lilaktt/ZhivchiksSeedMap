package net.zhivchik.seedmap.catalog;

import net.zhivchik.seedmap.L;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class StructureCategory {
    private static final Map<String, StructureCategory> BY_ID = new LinkedHashMap<>();
    private static final Map<String, StructureCategory> DYNAMIC = new ConcurrentHashMap<>();

    public static final StructureCategory VILLAGE = register("village", Items.BELL, 0xFFE8B04B, true);
    public static final StructureCategory OUTPOST = register("pillager_outpost", Items.CROSSBOW, 0xFF9C6B4E, true);
    public static final StructureCategory MANSION = register("mansion", Items.TOTEM_OF_UNDYING, 0xFF8E5A2E, true);
    public static final StructureCategory MONUMENT = register("monument", Items.WET_SPONGE, 0xFF3FD0C9, true);
    public static final StructureCategory DESERT_PYRAMID = register("desert_pyramid", Items.CHISELED_SANDSTONE, 0xFFF2D27A, true);
    public static final StructureCategory JUNGLE_PYRAMID = register("jungle_pyramid", Items.MOSSY_COBBLESTONE, 0xFF6FBF3A, true);
    public static final StructureCategory SWAMP_HUT = register("swamp_hut", Items.CAULDRON, 0xFF7E57C2, true);
    public static final StructureCategory IGLOO = register("igloo", Items.SNOW_BLOCK, 0xFFDDF4FF, true);
    public static final StructureCategory TRAIL_RUINS = register("trail_ruins", Items.BRUSH, 0xFFC98E5B, true);
    public static final StructureCategory ANCIENT_CITY = register("ancient_city", Items.ECHO_SHARD, 0xFF1E7A8C, true);
    public static final StructureCategory TRIAL_CHAMBERS = register("trial_chambers", Items.TRIAL_KEY, 0xFFE07B39, true);
    public static final StructureCategory STRONGHOLD = register("stronghold", Items.ENDER_EYE, 0xFF5BE38C, true);
    public static final StructureCategory SHIPWRECK = register("shipwreck", Items.OAK_BOAT, 0xFFA0703C, false);
    public static final StructureCategory OCEAN_RUIN = register("ocean_ruin", Items.CHISELED_STONE_BRICKS, 0xFF6C8EA3, false);
    public static final StructureCategory BURIED_TREASURE = register("buried_treasure", Items.HEART_OF_THE_SEA, 0xFFFFD54F, false);
    public static final StructureCategory RUINED_PORTAL = register("ruined_portal", Items.CRYING_OBSIDIAN, 0xFFB04BFF, false);
    public static final StructureCategory MINESHAFT = register("mineshaft", Items.RAIL, 0xFF9E9E9E, false);
    public static final StructureCategory FORTRESS = register("fortress", Items.NETHER_BRICKS, 0xFFC0392B, true);
    public static final StructureCategory BASTION = register("bastion_remnant", Items.GILDED_BLACKSTONE, 0xFFFFB300, true);
    public static final StructureCategory NETHER_FOSSIL = register("nether_fossil", Items.BONE_BLOCK, 0xFFE8E2C8, false);
    public static final StructureCategory END_CITY_SHIP = register("end_city_ship", Items.ELYTRA, 0xFFFFD84D, true);
    public static final StructureCategory END_CITY = register("end_city", Items.PURPUR_BLOCK, 0xFFB98CDB, true);

    public final String id;
    private final String rawName;
    private final Item icon;
    public final int color;
    public final boolean defaultVisible;
    private ItemStack iconStack;

    private StructureCategory(String id, String rawName, Item icon, int color, boolean defaultVisible) {
        this.id = id;
        this.rawName = rawName;
        this.icon = icon;
        this.color = color;
        this.defaultVisible = defaultVisible;
    }

    private static StructureCategory register(String id, Item icon, int color, boolean defaultVisible) {
        StructureCategory c = new StructureCategory(id, null, icon, color, defaultVisible);
        BY_ID.put(id, c);
        return c;
    }

    public String name() {
        return rawName != null ? rawName : L.t("zsm.structure." + id);
    }

    public ItemStack iconStack() {
        if (iconStack == null) iconStack = new ItemStack(icon);
        return iconStack;
    }

    public boolean isDynamic() {
        return !BY_ID.containsKey(id);
    }

    public static StructureCategory forStructure(String structureId) {
        String ns = "minecraft";
        String path = structureId;
        int colon = structureId.indexOf(':');
        if (colon >= 0) {
            ns = structureId.substring(0, colon);
            path = structureId.substring(colon + 1);
        }
        if (ns.equals("minecraft")) {
            StructureCategory c = vanilla(path);
            if (c != null) return c;
        }
        return DYNAMIC.computeIfAbsent(structureId, id -> new StructureCategory(id, prettify(id), Items.COMPASS, colorFromHash(id), true));
    }

    private static StructureCategory vanilla(String path) {
        if (path.startsWith("village_")) return VILLAGE;
        if (path.startsWith("shipwreck")) return SHIPWRECK;
        if (path.startsWith("ocean_ruin")) return OCEAN_RUIN;
        if (path.startsWith("ruined_portal")) return RUINED_PORTAL;
        if (path.startsWith("mineshaft")) return MINESHAFT;
        return BY_ID.get(path);
    }

    public static StructureCategory byId(String id) {
        StructureCategory c = BY_ID.get(id);
        return c != null ? c : DYNAMIC.get(id);
    }

    public static List<StructureCategory> all() {
        List<StructureCategory> list = new ArrayList<>(BY_ID.values());
        list.addAll(DYNAMIC.values());
        return Collections.unmodifiableList(list);
    }

    public int order() {
        int i = 0;
        for (String k : BY_ID.keySet()) {
            if (k.equals(id)) return i;
            i++;
        }
        return 1000 + Math.abs(id.hashCode() % 1000);
    }

    public static String variantLabel(String structureId) {
        String path = structureId.contains(":") ? structureId.substring(structureId.indexOf(':') + 1) : structureId;
        return L.opt("zsm.variant." + path);
    }

    private static String prettify(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        path = path.replace('_', ' ').replace('/', ' ');
        return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    private static int colorFromHash(String id) {
        float hue = ((id.hashCode() >>> 8) & 0xFFFF) / 65535f * 6f;
        float s = 0.55f, v = 0.95f;
        int sector = (int) hue % 6;
        float f = hue - (int) hue;
        float p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        float r, g, b;
        switch (sector) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return 0xFF000000 | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }
}
