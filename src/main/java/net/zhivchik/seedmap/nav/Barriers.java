package net.zhivchik.seedmap.nav;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.SeedMapConfig;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.SeedWorld;

public final class Barriers {
    private Barriers() {}

    private static String key(SeedWorld w, ResourceKey<Level> dim) {
        return w.scopeId() + "|" + dim.identifier();
    }

    public static SeedMapConfig.Barrier get(SeedWorld w, ResourceKey<Level> dim) {
        if (w == null) return null;
        SeedMapConfig.Barrier b = ZhivchikSeedMap.config.barriers.get(key(w, dim));
        return b != null && b.enabled ? b : null;
    }

    public static SeedMapConfig.Barrier stored(SeedWorld w, ResourceKey<Level> dim) {
        return w == null ? null : ZhivchikSeedMap.config.barriers.get(key(w, dim));
    }

    public static void set(SeedWorld w, ResourceKey<Level> dim, SeedMapConfig.Barrier b) {
        if (b == null) ZhivchikSeedMap.config.barriers.remove(key(w, dim));
        else ZhivchikSeedMap.config.barriers.put(key(w, dim), b);
        ZhivchikSeedMap.config.save();
    }

    public static boolean allowed(SeedWorld w, ResourceKey<Level> dim, double x, double z) {
        SeedMapConfig.Barrier b = get(w, dim);
        return b == null || b.contains(x, z);
    }
}
