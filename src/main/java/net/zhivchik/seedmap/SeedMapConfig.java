package net.zhivchik.seedmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.SeedMapLog;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class SeedMapConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path file;

    public Map<String, String> serverSeeds = new HashMap<>();

    public Map<String, String> serverRealms = new HashMap<>();

    public Map<String, String> serverPresets = new HashMap<>();

    public Set<String> hiddenCategories = null;

    public int biomeY = 64;
    public boolean biomeBorders = true;
    public boolean showGrid = true;
    public boolean showLabels = true;
    public boolean sidebarOpen = true;
    public String sidebarTab = "structures";

    public boolean hudEnabled = true;

    public int hudX = -1;
    public int hudY = 6;
    public boolean sounds = true;

    public boolean autoNext = true;
    public int arrivalRadius = 24;
    public int searchRadius = 30000;
    public String navCategory = "village";

    public Set<String> visited = ConcurrentHashMap.newKeySet();

    public Set<String> looted = ConcurrentHashMap.newKeySet();

    public Set<String> lootedMine = ConcurrentHashMap.newKeySet();

    public boolean integrityCheck = true;

    public boolean lootAlerts = true;

    public boolean nearbyPanel = true;
    public boolean clusterMarkers = true;

    public boolean xaeroWaypoint = true;

    public boolean syncEnabled = true;
    public String syncUrl = DEFAULT_SYNC_URL;
    public String syncToken = "";

    public String syncSecret = DEFAULT_SYNC_SECRET;

    public static final java.util.List<String> FIREBASE_OPEN_NODES = java.util.List.of();

    static final String DEFAULT_SYNC_URL = "";
    static final String DEFAULT_SYNC_SECRET = "";

    public Map<String, Barrier> barriers = new HashMap<>();

    public static class Barrier {
        public boolean enabled = true;
        public int minX, minZ, maxX, maxZ;

        public Barrier() {}

        public Barrier(int x1, int z1, int x2, int z2) {
            minX = Math.min(x1, x2);
            maxX = Math.max(x1, x2);
            minZ = Math.min(z1, z2);
            maxZ = Math.max(z1, z2);
        }

        public boolean contains(double x, double z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }
    }

    public boolean isCategoryVisible(StructureCategory c) {
        if (hiddenCategories == null) return c.defaultVisible;
        return !hiddenCategories.contains(c.id);
    }

    public void setCategoryVisible(StructureCategory c, boolean visible) {
        if (hiddenCategories == null) {
            hiddenCategories = new HashSet<>();
            for (StructureCategory k : StructureCategory.all()) {
                if (!k.defaultVisible) hiddenCategories.add(k.id);
            }
        }
        if (visible) hiddenCategories.remove(c.id);
        else hiddenCategories.add(c.id);
    }

    public static SeedMapConfig load() {
        file = FabricLoader.getInstance().getConfigDir().resolve("zhivchiks_seedmap.json");
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                SeedMapConfig c = GSON.fromJson(r, SeedMapConfig.class);
                if (c != null) {
                    if (c.serverSeeds == null) c.serverSeeds = new HashMap<>();
                    if (c.serverPresets == null) c.serverPresets = new HashMap<>();
                    if (c.serverRealms == null) c.serverRealms = new HashMap<>();
                    Set<String> visited = ConcurrentHashMap.newKeySet();
                    if (c.visited != null) visited.addAll(c.visited);
                    c.visited = visited;
                    Set<String> looted = ConcurrentHashMap.newKeySet();
                    if (c.looted != null) looted.addAll(c.looted);
                    c.looted = looted;
                    Set<String> mine = ConcurrentHashMap.newKeySet();
                    if (c.lootedMine != null) mine.addAll(c.lootedMine);
                    c.lootedMine = mine;
                    if (c.barriers == null) c.barriers = new HashMap<>();
                    if (c.syncUrl == null) c.syncUrl = "";
                    if (c.syncSecret == null) c.syncSecret = "";
                    if (c.syncToken == null) c.syncToken = "";
                    if (c.navCategory == null) c.navCategory = "village";
                    if (c.sidebarTab == null) c.sidebarTab = "structures";
                    c.arrivalRadius = Math.max(4, Math.min(256, c.arrivalRadius));
                    c.searchRadius = Math.max(1000, Math.min(200000, c.searchRadius));
                    return c;
                }
            } catch (Exception e) {
                SeedMapLog.error("Failed to read config, using defaults", e);
            }
        }
        SeedMapConfig c = new SeedMapConfig();
        c.save();
        return c;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
        } catch (Exception e) {
            SeedMapLog.error("Failed to save config", e);
        }
    }
}
