package net.zhivchik.seedmap.map;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.WorldManager;

import java.util.HashMap;
import java.util.Map;

public final class MapState {
    public static double centerX, centerZ;
    public static double scale = 0.25;
    public static ResourceKey<Level> viewDim = Level.OVERWORLD;
    public static boolean initialized;

    public static final double MIN_SCALE = 1.0 / 512.0;
    public static final double MAX_SCALE = 8.0;

    private static int generation = -1;
    private static final Map<ResourceKey<Level>, BiomeTiles> TILES = new HashMap<>();

    private MapState() {}

    public static boolean syncWorld() {
        int g = WorldManager.generation();
        if (g != generation) {
            generation = g;
            closeTiles();
            initialized = false;
            return true;
        }
        return false;
    }

    public static BiomeTiles tiles(SeedWorld w, ResourceKey<Level> dim) {
        DimensionGen d = w.dim(dim);
        BiomeTiles t = TILES.get(dim);
        int y = ZhivchikSeedMap.config.biomeY;
        boolean borders = ZhivchikSeedMap.config.biomeBorders;
        if (t == null || t.dim != d || t.biomeY != y || t.borders != borders) {
            if (t != null) t.close();
            t = new BiomeTiles(d, y, borders);
            TILES.put(dim, t);
        }
        return t;
    }

    public static void closeTiles() {
        for (BiomeTiles t : TILES.values()) t.close();
        TILES.clear();
    }

    public static void clampScale() {
        scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    private static double zoomTarget = Double.NaN;
    private static double anchorSX, anchorSY, anchorBX, anchorBZ;
    private static boolean flying;
    private static long flyStart, flyDuration;
    private static double flyX0, flyZ0, flyS0, flyX1, flyZ1, flyS1, flyBump;
    private static long lastTick;

    public static boolean animating() {
        return flying || !Double.isNaN(zoomTarget);
    }

    public static void stop() {
        flying = false;
        zoomTarget = Double.NaN;
    }

    public static void zoomSmooth(double factor, double sx, double sy, double mapCx, double mapCy) {
        flying = false;
        double base = Double.isNaN(zoomTarget) ? scale : zoomTarget;
        zoomTarget = Math.max(MIN_SCALE, Math.min(MAX_SCALE, base * factor));
        anchorSX = sx;
        anchorSY = sy;
        anchorBX = centerX + (sx - mapCx) / scale;
        anchorBZ = centerZ + (sy - mapCy) / scale;
    }

    public static void flyTo(double x, double z, double targetScale, double viewWidth) {
        zoomTarget = Double.NaN;
        flyX0 = centerX;
        flyZ0 = centerZ;
        flyS0 = scale;
        flyX1 = x;
        flyZ1 = z;
        flyS1 = Math.max(MIN_SCALE, Math.min(MAX_SCALE, targetScale));
        double dist = Math.hypot(x - centerX, z - centerZ);
        double screens = dist * Math.min(flyS0, flyS1) / Math.max(1, viewWidth * 0.6);
        flyBump = screens > 1 ? Math.log(screens) : 0;
        flyDuration = (long) (1100 + Math.min(1100, 260 * flyBump));
        flyStart = System.currentTimeMillis();
        flying = true;
    }

    public static void tick(double mapCx, double mapCy) {
        long now = System.currentTimeMillis();
        double dt = lastTick == 0 ? 0.016 : Math.min(0.1, (now - lastTick) / 1000.0);
        lastTick = now;
        if (flying) {
            double t = Math.min(1, (now - flyStart) / (double) flyDuration);
            double e = 0.5 - 0.5 * Math.cos(Math.PI * t);
            double logS = Math.log(flyS0) + (Math.log(flyS1) - Math.log(flyS0)) * e - flyBump * Math.sin(Math.PI * e);
            scale = Math.exp(logS);
            clampScale();
            centerX = flyX0 + (flyX1 - flyX0) * e;
            centerZ = flyZ0 + (flyZ1 - flyZ0) * e;
            if (t >= 1) {
                flying = false;
                scale = flyS1;
            }
            return;
        }
        if (!Double.isNaN(zoomTarget)) {
            double k = 1 - Math.exp(-dt * 14);
            double logS = Math.log(scale) + (Math.log(zoomTarget) - Math.log(scale)) * k;
            scale = Math.exp(logS);
            if (Math.abs(Math.log(scale / zoomTarget)) < 0.002) {
                scale = zoomTarget;
                zoomTarget = Double.NaN;
            }
            centerX = anchorBX - (anchorSX - mapCx) / scale;
            centerZ = anchorBZ - (anchorSY - mapCy) / scale;
        }
    }
}
