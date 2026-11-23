package net.zhivchik.seedmap.map;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.zhivchik.seedmap.gui.Ui;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.zhivchik.seedmap.catalog.BiomePalette;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.Workers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BiomeTiles implements AutoCloseable {
    public static final int SIZE = 128;
    public static final int MAX_LEVEL = 10;
    private static final int MAX_TEXTURES = 700;
    private static final int UPLOADS_PER_FRAME = 6;

    public final DimensionGen dim;
    public final int biomeY;
    public final boolean borders;
    private final Map<Long, Tile> tiles = new ConcurrentHashMap<>();
    private int uploadsThisFrame;
    private long frame;
    private static long textureCounter;

    public static final class Tile {
        final int level, tx, tz;
        volatile int[] argb;
        DynamicTexture texture;
        Identifier id;
        volatile boolean queued;
        volatile long lastWanted;
        long lastDrawnFrame;

        Tile(int level, int tx, int tz) {
            this.level = level;
            this.tx = tx;
            this.tz = tz;
        }

        public Identifier id() {
            return texture != null ? id : null;
        }
    }

    public BiomeTiles(DimensionGen dim, int biomeY, boolean borders) {
        this.dim = dim;
        this.biomeY = biomeY;
        this.borders = borders;
    }

    static long key(int level, int tx, int tz) {
        return ((long) level << 58) | ((tx & 0x1FFFFFFFL) << 29) | (tz & 0x1FFFFFFFL);
    }

    public static int blocksPerTexel(int level) {
        return 4 << level;
    }

    public static int blocksPerTile(int level) {
        return SIZE * blocksPerTexel(level);
    }

    public void beginFrame() {
        frame++;
        uploadsThisFrame = 0;
    }

    public Tile request(int level, int tx, int tz, double priority) {
        Tile t = tiles.computeIfAbsent(key(level, tx, tz), k -> new Tile(level, tx, tz));
        t.lastWanted = System.currentTimeMillis();
        t.lastDrawnFrame = frame;
        if (t.texture != null) return t;
        if (t.argb != null) {
            if (uploadsThisFrame < UPLOADS_PER_FRAME) {
                upload(t);
                uploadsThisFrame++;
                return t;
            }
            return null;
        }
        if (!t.queued) {
            t.queued = true;
            Workers.execute(priority, () -> {
                try {
                    if (System.currentTimeMillis() - t.lastWanted > 2500) return;
                    t.argb = generate(level, tx, tz);
                } finally {
                    t.queued = false;
                }
            });
        }
        return null;
    }

    public Tile peekReady(int level, int tx, int tz) {
        Tile t = tiles.get(key(level, tx, tz));
        if (t == null) return null;
        if (t.texture == null && t.argb != null && uploadsThisFrame < UPLOADS_PER_FRAME) {
            upload(t);
            uploadsThisFrame++;
        }
        if (t.texture != null) t.lastDrawnFrame = frame;
        return t.texture != null ? t : null;
    }

    private void upload(Tile t) {
        int[] px = t.argb;
        DynamicTexture tex = Ui.newTexture("zhivchik_seedmap_biomes", SIZE, SIZE);
        NativeImage img = tex.getPixels();
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                Ui.setPixel(img, x, z, px[z * SIZE + x]);
            }
        }
        tex.upload();
        t.id = Ui.registerTexture("biome_tile_" + (++textureCounter), tex);
        t.texture = tex;
        t.argb = null;
    }

    private int[] generate(int level, int tx, int tz) {
        int quartsPerTexel = 1 << level;
        int qy = biomeY >> 2;
        int baseQx = tx * SIZE * quartsPerTexel;
        int baseQz = tz * SIZE * quartsPerTexel;
        int half = quartsPerTexel >> 1;
        int n = SIZE + 2;
        @SuppressWarnings("unchecked")
        Holder<Biome>[] grid = new Holder[n * n];
        for (int z = 0; z < n; z++) {
            int qz = baseQz + (z - 1) * quartsPerTexel + half;
            for (int x = 0; x < n; x++) {
                if (!borders && (x == 0 || z == 0 || x == n - 1 || z == n - 1)) continue;
                int qx = baseQx + (x - 1) * quartsPerTexel + half;
                grid[z * n + x] = dim.biomeAtQuart(qx, qy, qz);
            }
        }
        int[] out = new int[SIZE * SIZE];
        boolean drawBorders = borders && level <= 4;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                Holder<Biome> b = grid[(z + 1) * n + (x + 1)];
                int c = BiomePalette.color(b);
                if (drawBorders) {
                    Holder<Biome> l = grid[(z + 1) * n + x], r = grid[(z + 1) * n + x + 2];
                    Holder<Biome> u = grid[z * n + x + 1], d = grid[(z + 2) * n + x + 1];
                    if (l != b || r != b || u != b || d != b) c = BiomePalette.darken(c, 0.72f);
                }
                out[z * SIZE + x] = c;
            }
        }
        return out;
    }

    public void evict() {
        if (frame % 30 != 0) return;
        List<Tile> withTex = new ArrayList<>();
        for (Tile t : tiles.values()) if (t.texture != null) withTex.add(t);
        if (withTex.size() > MAX_TEXTURES) {
            withTex.sort(Comparator.comparingLong(t -> t.lastDrawnFrame));
            int remove = withTex.size() - MAX_TEXTURES + 64;
            for (int i = 0; i < remove && i < withTex.size(); i++) {
                Tile t = withTex.get(i);
                if (t.lastDrawnFrame == frame) break;
                Ui.releaseTexture(t.id);
                t.texture = null;
                tiles.remove(key(t.level, t.tx, t.tz));
            }
        }
        if (tiles.size() > MAX_TEXTURES * 4) {
            long now = System.currentTimeMillis();
            tiles.values().removeIf(t -> t.texture == null && !t.queued && now - t.lastWanted > 10000);
        }
    }

    @Override
    public void close() {
        for (Tile t : tiles.values()) {
            if (t.texture != null) {
                Ui.releaseTexture(t.id);
                t.texture = null;
            }
        }
        tiles.clear();
    }
}
